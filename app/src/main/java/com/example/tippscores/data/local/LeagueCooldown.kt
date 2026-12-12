package com.example.tippscores.data.local

import android.content.Context

/**
 * Hibás bajnokságok átmeneti kihagyása. Ha egy bajnokság szorzó- vagy tabella-lekérdezése
 * hibát ad (pl. HTTP 500), egy ideig nem kérdezzük újra, hogy ne fogyjon hiába az API-keret.
 * A szünet hibánként nő (30 perc → 1 → 2 → 4 → legfeljebb 6 óra), siker után nullázódik.
 * Tartósan mentjük, így a háttérfeladat és az app közösen használja.
 */
object LeagueCooldown {

    const val ODDS = "odds"
    const val STANDINGS = "standings"

    private const val PREFS = "tippscores_league_cooldown"
    private const val BASE_MS = 30L * 60 * 1000
    private const val MAX_MS = 6L * 60 * 60 * 1000

    private data class Entry(val failures: Int, val until: Long)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun read(context: Context, kind: String, id: String): Entry? {
        val raw = prefs(context).getString("$kind|$id", null) ?: return null
        val parts = raw.split('|')
        val failures = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val until = parts.getOrNull(1)?.toLongOrNull() ?: return null
        return Entry(failures, until)
    }

    /** Igaz, ha a bajnokságot most kihagyjuk. */
    fun isPaused(context: Context?, kind: String, id: String): Boolean {
        if (context == null) return false
        val e = read(context, kind, id) ?: return false
        return System.currentTimeMillis() < e.until
    }

    /** Hányszor hibázott egymás után (0 = nincs hiba, vagy már sikerült). */
    fun failures(context: Context?, kind: String, id: String): Int {
        if (context == null) return 0
        return read(context, kind, id)?.failures ?: 0
    }

    @Synchronized
    fun failure(context: Context?, kind: String, id: String) {
        if (context == null) return
        val n = (read(context, kind, id)?.failures ?: 0) + 1
        var ms = BASE_MS
        repeat(n - 1) { ms = minOf(ms * 2, MAX_MS) }
        prefs(context).edit()
            .putString("$kind|$id", "$n|${System.currentTimeMillis() + ms}")
            .apply()
    }

    /**
     * Mint a [failure], de hálózati hibánál (IOException: időtúllépés, nincs térerő, megszakadt kapcsolat)
     * nem szüneteltet: ilyenkor nem a bajnokság hibás, hanem a kapcsolat, és kitiltás csak elvenné az adatot.
     */
    fun failure(context: Context?, kind: String, id: String, cause: Throwable) {
        if (cause is java.io.IOException) return
        failure(context, kind, id)
    }

    @Synchronized
    fun success(context: Context?, kind: String, id: String) {
        if (context == null) return
        val p = prefs(context)
        if (p.contains("$kind|$id")) p.edit().remove("$kind|$id").apply()
    }

    /** A most szünetelő bajnokságok: (fajta, azonosító, hátralévő perc). */
    fun paused(context: Context): List<Triple<String, String, Int>> {
        val now = System.currentTimeMillis()
        return prefs(context).all.mapNotNull { (key, value) ->
            val until = (value as? String)?.split('|')?.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
            if (until <= now) return@mapNotNull null
            val kind = key.substringBefore('|')
            val id = key.substringAfter('|')
            Triple(kind, id, ((until - now) / 60_000L).toInt() + 1)
        }.sortedBy { it.second }
    }

    /** Minden szünet törlése: a következő keresés újra megpróbálja az összeset. */
    @Synchronized
    fun clearAll(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
