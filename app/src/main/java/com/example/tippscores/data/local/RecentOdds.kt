package com.example.tippscores.data.local

import android.content.Context
import java.util.Locale

/** Az utoljára használt (beírt vagy beillesztett) fogadáskészítő-szorzók, gyors újrafelhasználáshoz. */
object RecentOdds {
    private const val PREFS = "tippscores_recent_odds"
    private const val KEY = "odds"
    private const val MAX = 6

    private val numberRe = Regex("(\\d{1,3})[.,](\\d{1,2})")

    /** A szövegből az első 1,01–1000 közötti tizedes szorzó ("5,50", "Odds: 3.25 x"), vagy null. */
    fun parse(text: String?): Double? {
        if (text.isNullOrBlank()) return null
        for (m in numberRe.findAll(text)) {
            val v = (m.groupValues[1] + "." + m.groupValues[2]).toDoubleOrNull() ?: continue
            if (v in 1.01..1000.0) return v
        }
        return text.trim().toDoubleOrNull()?.takeIf { it in 1.01..1000.0 }
    }

    fun format(odd: Double): String = String.format(Locale.US, "%.2f", odd)

    fun list(context: Context): List<Double> =
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY, "").orEmpty().split(";").mapNotNull { it.toDoubleOrNull() }
        } catch (_: Exception) {
            emptyList()
        }

    fun add(context: Context, odd: Double) {
        if (odd !in 1.01..1000.0) return
        try {
            val updated = (listOf(odd) + list(context).filter { kotlin.math.abs(it - odd) > 0.0001 }).take(MAX)
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, updated.joinToString(";") { format(it) }).apply()
        } catch (_: Exception) {
        }
    }
}
