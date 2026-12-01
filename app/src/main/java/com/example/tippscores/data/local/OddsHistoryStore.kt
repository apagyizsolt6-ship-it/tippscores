package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.OddsInfo
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Egy pillanatfelvétel a meccs legjobb szorzóiról: kimenetel-név -> szorzó. */
data class OddsPoint(
    val at: Long,
    val odds: Map<String, Double>
)

/**
 * Szorzómozgás-napló. A StatPal csak az aktuális szorzót adja, ezért az app
 * minden lekérdezésnél elmenti a pillanatfelvételt (ha változott), és ebből
 * rajzolható a szorzók alakulása.
 */
object OddsHistoryStore {

    private const val PREFS = "tippscores_odds_history"
    private const val KEY = "history"
    private const val MAX_MATCHES = 40
    private const val MAX_POINTS = 60
    private const val MIN_GAP_MS = 20 * 60 * 1000L

    private val gson = Gson()

    private fun load(context: Context): LinkedHashMap<String, MutableList<OddsPoint>> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return LinkedHashMap()
        return try {
            val type = object : TypeToken<LinkedHashMap<String, MutableList<OddsPoint>>>() {}.type
            gson.fromJson<LinkedHashMap<String, MutableList<OddsPoint>>>(raw, type) ?: LinkedHashMap()
        } catch (_: Exception) {
            LinkedHashMap()
        }
    }

    fun points(context: Context, matchId: String): List<OddsPoint> =
        load(context)[matchId].orEmpty()

    /** A kimenetelek (piac + név) legjobb szorzói egy térképben. */
    fun snapshotOf(odds: OddsInfo): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        odds.markets.forEach { market ->
            market.outcomes.forEach { outcome ->
                out[key(market.title, outcome.label)] = outcome.best
            }
        }
        return out
    }

    fun key(marketTitle: String, outcome: String): String = "$marketTitle|$outcome"

    /**
     * Elmenti a pillanatfelvételt, ha a szorzók változtak, vagy az utolsó mentés óta
     * legalább 20 perc telt el. Visszaadja a teljes sorozatot.
     */
    fun record(context: Context, matchId: String, odds: OddsInfo): List<OddsPoint> {
        if (odds.isLive) return points(context, matchId)

        val snapshot = snapshotOf(odds)
        if (snapshot.isEmpty()) return points(context, matchId)

        val map = load(context)
        val list = map.remove(matchId) ?: mutableListOf()
        val now = System.currentTimeMillis()

        val last = list.lastOrNull()
        val changed = last == null || last.odds != snapshot
        val oldEnough = last == null || now - last.at >= MIN_GAP_MS

        if (changed && oldEnough) {
            list.add(OddsPoint(now, snapshot))
            while (list.size > MAX_POINTS) list.removeAt(0)
        }

        map[matchId] = list
        while (map.size > MAX_MATCHES) map.remove(map.keys.first())

        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, gson.toJson(map)).apply()

        return list
    }
}
