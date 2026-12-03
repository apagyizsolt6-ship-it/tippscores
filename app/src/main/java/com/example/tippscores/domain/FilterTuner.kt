package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedValueTip
import kotlin.math.sqrt

/** Egy szűrő-beállítás múltbeli eredménye a lezárt tippeken (1 egységes téttel). */
data class TuneOption(
    val minConfidence: Int,
    val minEdgePct: Int,
    /** 0 = nincs felső korlát. */
    val maxOdd: Double,
    val count: Int,
    val wins: Int,
    val profit: Double
) {
    val roiPercent: Double get() = if (count == 0) 0.0 else profit / count * 100.0
    val hitPercent: Double get() = if (count == 0) 0.0 else wins * 100.0 / count

    /** Óvatos pontszám: a ROI-ból levonunk egy szórásnyit, így a kis minták nem nyernek. */
    val score: Double
        get() = if (count == 0) -999.0 else roiPercent - 100.0 * STD / sqrt(count.toDouble())

    val isNoFilter: Boolean get() = minConfidence == 0 && minEdgePct == 0 && maxOdd == 0.0

    companion object {
        /** Egy 1 egységes tipp hozamának hozzávetőleges szórása. */
        private const val STD = 1.2
    }
}

data class FilterTuneResult(
    val settled: Int,
    val baseline: TuneOption,
    /** A legjobb beállítások pontszám szerint (a szűrés nélküli alapot nem tartalmazza). */
    val best: List<TuneOption>,
    /** Elég-e a minta a javaslathoz. */
    val enough: Boolean
)

/**
 * Szűrő-önhangolás: végigpróbál egy rácsot a minimális megbízhatóság, a minimális várható hozam
 * és a legnagyobb szorzó értékeiből, és megmutatja, melyik adta volna a legjobb ROI-t. Csak
 * tájékoztató: kis mintán könnyű véletlen mintázatot találni (túlillesztés).
 */
object FilterTuner {

    const val MIN_SETTLED = 40
    private const val MIN_OPTION_COUNT = 25

    private val CONFIDENCES = listOf(0, 50, 60, 70, 75, 80)
    private val EDGES = listOf(0, 5, 8, 10, 15)
    private val MAX_ODDS = listOf(0.0, 3.0, 4.0)

    fun tune(tips: List<LoggedValueTip>): FilterTuneResult {
        val settled = tips.filter { it.won != null }

        fun evaluate(conf: Int, edge: Int, maxOdd: Double): TuneOption {
            val kept = settled.filter {
                it.conf >= conf && it.edge * 100.0 >= edge && (maxOdd == 0.0 || it.odd <= maxOdd)
            }
            return TuneOption(
                minConfidence = conf,
                minEdgePct = edge,
                maxOdd = maxOdd,
                count = kept.size,
                wins = kept.count { it.won == true },
                profit = kept.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 }
            )
        }

        val baseline = evaluate(0, 0, 0.0)
        val options = mutableListOf<TuneOption>()
        for (c in CONFIDENCES) for (e in EDGES) for (m in MAX_ODDS) {
            val option = evaluate(c, e, m)
            if (!option.isNoFilter && option.count >= MIN_OPTION_COUNT) options += option
        }
        val best = options.sortedByDescending { it.score }.take(3)
        return FilterTuneResult(
            settled = settled.size,
            baseline = baseline,
            best = best,
            enough = settled.size >= MIN_SETTLED
        )
    }
}
