package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.domain.ValueTip

/**
 * Mentett szűrők az értékes tippekhez. A képernyőn és a reggeli értesítésben is érvényesek.
 * Üres halmaz = nincs megszorítás az adott szempontra.
 */
data class ValueFilter(
    val leagues: Set<String> = emptySet(),
    /** Piac-csoportok: "1X2", "Gólok", "BTTS". */
    val markets: Set<String> = emptySet(),
    /** Legnagyobb szorzó (0 = nincs korlát). */
    val maxOdd: Double = 0.0,
    /** Legkisebb várható érték százalékban (0 = az alap küszöb). */
    val minEdgePct: Int = 0,
    /** Legkisebb megbízhatósági pontszám (0 = nincs megszorítás). */
    val minConfidence: Int = 0
) {
    val isActive: Boolean
        get() = leagues.isNotEmpty() || markets.isNotEmpty() || maxOdd > 0.0 ||
            minEdgePct > 0 || minConfidence > 0

    fun marketGroup(tip: ValueTip): String = when {
        tip.market.contains("1X2") -> "1X2"
        tip.market.contains("Gólok") -> "Gólok"
        else -> "BTTS"
    }

    fun accepts(tip: ValueTip): Boolean {
        if (leagues.isNotEmpty() && tip.leagueName !in leagues) return false
        if (markets.isNotEmpty() && marketGroup(tip) !in markets) return false
        if (maxOdd > 0.0 && tip.odd > maxOdd) return false
        if (minEdgePct > 0 && tip.edge * 100.0 < minEdgePct) return false
        if (minConfidence > 0 && tip.confidence < minConfidence) return false
        return true
    }

    fun apply(tips: List<ValueTip>): List<ValueTip> =
        if (isActive) tips.filter { accepts(it) } else tips
}

class ValueFilterStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): ValueFilter = ValueFilter(
        leagues = prefs.getStringSet("leagues", emptySet()).orEmpty().toSet(),
        markets = prefs.getStringSet("markets", emptySet()).orEmpty().toSet(),
        maxOdd = prefs.getFloat("max_odd", 0f).toDouble(),
        minEdgePct = prefs.getInt("min_edge", 0),
        minConfidence = prefs.getInt("min_confidence", 0)
    )

    fun save(filter: ValueFilter) {
        prefs.edit()
            .putStringSet("leagues", filter.leagues.toSet())
            .putStringSet("markets", filter.markets.toSet())
            .putFloat("max_odd", filter.maxOdd.toFloat())
            .putInt("min_edge", filter.minEdgePct)
            .putInt("min_confidence", filter.minConfidence)
            .apply()
    }

    companion object {
        const val PREFS = "tippscores_value_filter"
    }
}
