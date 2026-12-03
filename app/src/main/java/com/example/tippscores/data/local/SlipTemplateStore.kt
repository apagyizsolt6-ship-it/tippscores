package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Elmentett szelvény-sablon: a szelvény lábai név alatt, később újra betölthetők. */
data class SlipTemplate(
    val id: String,
    val name: String,
    val savedAt: Long,
    val legs: List<SlipLeg>
)

class SlipTemplateStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<SlipTemplate> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<SlipTemplate>>() {}.type
            val list: List<SlipTemplate>? = gson.fromJson(raw, type)
            list.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(name: String, legs: List<SlipLeg>): SlipTemplate? {
        if (legs.isEmpty()) return null
        val template = SlipTemplate(
            id = "tpl-${System.currentTimeMillis()}",
            name = name.ifBlank { "Sablon" },
            savedAt = System.currentTimeMillis(),
            legs = legs
        )
        write((listOf(template) + all()).take(MAX_TEMPLATES))
        return template
    }

    fun delete(id: String) {
        write(all().filterNot { it.id == id })
    }

    private fun write(list: List<SlipTemplate>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    companion object {
        const val PREFS = "tippscores_slip_templates"
        private const val KEY = "templates"
        private const val MAX_TEMPLATES = 20
    }
}
