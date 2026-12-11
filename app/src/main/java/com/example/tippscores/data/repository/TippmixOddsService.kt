package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.model.Match
import com.example.tippscores.push.PushPrefs
import com.example.tippscores.push.PushServerClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Egy iroda (Tippmix vagy TippmixPRO) szorzói egy meccsre, ahogy a családi szerver adja. */
data class TippmixBook(
    /** hazai, döntetlen, vendég */
    val x12: List<Double>? = null,
    /** hazai, vendég (döntetlen esetén visszajár) */
    val dnb: List<Double>? = null,
    /** igen, nem */
    val btts: List<Double>? = null,
    /** gólvonal ("2.5") -> [több, kevesebb] */
    val totals: Map<String, List<Double>> = emptyMap(),
    /** gólvonal ("2.5") -> {"yes/over", "yes/under", "no/over", "no/under"} -> szorzó */
    val combos: Map<String, Map<String, Double>> = emptyMap()
) {
    val isEmpty: Boolean
        get() = x12 == null && dnb == null && btts == null && totals.isEmpty() && combos.isEmpty()

    /**
     * A szelvényen használt (piac, kimenetel) párhoz tartozó szorzó, vagy null.
     * A piac- és kimenetelnevek ugyanazok, mint a kézi szorzó ablakban és a szelvényen.
     */
    fun valueFor(market: String, outcome: String): Double? = when {
        market.contains("1X2") -> when (outcome) {
            "Hazai" -> x12?.getOrNull(0)
            "Döntetlen" -> x12?.getOrNull(1)
            "Vendég" -> x12?.getOrNull(2)
            else -> null
        }
        market.contains("Mindkét") -> when (outcome) {
            "Igen" -> btts?.getOrNull(0)
            "Nem" -> btts?.getOrNull(1)
            else -> null
        }
        market == "Gólok száma (2,5)" -> lineValue("2.5", outcome)
        market == "Gólszám 3,5" -> lineValue("3.5", outcome)
        market == "Fogadáskészítő" -> comboValue(outcome)
        else -> null
    }

    private fun lineValue(line: String, outcome: String): Double? = when {
        outcome.startsWith("Több") -> totals[line]?.getOrNull(0)
        outcome.startsWith("Kevesebb") -> totals[line]?.getOrNull(1)
        else -> null
    }

    /** "Igen + Több mint 2,5" -> combos["2.5"]["yes/over"] */
    private fun comboValue(outcome: String): Double? {
        val parts = outcome.split(" + ")
        if (parts.size != 2) return null
        val yn = when (parts[0]) {
            "Igen" -> "yes"
            "Nem" -> "no"
            else -> return null
        }
        val ou = when {
            parts[1].startsWith("Több") -> "over"
            parts[1].startsWith("Kevesebb") -> "under"
            else -> return null
        }
        val line = parts[1].substringAfter("mint ").replace(',', '.').trim()
        return combos[line]?.get("$yn/$ou")
    }
}

/** A szerver válasza egy meccsre: státusz (ok, empty, notfound, pending, budget, error) és a két iroda. */
data class TippmixOdds(
    val status: String,
    val tippmix: TippmixBook? = null,
    val pro: TippmixBook? = null,
    val ageSec: Int = 0,
    val message: String = ""
) {
    val hasAny: Boolean get() = (tippmix?.isEmpty == false) || (pro?.isEmpty == false)
}

/**
 * A Tippmix / TippmixPRO szorzók a családi szerveren át (a kulcs a szerveren van, az appban nincs).
 * Meccsenként 10 percig a telefon is tárolja; a szerver 3 órán át, így a keret nem fogy el.
 * Blokkoló: háttérszálról hívandó.
 */
object TippmixOddsService {

    private const val LOCAL_TTL_MS = 10 * 60 * 1000L
    private val cache = ConcurrentHashMap<String, Pair<Long, TippmixOdds>>()

    /** A szerver be van állítva (cím + családi kód)? */
    fun available(context: Context): Boolean {
        val p = PushPrefs(context.applicationContext)
        return p.baseUrl().isNotEmpty() && p.familyCode.isNotBlank()
    }

    fun cached(matchId: String): TippmixOdds? = cache[matchId]?.second

    fun get(context: Context, match: Match, force: Boolean = false): TippmixOdds {
        val now = System.currentTimeMillis()
        cache[match.id]?.let { (at, v) ->
            if (!force && now - at < LOCAL_TTL_MS && v.status in setOf("ok", "empty", "notfound")) return v
        }
        val prefs = PushPrefs(context.applicationContext)
        if (prefs.baseUrl().isEmpty() || prefs.familyCode.isBlank()) {
            return TippmixOdds("error", message = "A családi szerver nincs beállítva.")
        }
        val body = JSONObject().put(
            "matches",
            JSONArray().put(
                JSONObject().put("id", match.id).put("home", match.homeTeam).put("away", match.awayTeam)
            )
        )
        val res = PushServerClient.post(prefs.baseUrl(), "/v1/tippmix", prefs.familyCode, body)
        if (!res.ok) return TippmixOdds("error", message = res.message)
        return try {
            val one = JSONObject(res.body).getJSONObject("results").optJSONObject(match.id)
                ?: return TippmixOdds("error", message = "Üres válasz")
            val out = parse(one)
            if (out.status in setOf("ok", "empty", "notfound")) cache[match.id] = now to out
            out
        } catch (e: Exception) {
            AppLog.warn("TippmixOddsService", e)
            TippmixOdds("error", message = "Hibás szerverválasz")
        }
    }

    internal fun parse(one: JSONObject): TippmixOdds {
        val status = one.optString("status", "error")
        val books = one.optJSONObject("books")
        return TippmixOdds(
            status = status,
            tippmix = books?.optJSONObject("tippmix")?.let(::parseBook),
            pro = books?.optJSONObject("pro")?.let(::parseBook),
            ageSec = one.optInt("age_s", 0),
            message = one.optString("reason", "")
        )
    }

    private fun doubles(a: JSONArray?): List<Double>? {
        if (a == null || a.length() == 0) return null
        val l = (0 until a.length()).mapNotNull { a.optDouble(it).takeIf { v -> !v.isNaN() && v > 1.0 } }
        return if (l.size == a.length()) l else null
    }

    internal fun parseBook(o: JSONObject): TippmixBook {
        val totals = mutableMapOf<String, List<Double>>()
        o.optJSONObject("totals")?.let { t ->
            t.keys().forEach { k -> doubles(t.optJSONArray(k))?.let { totals[k] = it } }
        }
        val combos = mutableMapOf<String, Map<String, Double>>()
        o.optJSONObject("combos")?.let { c ->
            c.keys().forEach { line ->
                val m = c.optJSONObject(line) ?: return@forEach
                val inner = mutableMapOf<String, Double>()
                m.keys().forEach { lab -> m.optDouble(lab).takeIf { !it.isNaN() && it > 1.0 }?.let { inner[lab] = it } }
                if (inner.isNotEmpty()) combos[line] = inner
            }
        }
        return TippmixBook(
            x12 = doubles(o.optJSONArray("x12")),
            dnb = doubles(o.optJSONArray("dnb")),
            btts = doubles(o.optJSONArray("btts")),
            totals = totals,
            combos = combos
        )
    }
}
