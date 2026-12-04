package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus

/** Egy iroda valódi eredménye a rögzített (lezárt) szelvényeiden. */
data class SlipBookmakerStat(
    val name: String,
    val slips: Int,
    val wins: Int,
    val staked: Double,
    val returned: Double
) {
    val profit: Double get() = returned - staked
    val roiPercent: Double get() = if (staked > 0) profit / staked * 100.0 else 0.0
    val hitRatePercent: Double get() = if (slips > 0) wins * 100.0 / slips else 0.0
}

object SlipBookmakers {

    /** Irodánként a lezárt szelvények eredménye (a cash-out összeggel), a legnagyobb profittól. */
    fun from(slips: List<Slip>): List<SlipBookmakerStat> =
        slips.filter { it.status != SlipStatus.OPEN && !it.bookmaker.isNullOrBlank() }
            .groupBy { it.bookmaker.orEmpty().trim() }
            .map { (name, list) ->
                SlipBookmakerStat(
                    name = name,
                    slips = list.size,
                    wins = list.count { it.status == SlipStatus.WON },
                    staked = list.sumOf { it.stake.toDouble() },
                    returned = list.sumOf { it.payout }
                )
            }
            .sortedByDescending { it.profit }

    /** Hány lezárt szelvényhez nincs iroda megadva. */
    fun missing(slips: List<Slip>): Int =
        slips.count { it.status != SlipStatus.OPEN && it.bookmaker.isNullOrBlank() }
}
