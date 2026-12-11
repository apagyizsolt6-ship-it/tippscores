package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Mentett, még NEM feladott szelvény: a lábak, a tét, a név és a rendszer együtt.
 * Később visszatölthető a készülő szelvénybe, ott a meccsek, szorzók és a tét módosíthatók.
 */
data class SavedSlip(
    val id: String,
    val name: String,
    val savedAt: Long,
    val stake: Int,
    val system: String?,
    val legs: List<SlipLeg>
) {
    val combinedOdd: Double get() = legs.fold(1.0) { acc, l -> acc * l.odd }
}

class SavedSlipStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<SavedSlip> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<SavedSlip>>() {}.type
            val list: List<SavedSlip?>? = gson.fromJson(raw, type)
            list.orEmpty().filterNotNull()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(name: String, stake: Int, system: String?, legs: List<SlipLeg>): SavedSlip? {
        if (legs.isEmpty()) return null
        val item = SavedSlip(
            id = "saved-${System.currentTimeMillis()}",
            name = name.trim().ifBlank { "Mentett szelvény" },
            savedAt = System.currentTimeMillis(),
            stake = stake.coerceAtLeast(0),
            system = system,
            legs = legs
        )
        write((listOf(item) + all()).take(MAX_SAVED))
        return item
    }

    fun delete(id: String) {
        write(all().filterNot { it.id == id })
    }

    private fun write(list: List<SavedSlip>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    companion object {
        private const val PREFS = "tippscores_saved_slips"
        private const val KEY = "saved"
        private const val MAX_SAVED = 30
    }
}
