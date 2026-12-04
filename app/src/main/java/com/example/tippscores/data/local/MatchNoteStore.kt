package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Rövid saját jegyzetek meccsenként (pl. „sérült a csatár”). Meccs-azonosító alapján tárolja,
 * így a szelvény minden lábánál és az Újra gombbal újratöltött szelvénynél is megjelenik.
 */
class MatchNoteStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): Map<String, String> {
        val raw = prefs.getString(KEY, null) ?: return emptyMap()
        return try {
            val type = object : TypeToken<Map<String, String>>() {}.type
            val map: Map<String, String>? = gson.fromJson(raw, type)
            map.orEmpty().filterValues { it.isNotBlank() }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** Üres szöveggel törli a jegyzetet. */
    fun set(matchId: String, note: String) {
        val map = LinkedHashMap(all())
        map.remove(matchId)
        val clean = note.trim().take(MAX_LENGTH)
        if (clean.isNotEmpty()) map[matchId] = clean
        // A legrégebbi jegyzetek kopnak le, ha túl sok lenne
        val limited = if (map.size > MAX_NOTES) map.entries.toList().takeLast(MAX_NOTES).associate { it.key to it.value } else map
        prefs.edit().putString(KEY, gson.toJson(limited)).apply()
    }

    companion object {
        const val PREFS = "tippscores_match_notes"
        private const val KEY = "notes"
        const val MAX_LENGTH = 140
        private const val MAX_NOTES = 300
    }
}
