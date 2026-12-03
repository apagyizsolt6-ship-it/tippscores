package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedValueTip

/** Egy szűrőbeállítás: ha csak ezeket a tippeket tetted volna meg. */
data class WhatIfFilter(
    val minEdgePercent: Int = 4,
    val minOdd: Double = 1.0,
    val maxOdd: Double = 100.0,
    val minConfidence: Int = 0
)

data class WhatIfResult(
    val count: Int,
    val wins: Int,
    /** Nyereség 1 egységes tétekkel. */
    val profit: Double,
    /** Hány lezárt tipp esett ki a szűrőn. */
    val excluded: Int
) {
    val roiPercent: Double get() = if (count == 0) 0.0 else profit / count * 100.0
    val hitPercent: Double get() = if (count == 0) 0.0 else wins * 100.0 / count
}

/**
 * "Mi lett volna, ha": a lezárt, naplózott tippeken kiszámolja, mit hozott volna egy szigorúbb
 * vagy más szűrő (minimális érték, szorzótartomány, megbízhatóság). Visszamenőleges, ezért
 * kis mintán könnyen túlillesztett: a legjobb beállítás nem garancia a jövőre.
 */
object WhatIfSimulator {

    fun simulate(tips: List<LoggedValueTip>, filter: WhatIfFilter): WhatIfResult {
        val settled = tips.filter { it.won != null }
        val kept = settled.filter {
            it.edge * 100.0 >= filter.minEdgePercent &&
                it.odd >= filter.minOdd && it.odd <= filter.maxOdd &&
                (filter.minConfidence <= 0 || it.conf >= filter.minConfidence)
        }
        return WhatIfResult(
            count = kept.size,
            wins = kept.count { it.won == true },
            profit = kept.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 },
            excluded = settled.size - kept.size
        )
    }
}
