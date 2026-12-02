package com.example.tippscores.domain

import com.example.tippscores.data.local.CalibrationEntry
import java.util.Locale
import kotlin.math.sqrt

/**
 * Egy bajnokság saját korrekciója a globális modell-hangoláshoz képest.
 * Az 1,0 = nincs eltérés a globális hangolástól.
 */
data class LeagueFactors(
    /** Az összes gól szorzója (>1: a bajnokságban több gól esik, mint amit a modell vár). */
    val goal: Double,
    /** A hazai előny szorzója. */
    val home: Double,
    /** A döntetlen-esély szorzója. */
    val draw: Double,
    val samples: Int
) {
    fun applyTo(base: Calibration): Calibration = Calibration(
        homeAdj = base.homeAdj * home,
        goalScale = base.goalScale * goal,
        drawBoost = base.drawBoost * draw
    )

    fun describe(): String {
        fun pct(f: Double): String {
            val p = (f - 1.0) * 100.0
            return (if (p >= 0) "+" else "") + String.format(Locale.US, "%.0f", p) + "%"
        }
        return "gól ${pct(goal)}, hazai előny ${pct(home)}, döntetlen ${pct(draw)} ($samples meccs)"
    }
}

class LeagueProfileSet(
    private val factors: Map<String, LeagueFactors>,
    private val names: Map<String, String>
) {
    fun lookup(leagueId: String?): LeagueFactors? =
        if (leagueId.isNullOrBlank()) null else factors[leagueId]

    val isEmpty: Boolean get() = factors.isEmpty()

    /** A legtöbb mintával rendelkező bajnokságok összefoglalója a Riportra. */
    fun lines(limit: Int = 6): List<String> =
        factors.entries
            .sortedByDescending { it.value.samples }
            .take(limit)
            .map { (id, f) -> (names[id] ?: id) + ": " + f.describe() }

    companion object {
        val EMPTY = LeagueProfileSet(emptyMap(), emptyMap())
    }
}

/**
 * A lezárt meccsekből bajnokságonként megméri, mennyire tér el a valóság a (globálisan hangolt)
 * modelltől: gólszám, hazai előny, döntetlenarány. Kevés meccsnél az eltérés nagy részét
 * nem vesszük figyelembe (a mintaszámmal arányosan fokozatosan érvényesül).
 */
object LeagueProfiles {

    private const val MIN_SAMPLES = 15
    private const val PRIOR_SAMPLES = 30.0

    private class Acc {
        var n = 0
        var actualHome = 0.0
        var actualAway = 0.0
        var expectedHome = 0.0
        var expectedAway = 0.0
        var draws = 0
        var drawProbSum = 0.0
        var name = ""
    }

    fun build(entries: List<CalibrationEntry>, global: Calibration): LeagueProfileSet {
        val acc = HashMap<String, Acc>()

        for (e in entries) {
            val h = e.finalHome ?: continue
            val a = e.finalAway ?: continue
            if (e.leagueId.isBlank() || e.rawH <= 0.0 || e.rawA <= 0.0) continue

            val x = acc.getOrPut(e.leagueId) { Acc() }
            x.n++
            x.name = e.league
            x.actualHome += h
            x.actualAway += a
            x.expectedHome += e.rawH * global.goalScale * global.homeAdj
            x.expectedAway += e.rawA * global.goalScale / global.homeAdj
            if (h == a) x.draws++
            x.drawProbSum += MatchPredictor.probabilities(e.rawH, e.rawA, global, withScores = false).draw
        }

        val factors = HashMap<String, LeagueFactors>()
        val names = HashMap<String, String>()

        for ((id, x) in acc) {
            if (x.n < MIN_SAMPLES) continue

            val expectedTotal = x.expectedHome + x.expectedAway
            if (expectedTotal <= 0.0 || x.drawProbSum <= 0.0) continue

            val goalRatio = (x.actualHome + x.actualAway) / expectedTotal
            val homeRatio = sqrt(
                ((x.actualHome + 1.0) / (x.actualAway + 1.0)) /
                    ((x.expectedHome + 1.0) / (x.expectedAway + 1.0))
            )
            val drawRatio = (x.draws.toDouble() / x.n) / (x.drawProbSum / x.n)

            val share = x.n / (x.n + PRIOR_SAMPLES)
            fun shrink(ratio: Double, low: Double, high: Double): Double =
                (1.0 + (ratio - 1.0) * share).coerceIn(low, high)

            factors[id] = LeagueFactors(
                goal = shrink(goalRatio, 0.80, 1.25),
                home = shrink(homeRatio, 0.90, 1.12),
                draw = shrink(drawRatio, 0.80, 1.25),
                samples = x.n
            )
            names[id] = x.name
        }
        return LeagueProfileSet(factors, names)
    }
}
