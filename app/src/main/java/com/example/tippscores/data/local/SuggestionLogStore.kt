package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.domain.SlipSuggester
import com.example.tippscores.domain.ValueTip
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Egy automatikusan javasolt szelvény, ahogy a keresés kiajánlotta (az utólagos kiértékeléshez). */
data class SuggestionEntry(
    val id: String,
    val at: Long,
    val name: String,
    /** A lábak kulcsai (ValueTip.key): a tipp-naplóból derül ki, mi lett belőlük. */
    val legKeys: List<String>,
    val combinedOdd: Double
)

/**
 * A szelvényjavaslatok naplója: minden nap változatonként az első kiajánlott szelvényt őrzi meg,
 * hogy utólag kiderüljön, melyik stratégia (biztonságos / kiegyensúlyozott / bátor) hozott többet.
 */
class SuggestionLogStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<SuggestionEntry> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<SuggestionEntry>>() {}.type
            val list: List<SuggestionEntry>? = gson.fromJson(raw, type)
            list.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** A keresés tippjeiből előállítja és eltárolja a javaslatokat (naponta változatonként egyet). */
    fun logFrom(tips: List<ValueTip>, now: Long = System.currentTimeMillis()) {
        val suggestions = SlipSuggester.suggest(tips)
        if (suggestions.isEmpty()) return

        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        val list = all().toMutableList()
        var changed = false
        for (s in suggestions) {
            val id = "$day|${s.name}"
            if (list.any { it.id == id }) continue
            list += SuggestionEntry(
                id = id,
                at = now,
                name = s.name,
                legKeys = s.legs.map { it.key },
                combinedOdd = s.combinedOdd
            )
            changed = true
        }
        if (!changed) return
        val trimmed = if (list.size > MAX_ENTRIES) list.takeLast(MAX_ENTRIES) else list
        prefs.edit().putString(KEY, gson.toJson(trimmed)).apply()
    }

    companion object {
        const val PREFS = "tippscores_suggestion_log"
        private const val KEY = "entries"
        private const val MAX_ENTRIES = 240
    }
}
