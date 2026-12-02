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
    val minConfidence: Int = 0,
    /** Legkisebb szorzó (0 = nincs alsó határ): az "esélytelenek" nézethez. */
    val minOdd: Double = 0.0,
    /** Legfeljebb ennyi tipp látszik, rang szerint (0 = mind). */
    val limit: Int = 0
) {
    val isActive: Boolean
        get() = leagues.isNotEmpty() || markets.isNotEmpty() || maxOdd > 0.0 ||
            minEdgePct > 0 || minConfidence > 0 || minOdd > 0.0 || limit > 0

    fun marketGroup(tip: ValueTip): String = when {
        tip.market.contains("1X2") -> "1X2"
        tip.market.contains("Gólok") -> "Gólok"
        else -> "BTTS"
    }

    fun accepts(tip: ValueTip): Boolean {
        if (leagues.isNotEmpty() && tip.leagueName !in leagues) return false
        if (markets.isNotEmpty() && marketGroup(tip) !in markets) return false
        if (maxOdd > 0.0 && tip.odd > maxOdd) return false
        if (minOdd > 0.0 && tip.odd < minOdd) return false
        if (minEdgePct > 0 && tip.edge * 100.0 < minEdgePct) return false
        if (minConfidence > 0 && tip.confidence < minConfidence) return false
        return true
    }

    fun apply(tips: List<ValueTip>): List<ValueTip> {
        if (!isActive) return tips
        val kept = tips.filter { accepts(it) }
        return if (limit > 0) kept.sortedByDescending { it.rank }.take(limit) else kept
    }

    companion object {
        /** Gyors előbeállítások: (név, szűrő). */
        val PRESETS: List<Pair<String, ValueFilter>> = listOf(
            "🛡 Biztonságos" to ValueFilter(minConfidence = ValueTip.STRONG_MIN, maxOdd = 2.6),
            "⚽ Gólpiac" to ValueFilter(markets = setOf("Gólok", "BTTS")),
            "🎯 Esélytelenek" to ValueFilter(minOdd = 3.5),
            "⭐ Mai legjobb 5" to ValueFilter(limit = 5)
        )
    }
}

class ValueFilterStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): ValueFilter = ValueFilter(
        leagues = prefs.getStringSet("leagues", emptySet()).orEmpty().toSet(),
        markets = prefs.getStringSet("markets", emptySet()).orEmpty().toSet(),
        maxOdd = prefs.getFloat("max_odd", 0f).toDouble(),
        minEdgePct = prefs.getInt("min_edge", 0),
        minConfidence = prefs.getInt("min_confidence", 0),
        minOdd = prefs.getFloat("min_odd", 0f).toDouble(),
        limit = prefs.getInt("limit", 0)
    )

    fun save(filter: ValueFilter) {
        prefs.edit()
            .putStringSet("leagues", filter.leagues.toSet())
            .putStringSet("markets", filter.markets.toSet())
            .putFloat("max_odd", filter.maxOdd.toFloat())
            .putInt("min_edge", filter.minEdgePct)
            .putInt("min_confidence", filter.minConfidence)
            .putFloat("min_odd", filter.minOdd.toFloat())
            .putInt("limit", filter.limit)
            .apply()
    }

    companion object {
        const val PREFS = "tippscores_value_filter"
    }
}
