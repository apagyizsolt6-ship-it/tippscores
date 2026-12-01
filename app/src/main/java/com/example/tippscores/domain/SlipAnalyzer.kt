package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipLeg

/** Egy tipp hatása a szelvényre: mi történne, ha kihagynád. */
data class LegImpact(
    val leg: SlipLeg,
    val oddWithout: Double,
    val chanceWithout: Double,
    /** Az esély változása százalékpontban (pozitív = nőne az esély). */
    val chanceGainPoints: Double,
    val edgeWithout: Double,
    /** A szelvény leggyengébb (legkisebb esélyű) tippje. */
    val isWeakest: Boolean
)

data class SlipAnalysis(
    val combinedOdd: Double,
    val chance: Double,
    val edge: Double,
    val impacts: List<LegImpact>
)

/** "Mi lenne, ha kihagynám ezt a tippet?" számolás a szelvényhez (modell+piac átlagos esélyekkel). */
object SlipAnalyzer {

    fun analyze(legs: List<SlipLeg>): SlipAnalysis? {
        if (legs.size < 2) return null

        val odd = legs.fold(1.0) { acc, leg -> acc * leg.odd }
        val chance = legs.fold(1.0) { acc, leg -> acc * leg.blendedProb }

        val weakest = legs.minByOrNull { it.blendedProb }

        val impacts = legs.map { leg ->
            val rest = legs.filter { it !== leg }
            val oddWithout = rest.fold(1.0) { acc, l -> acc * l.odd }
            val chanceWithout = rest.fold(1.0) { acc, l -> acc * l.blendedProb }
            LegImpact(
                leg = leg,
                oddWithout = oddWithout,
                chanceWithout = chanceWithout,
                chanceGainPoints = (chanceWithout - chance) * 100.0,
                edgeWithout = chanceWithout * oddWithout - 1.0,
                isWeakest = leg === weakest
            )
        }

        return SlipAnalysis(
            combinedOdd = odd,
            chance = chance,
            edge = chance * odd - 1.0,
            impacts = impacts
        )
    }
}
