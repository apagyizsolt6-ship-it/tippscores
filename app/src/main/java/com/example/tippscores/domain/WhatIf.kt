package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus

/** „Mi lett volna, ha”: egyetlen lábon bukott kombi esetén mennyit hozott volna a szelvény az a láb nélkül. */
data class LostLegWhatIf(
    val culprit: SlipLeg,
    /** A kifizetés az elbukott láb nélkül. */
    val payoutWithout: Double,
    /** A nyereség (a tét levonva) az elbukott láb nélkül. */
    val profitWithout: Double
)

object WhatIf {
    /**
     * Csak vesztes, hagyományos (nem rendszer) kombinál, ahol pontosan egy láb bukott és legalább
     * két láb van. Különben null.
     */
    fun forSlip(slip: Slip): LostLegWhatIf? {
        if (slip.status != SlipStatus.LOST || slip.isSystem || slip.isCashedOut || slip.legs.size < 2 || slip.stake <= 0) return null
        val lost = slip.legs.filter { it.won == false }
        if (lost.size != 1) return null
        val others = slip.legs.filter { it !== lost[0] }
        if (others.any { it.won != true }) return null
        val payout = slip.stake * others.fold(1.0) { acc, leg -> acc * leg.odd }
        return LostLegWhatIf(lost[0], payout, payout - slip.stake)
    }
}
