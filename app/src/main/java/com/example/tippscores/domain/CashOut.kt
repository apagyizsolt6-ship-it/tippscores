package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip

/**
 * Becsült cash-out egy nyitott hagyományos szelvényre: a lehetséges kifizetés a még hátralévő
 * lábak nyerési esélyével súlyozva, iroda-szerű levonással. Tájékoztató becslés, nem ajánlat.
 */
object CashOut {
    /** Az iroda szokásos levonása a „tisztességes” értékből. */
    const val MARGIN = 0.92

    /** Egy láb nyerési esélye az állapota szerint. */
    fun legChance(blended: Double, state: LegNow): Double = when (state) {
        LegNow.WON -> 1.0
        LegNow.LOST -> 0.0
        LegNow.WINNING -> (blended + (1.0 - blended) * 0.6).coerceAtMost(0.97)
        LegNow.LOSING -> blended * 0.3
        LegNow.PENDING -> blended
    }

    /** Az egész szelvény nyerési esélye (a lábak szorzata). */
    fun winChance(slip: Slip, states: List<LegNow>): Double =
        slip.legs.indices.fold(1.0) { acc, i ->
            acc * legChance(slip.legs[i].blendedProb, states.getOrElse(i) { LegNow.PENDING })
        }

    /** A becsült cash-out Ft-ban; null, ha rendszerszelvény, nincs tét vagy már nem nyerhető. */
    fun estimate(slip: Slip, states: List<LegNow>): Double? {
        if (slip.isSystem || slip.stake <= 0 || slip.legs.isEmpty()) return null
        val chance = winChance(slip, states)
        if (chance <= 0.0) return null
        val full = slip.stake * slip.combinedOdd
        return (full * chance * MARGIN).coerceAtMost(full)
    }
}
