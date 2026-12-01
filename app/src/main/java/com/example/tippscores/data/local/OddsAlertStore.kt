package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Szorzóriasztás: értesítés, ha egy meccs egy kimenetelének legjobb elérhető
 * (meccs előtti) szorzója eléri a megadott határt.
 *
 * @param above true: akkor szól, ha a szorzó legalább ennyi (érdemes fogadni);
 *              false: akkor, ha legfeljebb ennyi (esik a szorzó, fut a pénz rá)
 */
data class OddsAlert(
    val id: String,
    val matchId: String,
    val leagueId: String?,
    val homeTeam: String,
    val awayTeam: String,
    /** A kimenetel megjelenített neve, pl. "Hazai", "Több mint 2,5". */
    val outcomeLabel: String,
    val above: Boolean,
    val threshold: Double,
    val createdAt: Long
)

class OddsAlertStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val gson = Gson()

    fun all(): List<OddsAlert> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<OddsAlert>>() {}.type
            val list: List<OddsAlert>? = gson.fromJson(raw, type)
            list.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun forMatch(matchId: String): List<OddsAlert> =
        all().filter { it.matchId == matchId }

    fun add(alert: OddsAlert) {
        // Ugyanarra a kimenetelre és irányra csak egy riasztás: az új felülírja a régit.
        val list = all().filterNot {
            it.matchId == alert.matchId &&
                it.outcomeLabel == alert.outcomeLabel &&
                it.above == alert.above
        } + alert
        save(list)
    }

    fun remove(id: String) {
        save(all().filterNot { it.id == id })
    }

    /** Lejárt (régi) riasztások törlése. */
    fun purgeOlderThan(maxAgeMs: Long) {
        val limit = System.currentTimeMillis() - maxAgeMs
        val list = all()
        val kept = list.filter { it.createdAt >= limit }
        if (kept.size != list.size) save(kept)
    }

    private fun save(list: List<OddsAlert>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    private companion object {
        const val PREFS = "tippscores_odds_alerts"
        const val KEY = "alerts"
    }
}
