package com.example.tippscores.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Fülenkénti elemsorrend (a Testreszabás gombbal állítható). A sorrend kulcsok listája, fülenként
 * ("scope") külön; az új (még nem mentett) elemek a végére kerülnek, az ismeretlenek kimaradnak.
 * A tárolás SharedPreferences-ben történik, a változást a [version] jelzi a Compose-nak.
 */
object TabOrder {
    private const val PREFS = "tippscores_tab_order"

    private val saved = HashMap<String, List<String>>()
    private var loaded = false

    /** Mentéskor nő: az olvasó kompozíciók ettől frissülnek. */
    var version: Int by mutableIntStateOf(0)
        private set

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            for ((k, v) in p.all) {
                val s = v as? String ?: continue
                saved[k] = s.split("|").filter { it.isNotEmpty() }
            }
        } catch (_: Exception) {
        }
    }

    /** Az adott fül sorrendje: a mentett sorrend + a még nem mentett elemek az alapsorrendben. */
    fun order(scope: String, defaults: List<String>): List<String> {
        @Suppress("UNUSED_VARIABLE")
        val dependOnVersion = version
        val s = saved[scope].orEmpty()
        val known = s.filter { it in defaults }.distinct()
        // Ami az alapsorrendben az első mentett elem elé való (pl. egy új kártya a fül tetején), az mentett sorrendnél is elöl marad
        val first = defaults.indexOfFirst { it in known }.coerceAtLeast(0)
        val missing = defaults.filter { it !in known }
        return missing.filter { defaults.indexOf(it) < first } + known + missing.filter { defaults.indexOf(it) >= first }
    }

    private fun persist(context: Context, scope: String, list: List<String>?) {
        if (list == null) saved.remove(scope) else saved[scope] = list
        try {
            val e = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            if (list == null) e.remove(scope) else e.putString(scope, list.joinToString("|"))
            e.apply()
        } catch (_: Exception) {
        }
        version++
    }

    /** Egy elem mozgatása [delta] hellyel (−1 = feljebb, +1 = lejjebb). */
    fun move(context: Context, scope: String, defaults: List<String>, key: String, delta: Int) {
        val cur = order(scope, defaults).toMutableList()
        val i = cur.indexOf(key)
        val j = i + delta
        if (i < 0 || j !in cur.indices) return
        cur.removeAt(i)
        cur.add(j, key)
        persist(context, scope, cur)
    }

    fun reset(context: Context, scope: String) = persist(context, scope, null)
}
