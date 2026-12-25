package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Egy szelvény-minta „kockája”: egy tipp szabálya a konkrét meccs nélkül.
 * [leagues] üres = bármely liga; [window]: 0 bármikor, 1 délelőtt (12 előtt), 2 délután (12–18), 3 este (18 után).
 */
data class PatternBlock(
    val market: String,
    val outcome: String,
    val leagues: List<String> = emptyList(),
    val minOdd: Double = 1.4,
    val maxOdd: Double = 2.4,
    val minProb: Double = 0.5,
    val window: Int = 0,
    val weekendOnly: Boolean = false
)

/** Egy mentett szelvény-minta (építőkockák). */
data class SlipPattern(
    val id: String,
    val name: String,
    val blocks: List<PatternBlock>,
    val createdAt: Long = System.currentTimeMillis()
) {
    /** A mintából készült szelvények neve: ez alapján számoljuk a találati arányt. */
    val slipName: String get() = "🧱 $name"
}

/** A szelvény-minták tárolása. */
class SlipPatternStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tippscores_patterns", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<SlipPattern> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val list: List<SlipPattern?> = gson.fromJson(raw, object : TypeToken<List<SlipPattern?>>() {}.type) ?: emptyList()
            // a Gson a hiányzó listákat null-on hagyhatja: biztonságosan újraépítjük
            @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
            list.filterNotNull().filter { it.id != null && it.name != null }.map { p ->
                val blocks = ((p.blocks as List<PatternBlock?>?) ?: emptyList()).filterNotNull().filter { it.market != null && it.outcome != null }
                    .map { b -> b.copy(leagues = (b.leagues as List<String>?) ?: emptyList()) }
                p.copy(blocks = blocks)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(p: SlipPattern) {
        val list = all().filterNot { it.id == p.id } + p
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
        version++
    }

    fun delete(id: String) {
        prefs.edit().putString(KEY, gson.toJson(all().filterNot { it.id == id })).apply()
        version++
    }

    companion object {
        private const val KEY = "patterns"
        /** Változásjelző a felületnek. */
        @Volatile
        var version = 0
    }
}
