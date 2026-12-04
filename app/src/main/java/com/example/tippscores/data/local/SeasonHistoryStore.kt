package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.domain.HistoryPriors
import com.example.tippscores.domain.LeagueHistory
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

/** A letöltött szezon-összesítések tartós tárolója (egyetlen JSON fájl). */
object SeasonHistoryStore {

    private const val FILE = "season_history.json"
    private val gson = Gson()

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    fun load(context: Context): List<LeagueHistory> {
        val f = file(context)
        if (!f.exists() || f.length() == 0L) return emptyList()
        return try {
            val type = object : TypeToken<List<LeagueHistory?>>() {}.type
            val raw: List<LeagueHistory?> = gson.fromJson(f.readText(Charsets.UTF_8), type) ?: emptyList()
            // A Gson a konstruktort megkerüli: a hiányzó listákat üresre cseréljük
            raw.filterNotNull().map {
                @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
                it.copy(
                    seasons = (it.seasons as List<String>?) ?: emptyList(),
                    teams = (it.teams as List<com.example.tippscores.domain.TeamHistory>?) ?: emptyList()
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(context: Context, list: Collection<LeagueHistory>) {
        try {
            file(context).writeText(gson.toJson(list.toList()), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    /** A modell memóriájába tölti a tárolt összesítéseket (egyszer; a hívás olcsó). */
    fun ensureLoaded(context: Context) {
        if (HistoryPriors.loaded) return
        HistoryPriors.set(load(context))
    }
}
