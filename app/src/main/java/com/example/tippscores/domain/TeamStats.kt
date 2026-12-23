package com.example.tippscores.domain

import kotlin.math.exp
import kotlin.math.ln

/** Egy lejátszott meccs szöglet- és lapadata a bajnoki statisztika-végpontból. */
data class MatchStatRecord(
    val matchId: String,
    val homeId: String,
    val homeName: String,
    val awayId: String,
    val awayName: String,
    val homeCorners: Int? = null,
    val awayCorners: Int? = null,
    val homeYellow: Int? = null,
    val awayYellow: Int? = null,
    val homeRed: Int? = null,
    val awayRed: Int? = null,
    /** Félidei állás (csak kézi megadásból; a félidős piacok kiértékeléséhez). */
    val htHome: Int? = null,
    val htAway: Int? = null,
    /** A lejátszás napja (yyyyMMdd); a régebben letöltött rekordokban hiányzik (a trendhez). */
    val playedOn: String? = null,
    /** Gólok, lapok és további számok a bővebb piacokhoz; a régebben letöltött rekordokban hiányzik. */
    val facts: MatchFacts? = null,
    /** A játékvezető neve, ha az adat tartalmazza (a játékvezető-faktorhoz). */
    val referee: String? = null
) {
    val corners: Int? get() = if (homeCorners != null && awayCorners != null) homeCorners + awayCorners else null

    /**
     * Büntetőlapok (Tippmix-szabály): a sárga 1, a piros 2 büntetőpont; sárga majd piros együtt 3,
     * a csak piros 2.
     */
    val homeCards: Int? get() = homeYellow?.let { it + 2 * (homeRed ?: 0) }
    val awayCards: Int? get() = awayYellow?.let { it + 2 * (awayRed ?: 0) }
    val cards: Int? get() = if (homeCards != null && awayCards != null) homeCards!! + awayCards!! else null
}

data class LeagueStatRecords(
    val leagueId: String,
    val records: List<MatchStatRecord>,
    val updatedAt: Long,
    /** A már letöltött napok (DD.MM.YYYY): a végpont naponként adja a meccseket. A Gson null-t is betölthet. */
    val doneDates: List<String>? = null,
    /** Igaz, ha a bajnokságnak nincs statisztikája (a végpont nem ad adatot). */
    val unavailable: Boolean = false,
    /** Azok a napok, amelyek már a lesek és szabálytalanságok számával együtt vannak meg. */
    val countDates: List<String>? = null
)

/** Várható érték és a mintanagyság a szöglet- / lappiachoz. */
data class CountExpectation(
    val home: Double,
    val away: Double,
    /** A két csapat közül a kisebb mintanagyság (hány meccs adatából). */
    val sample: Int
) {
    val total: Double get() = home + away
}

/** Negatív binomiális (túlszórt) eloszlás: a szögletek és lapok szórása nagyobb, mint a Poissoné. */
object CountModel {

    const val CORNER_DISPERSION = 1.35
    const val CARD_DISPERSION = 1.20

    private fun pmfUpTo(maxK: Int, mean: Double, dispersion: Double): DoubleArray {
        val out = DoubleArray(maxK + 1)
        if (mean <= 0.0) {
            out[0] = 1.0
            return out
        }
        if (dispersion <= 1.0001) {
            var p = exp(-mean)
            out[0] = p
            for (k in 1..maxK) {
                p = p * mean / k
                out[k] = p
            }
            return out
        }
        val p = 1.0 / dispersion
        val r = mean / (dispersion - 1.0)
        var v = exp(r * ln(p))
        out[0] = v
        for (k in 0 until maxK) {
            v = v * (k + r) / (k + 1) * (1.0 - p)
            out[k + 1] = v
        }
        return out
    }

    /** P(X > line) egy x,5-ös vonalra (pl. 9,5 felett = legalább 10). */
    fun over(mean: Double, line: Double, dispersion: Double): Double {
        val floor = line.toInt()
        val pmf = pmfUpTo(floor, mean, dispersion)
        val cumulative = pmf.sum().coerceIn(0.0, 1.0)
        return (1.0 - cumulative).coerceIn(0.0, 1.0)
    }
}

/** Egy bajnokság szöglet- és lapösszesítése csapatonként. */
class TeamStatIndex(val league: LeagueStatRecords) {

    private class Acc(val id: String, var name: String) {
        var cornerGames = 0
        var cornersFor = 0.0
        var cornersAgainst = 0.0
        var cardGames = 0
        var cards = 0.0
    }

    private val teams = LinkedHashMap<String, Acc>()
    private val byName = HashMap<String, Acc>()
    private val byId = HashMap<String, Acc>()

    /** A bajnokság átlaga: egy csapat szögletei és lapjai egy meccsen. */
    var avgCorners = 0.0
        private set
    var avgCards = 0.0
        private set
    var avgHomeCorners = 0.0
        private set
    var avgAwayCorners = 0.0
        private set
    var avgHomeCards = 0.0
        private set
    var avgAwayCards = 0.0
        private set
    var cornerMatches = 0
        private set
    var cardMatches = 0
        private set

    init {
        fun acc(id: String, name: String): Acc {
            val key = id.ifBlank { HistoryNames.normalize(name) }
            val a = teams.getOrPut(key) { Acc(id, name) }
            if (a.name.isBlank()) a.name = name
            return a
        }

        var hc = 0.0; var ac = 0.0; var hk = 0.0; var ak = 0.0
        for (r in league.records) {
            val home = acc(r.homeId, r.homeName)
            val away = acc(r.awayId, r.awayName)
            if (r.homeCorners != null && r.awayCorners != null) {
                cornerMatches++
                hc += r.homeCorners; ac += r.awayCorners
                home.cornerGames++; home.cornersFor += r.homeCorners; home.cornersAgainst += r.awayCorners
                away.cornerGames++; away.cornersFor += r.awayCorners; away.cornersAgainst += r.homeCorners
            }
            val h = r.homeCards
            val a = r.awayCards
            if (h != null && a != null) {
                cardMatches++
                hk += h; ak += a
                home.cardGames++; home.cards += h
                away.cardGames++; away.cards += a
            }
        }
        if (cornerMatches > 0) {
            avgHomeCorners = hc / cornerMatches
            avgAwayCorners = ac / cornerMatches
            avgCorners = (hc + ac) / (2.0 * cornerMatches)
        }
        if (cardMatches > 0) {
            avgHomeCards = hk / cardMatches
            avgAwayCards = ak / cardMatches
            avgCards = (hk + ak) / (2.0 * cardMatches)
        }
        teams.values.forEach { t ->
            byName[HistoryNames.normalize(t.name)] = t
            if (t.id.isNotBlank()) byId[t.id] = t
        }
    }

    val isUsable: Boolean get() = cornerMatches >= MIN_LEAGUE_MATCHES || cardMatches >= MIN_LEAGUE_MATCHES

    private fun find(name: String, id: String?): Acc? {
        if (!id.isNullOrBlank()) byId[id]?.let { return it }
        byName[HistoryNames.normalize(name)]?.let { return it }
        return teams.values.firstOrNull { HistoryNames.same(it.name, name) }
    }

    fun hasTeam(name: String, id: String? = null): Boolean = find(name, id) != null

    private fun shrink(ratio: Double, games: Int): Double {
        val reliability = games / (games + PRIOR_GAMES)
        return 1.0 + (ratio - 1.0) * reliability
    }

    /** Várható szögletek (hazai, vendég); null, ha kevés az adat. */
    fun corners(home: String, away: String, homeId: String? = null, awayId: String? = null): CountExpectation? {
        if (cornerMatches < MIN_LEAGUE_MATCHES || avgCorners <= 0.0) return null
        val h = find(home, homeId) ?: return null
        val a = find(away, awayId) ?: return null
        if (h.cornerGames < MIN_TEAM_GAMES || a.cornerGames < MIN_TEAM_GAMES) return null

        val homeAttack = shrink(h.cornersFor / h.cornerGames / avgCorners, h.cornerGames)
        val homeDefenceWeak = shrink(h.cornersAgainst / h.cornerGames / avgCorners, h.cornerGames)
        val awayAttack = shrink(a.cornersFor / a.cornerGames / avgCorners, a.cornerGames)
        val awayDefenceWeak = shrink(a.cornersAgainst / a.cornerGames / avgCorners, a.cornerGames)

        val expHome = avgHomeCorners * homeAttack * awayDefenceWeak
        val expAway = avgAwayCorners * awayAttack * homeDefenceWeak
        return CountExpectation(expHome, expAway, minOf(h.cornerGames, a.cornerGames))
    }

    /** Várható lapok (hazai, vendég): a csapatok saját lapátlaga a bajnokság átlagához húzva. */
    fun cards(home: String, away: String, homeId: String? = null, awayId: String? = null): CountExpectation? {
        if (cardMatches < MIN_LEAGUE_MATCHES || avgCards <= 0.0) return null
        val h = find(home, homeId) ?: return null
        val a = find(away, awayId) ?: return null
        if (h.cardGames < MIN_TEAM_GAMES || a.cardGames < MIN_TEAM_GAMES) return null

        val homeRate = shrink(h.cards / h.cardGames / avgCards, h.cardGames)
        val awayRate = shrink(a.cards / a.cardGames / avgCards, a.cardGames)
        return CountExpectation(avgHomeCards * homeRate, avgAwayCards * awayRate, minOf(h.cardGames, a.cardGames))
    }

    private class Tally(val h: String, val a: String, val x: Int, val y: Int)

    /**
     * Várható darabszám bármelyik követett mutatóra (les, szabálytalanság, lövés is): a csapat átlaga és az, amennyit az ellenfelei
     * ellene szoktak elérni. Null, ha kevés az adat.
     */
    fun expect(kind: MoreMarkets.Kind, home: String, away: String, homeId: String?, awayId: String?): CountExpectation? {
        if (kind == MoreMarkets.Kind.CORNER) return corners(home, away, homeId, awayId)
        if (kind == MoreMarkets.Kind.CARD) return cards(home, away, homeId, awayId)
        val games = league.records.mapNotNull { r ->
            val n = r.facts?.counts?.get(kind.total)?.split("-")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: return@mapNotNull null
            Tally(r.homeId.ifBlank { HistoryNames.normalize(r.homeName) }, r.awayId.ifBlank { HistoryNames.normalize(r.awayName) }, n[0], n[1])
        }
        if (games.size < MIN_LEAGUE_MATCHES) return null
        fun key(name: String, id: String?) = find(name, id)?.let { it.id.ifBlank { HistoryNames.normalize(it.name) } }
        val h = key(home, homeId) ?: return null
        val a = key(away, awayId) ?: return null
        val avg = games.sumOf { it.x + it.y } / (2.0 * games.size)
        if (avg <= 0.0) return null
        fun own(t: String) = games.mapNotNull { if (it.h == t) it.x else if (it.a == t) it.y else null }
        fun against(t: String) = games.mapNotNull { if (it.h == t) it.y else if (it.a == t) it.x else null }
        val n = minOf(own(h).size, own(a).size)
        if (n < MIN_TEAM_GAMES) return null
        fun rate(l: List<Int>) = shrink(l.average() / avg, l.size)
        return CountExpectation(games.sumOf { it.x }.toDouble() / games.size * rate(own(h)) * rate(against(a)), games.sumOf { it.y }.toDouble() / games.size * rate(own(a)) * rate(against(h)), n)
    }

    companion object {
        const val MIN_LEAGUE_MATCHES = 24
        const val MIN_TEAM_GAMES = 4
        const val PRIOR_GAMES = 8.0
    }
}

/** A betöltött szöglet- és lapösszesítések (memóriában), név alapján kereshetők. */
object TeamStatPriors {

    @Volatile
    private var leagues: Map<String, TeamStatIndex> = emptyMap()

    @Volatile
    private var recordIndex: Map<String, MatchStatRecord> = emptyMap()

    @Volatile
    var loaded: Boolean = false
        private set

    fun set(list: Collection<LeagueStatRecords>) {
        leagues = list.map { TeamStatIndex(it) }.filter { it.isUsable }.associateBy { it.league.leagueId }
        val index = HashMap<String, MatchStatRecord>()
        for (l in leagues.values) for (r in l.league.records) index[r.matchId] = r
        recordIndex = index
        loaded = true
    }

    fun clear() {
        leagues = emptyMap()
        recordIndex = emptyMap()
        loaded = false
    }

    fun all(): List<TeamStatIndex> = leagues.values.toList()

    fun get(leagueId: String?): TeamStatIndex? = if (leagueId == null) null else leagues[leagueId]

    /** Egy lejátszott meccs rekordja (az utólagos kiértékeléshez). */
    fun recordFor(matchId: String): MatchStatRecord? {
        return recordIndex[matchId]
    }
}
