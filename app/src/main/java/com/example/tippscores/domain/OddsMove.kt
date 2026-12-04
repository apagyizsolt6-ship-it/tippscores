package com.example.tippscores.domain

import com.example.tippscores.data.repository.ListOdds

/** Az 1 / X / 2 szorzó mozgásának iránya: -1 esett, 0 nem változott, 1 emelkedett. */
data class OddsMove(val home: Int, val draw: Int, val away: Int) {
    val any: Boolean get() = home != 0 || draw != 0 || away != 0

    fun at(index: Int): Int = when (index) {
        0 -> home
        1 -> draw
        else -> away
    }
}

object OddsMoves {

    /** Ennyi százalékos elmozdulás számít változásnak (a zaj kiszűrésére). */
    const val THRESHOLD = 0.04

    /** Az első látott és a mostani szorzó különbsége; null, ha nincs adat vagy semmi nem mozdult. */
    fun between(baseline: ListOdds?, current: ListOdds?, threshold: Double = THRESHOLD): OddsMove? {
        if (baseline == null || current == null) return null
        fun dir(old: Double, now: Double): Int = when {
            now >= old * (1.0 + threshold) -> 1
            now <= old * (1.0 - threshold) -> -1
            else -> 0
        }
        val move = OddsMove(
            dir(baseline.home, current.home),
            dir(baseline.draw, current.draw),
            dir(baseline.away, current.away)
        )
        return if (move.any) move else null
    }
}
