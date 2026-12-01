package com.example.tippscores.data.local

import android.content.Context
import org.json.JSONObject

/** Az értesítési sávba rögzített (kitűzött) meccs. */
data class PinnedMatch(
    val id: String,
    val homeTeam: String,
    val awayTeam: String
)

/**
 * A rögzített élő eredmények tárolása. A LiveScoreService ezeket jeleníti meg
 * egyetlen, folyamatosan frissülő értesítésben.
 */
class PinnedMatchStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("tippscores_pinned", Context.MODE_PRIVATE)

    private fun read(): JSONObject =
        try {
            JSONObject(prefs.getString(KEY, null) ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }

    private fun write(json: JSONObject) {
        prefs.edit().putString(KEY, json.toString()).apply()
    }

    fun isPinned(matchId: String): Boolean = read().has(matchId)

    /** Visszaadja az új állapotot (true = most már rögzített). */
    fun toggle(matchId: String, homeTeam: String, awayTeam: String): Boolean {
        val json = read()
        return if (json.has(matchId)) {
            json.remove(matchId)
            write(json)
            false
        } else {
            json.put(matchId, JSONObject().put("h", homeTeam).put("a", awayTeam))
            write(json)
            true
        }
    }

    fun remove(matchId: String) {
        val json = read()
        if (json.has(matchId)) {
            json.remove(matchId)
            write(json)
        }
    }

    fun clear() = write(JSONObject())

    fun all(): List<PinnedMatch> {
        val json = read()
        return json.keys().asSequence().map { id ->
            val o = json.optJSONObject(id)
            PinnedMatch(id, o?.optString("h").orEmpty(), o?.optString("a").orEmpty())
        }.toList()
    }

    private companion object {
        const val KEY = "pinned"
    }
}
