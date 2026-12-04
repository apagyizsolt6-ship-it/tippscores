package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedPrediction

/** A modell pontossága egy bajnokságban, a lezárt jóslatokból. */
data class LeagueAccuracyRow(
    val league: String,
    val samples: Int,
    val hitPercent: Double,
    /** 1X2 Brier-pontszám (0 a tökéletes, 0,667 az „mindenre 1/3” tipp); kisebb a jobb. */
    val brier: Double,
    val overPercent: Double
) {
    /** A véletlen (egyenlő esélyek) Brier-pontszáma alatt van-e, vagyis tényleg ad valamit a modell. */
    val beatsChance: Boolean get() = brier < LeagueAccuracy.CHANCE_BRIER
}

object LeagueAccuracy {
    const val CHANCE_BRIER = 2.0 / 3.0

    fun build(predictions: List<LoggedPrediction>, minSamples: Int = 5): List<LeagueAccuracyRow> =
        predictions
            .filter { it.isSettled && it.league.isNotBlank() }
            .groupBy { it.league }
            .filter { it.value.size >= minSamples }
            .map { (league, list) ->
                val hits = list.count { it.outcomeHit == true }
                val brier = list.map { p ->
                    val actual = p.actualOutcome ?: 1
                    val oh = if (actual == 0) 1.0 else 0.0
                    val od = if (actual == 1) 1.0 else 0.0
                    val oa = if (actual == 2) 1.0 else 0.0
                    (p.pHome - oh) * (p.pHome - oh) + (p.pDraw - od) * (p.pDraw - od) + (p.pAway - oa) * (p.pAway - oa)
                }.average()
                LeagueAccuracyRow(
                    league = league,
                    samples = list.size,
                    hitPercent = hits * 100.0 / list.size,
                    brier = brier,
                    overPercent = list.count { it.overHit == true } * 100.0 / list.size
                )
            }
            .sortedBy { it.brier }
}
