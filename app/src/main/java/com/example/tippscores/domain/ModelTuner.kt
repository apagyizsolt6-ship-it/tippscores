package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedPrediction
import kotlin.math.ln

data class TuneResult(
    val calibration: Calibration,
    val samples: Int,
    /** Az átlagos hibapontszám (kisebb = jobb) a hangolás előtt és után. */
    val scoreBefore: Double,
    val scoreAfter: Double
) {
    val improvement: Double get() = scoreBefore - scoreAfter
}

/**
 * A modell három korrekciós paraméterét (hazai pálya, gólszám-skála, döntetlen)
 * úgy állítja be, hogy a lezárt meccseken minél kisebb legyen a hiba
 * (1X2 + 2,5 gól + mindkét csapat lő Brier-pontszámainak összege).
 *
 * Koordináta-keresést használ, kis büntetéssel a szélsőséges értékekre, hogy kevés meccsnél
 * ne tanulja meg a zajt. Az eredmény a MÁR látott meccsekre optimalizált, ezért valós
 * javulása a jövőben kisebb lehet, mint amit itt mutat.
 */
object ModelTuner {

    const val MIN_SAMPLES = 30

    private const val PENALTY = 0.08

    private val HOME_GRID = grid(0.85, 1.20, 15)
    private val SCALE_GRID = grid(0.80, 1.25, 19)
    private val DRAW_GRID = grid(0.80, 1.35, 23)

    fun tune(entries: List<LoggedPrediction>): TuneResult? {
        val data = entries.filter { it.isSettled }
        if (data.size < MIN_SAMPLES) return null

        val neutral = Calibration()
        val before = error(data, neutral, withPenalty = false)

        var best = neutral
        var bestScore = error(data, best, withPenalty = true)

        repeat(4) {
            HOME_GRID.forEach { v ->
                val candidate = best.copy(homeAdj = v)
                val score = error(data, candidate, true)
                if (score < bestScore) { best = candidate; bestScore = score }
            }
            SCALE_GRID.forEach { v ->
                val candidate = best.copy(goalScale = v)
                val score = error(data, candidate, true)
                if (score < bestScore) { best = candidate; bestScore = score }
            }
            DRAW_GRID.forEach { v ->
                val candidate = best.copy(drawBoost = v)
                val score = error(data, candidate, true)
                if (score < bestScore) { best = candidate; bestScore = score }
            }
        }

        // Kerekítés: a tárolt értékek legyenek áttekinthetők
        best = Calibration(round2(best.homeAdj), round2(best.goalScale), round2(best.drawBoost))

        return TuneResult(
            calibration = best,
            samples = data.size,
            scoreBefore = before,
            scoreAfter = error(data, best, withPenalty = false)
        )
    }

    /** Átlagos hiba egy kalibrációval: 1X2 + over/under + BTTS Brier. */
    private fun error(data: List<LoggedPrediction>, cal: Calibration, withPenalty: Boolean): Double {
        var sum = 0.0

        data.forEach { entry ->
            val h = entry.finalHome ?: return@forEach
            val a = entry.finalAway ?: return@forEach

            val probs = MatchPredictor.probabilities(
                rawHome = entry.rawHome ?: entry.expectedHome,
                rawAway = entry.rawAway ?: entry.expectedAway,
                cal = cal,
                withScores = false
            )

            val actual = if (h > a) 0 else if (h == a) 1 else 2
            val p = doubleArrayOf(probs.home, probs.draw, probs.away)
            for (i in 0..2) {
                val t = if (i == actual) 1.0 else 0.0
                sum += (p[i] - t) * (p[i] - t)
            }

            val over = if (h + a >= 3) 1.0 else 0.0
            sum += (probs.over25 - over) * (probs.over25 - over)

            val both = if (h > 0 && a > 0) 1.0 else 0.0
            sum += (probs.btts - both) * (probs.btts - both)
        }

        var result = sum / data.size

        if (withPenalty) {
            result += PENALTY * (sq(ln(cal.homeAdj)) + sq(ln(cal.goalScale)) + sq(ln(cal.drawBoost)))
        }
        return result
    }

    private fun sq(x: Double) = x * x

    private fun round2(x: Double) = Math.round(x * 100.0) / 100.0

    private fun grid(from: Double, to: Double, steps: Int): List<Double> =
        (0 until steps).map { from + (to - from) * it / (steps - 1) }
}
