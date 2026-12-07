package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Elmentett fogadáskészítő-kombó: a részek (pl. "Hazai", "Több mint 1,5"), meccstől függetlenül. */
data class BuilderCombo(
    val id: String,
    val name: String,
    val parts: List<String>,
    val savedAt: Long
)

class BuilderComboStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<BuilderCombo> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<BuilderCombo>>() {}.type
            val list: List<BuilderCombo>? = gson.fromJson(raw, type)
            list.orEmpty().filter { !it.parts.isNullOrEmpty() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Elmenti a kombót; ha már van ugyanilyen részekkel, nem duplikál. */
    fun save(parts: List<String>): BuilderCombo? {
        if (parts.size < 2) return null
        val key = parts.sorted()
        all().firstOrNull { it.parts.sorted() == key }?.let { return it }
        val combo = BuilderCombo(
            id = "bc-${System.currentTimeMillis()}",
            name = parts.joinToString(" + "),
            parts = parts,
            savedAt = System.currentTimeMillis()
        )
        write((listOf(combo) + all()).take(MAX_COMBOS))
        return combo
    }

    fun delete(id: String) {
        write(all().filterNot { it.id == id })
    }

    private fun write(list: List<BuilderCombo>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    companion object {
        const val PREFS = "tippscores_builder_combos"
        private const val KEY = "combos"
        private const val MAX_COMBOS = 30
    }
}
