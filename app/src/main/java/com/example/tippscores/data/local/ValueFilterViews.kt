package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Elnevezett, mentett szűrő-nézetek az Értékes tippekhez (pl. „Esti gólpiac”). */
data class SavedFilterView(
    val name: String,
    val filter: ValueFilter
)

class ValueFilterViews(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<SavedFilterView> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<SavedFilterView>>() {}.type
            val list: List<SavedFilterView>? = gson.fromJson(raw, type)
            // A Gson megkerüli a konstruktort: a régi / hiányos mezők null-ok lehetnek, ezért újraépítjük
            list.orEmpty().map { v ->
                val f = v.filter
                SavedFilterView(
                    name = v.name.orEmpty(),
                    filter = ValueFilter(
                        leagues = f.leagues.orEmpty(),
                        markets = f.markets.orEmpty(),
                        maxOdd = f.maxOdd,
                        minEdgePct = f.minEdgePct,
                        minConfidence = f.minConfidence,
                        minOdd = f.minOdd,
                        limit = f.limit,
                        countries = f.countries.orEmpty(),
                        timeSlot = f.timeSlot
                    )
                )
            }.filter { it.name.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Azonos névvel felülírja a meglévőt. */
    fun save(name: String, filter: ValueFilter) {
        val clean = name.trim().take(24)
        if (clean.isEmpty()) return
        val next = all().filter { it.name != clean } + SavedFilterView(clean, filter)
        write(next.takeLast(MAX_VIEWS))
    }

    fun delete(name: String) {
        write(all().filter { it.name != name })
    }

    private fun write(list: List<SavedFilterView>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    companion object {
        const val PREFS = "tippscores_value_filter_views"
        private const val KEY = "views"
        private const val MAX_VIEWS = 12
    }
}
