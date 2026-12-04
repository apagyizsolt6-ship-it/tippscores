package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip

/**
 * Egy bajnokság saját mérlege a szelvények lábain: egységprofit = minden eldőlt lábra 1 egységnyi tét
 * (nyertes láb: szorzó − 1, vesztes láb: −1), így a bajnokságok összevethetők a tét nagyságától függetlenül.
 */
data class LeagueStat(
    val league: String,
    val legs: Int,
    val wins: Int,
    val units: Double
) {
    val hitRatePercent: Double get() = if (legs > 0) wins * 100.0 / legs else 0.0
    val roiPercent: Double get() = if (legs > 0) units / legs * 100.0 else 0.0
}

object LeagueRecord {
    /** Bajnokságonként az eldőlt lábak mérlege (legalább [minLegs] láb), a legnagyobb egységprofittól a legkisebbig. */
    fun from(slips: List<Slip>, minLegs: Int = 3): List<LeagueStat> =
        slips.flatMap { it.legs }
            .filter { it.won != null && !it.voided && it.leagueName.isNotBlank() }
            .groupBy { it.leagueName }
            .map { (league, legs) ->
                LeagueStat(
                    league = league,
                    legs = legs.size,
                    wins = legs.count { it.won == true },
                    units = legs.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 }
                )
            }
            .filter { it.legs >= minLegs }
            .sortedByDescending { it.units }
}
