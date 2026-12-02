package com.example.tippscores.data.local

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Melyik funkció hány StatPal-hívást használt el ma, és melyik végpontot hívta.
 *
 * A funkciót a [tag] jelöli: amíg egy blokk fut, a hívások arra íródnak. A háttérfeladatok
 * egymás után futnak, így ez pontos; a felületen egyszerre futó hívásoknál közelítés.
 */
object ApiCallBreakdown {

    const val DEFAULT_SOURCE = "Felület (lista, részletek)"

    private const val PREFS = "tippscores_api_breakdown"
    private const val KEEP_DAYS = 7

    @Volatile
    var current: String = DEFAULT_SOURCE
        private set

    /** A blokk alatt indított hívásokat a [source] funkcióra számolja. */
    suspend fun <T> tag(source: String, block: suspend () -> T): T {
        val previous = current
        current = source
        try {
            return block()
        } finally {
            current = previous
        }
    }

    /** Ugyanaz, de csak akkor jelöl, ha még nincs külön jelölés (a háttér jelölését nem írja felül). */
    suspend fun <T> tagIfDefault(source: String, block: suspend () -> T): T =
        if (current == DEFAULT_SOURCE) tag(source, block) else block()

    private fun dayKey(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** A számláló "/api/v2/soccer/leagues/4308/odds/prematch" → "soccer/leagues/#/odds/prematch". */
    fun endpointName(path: String): String {
        val parts = path.trim('/').split('/')
            .filterNot { it == "api" || it.matches(Regex("v\\d+")) }
            .map { if (it.isNotEmpty() && it.all { c -> c.isDigit() }) "#" else it }
        return parts.joinToString("/").ifEmpty { "?" }
    }

    @Synchronized
    fun record(context: Context, path: String) {
        try {
            val p = prefs(context)
            val day = dayKey()
            val s = "s|$day|$current"
            val e = "e|$day|${endpointName(path)}"
            p.edit()
                .putInt(s, p.getInt(s, 0) + 1)
                .putInt(e, p.getInt(e, 0) + 1)
                .apply()
        } catch (_: Exception) {
            // A számlálás hibája nem akaszthatja meg a hívást.
        }
    }

    /** A mai hívások funkciónként, a legtöbbet használó elöl. */
    fun todayBySource(context: Context): List<Pair<String, Int>> = today(context, "s")

    /** A mai hívások végpontonként, a legtöbbet hívott elöl. */
    fun todayByEndpoint(context: Context): List<Pair<String, Int>> = today(context, "e")

    private fun today(context: Context, kind: String): List<Pair<String, Int>> {
        val prefix = "$kind|${dayKey()}|"
        return prefs(context).all
            .filterKeys { it.startsWith(prefix) }
            .mapNotNull { (k, v) -> (v as? Int)?.let { k.removePrefix(prefix) to it } }
            .sortedByDescending { it.second }
    }

    /** Régi napok törlése. */
    @Synchronized
    fun prune(context: Context) {
        val p = prefs(context)
        val limit = SimpleDateFormat("yyyyMMdd", Locale.US).format(
            Date(System.currentTimeMillis() - KEEP_DAYS * 24L * 3600 * 1000)
        )
        val editor = p.edit()
        p.all.keys.filter { it.split('|').getOrNull(1)?.let { d -> d < limit } == true }
            .forEach { editor.remove(it) }
        editor.apply()
    }
}
