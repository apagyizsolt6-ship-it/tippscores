package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.domain.LeagueStatRecords
import com.example.tippscores.domain.MatchStatRecord
import com.example.tippscores.domain.TeamStatPriors
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

/** A letöltött szöglet- és lapadatok tartós tárolója (egyetlen JSON fájl). */
object TeamStatsStore {

    private const val FILE = "team_stats.json"
    private val gson = Gson()

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    fun load(context: Context): List<LeagueStatRecords> {
        val f = file(context)
        if (!f.exists() || f.length() == 0L) return emptyList()
        return try {
            val type = object : TypeToken<List<LeagueStatRecords?>>() {}.type
            val raw: List<LeagueStatRecords?> = gson.fromJson(f.readText(Charsets.UTF_8), type) ?: emptyList()
            // A Gson a konstruktort megkerüli: a hiányzó listát üresre cseréljük
            raw.filterNotNull().map {
                @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
                it.copy(records = (it.records as List<MatchStatRecord>?) ?: emptyList())
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(context: Context, list: Collection<LeagueStatRecords>) {
        try {
            file(context).writeText(gson.toJson(list.toList()), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    /** A memóriába tölti a tárolt adatokat (egyszer; a hívás olcsó). */
    fun ensureLoaded(context: Context) {
        if (TeamStatPriors.loaded) return
        TeamStatPriors.set(load(context))
    }
}
