package com.example.tippscores.domain

/**
 * Két forrás (a bajnokság statisztikája és a meccs élő lapja) egyesítése. A darabszám a meccs alatt nem csökkenhet, ezért
 * mindegyikből a nagyobb számít: egy késve frissülő forrás régi, kisebb száma így nem zárhat le tévesen egy tippet.
 */
object RecordMax {
    fun of(a: MatchStatRecord?, b: MatchStatRecord?): MatchStatRecord? {
        if (a == null) return b
        if (b == null) return a
        fun pair(x1: Int?, x2: Int?, y1: Int?, y2: Int?): Pair<Int?, Int?> = when {
            x1 == null || x2 == null -> y1 to y2
            y1 == null || y2 == null -> x1 to x2
            else -> maxOf(x1, y1) to maxOf(x2, y2)
        }
        val c = pair(a.homeCorners, a.awayCorners, b.homeCorners, b.awayCorners)
        val y = pair(a.homeYellow, a.awayYellow, b.homeYellow, b.awayYellow)
        val r = pair(a.homeRed, a.awayRed, b.homeRed, b.awayRed)
        return a.copy(
            homeId = a.homeId.ifBlank { b.homeId }, homeName = a.homeName.ifBlank { b.homeName },
            awayId = a.awayId.ifBlank { b.awayId }, awayName = a.awayName.ifBlank { b.awayName },
            homeCorners = c.first, awayCorners = c.second, homeYellow = y.first, awayYellow = y.second, homeRed = r.first, awayRed = r.second,
            htHome = a.htHome ?: b.htHome, htAway = a.htAway ?: b.htAway, playedOn = a.playedOn ?: b.playedOn,
            facts = facts(a.facts, b.facts)
        )
    }

    private fun facts(a: MatchFacts?, b: MatchFacts?): MatchFacts? {
        if (a == null) return b
        if (b == null) return a
        val keys = a.counts.orEmpty().keys + b.counts.orEmpty().keys
        val counts = keys.associateWith { k ->
            val x = split(a.counts?.get(k))
            val y = split(b.counts?.get(k))
            when {
                x == null -> b.counts!![k]!!
                y == null -> a.counts!![k]!!
                else -> "${maxOf(x.first, y.first)}-${maxOf(x.second, y.second)}"
            }
        }
        // A gólok és lapok listájából a hosszabb a teljesebb
        return MatchFacts(
            goals = listOfNotNull(a.goals, b.goals).maxByOrNull { it.size },
            cards = listOfNotNull(a.cards, b.cards).maxByOrNull { it.size },
            counts = counts.takeIf { it.isNotEmpty() },
            missedPenalties = listOfNotNull(a.missedPenalties, b.missedPenalties).maxOrNull()
        )
    }

    private fun split(v: String?): Pair<Int, Int>? = v?.split("-")?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
}
