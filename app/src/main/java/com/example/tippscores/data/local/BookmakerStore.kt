package com.example.tippscores.data.local

import android.content.Context

/** Az irodák neve a szelvényeken: alapértelmezett lista, az utoljára használt iroda és a már használtak. */
object BookmakerStore {
    const val PREFS = "tippscores_bookmaker"
    private const val KEY_LAST = "last"

    val DEFAULTS = listOf("Tippmix", "Bet365", "Unibet", "Betano", "Mozzart", "Fortuna")

    fun last(context: Context): String =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST, null).orEmpty()

    fun setLast(context: Context, name: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LAST, name.trim().take(24)).apply()
    }

    /** Az alapértelmezettek és a szelvényeken már szereplő irodák, ismétlés nélkül. */
    fun choices(slips: List<Slip>): List<String> =
        (DEFAULTS + slips.mapNotNull { it.bookmaker?.trim()?.takeIf { n -> n.isNotEmpty() } }).distinct()
}
