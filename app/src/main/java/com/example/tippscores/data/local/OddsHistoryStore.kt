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
    private const val MAX_MATCHES = 160
    private const val MAX_POINTS = 40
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

    /** Csak olvasásra: a feldolgozott történet gyorsítótárazva (a módosító műveletek a [load]-ot használják). */
    private fun loadReadOnly(context: Context): Map<String, List<OddsPoint>> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyMap()
        return try {
            JsonMemo.get("oddshistory", raw) { load(context) }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun points(context: Context, matchId: String): List<OddsPoint> =
        loadReadOnly(context)[matchId].orEmpty()

    /** Az összes meccs szorzótörténete egyben (a keresés előtti állapot lekérdezéséhez). */
    fun all(context: Context): Map<String, List<OddsPoint>> = loadReadOnly(context)

    /**
     * Több meccs pillanatfelvétele egyetlen betöltéssel és mentéssel (a keresés ezt használja:
     * meccsenkénti mentéssel a nagy napló minden meccsnél újraíródna).
     */
    fun recordAll(context: Context, items: List<Pair<String, OddsInfo>>) {
        if (items.isEmpty()) return
        val map = load(context)
        val now = System.currentTimeMillis()
        items.forEach { (matchId, odds) -> append(map, matchId, odds, now) }
        save(context, map)
    }

    private fun save(context: Context, map: LinkedHashMap<String, MutableList<OddsPoint>>) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, gson.toJson(map)).apply()
    }

    private fun append(
        map: LinkedHashMap<String, MutableList<OddsPoint>>,
        matchId: String,
        odds: OddsInfo,
        now: Long
    ): List<OddsPoint> {
        val list = map.remove(matchId) ?: mutableListOf()
        if (!odds.isLive) {
            val snapshot = snapshotOf(odds)
            if (snapshot.isNotEmpty()) {
                val last = list.lastOrNull()
                val changed = last == null || last.odds != snapshot
                val oldEnough = last == null || now - last.at >= MIN_GAP_MS
                if (changed && oldEnough) {
                    list.add(OddsPoint(now, snapshot))
                    while (list.size > MAX_POINTS) list.removeAt(0)
                }
            }
        }
        map[matchId] = list
        while (map.size > MAX_MATCHES) map.remove(map.keys.first())
        return list
    }

    /** A kimenetelek (piac + név) legjobb szorzói egy térképben. */
    fun snapshotOf(odds: OddsInfo): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        odds.markets.forEach { market ->
            market.outcomes.forEach { outcome ->
                out[key(market.title, outcome.label)] = outcome.best
            }
        }
        // A kétesélyes és a gólvonal-piacok is (ha a lekérdezés hozta őket): a Napi tippek ezekből is mér
        odds.extraMarkets.orEmpty().forEach { market ->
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
        if (odds.isLive || snapshotOf(odds).isEmpty()) return points(context, matchId)

        val map = load(context)
        val list = append(map, matchId, odds, System.currentTimeMillis())
        save(context, map)
        return list
    }
}
