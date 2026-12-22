package com.example.tippscores.domain

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.exp
import kotlin.math.ln

/**
 * Csapaterő az egész szezonból, nem csak a tabellából és az utolsó 5 meccsből.
 *
 * Minden csapatnak van egy támadó és egy védő ereje (1,0 = bajnoki átlag). Az erőket a lejátszott meccsekből illeszti
 * (váltakozva igazítja a támadást és a védekezést, amíg be nem áll), a friss meccsek nagyobb súllyal ([HALF_LIFE_DAYS]
 * felezési idő). Kevés meccsnél az átlag felé húz ([PRIOR_GAMES] meccsnyi „előzetes”).
 *
 * Ha a kaput eltaláló lövések is megvannak, a gólok mellé egy lövésalapú („megérdemelt”) erőt is számol: a kaput
 * eltaláló lövések × a bajnoki gólarány. Ez jobban jelzi előre a jövő gólokat, mert kevésbé szerencsefüggő.
 */
object TeamRatings {

    const val HALF_LIFE_DAYS = 120.0
    const val PRIOR_GAMES = 6.0
    /** A lövésalapú erő súlya a gólalapúhoz képest, ha van lövésadat. */
    const val SHOT_WEIGHT = 0.4
    const val MIN_LEAGUE_GAMES = 20
    const val MIN_TEAM_GAMES = 4
    private const val ROUNDS = 25
    private const val ON_TARGET = "Kaput eltaláló lövés"

    /** Egy lejátszott meccs, ahogy az illesztés látja. [age]: hány napja volt. */
    class Game(val home: String, val away: String, val hg: Int, val ag: Int, val age: Double, val hs: Int? = null, val aSh: Int? = null) {
        val weight: Double get() = exp(-ln(2.0) * age / HALF_LIFE_DAYS)
    }

    class Rating(
        val attack: Double, val defence: Double, val games: Int,
        /** Lövésalapú támadó / védő erő (null = nincs lövésadat). */
        val shotAttack: Double?, val shotDefence: Double?,
        /** Meccsenkénti tényleges és „megérdemelt” (lövésekből számolt) gól; null, ha nincs lövésadat. */
        val goalsPerGame: Double, val deservedPerGame: Double?,
        val shotsOnTargetPerGame: Double?
    ) {
        /** A végső (gól és lövés keverékéből álló) támadó és védő erő. */
        val att: Double get() = if (shotAttack == null) attack else attack * (1 - SHOT_WEIGHT) + shotAttack * SHOT_WEIGHT
        val def: Double get() = if (shotDefence == null) defence else defence * (1 - SHOT_WEIGHT) + shotDefence * SHOT_WEIGHT
    }

    class Expected(val home: Double, val away: Double, val homeRating: Rating, val awayRating: Rating) {
        val sample: Int get() = minOf(homeRating.games, awayRating.games)
    }

    class Table(private val teams: Map<String, Rating>, val homeAvg: Double, val awayAvg: Double, val games: Int, val conversion: Double?, private val names: Map<String, String> = emptyMap()) {
        fun of(key: String): Rating? = teams[key]
        fun all(): Map<String, Rating> = teams

        /** A csapat kulcsa azonosító vagy név alapján (a meccslista és a statisztika azonosítói eltérhetnek). */
        fun keyOf(id: String?, name: String): String? = id?.takeIf { it.isNotBlank() && it in teams } ?: HistoryNames.normalize(name).let { n -> names[n] ?: n.takeIf { it in teams } }

        /** A várható gólok azonosító vagy név alapján. */
        fun expect(homeId: String?, home: String, awayId: String?, away: String): Expected? {
            val h = keyOf(homeId, home) ?: return null
            val a = keyOf(awayId, away) ?: return null
            return expect(h, a)
        }
        val size: Int get() = teams.size

        /** A várható gólok; null, ha valamelyik csapatnak kevés a meccse. */
        fun expect(homeKey: String, awayKey: String): Expected? {
            val h = teams[homeKey]?.takeIf { it.games >= MIN_TEAM_GAMES } ?: return null
            val a = teams[awayKey]?.takeIf { it.games >= MIN_TEAM_GAMES } ?: return null
            return Expected(homeAvg * h.att * a.def, awayAvg * a.att * h.def, h, a)
        }
    }

    /** A szezon statisztika-rekordjaiból: a gólok a gólesemények számából, a lövések a „Kaput eltaláló lövés” számból. */
    fun fromRecords(records: List<MatchStatRecord>, now: Long): Table? {
        val day = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val names = HashMap<String, String>()
        val games = records.mapNotNull { r ->
            names[HistoryNames.normalize(r.homeName)] = key(r.homeId, r.homeName)
            names[HistoryNames.normalize(r.awayName)] = key(r.awayId, r.awayName)
            val goals = r.facts?.goals ?: return@mapNotNull null
            val played = r.playedOn?.let { runCatching { day.parse(it)?.time }.getOrNull() } ?: return@mapNotNull null
            val shots = r.facts.counts?.get(ON_TARGET)?.split("-")?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }
            Game(key(r.homeId, r.homeName), key(r.awayId, r.awayName), goals.count { it.home }, goals.count { !it.home },
                ((now - played) / 86_400_000.0).coerceAtLeast(0.0), shots?.get(0), shots?.get(1))
        }
        return fit(games)?.let { Table(it.all(), it.homeAvg, it.awayAvg, it.games, it.conversion, names) }
    }

    fun key(id: String?, name: String): String = id?.takeIf { it.isNotBlank() } ?: HistoryNames.normalize(name)

    /** Az illesztés; null, ha kevés a meccs. */
    fun fit(games: List<Game>): Table? {
        if (games.size < MIN_LEAGUE_GAMES) return null
        val wSum = games.sumOf { it.weight }
        val homeAvg = games.sumOf { it.hg * it.weight } / wSum
        val awayAvg = games.sumOf { it.ag * it.weight } / wSum
        if (homeAvg <= 0.0 || awayAvg <= 0.0) return null
        val names = games.flatMap { listOf(it.home, it.away) }.distinct()
        val goalFit = solve(names, games, homeAvg, awayAvg) { g -> g.hg.toDouble() to g.ag.toDouble() }
        // Lövésalapú: a kaput eltaláló lövéseket a bajnoki gólarányával gólra váltja
        val shotGames = games.filter { it.hs != null && it.aSh != null }
        val conversion = if (shotGames.size >= MIN_LEAGUE_GAMES) {
            val sh = shotGames.sumOf { (it.hs!! + it.aSh!!) * it.weight }
            if (sh > 0) shotGames.sumOf { (it.hg + it.ag) * it.weight } / sh else null
        } else null
        val shotFit = conversion?.let { c ->
            val sHome = shotGames.sumOf { it.hs!! * c * it.weight } / shotGames.sumOf { it.weight }
            val sAway = shotGames.sumOf { it.aSh!! * c * it.weight } / shotGames.sumOf { it.weight }
            Triple(solve(names, shotGames, sHome, sAway) { g -> g.hs!! * c to g.aSh!! * c }, sHome, sAway)
        }
        val out = names.associateWith { t ->
            val mine = games.filter { it.home == t || it.away == t }
            val shots = shotGames.filter { it.home == t || it.away == t }
            val (att, def) = goalFit.getValue(t)
            val s = shotFit?.first?.get(t)?.takeIf { shots.size >= MIN_TEAM_GAMES }
            Rating(
                attack = att, defence = def, games = mine.size,
                shotAttack = s?.first, shotDefence = s?.second,
                goalsPerGame = mine.sumOf { if (it.home == t) it.hg else it.ag }.toDouble() / mine.size.coerceAtLeast(1),
                deservedPerGame = if (s != null && conversion != null) shots.sumOf { if (it.home == t) it.hs!! else it.aSh!! } * conversion / shots.size else null,
                shotsOnTargetPerGame = if (shots.isNotEmpty()) shots.sumOf { if (it.home == t) it.hs!! else it.aSh!! }.toDouble() / shots.size else null
            )
        }
        return Table(out, homeAvg, awayAvg, games.size, conversion)
    }

    /**
     * Váltakozó illesztés: a támadóerő = lőtt / (várt az ellenfelek védekezése mellett), a védőerő ugyanígy. Mindkét
     * oldalra [PRIOR_GAMES] meccsnyi 1,0-s előzetes kerül, így kevés meccsnél nem szalad el.
     */
    private fun solve(names: List<String>, games: List<Game>, homeAvg: Double, awayAvg: Double, value: (Game) -> Pair<Double, Double>): Map<String, Pair<Double, Double>> {
        val att = names.associateWith { 1.0 }.toMutableMap()
        val def = names.associateWith { 1.0 }.toMutableMap()
        repeat(ROUNDS) {
            for (t in names) {
                var scored = PRIOR_GAMES; var expected = PRIOR_GAMES
                for (g in games) {
                    val w = g.weight
                    if (g.home == t) { scored += value(g).first * w / homeAvg; expected += w * def.getValue(g.away) }
                    else if (g.away == t) { scored += value(g).second * w / awayAvg; expected += w * def.getValue(g.home) }
                }
                att[t] = scored / expected
            }
            for (t in names) {
                var conceded = PRIOR_GAMES; var expected = PRIOR_GAMES
                for (g in games) {
                    val w = g.weight
                    if (g.home == t) { conceded += value(g).second * w / awayAvg; expected += w * att.getValue(g.away) }
                    else if (g.away == t) { conceded += value(g).first * w / homeAvg; expected += w * att.getValue(g.home) }
                }
                def[t] = conceded / expected
            }
            // Az átlag maradjon 1,0
            val ma = att.values.average(); val md = def.values.average()
            for (t in names) { att[t] = att.getValue(t) / ma; def[t] = def.getValue(t) / md }
        }
        return names.associateWith { att.getValue(it) to def.getValue(it) }
    }

    /**
     * A régi becslés (tabella és forma) és az erőtábla összefésülése: a gólszorzók, amelyekkel a régi modell várható góljai
     * az új felé mozdulnak. A súly a minta nagyságával nő (legfeljebb [maxWeight]).
     */
    fun nudge(oldHome: Double, oldAway: Double, e: Expected, maxWeight: Double = 0.6): Pair<Double, Double> {
        if (oldHome <= 0.0 || oldAway <= 0.0) return 1.0 to 1.0
        val w = (e.sample / 20.0).coerceIn(0.0, 1.0) * maxWeight
        fun f(old: Double, new: Double) = exp(w * ln(new / old)).coerceIn(0.6, 1.6)
        return f(oldHome, e.home) to f(oldAway, e.away)
    }
}
