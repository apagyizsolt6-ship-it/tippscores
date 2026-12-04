package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import java.util.Calendar

/** Egy hónap összesítése az éves riportban. */
data class YearlyMonth(
    val month: Int,
    val slips: Int,
    val staked: Double,
    val profit: Double
) {
    val roiPercent: Double get() = if (staked > 0) profit / staked * 100.0 else 0.0
}

/** Az év lezárt szelvényeinek összesítése hónapokra, irodákra és bajnokságokra bontva. */
data class YearlyReport(
    val year: Int,
    val months: List<YearlyMonth>,
    val slips: Int,
    val wins: Int,
    val staked: Double,
    val profit: Double,
    val bookmakers: List<SlipBookmakerStat>,
    val leagues: List<LeagueStat>
) {
    val roiPercent: Double get() = if (staked > 0) profit / staked * 100.0 else 0.0
    val hitRatePercent: Double get() = if (slips > 0) wins * 100.0 / slips else 0.0
    val isEmpty: Boolean get() = slips == 0

    /** A legjobb és a legrosszabb hónap (csak ha volt szelvény); null, ha kevesebb mint két hónap van. */
    val bestMonth: YearlyMonth? get() = months.filter { it.slips > 0 }.maxByOrNull { it.profit }
    val worstMonth: YearlyMonth?
        get() = months.filter { it.slips > 0 }.minByOrNull { it.profit }?.takeIf { months.count { m -> m.slips > 0 } >= 2 }

    companion object {

        private fun yearOf(at: Long): Int = Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.YEAR)

        private fun monthOf(at: Long): Int = Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.MONTH) + 1

        /** Azok az évek, amelyekben van lezárt szelvény, a legújabb elöl. */
        fun years(slips: List<Slip>): List<Int> =
            slips.filter { it.status != SlipStatus.OPEN }.map { yearOf(it.createdAt) }.distinct().sortedDescending()

        fun build(slips: List<Slip>, year: Int): YearlyReport {
            val inYear = slips.filter { it.status != SlipStatus.OPEN && yearOf(it.createdAt) == year }
            val months = (1..12).map { m ->
                val list = inYear.filter { monthOf(it.createdAt) == m }
                YearlyMonth(
                    month = m,
                    slips = list.size,
                    staked = list.sumOf { it.stake.toDouble() },
                    profit = list.sumOf { it.profit ?: 0.0 }
                )
            }
            return YearlyReport(
                year = year,
                months = months,
                slips = inYear.size,
                wins = inYear.count { it.status == SlipStatus.WON },
                staked = inYear.sumOf { it.stake.toDouble() },
                profit = inYear.sumOf { it.profit ?: 0.0 },
                bookmakers = SlipBookmakers.from(inYear),
                leagues = LeagueRecord.from(inYear)
            )
        }
    }
}
