package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedValueTip

/** Egy csoport (piac / bajnokság) zárószorzó-mozgása. */
data class ClvGroup(
    val label: String,
    val samples: Int,
    /** A szorzó átlagos mozgása az első látás óta, százalékban (pozitív = a piac egyetértett). */
    val averagePercent: Double,
    val positivePercent: Double
)

/** A pozitív / negatív CLV-jű tippek tényleges eredménye egymás mellett. */
data class ClvOutcome(
    val label: String,
    val count: Int,
    val wins: Int,
    /** 1 egységes tétekkel. */
    val profit: Double
) {
    val hitPercent: Double get() = if (count == 0) 0.0 else wins * 100.0 / count
    val roiPercent: Double get() = if (count == 0) 0.0 else profit / count * 100.0
}

data class ClvReport(
    val samples: Int,
    val averagePercent: Double,
    val byMarket: List<ClvGroup>,
    val byLeague: List<ClvGroup>,
    /** Lezárt tippekre: pozitív CLV-sel, illetve negatív CLV-sel. */
    val positive: ClvOutcome,
    val negative: ClvOutcome
) {
    val isEmpty: Boolean get() = samples == 0

    companion object {
        private const val MIN_GROUP = 3

        fun build(tips: List<LoggedValueTip>): ClvReport {
            val withClv = tips.filter { it.clv != null }

            fun group(label: String, items: List<LoggedValueTip>): ClvGroup {
                val values = items.mapNotNull { it.clv }
                return ClvGroup(
                    label = label,
                    samples = values.size,
                    averagePercent = if (values.isEmpty()) 0.0 else values.average() * 100.0,
                    positivePercent = if (values.isEmpty()) 0.0 else values.count { it > 0.0 } * 100.0 / values.size
                )
            }

            fun outcome(label: String, items: List<LoggedValueTip>): ClvOutcome {
                val settled = items.filter { it.won != null }
                return ClvOutcome(
                    label = label,
                    count = settled.size,
                    wins = settled.count { it.won == true },
                    profit = settled.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 }
                )
            }

            val byMarket = withClv.groupBy { it.marketGroup }
                .map { (k, v) -> group(k, v) }
                .filter { it.samples >= MIN_GROUP }
                .sortedByDescending { it.averagePercent }

            val byLeague = withClv.filter { it.league.isNotBlank() }
                .groupBy { it.league }
                .map { (k, v) -> group(k, v) }
                .filter { it.samples >= MIN_GROUP }
                .sortedByDescending { it.averagePercent }

            val all = group("Összes", withClv)
            return ClvReport(
                samples = all.samples,
                averagePercent = all.averagePercent,
                byMarket = byMarket,
                byLeague = byLeague,
                positive = outcome("Pozitív CLV", withClv.filter { (it.clv ?: 0.0) > 0.0 }),
                negative = outcome("Negatív CLV", withClv.filter { (it.clv ?: 0.0) <= 0.0 })
            )
        }
    }
}
