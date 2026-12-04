package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Egy mentett Meccslista-nézet: állapotszűrő és (opcionálisan) egy bajnokság. */
data class SavedListView(
    val name: String,
    /** A ListStatus neve (ALL, LIVE, SOON, DONE, MINE). */
    val status: String,
    /** A bajnokság kulcsa; null = minden bajnokság. */
    val leagueKey: String? = null
)

class ListViewStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<SavedListView> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<SavedListView?>>() {}.type
            gson.fromJson<List<SavedListView?>>(raw, type).orEmpty().filterNotNull()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Azonos névnél felülírja a régit; legfeljebb [MAX] nézet marad. */
    fun save(view: SavedListView) {
        val list = all().filter { it.name != view.name } + view
        write(list.takeLast(MAX))
    }

    fun delete(name: String) = write(all().filter { it.name != name })

    private fun write(list: List<SavedListView>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    companion object {
        const val PREFS = "tippscores_list_views"
        private const val KEY = "views"
        const val MAX = 8
    }
}
