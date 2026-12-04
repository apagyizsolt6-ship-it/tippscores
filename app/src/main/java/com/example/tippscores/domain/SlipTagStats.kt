package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus

/** Egy címke (pl. „Bomba”) eredménye a lezárt szelvényeken. */
data class TagStat(
    val tag: String,
    val settled: Int,
    val wins: Int,
    val staked: Double,
    val profit: Double
) {
    val winRatePercent: Double get() = if (settled > 0) wins * 100.0 / settled else 0.0
    val roiPercent: Double get() = if (staked > 0) profit / staked * 100.0 else 0.0
}

object SlipTagStats {
    /** Címkénként a lezárt szelvények eredménye, a legnagyobb nyereségtől a legnagyobb veszteségig. */
    fun from(slips: List<Slip>): List<TagStat> {
        val done = slips.filter { it.status != SlipStatus.OPEN }
        return done.flatMap { slip -> slip.tags.distinct().map { it to slip } }
            .groupBy({ it.first }, { it.second })
            .map { (tag, list) ->
                TagStat(
                    tag = tag,
                    settled = list.size,
                    wins = list.count { it.status == SlipStatus.WON },
                    staked = list.sumOf { it.stake.toDouble() },
                    profit = list.sumOf { it.profit ?: 0.0 }
                )
            }
            .sortedByDescending { it.profit }
    }
}
