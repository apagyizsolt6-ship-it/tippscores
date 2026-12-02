package com.example.tippscores.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.util.JsonX
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * A csapatok utolsó meccseinek formája ("WWDLW", a legutóbbi a végén), a tabellalekérdezésekből
 * gyűjtve. Nem hív új API-t: azt mutatja, amit az app más képernyőkhöz amúgy is letöltött.
 * A [version] Compose-állapot: ha új adat érkezik, a meccssorok frissülnek.
 */
object TeamFormStore {

    private const val PREFS = "tippscores_team_form"
    private const val KEY = "forms"
    private const val MAX_TEAMS = 4000

    var version by mutableIntStateOf(0)
        private set

    private val gson = Gson()
    private var memory: LinkedHashMap<String, String>? = null

    @Synchronized
    private fun load(context: Context): LinkedHashMap<String, String> {
        memory?.let { return it }
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        val loaded: LinkedHashMap<String, String> = try {
            val type = object : TypeToken<LinkedHashMap<String, String>>() {}.type
            gson.fromJson<LinkedHashMap<String, String>>(raw, type) ?: LinkedHashMap()
        } catch (_: Exception) {
            LinkedHashMap()
        }
        memory = loaded
        return loaded
    }

    /** A csapat formája (legfeljebb 5 betű, a legutóbbi a végén), vagy üres szöveg. */
    fun formOf(context: Context, team: String): String {
        @Suppress("UNUSED_VARIABLE")
        val trigger = version // a Compose így figyeli a változást
        return load(context)[JsonX.norm(team)].orEmpty()
    }

    @Synchronized
    fun record(context: Context, rows: List<StandingRow>) {
        try {
            val map = load(context)
            var changed = false
            for (row in rows) {
                val form = row.form?.trim()?.uppercase()?.filter { it in "WDL" }?.takeLast(5).orEmpty()
                if (form.isEmpty()) continue
                val key = JsonX.norm(row.team)
                if (key.isEmpty()) continue
                if (map[key] != form) {
                    map.remove(key)
                    map[key] = form
                    changed = true
                }
            }
            if (!changed) return
            while (map.size > MAX_TEAMS) map.remove(map.keys.first())
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, gson.toJson(map)).apply()
            version++
        } catch (_: Exception) {
            // A forma-gyűjtés hibája nem akaszthatja meg a tabella betöltését.
        }
    }

    /** Pozitív: ennyi egymást követő győzelem a végén; negatív: ennyi vereség; 0 = nincs sorozat. */
    fun streak(form: String): Int {
        if (form.isEmpty()) return 0
        val last = form.last()
        if (last != 'W' && last != 'L') return 0
        var n = 0
        for (c in form.reversed()) {
            if (c == last) n++ else break
        }
        return if (last == 'W') n else -n
    }
}
