package com.example.tippscores.data.local

import android.content.Context
import kotlin.math.max
import kotlin.math.min

/** Bankroll-szabályok: induló keret, napi/heti tétkorlát, Kelly-szorzó. 0 = nincs beállítva. */
class BankrollStore(context: Context) {

    private val appContext = context.applicationContext

    private val prefs = appContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var initialBankroll: Int
        get() = prefs.getInt("initial", 0)
        set(v) = prefs.edit().putInt("initial", v.coerceAtLeast(0)).apply()

    var dailyLimit: Int
        get() = prefs.getInt("daily", 0)
        set(v) = prefs.edit().putInt("daily", v.coerceAtLeast(0)).apply()

    var weeklyLimit: Int
        get() = prefs.getInt("weekly", 0)
        set(v) = prefs.edit().putInt("weekly", v.coerceAtLeast(0)).apply()

    /** A teljes Kelly-tét hányadrésze (0,25 = negyed Kelly, óvatos). */
    var kellyFraction: Float
        get() = prefs.getFloat("kelly", 0.25f)
        set(v) = prefs.edit().putFloat("kelly", v).apply()

    val configured: Boolean get() = initialBankroll > 0

    /** Az induló keret a befizetésekkel és kivétekkel módosítva (ezzel kell a Keretet számolni). */
    val effectiveInitial: Int
        get() = if (initialBankroll > 0) initialBankroll + BankrollTxStore.net(appContext) else 0

    companion object {
        const val PREFS = "tippscores_bankroll"
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** Az utolsó 24 órában / 7 napban feltett tétek összege. */
        fun staked(slips: List<Slip>, windowDays: Int, now: Long = System.currentTimeMillis()): Int =
            slips.filter { now - it.createdAt <= windowDays * DAY_MS }.sumOf { it.stake }

        /** Aktuális keret: induló + lezárt szelvények eredménye − a még nyitott szelvények tétje. */
        fun current(initial: Int, slips: List<Slip>): Double {
            val settledProfit = slips.mapNotNull { it.profit }.sum()
            val openStake = slips.filter { it.status == SlipStatus.OPEN }.sumOf { it.stake }
            return initial + settledProfit - openStake
        }

        /**
         * Javasolt tét törtrésszel számolt Kelly-szabállyal: f* = (b·p − q) / b, b = szorzó − 1.
         * Legfeljebb a keret 5%-a, 100 Ft-ra kerekítve. 0, ha nincs pozitív várható érték.
         */
        fun suggestedStake(bankroll: Double, combinedOdd: Double, probability: Double, fraction: Float): Int {
            val b = combinedOdd - 1.0
            if (bankroll <= 0 || b <= 0) return 0
            val q = 1.0 - probability
            val f = (b * probability - q) / b
            if (f <= 0) return 0
            val share = min(f * fraction, 0.05)
            val raw = bankroll * share
            return max(0, (raw / 100.0).toInt() * 100)
        }
    }
}
