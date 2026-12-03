package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedValueTip

/** Egy fogadóiroda: hány tippnél adta a legjobb szorzót, és mit hoztak azok. */
data class BookmakerRow(
    val name: String,
    val count: Int,
    val wins: Int,
    val profit: Double,
    val averageOdd: Double
) {
    val roiPercent: Double get() = if (count == 0) 0.0 else profit / count * 100.0
    val hitPercent: Double get() = if (count == 0) 0.0 else wins * 100.0 / count
}

data class BookmakerReport(
    val rows: List<BookmakerRow>,
    /** Hány lezárt tipphez nincs fogadóiroda-adat (régi bejegyzések). */
    val unknown: Int
) {
    val isEmpty: Boolean get() = rows.isEmpty()

    companion object {
        private const val MIN_GROUP = 3

        fun build(tips: List<LoggedValueTip>): BookmakerReport {
            val settled = tips.filter { it.won != null }
            val known = settled.filter { !it.bookmaker.isNullOrBlank() }
            val rows = known.groupBy { it.bookmaker.orEmpty() }
                .map { (name, items) ->
                    BookmakerRow(
                        name = name,
                        count = items.size,
                        wins = items.count { it.won == true },
                        profit = items.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 },
                        averageOdd = items.sumOf { it.odd } / items.size
                    )
                }
                .filter { it.count >= MIN_GROUP }
                .sortedByDescending { it.count }
            return BookmakerReport(rows, settled.size - known.size)
        }
    }
}
