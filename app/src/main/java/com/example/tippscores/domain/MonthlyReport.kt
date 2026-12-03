package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedValueTip
import java.util.Calendar

/** Egy hónap lezárt tippjeinek eredménye (1 egységes tétekkel). */
data class MonthBucket(
    val label: String,
    val count: Int,
    val wins: Int,
    val profit: Double,
    /** Átlagos szorzómozgás (CLV) százalékban; null, ha nincs mérés. */
    val clvPercent: Double?
) {
    val roiPercent: Double get() = if (count == 0) 0.0 else profit / count * 100.0
    val hitPercent: Double get() = if (count == 0) 0.0 else wins * 100.0 / count
}

data class MonthlyReport(
    val months: List<MonthBucket>,
    /** Az utolsó és az előző hónap ROI-különbsége (pontban); null, ha nincs két hónap. */
    val roiTrend: Double?
) {
    val isEmpty: Boolean get() = months.isEmpty()

    companion object {
        private const val MIN_PER_MONTH = 3
        private const val MAX_MONTHS = 6

        fun build(tips: List<LoggedValueTip>): MonthlyReport {
            val cal = Calendar.getInstance()
            fun monthKey(t: Long): Int {
                cal.timeInMillis = t
                return cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH)
            }

            val byMonth = tips.filter { it.won != null && it.createdAt > 0L }
                .groupBy { monthKey(it.createdAt) }
                .toSortedMap()

            val buckets = byMonth.map { (key, items) ->
                val year = key / 12
                val month = key % 12 + 1
                val clv = items.mapNotNull { it.clv }
                MonthBucket(
                    label = String.format("%d.%02d", year, month),
                    count = items.size,
                    wins = items.count { it.won == true },
                    profit = items.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 },
                    clvPercent = if (clv.isEmpty()) null else clv.average() * 100.0
                )
            }.filter { it.count >= MIN_PER_MONTH }.takeLast(MAX_MONTHS)

            val trend = if (buckets.size >= 2) {
                buckets.last().roiPercent - buckets[buckets.size - 2].roiPercent
            } else null
            return MonthlyReport(buckets, trend)
        }
    }
}
