package com.example.tippscores.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Melyik indító animáció induljon. [mode]: [AUTO] (színes kinézetben a Csempék, különben a Stadion),
 * [RANDOM] (a bejelöltek közül mindig másik), vagy egy animáció sorszáma.
 */
object SplashChoice {
    const val AUTO = -2
    const val RANDOM = -1
    private const val PREFS = "tippscores_splash"
    private const val COUNT = 30

    var mode by mutableIntStateOf(AUTO)
        private set

    /** A véletlen választás készlete (sorszámok). */
    var pool by mutableStateOf((0 until COUNT).toSet())
        private set

    /** A Beállításokból kipróbált animáció sorszáma; -1 ha nincs. */
    var preview by mutableIntStateOf(-1)

    /** Minden kipróbálás új lejátszás, akkor is, ha ugyanazt nézi meg újra. */
    var previewRun by mutableIntStateOf(0)

    fun tryOut(id: Int) {
        previewRun++
        preview = id
    }

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            mode = p.getInt("mode", AUTO)
            pool = p.getString("pool", null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.filter { it in 0 until COUNT }?.toSet()
                ?.takeIf { it.isNotEmpty() } ?: (0 until COUNT).toSet()
        } catch (e: Exception) {
            AppLog.warn("SplashChoice", e)
        }
    }

    fun setMode(context: Context, value: Int) {
        mode = value
        save(context)
    }

    fun toggle(context: Context, id: Int) {
        val next = if (id in pool) pool - id else pool + id
        if (next.isEmpty()) return
        pool = next
        save(context)
    }

    fun setPool(context: Context, ids: Set<Int>) {
        if (ids.isEmpty()) return
        pool = ids
        save(context)
    }

    /** Az induláskor lejátszandó animáció; a Véletlen nem ismétli egymás után ugyanazt. */
    fun pick(context: Context): Int {
        load(context)
        return when (mode) {
            AUTO -> {
                com.example.tippscores.ui.theme.CardHomeSettings.ensureLoaded(context)
                if (com.example.tippscores.ui.theme.CardHomeSettings.isColor) 1 else 0
            }
            RANDOM -> {
                val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val last = p.getInt("last", -1)
                val choices = pool.filter { it != last }.ifEmpty { pool.toList() }
                val id = choices.random()
                p.edit().putInt("last", id).apply()
                id
            }
            else -> mode.coerceIn(0, COUNT - 1)
        }
    }

    private fun save(context: Context) {
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("mode", mode).putString("pool", pool.sorted().joinToString(",")).apply()
        } catch (e: Exception) {
            AppLog.warn("SplashChoice", e)
        }
    }
}
