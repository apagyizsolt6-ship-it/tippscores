package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.model.Match
import com.example.tippscores.push.PushPrefs
import com.example.tippscores.push.PushServerClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Egy "egyéb" piac egy sora a szerverről: opcionális vonal ("2.5") és kimenet-címke -> szorzó (a szolgáltató nevei). */
data class TmOtherRow(val line: String?, val outs: Map<String, Double>)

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
    val combos: Map<String, Map<String, Double>> = emptyMap(),
    /** Az iroda által adott piacok nevei (hibakereséshez, ha a fenti mezők üresek). */
    val names: List<String> = emptyList(),
    /** A szerver által továbbított egyéb piacok (a szolgáltató eredeti nevével); csak megjelenítésre. */
    val other: Map<String, List<TmOtherRow>> = emptyMap()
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
        market.startsWith("Gólszám ") -> lineValue(market.removePrefix("Gólszám ").replace(',', '.'), outcome)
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
    val message: String = "",
    /** A szolgáltató eseménye, amelyet a meccshez párosított (hibakereséshez). */
    val event: String = ""
) {
    val hasAny: Boolean get() = (tippmix?.isEmpty == false) || (pro?.isEmpty == false)
}

/**
 * A Tippmix / TippmixPRO szorzók a családi szerveren át (a kulcs a szerveren van, az appban nincs).
 * Meccsenként 10 percig a telefon is tárolja; a szerver 3 órán át, így a keret nem fogy el.
 * Blokkoló: háttérszálról hívandó.
 */
object TippmixOddsService {

    private const val LOCAL_TTL_MS = 60 * 60 * 1000L
    private val cache = ConcurrentHashMap<String, Pair<Long, TippmixOdds>>()

    /** Elérhető a Tippmix-szorzó: van helyi odds-api.io kulcs a telefonon, vagy be van állítva a családi szerver. */
    fun available(context: Context): Boolean {
        return TippmixLocal.hasKey(context) || PushPrefs(context.applicationContext).configured
    }

    /** A telefon saját kulcsával közvetlenül kérdezünk (a szerver nélkül); ha van kulcs, ez az elsődleges. */
    private fun useLocal(context: Context): Boolean = TippmixLocal.hasKey(context)

    private fun query(id: String, home: String, away: String): TmQuery {
        val hhmm = kickoff[id]
        val tz = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000
        return TmQuery(id, home, away, hhmm, if (hhmm != null) tz else 0)
    }

    fun cached(matchId: String): TippmixOdds? = cache[matchId]?.second

    /** A meccsek kezdési ideje (HH:mm, helyi idő): a szerver ebből is párosít, ha a csapatnevek eltérnek. */
    private val kickoff = ConcurrentHashMap<String, String>()
    private val timeRe = Regex("^\\d{1,2}:\\d{2}$")

    internal fun rememberKickoff(matchId: String, status: String) {
        val t = status.trim()
        if (timeRe.matches(t)) kickoff[matchId] = t
    }

    private fun entry(id: String, home: String, away: String): JSONObject {
        val o = JSONObject().put("id", id).put("home", home).put("away", away)
        kickoff[id]?.let {
            o.put("hhmm", it)
            o.put("tz", java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000)
        }
        return o
    }

    fun get(context: Context, match: Match, force: Boolean = false): TippmixOdds {
        val now = System.currentTimeMillis()
        rememberKickoff(match.id, match.status)
        cache[match.id]?.let { (at, v) ->
            if (!force && now - at < LOCAL_TTL_MS && v.status in setOf("ok", "empty", "notfound")) return v
        }
        if (useLocal(context)) {
            val out = try {
                TippmixLocal.lookup(context, listOf(query(match.id, match.homeTeam, match.awayTeam)))[match.id]
                    ?: TippmixOdds("error", message = "Üres válasz")
            } catch (e: Exception) {
                AppLog.warn("TippmixOddsService", e)
                TippmixOdds("error", message = "Hiba a szorzók lekérésekor")
            }
            if (out.status in setOf("ok", "empty", "notfound")) {
                cache[match.id] = now to out
                return out
            }
            cache[match.id]?.second?.takeIf { it.status == "ok" }?.let { return it }
            return out
        }
        val prefs = PushPrefs(context.applicationContext)
        if (prefs.baseUrl().isEmpty() || prefs.familyCode.isBlank()) {
            return TippmixOdds(
                "error",
                message = if (prefs.isDown) "A családi szerver most nem érhető el, pár perc múlva újra próbáljuk."
                else "A családi szerver nincs beállítva."
            )
        }
        val body = JSONObject().put(
            "matches",
            JSONArray().put(entry(match.id, match.homeTeam, match.awayTeam))
        )
        // Átmeneti hibánál (ébredő szerver 502/503, időtúllépés, „még tölt") háromszor újrapróbáljuk
        var out: TippmixOdds = TippmixOdds("error", message = "Ismeretlen hiba")
        for (attempt in 0..3) {
            val res = PushServerClient.postSlow(prefs.baseUrl(), "/v1/tippmix", prefs.familyCode, body)
            out = if (!res.ok) {
                TippmixOdds("error", message = res.message)
            } else try {
                val one = JSONObject(res.body).getJSONObject("results").optJSONObject(match.id)
                if (one == null) TippmixOdds("error", message = "Üres válasz") else parse(one)
            } catch (e: Exception) {
                AppLog.warn("TippmixOddsService", e)
                TippmixOdds("error", message = "Hibás szerverválasz")
            }
            val transient = out.status == "pending" ||
                (out.status == "error" && Regex("502|503|504|timeout|Nem érem el", RegexOption.IGNORE_CASE).containsMatchIn(out.message))
            if (!transient || attempt == 3) break
            Thread.sleep(4000L * (attempt + 1))
        }
        // Tartós kiesés (még az újrapróbálások után is hiba): pár percig nem terheljük a szervert és nem várunk rá
        if (out.status == "error" && Regex("502|503|504|timeout|Nem érem el", RegexOption.IGNORE_CASE).containsMatchIn(out.message)) {
            prefs.markDown()
        }
        if (out.status in setOf("ok", "empty", "notfound")) {
            cache[match.id] = now to out
            return out
        }
        // sikertelen frissítésnél a korábbi jó adat marad (ha van), nem a hibaüzenet
        cache[match.id]?.second?.takeIf { it.status == "ok" }?.let { return it }
        return out
    }

    /**
     * Több meccs egyszerre (a szerver 10-esével kéri le a szolgáltatótól): meccsazonosító -> szorzók.
     * Ami nem érkezett meg, hiányzik a térképből. Blokkoló: háttérszálról hívandó.
     */
    fun getMany(context: Context, matches: List<Match>): Map<String, TippmixOdds> {
        matches.forEach { rememberKickoff(it.id, it.status) }
        return getManyRaw(context, matches.map { Triple(it.id, it.homeTeam, it.awayTeam) })
    }

    /** Mint a [getMany], de (azonosító, hazai, vendég) hármasokból (pl. szelvény lábaiból), Match nélkül. */
    fun getManyRaw(context: Context, matches: List<Triple<String, String, String>>): Map<String, TippmixOdds> {
        if (matches.isEmpty()) return emptyMap()
        if (useLocal(context)) {
            return try {
                val res = TippmixLocal.lookup(context, matches.map { (id, home, away) -> query(id, home, away) })
                val now = System.currentTimeMillis()
                res.forEach { (id, v) -> if (v.status in setOf("ok", "empty", "notfound")) cache[id] = now to v }
                res
            } catch (e: Exception) {
                AppLog.warn("TippmixOddsService", e)
                mapOf(matches.first().first to TippmixOdds("error", message = "Hiba a szorzók lekérésekor"))
            }
        }
        val prefs = PushPrefs(context.applicationContext)
        if (prefs.baseUrl().isEmpty() || prefs.familyCode.isBlank()) return emptyMap()
        val arr = JSONArray()
        matches.forEach { (id, home, away) ->
            arr.put(entry(id, home, away))
        }
        val res = PushServerClient.postSlow(prefs.baseUrl(), "/v1/tippmix", prefs.familyCode, JSONObject().put("matches", arr))
        if (!res.ok) {
            if (Regex("502|503|504|timeout|Nem érem el", RegexOption.IGNORE_CASE).containsMatchIn(res.message)) prefs.markDown()
            return mapOf(matches.first().first to TippmixOdds("error", message = res.message))
        }
        val out = HashMap<String, TippmixOdds>()
        try {
            val results = JSONObject(res.body).getJSONObject("results")
            val now = System.currentTimeMillis()
            results.keys().forEach { id ->
                val one = results.optJSONObject(id) ?: return@forEach
                val parsed = parse(one)
                out[id] = parsed
                if (parsed.status in setOf("ok", "empty", "notfound")) cache[id] = now to parsed
            }
        } catch (e: Exception) {
            AppLog.warn("TippmixOddsService", e)
        }
        return out
    }

    internal fun parse(one: JSONObject): TippmixOdds {
        val status = one.optString("status", "error")
        val books = one.optJSONObject("books")
        return TippmixOdds(
            status = status,
            tippmix = books?.optJSONObject("tippmix")?.let(::parseBook),
            pro = books?.optJSONObject("pro")?.let(::parseBook),
            ageSec = one.optInt("age_s", 0),
            message = one.optString("reason", ""),
            event = one.optJSONObject("event")?.let { e ->
                val lg = e.optString("league", "")
                e.optString("home", "?") + " – " + e.optString("away", "?") + if (lg.isNotBlank()) " ($lg)" else ""
            }.orEmpty()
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
        val names = o.optJSONArray("names")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        val other = linkedMapOf<String, List<TmOtherRow>>()
        o.optJSONObject("other")?.let { ob ->
            ob.keys().forEach { name ->
                val arr = ob.optJSONArray(name) ?: return@forEach
                val rows = ArrayList<TmOtherRow>()
                for (i in 0 until arr.length()) {
                    val r = arr.optJSONObject(i) ?: continue
                    val outs = linkedMapOf<String, Double>()
                    r.optJSONObject("o")?.let { oo ->
                        oo.keys().forEach { lab -> oo.optDouble(lab).takeIf { !it.isNaN() && it > 1.0 }?.let { outs[lab] = it } }
                    }
                    if (outs.isNotEmpty()) rows += TmOtherRow(if (r.isNull("line")) null else r.optString("line").ifBlank { null }, outs)
                }
                if (rows.isNotEmpty()) other[name] = rows
            }
        }
        return TippmixBook(
            x12 = doubles(o.optJSONArray("x12")),
            dnb = doubles(o.optJSONArray("dnb")),
            btts = doubles(o.optJSONArray("btts")),
            totals = totals,
            combos = combos,
            names = names,
            other = other
        )
    }
}
