package com.example.tippscores.domain

import kotlin.math.sqrt

/** Egy csapat súlyozott összesítése az előző szezon(ok)ból. */
data class TeamHistory(
    val id: String,
    val name: String,
    /** Súlyozott meccsszám (a frissebb szezon többet számít). */
    val games: Double,
    val goalsFor: Double,
    val goalsAgainst: Double
)

/** Egy bajnokság előző szezonjainak összesítése: a modell hosszú távú előzetese. */
data class LeagueHistory(
    val leagueId: String,
    val name: String,
    /** A felhasznált szezonok nevei (a legfrissebb elöl). */
    val seasons: List<String>,
    /** Hány meccsből készült (súlyozás nélkül). */
    val matches: Int,
    /** A súlyozott összegek. */
    val weight: Double,
    val homeGoals: Double,
    val awayGoals: Double,
    val homeWins: Double,
    val draws: Double,
    val over25: Double,
    val btts: Double,
    val teams: List<TeamHistory>,
    val updatedAt: Long
) {
    val avgGoalsPerTeam: Double get() = if (weight > 0) (homeGoals + awayGoals) / (2.0 * weight) else 0.0
    val drawRate: Double get() = if (weight > 0) draws / weight else 0.0
    val homeWinRate: Double get() = if (weight > 0) homeWins / weight else 0.0
    val over25Rate: Double get() = if (weight > 0) over25 / weight else 0.0
    val bttsRate: Double get() = if (weight > 0) btts / weight else 0.0
    val isUsable: Boolean get() = matches >= SeasonAggregator.MIN_MATCHES && weight > 0
}

/** Egy lejátszott meccs a szezon-adatból. */
data class HistMatch(
    val homeId: String,
    val homeName: String,
    val awayId: String,
    val awayName: String,
    val homeGoals: Int,
    val awayGoals: Int
)

object HistoryNames {

    private val NOISE = Regex("[^a-z0-9]")

    fun normalize(name: String): String =
        name.lowercase().replace('á', 'a').replace('é', 'e').replace('í', 'i').replace('ó', 'o')
            .replace('ö', 'o').replace('ő', 'o').replace('ú', 'u').replace('ü', 'u').replace('ű', 'u')
            .replace(NOISE, "")

    /** Azonos csapatnév: egyező vagy (legalább 6 karakteres) tartalmazás. */
    fun same(a: String, b: String): Boolean {
        val x = normalize(a)
        val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        val shorter = if (x.length <= y.length) x else y
        val longer = if (x.length <= y.length) y else x
        return shorter.length >= 6 && longer.contains(shorter)
    }
}

object SeasonAggregator {

    /** Ennyi meccs alatt a bajnokság adata nem használható. */
    const val MIN_MATCHES = 100

    /** A szezonok súlya: a legfrissebb 1,0, a korábbiak egyre kisebb. */
    private val WEIGHTS = listOf(1.0, 0.7, 0.5, 0.35)

    /** [seasons]: (szezon neve, meccsek), a legfrissebb elöl. */
    fun aggregate(
        leagueId: String,
        name: String,
        seasons: List<Pair<String, List<HistMatch>>>,
        now: Long
    ): LeagueHistory {
        var weight = 0.0
        var hg = 0.0
        var ag = 0.0
        var homeWins = 0.0
        var draws = 0.0
        var over = 0.0
        var btts = 0.0
        var count = 0

        class Acc(var id: String, var name: String, var games: Double = 0.0, var gf: Double = 0.0, var ga: Double = 0.0)
        val teams = LinkedHashMap<String, Acc>()

        fun team(id: String, teamName: String): Acc {
            val key = id.ifBlank { HistoryNames.normalize(teamName) }
            val acc = teams.getOrPut(key) { Acc(id, teamName) }
            if (acc.name.isBlank()) acc.name = teamName
            return acc
        }

        seasons.forEachIndexed { index, (_, matches) ->
            val w = WEIGHTS.getOrElse(index) { WEIGHTS.last() }
            for (m in matches) {
                weight += w
                count++
                hg += w * m.homeGoals
                ag += w * m.awayGoals
                if (m.homeGoals > m.awayGoals) homeWins += w
                if (m.homeGoals == m.awayGoals) draws += w
                if (m.homeGoals + m.awayGoals >= 3) over += w
                if (m.homeGoals > 0 && m.awayGoals > 0) btts += w

                val h = team(m.homeId, m.homeName)
                h.games += w; h.gf += w * m.homeGoals; h.ga += w * m.awayGoals
                val a = team(m.awayId, m.awayName)
                a.games += w; a.gf += w * m.awayGoals; a.ga += w * m.homeGoals
            }
        }

        return LeagueHistory(
            leagueId = leagueId,
            name = name,
            seasons = seasons.map { it.first },
            matches = count,
            weight = weight,
            homeGoals = hg,
            awayGoals = ag,
            homeWins = homeWins,
            draws = draws,
            over25 = over,
            btts = btts,
            teams = teams.values.map { TeamHistory(it.id, it.name, it.games, it.gf, it.ga) },
            updatedAt = now
        )
    }
}

/** Egy bajnokság adata a gyors kereséshez és a modell számításaihoz. */
class IndexedHistory(val league: LeagueHistory) {

    private val byId = HashMap<String, TeamHistory>()
    private val byName = HashMap<String, TeamHistory>()

    init {
        league.teams.forEach { t ->
            if (t.id.isNotBlank()) byId[t.id] = t
            byName[HistoryNames.normalize(t.name)] = t
        }
    }

    val avgGoals: Double get() = league.avgGoalsPerTeam

    /** A hazai előny szorzója: a bajnokság tényleges hazai/vendég gólaránya, kis mintánál a 1,10 felé húzva. */
    val homeAdvantage: Double
        get() {
            if (league.awayGoals <= 0.0 || league.weight <= 0.0) return DEFAULT_HOME
            val ratio = league.homeGoals / league.awayGoals
            val reliability = league.weight / (league.weight + HOME_PRIOR_MATCHES)
            return (DEFAULT_HOME + (sqrt(ratio) - DEFAULT_HOME) * reliability).coerceIn(1.0, 1.3)
        }

    /** A vendég szorzó úgy, hogy a kettő szorzata a modell eredeti (0,99) szintjén marad. */
    val awayFactor: Double get() = 0.99 / homeAdvantage

    fun find(name: String, id: String?): TeamHistory? {
        if (!id.isNullOrBlank()) byId[id]?.let { return it }
        val key = HistoryNames.normalize(name)
        byName[key]?.let { return it }
        return league.teams.firstOrNull { HistoryNames.same(it.name, name) }
    }

    fun hasTeam(name: String, id: String? = null): Boolean = find(name, id) != null

    /** (támadó, védő) erősség a bajnokság átlagához (1,0) képest, a mintával arányosan visszafogva; null, ha kevés a meccs. */
    fun strength(name: String, id: String?): Pair<Double, Double>? {
        val avg = avgGoals
        if (avg <= 0.0) return null
        val t = find(name, id) ?: return null
        if (t.games < MIN_TEAM_GAMES) return null
        val reliability = t.games / (t.games + TEAM_PRIOR_GAMES)
        val attack = t.goalsFor / t.games / avg
        val defense = t.goalsAgainst / t.games / avg
        return (1.0 + (attack - 1.0) * reliability) to (1.0 + (defense - 1.0) * reliability)
    }

    companion object {
        const val DEFAULT_HOME = 1.10
        const val HOME_PRIOR_MATCHES = 250.0
        const val MIN_TEAM_GAMES = 10.0
        const val TEAM_PRIOR_GAMES = 12.0
    }
}

/** Az éppen betöltött szezon-előzetesek (memóriában), amelyeket a modell név alapján keres meg. */
object HistoryPriors {

    @Volatile
    private var leagues: Map<String, IndexedHistory> = emptyMap()

    @Volatile
    var loaded: Boolean = false
        private set

    fun set(list: Collection<LeagueHistory>) {
        leagues = list.filter { it.isUsable }.associate { it.leagueId to IndexedHistory(it) }
        loaded = true
    }

    fun clear() {
        leagues = emptyMap()
        loaded = false
    }

    fun all(): List<LeagueHistory> = leagues.values.map { it.league }

    fun get(leagueId: String?): IndexedHistory? = if (leagueId == null) null else leagues[leagueId]

    /** Az a bajnokság, amelyben mindkét csapat szerepel (több találatnál a nagyobb minta). Nemzetközi kupameccsnél null. */
    fun lookup(home: String, away: String): IndexedHistory? {
        var best: IndexedHistory? = null
        for (index in leagues.values) {
            if (index.hasTeam(home) && index.hasTeam(away)) {
                if (best == null || index.league.matches > best.league.matches) best = index
            }
        }
        return best
    }
}
