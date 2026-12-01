package com.example.tippscores.domain

import android.content.Context
import com.example.tippscores.data.local.PredictionLogStore
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TipStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Egy időszak összefoglalója: tippjáték, szelvények, modell. */
data class PeriodReport(
    val label: String,

    // Tippjáték
    val tipsTotal: Int,
    val tipsSettled: Int,
    val tipPoints: Int,
    val tipOutcomeHits: Int,
    val tipExactHits: Int,

    // Szelvények
    val slipsPlaced: Int,
    val slipsSettled: Int,
    val slipWins: Int,
    val staked: Double,
    val returned: Double,

    // Modell
    val modelSettled: Int,
    val modelOutcomeAccuracy: Double,
    val modelBrier: Double,
    val modelBaselineBrier: Double,

    /** A lezárt szelvények halmozott profitja időrendben (a kezdőpont 0). */
    val profitCurve: List<Double>,

    /** Napi tipp-pontok (régebbi → újabb): (nap felirat, pont). */
    val dailyPoints: List<Pair<String, Int>>
) {
    val profit: Double get() = returned - staked
    val roiPercent: Double get() = if (staked > 0) profit / staked * 100.0 else 0.0
    val tipHitRatePercent: Int get() = if (tipsSettled == 0) 0 else tipOutcomeHits * 100 / tipsSettled
    val isEmpty: Boolean
        get() = tipsTotal == 0 && slipsPlaced == 0 && modelSettled == 0
}

object ReportBuilder {

    /** @param days az időszak hossza napokban; null = az összes adat */
    fun build(context: Context, days: Int?, label: String): PeriodReport {
        val since = if (days == null) 0L else startOfDay(days - 1)

        // ---- Tippjáték ----
        val tips = TipStore(context).all().filter { it.createdAt >= since }
        val settledTips = tips.filter { it.isSettled }

        // ---- Szelvények ----
        val slips = SlipStore(context).slips().filter { it.createdAt >= since }
        val settledSlips = slips.filter { it.status != SlipStatus.OPEN }.sortedBy { it.createdAt }

        var running = 0.0
        val curve = mutableListOf(0.0)
        settledSlips.forEach { slip ->
            running += slip.profit ?: 0.0
            curve += running
        }

        // ---- Modell ----
        val log = PredictionLogStore(context).all().filter { it.createdAt >= since && it.isSettled }
        val brier = log.mapNotNull { it.brier }
        val baseline = log.mapNotNull { entry ->
            val actual = entry.actualOutcome ?: return@mapNotNull null
            (0..2).sumOf { i ->
                val target = if (i == actual) 1.0 else 0.0
                (1.0 / 3 - target) * (1.0 / 3 - target)
            }
        }

        // ---- Napi tipp-pontok (az időszak napjai, vagy az utolsó 14 nap az "összes"-nél) ----
        val spanDays = days ?: 14
        val fmt = SimpleDateFormat("MM.dd.", Locale.getDefault())
        val daily = (spanDays - 1 downTo 0).map { back ->
            val start = startOfDay(back)
            val end = start + 24L * 3600_000L
            val points = settledTips
                .filter { it.createdAt in start until end }
                .sumOf { it.points ?: 0 }
            fmt.format(Date(start)) to points
        }

        return PeriodReport(
            label = label,
            tipsTotal = tips.size,
            tipsSettled = settledTips.size,
            tipPoints = settledTips.sumOf { it.points ?: 0 },
            tipOutcomeHits = settledTips.count { (it.points ?: 0) > 0 },
            tipExactHits = settledTips.count { it.points == 5 },
            slipsPlaced = slips.size,
            slipsSettled = settledSlips.size,
            slipWins = settledSlips.count { it.status == SlipStatus.WON },
            staked = settledSlips.sumOf { it.stake.toDouble() },
            returned = settledSlips.sumOf { it.payout },
            modelSettled = log.size,
            modelOutcomeAccuracy = if (log.isEmpty()) 0.0 else log.count { it.outcomeHit == true } * 1.0 / log.size,
            modelBrier = if (brier.isEmpty()) 0.0 else brier.average(),
            modelBaselineBrier = if (baseline.isEmpty()) 0.0 else baseline.average(),
            profitCurve = curve,
            dailyPoints = daily
        )
    }

    /** Az adott nappal ezelőtti nap 00:00-ja (0 = ma). */
    private fun startOfDay(daysBack: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, -daysBack)
        return cal.timeInMillis
    }
}
