package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus

/**
 * A lezárt szelvényekből számolt teljesítmény-mutatók a Szelvény fül összesítő kártyájához.
 * Csak a lezárt (nyert / vesztes) szelvényeket vizsgálja, a létrehozás ideje szerinti sorrendben.
 */
data class SlipInsights(
    val settled: Int,
    val wins: Int,
    /** Találati arány százalékban (0–100). */
    val winRatePercent: Double,
    /** A hagyományos (nem rendszer) lezárt szelvények átlagos szorzója; 0, ha nincs ilyen. */
    val avgOdd: Double,
    val avgStake: Double,
    /** A legnagyobb egyszeri nyereség (0, ha még nem volt nyertes szelvény). */
    val bestWin: Double,
    /** A legnagyobb egyszeri veszteség negatív számként (0, ha még nem volt vesztes szelvény). */
    val worstLoss: Double,
    /** Az aktuális széria: pozitív = ennyi nyertes egymás után, negatív = ennyi vesztes egymás után. */
    val currentStreak: Int,
    val bestWinStreak: Int,
    /** Halmozott eredmény a lezárások után, a legrégebbitől; az első elem mindig 0 (kiinduló pont). */
    val cumulative: List<Double>
) {
    companion object {
        fun from(slips: List<Slip>): SlipInsights {
            val done = slips.filter { it.status != SlipStatus.OPEN }.sortedBy { it.createdAt }
            if (done.isEmpty()) {
                return SlipInsights(0, 0, 0.0, 0.0, 0.0, 0.0, 0.0, 0, 0, listOf(0.0))
            }

            val profits = done.map { it.profit ?: 0.0 }
            val cumulative = ArrayList<Double>(done.size + 1)
            cumulative.add(0.0)
            var run = 0.0
            profits.forEach {
                run += it
                cumulative.add(run)
            }

            val wins = done.count { it.status == SlipStatus.WON }

            val plain = done.filter { !it.isSystem }
            val avgOdd = if (plain.isEmpty()) 0.0 else plain.sumOf { it.combinedOdd } / plain.size
            val avgStake = done.sumOf { it.stake.toDouble() } / done.size

            // Aktuális széria (a legújabbtól visszafelé)
            var current = 0
            for (slip in done.asReversed()) {
                val won = slip.status == SlipStatus.WON
                if (current == 0) {
                    current = if (won) 1 else -1
                } else if ((current > 0) == won) {
                    current += if (won) 1 else -1
                } else {
                    break
                }
            }

            // Leghosszabb nyerő széria
            var best = 0
            var run2 = 0
            done.forEach {
                if (it.status == SlipStatus.WON) {
                    run2++
                    if (run2 > best) best = run2
                } else {
                    run2 = 0
                }
            }

            return SlipInsights(
                settled = done.size,
                wins = wins,
                winRatePercent = wins * 100.0 / done.size,
                avgOdd = avgOdd,
                avgStake = avgStake,
                bestWin = profits.filter { it > 0 }.maxOrNull() ?: 0.0,
                worstLoss = profits.filter { it < 0 }.minOrNull() ?: 0.0,
                currentStreak = current,
                bestWinStreak = best,
                cumulative = cumulative
            )
        }
    }
}
