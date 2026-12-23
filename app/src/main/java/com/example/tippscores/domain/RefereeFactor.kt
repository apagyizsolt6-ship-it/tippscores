package com.example.tippscores.domain

/**
 * Játékvezető-faktor: a bíró eddigi meccseinek szabálytalanság- és lapátlaga a bajnoki átlaghoz képest. A szorzó a
 * mintával nő: kevés meccsnél a bajnoki átlag felé húz ([PRIOR] meccsnyi előzetes).
 */
object RefereeFactor {

    const val PRIOR = 8.0
    const val MIN_GAMES = 5

    class Stats(
        val name: String, val games: Int,
        val fouls: Double?, val leagueFouls: Double?,
        val cards: Double?, val leagueCards: Double?,
        val reds: Double?
    ) {
        /** A szabálytalanságok szorzója (1,0 = átlagos). */
        val foulFactor: Double get() = factor(fouls, leagueFouls)
        val cardFactor: Double get() = factor(cards, leagueCards)

        private fun factor(mine: Double?, league: Double?): Double {
            if (mine == null || league == null || league <= 0.0 || games < MIN_GAMES) return 1.0
            val shrunk = (mine * games + league * PRIOR) / (games + PRIOR)
            return (shrunk / league).coerceIn(0.75, 1.3)
        }

        /** Igaz, ha érdemben szigorúbb (vagy engedékenyebb) az átlagnál. */
        val strict: Boolean get() = foulFactor >= 1.06 || cardFactor >= 1.08
        val lenient: Boolean get() = foulFactor <= 0.94 || cardFactor <= 0.92
    }

    private fun foulsOf(r: MatchStatRecord): Int? =
        r.facts?.counts?.get(MoreMarkets.Kind.FOUL.total)?.split("-")?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }?.sum()

    /** A bíró statisztikája a bajnokság rekordjaiból; null, ha nincs egy meccse sem. */
    fun of(name: String, records: List<MatchStatRecord>): Stats? {
        val key = HistoryNames.normalize(name)
        if (key.isBlank()) return null
        val mine = records.filter { it.referee?.let { r -> HistoryNames.normalize(r) == key } == true }
        if (mine.isEmpty()) return null
        fun avg(l: List<Int>) = l.takeIf { it.isNotEmpty() }?.average()
        return Stats(
            name, mine.size,
            avg(mine.mapNotNull { foulsOf(it) }), avg(records.mapNotNull { foulsOf(it) }),
            avg(mine.mapNotNull { it.cards }), avg(records.mapNotNull { it.cards }),
            avg(mine.mapNotNull { r -> if (r.homeRed != null && r.awayRed != null) r.homeRed + r.awayRed else null })
        )
    }

    /** A várható darabszám a bíró szerint igazítva (csak szabálytalanság és lap). */
    fun adjust(e: CountExpectation, kind: MoreMarkets.Kind, s: Stats?): CountExpectation {
        if (s == null) return e
        val f = when (kind) { MoreMarkets.Kind.FOUL -> s.foulFactor; MoreMarkets.Kind.CARD -> s.cardFactor; else -> 1.0 }
        if (f == 1.0) return e
        return CountExpectation(e.home * f, e.away * f, e.sample)
    }
}

/** A meccsekhez már ismert játékvezetők (a meccsoldal vagy a kezdőcsapat lekérésekor töltődik), memóriában. */
object RefereeCache {
    private val map = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun put(matchId: String, name: String?) {
        if (matchId.isNotBlank() && !name.isNullOrBlank()) map[matchId] = name
        if (map.size > 500) map.clear()
    }
    fun get(matchId: String): String? = map[matchId]
}
