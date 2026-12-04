package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus

/** A tételek alakulása a vesztes és nyerő szelvények után: a „tilt” (veszteség utáni tételemelés) jelzése. */
data class TiltReport(
    /** Az utolsó lezárt szelvényekből a mostani széria hossza (pozitív = nyerő, negatív = vesztő). */
    val streak: Int,
    val afterLossAvg: Double,
    val afterWinAvg: Double,
    val afterLossCount: Int,
    val afterWinCount: Int
) {
    /** Veszteség utáni átlagtét / nyerés utáni átlagtét; 0, ha nincs elég adat. */
    val ratio: Double
        get() = if (afterWinAvg > 0.0 && afterLossCount > 0 && afterWinCount > 0) afterLossAvg / afterWinAvg else 0.0

    val enoughData: Boolean get() = afterLossCount >= TiltCheck.MIN_SAMPLES && afterWinCount >= TiltCheck.MIN_SAMPLES

    val tilting: Boolean get() = enoughData && ratio >= TiltCheck.TILT_RATIO
}

object TiltCheck {
    const val MIN_SAMPLES = 3
    const val TILT_RATIO = 1.3

    /** Ennyi órán belül leadott következő szelvény számít „közvetlen folytatásnak”. */
    const val WINDOW_MS = 48L * 60 * 60 * 1000

    fun analyze(slips: List<Slip>): TiltReport {
        val sorted = slips.filter { it.stake > 0 }.sortedBy { it.createdAt }

        var lossSum = 0.0
        var lossN = 0
        var winSum = 0.0
        var winN = 0
        for (i in 1 until sorted.size) {
            val prev = sorted[i - 1]
            val cur = sorted[i]
            if (cur.createdAt - prev.createdAt > WINDOW_MS) continue
            // Közelítés: az előző szelvény mostani állapota számít (a leadáskori állapotot nem tároljuk)
            when (prev.status) {
                SlipStatus.LOST -> { lossSum += cur.stake; lossN++ }
                SlipStatus.WON -> { winSum += cur.stake; winN++ }
                SlipStatus.OPEN -> Unit
            }
        }

        val settled = sorted.filter { it.status != SlipStatus.OPEN }
        var streak = 0
        for (slip in settled.asReversed()) {
            val win = slip.status == SlipStatus.WON
            if (streak == 0) {
                streak = if (win) 1 else -1
            } else if (win && streak > 0) {
                streak++
            } else if (!win && streak < 0) {
                streak--
            } else {
                break
            }
        }

        return TiltReport(
            streak = streak,
            afterLossAvg = if (lossN == 0) 0.0 else lossSum / lossN,
            afterWinAvg = if (winN == 0) 0.0 else winSum / winN,
            afterLossCount = lossN,
            afterWinCount = winN
        )
    }
}
