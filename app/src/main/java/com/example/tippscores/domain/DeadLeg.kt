package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match

/**
 * Elbukott tipp a meccs vége előtt: a jelenlegi állásból semmilyen további góllal sem teljesülhet
 * (pl. pontos eredmény 1:1, de már 2-0; kevesebb mint 2,5, de már 3 gól; mindkét csapat szerez: nem, de már 1-1).
 */
object DeadLeg {

    /** Igaz, ha a tipp már biztosan nem jöhet be. Félidős, szöglet- és lappiacra nem dönt (hamis). */
    fun dead(market: String, outcome: String, home: Int, away: Int): Boolean {
        if (BetMarkets.isCountMarket(market)) return false
        if (market == BetMarkets.BUILDER || market == BetMarkets.PART_SINGLE) return BetMarkets.anyImpossible(outcome, home, away, null)
        val txt = "$market $outcome".lowercase()
        if ("félidő" in txt || "szöglet" in txt || "lap:" in txt || "első gól" in txt || "utolsó gól" in txt || "perc" in txt) return false
        if (SlipStore.evaluateWithStats(market, outcome, home, away, null) == null) return false
        for (i in 0..12) for (j in 0..12) {
            if (SlipStore.evaluateWithStats(market, outcome, home + i, away + j, null) == true) return false
        }
        return true
    }

    /**
     * Elrejtendő meccsek: amelyekre van tipped, de mindegyik már biztosan elbukott.
     * Ha akár egy tipp még élhet (vagy nyert), a meccs marad.
     */
    fun hiddenIds(matches: List<Match>, slips: List<Slip>): Set<String> {
        val byId = matches.associateBy { it.id }
        val legs = slips.filter { !it.isCashedOut }.flatMap { it.legs }.filter { !it.voided && it.matchId in byId }
        if (legs.isEmpty()) return emptySet()
        val out = HashSet<String>()
        legs.groupBy { it.matchId }.forEach { (id, ls) ->
            val m = byId[id] ?: return@forEach
            val h = m.homeScore
            val a = m.awayScore
            val allDead = ls.all { l ->
                when {
                    l.won == false -> true
                    l.won == true -> false
                    h == null || a == null -> false
                    !LegMatch.compatible(l, m) -> false
                    else -> dead(l.market, l.outcome, h, a)
                }
            }
            if (allDead) out.add(id)
        }
        return out
    }
}
