package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.StandingRow
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * A bajnoki tabellák tartós (lemezen tárolt) gyorsítótára. A háttérfutások (értékes tippek keresése,
 * előtöltés) így nem kérik le újra ugyanazt a tabellát minden alkalommal, az API-keret kímélésére.
 * A tabella óránként legfeljebb egyszer változik érdemben, ezért a hosszú érvényesség belefér.
 */
object StandingsDiskCache {

    private const val PREFS = "tippscores_standings_cache"
    private const val MAX_ENTRIES = 60
    const val TTL_MS = 8 * 60 * 60 * 1000L

    private data class Entry(val at: Long, val rows: List<StandingRow>, val v: Int = 0)

    /** A csoportok nélkül mentett régi tabellák már nem érvényesek. */
    private const val VERSION = 2

    private val gson = Gson()
    private val type = object : TypeToken<Entry>() {}.type

    /** A friss (TTL-en belüli) tabella, vagy null. */
    fun get(context: Context?, leagueId: String, maxAgeMs: Long = TTL_MS): List<StandingRow>? {
        if (context == null) return null
        return try {
            val json = prefs(context).getString(leagueId, null) ?: return null
            val entry: Entry = gson.fromJson(json, type) ?: return null
            if (entry.v < VERSION || entry.rows.isEmpty() || System.currentTimeMillis() - entry.at > maxAgeMs) null else entry.rows
        } catch (_: Exception) {
            null
        }
    }

    /** Minden tárolt tabella, a korától függetlenül (bajnokság → sorok). */
    fun all(context: Context): Map<String, List<StandingRow>> = prefs(context).all.mapNotNull { (id, v) ->
        try {
            (v as? String)?.let { gson.fromJson<Entry>(it, type) }?.rows?.takeIf { it.isNotEmpty() }?.let { id to it }
        } catch (_: Exception) {
            null
        }
    }.toMap()

    fun put(context: Context?, leagueId: String, rows: List<StandingRow>) {
        if (context == null || rows.isEmpty()) return
        try {
            val p = prefs(context)
            val editor = p.edit()
            editor.putString(leagueId, gson.toJson(Entry(System.currentTimeMillis(), rows, VERSION)))
            // Régi bejegyzések törlése, hogy a tároló ne nőjön végtelenre.
            val all = p.all
            if (all.size >= MAX_ENTRIES) {
                all.entries
                    .mapNotNull { (k, v) ->
                        val at = try {
                            (gson.fromJson(v as? String, Entry::class.java))?.at
                        } catch (_: Exception) {
                            null
                        }
                        k to (at ?: 0L)
                    }
                    .sortedBy { it.second }
                    .take(all.size - MAX_ENTRIES + 1)
                    .forEach { editor.remove(it.first) }
            }
            editor.apply()
        } catch (_: Exception) {
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
