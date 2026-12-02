package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.data.local.Slip
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Egy lezárt fogadás a nyereség-görbéhez (tét és nyereség azonos egységben). */
data class SettledBet(val at: Long, val stake: Double, val profit: Double) {
    val won: Boolean get() = profit > 0.0
}

/** A görbe egy pontja: a fogadások sorszáma és a kumulált nyereség. */
data class EquityPoint(val index: Int, val at: Long, val cumulative: Double)

/** Egy nap / hónap összesítése. */
data class PeriodResult(val label: String, val count: Int, val staked: Double, val profit: Double) {
    val roiPercent: Double get() = if (staked > 0.0) profit / staked * 100.0 else 0.0
}

data class EquityReport(
    val points: List<EquityPoint>,
    val count: Int,
    val wins: Int,
    val staked: Double,
    val total: Double,
    val maxDrawdown: Double,
    val bestDay: PeriodResult?,
    val worstDay: PeriodResult?,
    val months: List<PeriodResult>,
    val lastDays: List<PeriodResult>,
    /** Pozitív: ennyi nyertes egymás után a végén; negatív: ennyi vesztes. */
    val streak: Int
) {
    val roiPercent: Double get() = if (staked > 0.0) total / staked * 100.0 else 0.0
    val isEmpty: Boolean get() = count == 0

    companion object {
        val EMPTY = EquityReport(emptyList(), 0, 0, 0.0, 0.0, 0.0, null, null, emptyList(), emptyList(), 0)

        fun fromSlips(slips: List<Slip>): EquityReport = build(
            slips.mapNotNull { slip ->
                val profit = slip.profit ?: return@mapNotNull null
                SettledBet(slip.createdAt, slip.stake.toDouble(), profit)
            }
        )

        /** A naplózott értékes tippek 1 egységes tétekkel. */
        fun fromTips(tips: List<LoggedValueTip>): EquityReport = build(
            tips.mapNotNull { tip ->
                val won = tip.won ?: return@mapNotNull null
                SettledBet(tip.createdAt, 1.0, if (won) tip.odd - 1.0 else -1.0)
            }
        )

        fun build(bets: List<SettledBet>): EquityReport {
            if (bets.isEmpty()) return EMPTY
            val sorted = bets.sortedBy { it.at }

            val points = ArrayList<EquityPoint>(sorted.size)
            var cumulative = 0.0
            var peak = 0.0
            var drawdown = 0.0
            sorted.forEachIndexed { i, bet ->
                cumulative += bet.profit
                if (cumulative > peak) peak = cumulative
                if (peak - cumulative > drawdown) drawdown = peak - cumulative
                points += EquityPoint(i + 1, bet.at, cumulative)
            }

            val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US)

            fun group(fmt: SimpleDateFormat): List<PeriodResult> =
                sorted.groupBy { fmt.format(Date(it.at)) }
                    .map { (label, list) ->
                        PeriodResult(label, list.size, list.sumOf { it.stake }, list.sumOf { it.profit })
                    }
                    .sortedBy { it.label }

            val days = group(dayFmt)
            val months = group(monthFmt)

            var streak = 0
            for (bet in sorted.asReversed()) {
                val sign = if (bet.won) 1 else -1
                if (streak == 0 || (streak > 0) == (sign > 0)) {
                    streak += sign
                } else {
                    break
                }
            }

            return EquityReport(
                points = points,
                count = sorted.size,
                wins = sorted.count { it.won },
                staked = sorted.sumOf { it.stake },
                total = cumulative,
                maxDrawdown = drawdown,
                bestDay = days.maxByOrNull { it.profit },
                worstDay = days.minByOrNull { it.profit },
                months = months.asReversed(),
                lastDays = days.takeLast(7).asReversed(),
                streak = streak
            )
        }
    }
}
