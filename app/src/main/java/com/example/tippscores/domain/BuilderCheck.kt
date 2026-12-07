package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipLeg

/** Egy észrevétel egy fogadáskészítő-lábról a szelvény leadása előtt. */
data class BuilderWarning(val text: String, val severe: Boolean)

/** Fogadáskészítő-ellenőrző: ütköző, felesleges vagy a modell szerint rossz értékű részek jelzése. */
object BuilderCheck {

    fun lambdasOf(leg: SlipLeg): Pair<Double, Double> = lambdas(leg)

    private fun lambdas(leg: SlipLeg): Pair<Double, Double> {
        val map = leg.allOdds.orEmpty().split(';').mapNotNull { seg ->
            val i = seg.lastIndexOf('=')
            if (i <= 0) null else seg.substring(0, i) to seg.substring(i + 1).toDoubleOrNull()
        }.toMap()
        val lh = map["λh"]
        val la = map["λa"]
        return if (lh != null && la != null) lh to la else 1.45 to 1.15
    }

    fun check(leg: SlipLeg): List<BuilderWarning> {
        if (leg.market != BetMarkets.BUILDER) return emptyList()
        val parts = BetMarkets.parts(leg.outcome)
        val out = ArrayList<BuilderWarning>()
        val home = leg.homeTeam
        val away = leg.awayTeam

        if (!BetMarkets.feasible(parts)) {
            out += BuilderWarning("A részek kizárják egymást, ez a láb nem teljesülhet.", true)
            return out
        }

        // Felesleges rész: a többiből következik (gólalapú részeknél pontosan ellenőrizhető)
        val (lh, la) = lambdas(leg)
        val grid = BetMarkets.scoreGrid(lh, la)
        val goalParts = parts.filter { !BetMarkets.isCountPart(it) }
        if (goalParts.size >= 2) {
            val full = BetMarkets.jointProbability(goalParts, grid)
            goalParts.forEachIndexed { k, p ->
                val without = goalParts.filterIndexed { i, _ -> i != k }
                if (BetMarkets.jointProbability(without, grid) - full < 1e-9) {
                    out += BuilderWarning(
                        "„${BetMarkets.describePart(p, home, away)}” felesleges: a többi részből következik, nem emeli a szorzót.",
                        false
                    )
                }
            }
        }

        if (leg.modelProb < 0.05) {
            out += BuilderWarning(
                "A modell szerint nagyon valószínűtlen (" + String.format(java.util.Locale.US, "%.1f", leg.modelProb * 100) + "%).",
                false
            )
        }

        val value = leg.odd * leg.modelProb - 1.0
        if (!leg.manual && value < -0.10) {
            out += BuilderWarning(
                "A szorzó (" + String.format(java.util.Locale.US, "%.2f", leg.odd) + ") a modell fair szorzója (" +
                    String.format(java.util.Locale.US, "%.2f", 1.0 / leg.modelProb.coerceAtLeast(0.001)) +
                    ") alatt van: várhatóan veszteséges (" + String.format(java.util.Locale.US, "%.0f", value * 100) + "%).",
                true
            )
        }
        return out
    }
}
