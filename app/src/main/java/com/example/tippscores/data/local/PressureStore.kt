package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.MatchStatistic
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Egy pillanatfelvétel a meccs "nyomás-indexéből" (kumulált, csapatonként). */
data class PressureSample(
    val minute: Int,
    val home: Float,
    val away: Float
)

/**
 * Élő nyomásgörbe adatgyűjtő. A StatPal csak az aktuális, összesített
 * statisztikát adja, ezért a görbét abból építjük, hogy az app minden
 * frissítéskor elmenti az összesített mutatók pillanatfelvételét; két
 * pillanatfelvétel különbsége mutatja, melyik csapat mennyit támadott
 * az adott időszakban.
 */
object PressureStore {

    private const val PREFS = "tippscores_pressure"
    private const val KEY = "samples"
    private const val MAX_MATCHES = 16
    private const val MAX_SAMPLES = 240

    private val gson = Gson()

    private fun load(context: Context): LinkedHashMap<String, MutableList<PressureSample>> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return LinkedHashMap()
        return try {
            val type = object : TypeToken<LinkedHashMap<String, MutableList<PressureSample>>>() {}.type
            gson.fromJson<LinkedHashMap<String, MutableList<PressureSample>>>(raw, type)
                ?: LinkedHashMap()
        } catch (_: Exception) {
            LinkedHashMap()
        }
    }

    private fun save(context: Context, map: LinkedHashMap<String, MutableList<PressureSample>>) {
        while (map.size > MAX_MATCHES) {
            map.remove(map.keys.first())
        }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, gson.toJson(map)).apply()
    }

    fun samples(context: Context, matchId: String): List<PressureSample> =
        load(context)[matchId].orEmpty()

    /**
     * Elmenti az aktuális statisztikából számolt pillanatfelvételt, ha az
     * értékek változtak az utolsó mentés óta. Visszaadja a teljes sorozatot.
     */
    fun record(
        context: Context,
        matchId: String,
        minute: Int,
        stats: List<MatchStatistic>
    ): List<PressureSample> {
        val current = indexOf(stats) ?: return samples(context, matchId)

        val map = load(context)
        val list = map.remove(matchId) ?: mutableListOf()

        val last = list.lastOrNull()
        val changed = last == null ||
            kotlin.math.abs(last.home - current.first) > 0.01f ||
            kotlin.math.abs(last.away - current.second) > 0.01f

        if (changed) {
            // Az idő nem mehet vissza (pl. szünet utáni újratöltés)
            val m = if (last != null) maxOf(minute, last.minute) else minute
            list.add(PressureSample(m, current.first, current.second))
            while (list.size > MAX_SAMPLES) list.removeAt(0)
        }

        map[matchId] = list
        save(context, map)
        return list
    }

    /**
     * Nyomás-index = lövések + 2 × kaput eltaláló lövések + 0,8 × szögletek
     * + 0,25 × veszélyes támadások + 0,05 × támadások (hazai, vendég).
     */
    fun indexOf(stats: List<MatchStatistic>): Pair<Float, Float>? {
        fun number(raw: String): Float? =
            Regex("""-?\d+(?:[.,]\d+)?""").find(raw)?.value?.replace(',', '.')?.toFloatOrNull()

        fun find(predicate: (String) -> Boolean): MatchStatistic? =
            stats.firstOrNull { predicate(it.label.lowercase()) }

        val shots = find {
            (it.contains("lövés") || it.contains("shots")) && !it.contains("kaput") &&
                !it.contains("target") && !it.contains("pontoss") && !it.contains("block") &&
                !it.contains("blokk")
        }
        val onTarget = find { it.contains("kaput") || it.contains("on target") }
        val corners = find { it.contains("szöglet") || it.contains("corner") }
        val dangerous = find { it.contains("veszélyes") || it.contains("dangerous") }
        val attacks = find {
            (it.contains("támadás") || it.contains("attacks")) &&
                !it.contains("veszélyes") && !it.contains("dangerous")
        }

        if (shots == null && onTarget == null && corners == null && dangerous == null && attacks == null) {
            return null
        }

        fun side(select: (MatchStatistic) -> String): Float {
            fun v(s: MatchStatistic?) = s?.let { number(select(it)) } ?: 0f
            return v(shots) + 2f * v(onTarget) + 0.8f * v(corners) +
                0.25f * v(dangerous) + 0.05f * v(attacks)
        }

        return side { it.home } to side { it.away }
    }
}
