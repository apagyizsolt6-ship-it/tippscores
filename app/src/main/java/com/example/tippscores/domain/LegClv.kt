package com.example.tippscores.domain

import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.data.local.OddsPoint
import com.example.tippscores.data.local.SlipLeg

/** Egy szelvény-láb zárószorzó-értéke (CLV): a megkapott szorzó a kezdés előtti utolsó szorzóhoz képest. */
object LegClv {

    /**
     * Pozitív, ha a lábat jobb szorzón kaptad, mint amin a piac a kezdésre zárt (kapott / záró − 1).
     * null, ha nincs két mérés a meccsről, vagy a láb érvénytelen / a piac nem szerepel a naplóban.
     */
    fun of(leg: SlipLeg, points: List<OddsPoint>): Double? {
        if (leg.voided || leg.odd <= 1.0 || points.size < 2) return null
        val key = OddsHistoryStore.key(leg.market, leg.outcome)
        val closing = points.lastOrNull { it.odds[key] != null }?.odds?.get(key) ?: return null
        if (closing <= 1.0) return null
        return leg.odd / closing - 1.0
    }

    /** Több lábnál (egy meccsen) az átlag; null, ha egyikhez sincs adat. */
    fun average(legs: List<SlipLeg>, points: List<OddsPoint>): Double? {
        val values = legs.mapNotNull { of(it, points) }
        return if (values.isEmpty()) null else values.average()
    }
}
