package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppLog
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** Egy meccs, amelyhez Tippmix-szorzót keresünk. [hhmm]: a kezdés helyi ideje, [tzMin]: az app időzónája percben. */
data class TmQuery(val id: String, val home: String, val away: String, val hhmm: String? = null, val tzMin: Int = 0)

/** Egy esemény az odds-api.io eseményindexében. */
data class TmEvent(
    val id: String,
    val home: String,
    val away: String,
    val date: String?,
    /** Kezdés, másodperc (epoch); null, ha ismeretlen. */
    val ts: Double?,
    val nh: String,
    val na: String,
    val league: String
)

private class TmStoredOdds(val at: Long, val books: Map<String, TippmixBook>)

private class TmPersisted(
    val index: List<TmEvent>,
    val indexAt: Long,
    val eventOdds: Map<String, TmStoredOdds>,
    val calls: List<Long>
)

/**
 * A Tippmix / TippmixPRO szorzók közvetlenül az odds-api.io-ról, a telefonról: a családi szerver nélkül.
 * A szerver Tippmix-szolgáltatásának portja, ugyanazzal a kevés-kérés logikával:
 * - ESEMÉNYINDEX: bajnokságtól függetlenül egy kérés irodánként az összes közelgő meccsre (6 óránként frissül);
 * - SZORZÓK: `odds/multi`, 10 meccs egy kérésből; a kezdéshez igazított ideig gyorsítótárban;
 * - kvótavédelem: óránként / naponta legfeljebb HOUR_CAP / DAY_CAP kérés, 429 után várakozás.
 * A kulcs csak a telefonon van (az app beállításában adod meg), a kódba és a naplóba nem kerül.
 * Blokkoló: háttérszálról hívandó.
 */
object TippmixLocal {

    private const val BASE = "https://api.odds-api.io/v3"
    private const val BOOKMAKERS = "Tippmix,TippmixPRO"
    const val HOUR_CAP = 85
    const val DAY_CAP = 450
    private const val ODDS_TTL_DEFAULT_S = 4 * 3600L
    private const val NOTFOUND_TTL_MS = 3 * 3600 * 1000L
    private const val INDEX_TTL_MS = 6 * 3600 * 1000L
    private const val INDEX_HOURS = 72
    private const val MULTI_SIZE = 10
    private const val MAX_MULTI_PER_CALL = 4
    private const val MAX_MATCHES = 60
    private const val MIN_CALL_GAP_MS = 1000L
    private const val COOLDOWN_BASE_MS = 900_000L
    private const val COOLDOWN_MAX_MS = 7_200_000L
    private const val SAVE_MIN_GAP_MS = 60_000L
    private const val MAX_OTHER_MARKETS = 60
    private const val MAX_ROWS = 120

    private val META = setOf(
        "hdp", "line", "total", "updatedat", "max", "limit", "id", "name", "label", "selection", "outcome",
        "score", "odd", "odds", "price", "value", "date", "status", "link", "url", "href"
    )
    private val HALF = Regex("\\b(ht|1h|2h|1st|2nd)\\b|half")
    private val COMBO_LABEL = Regex("^(yes|no)[/_](over|under)$")
    private val COMBO_BTTS = Regex("both teams|btts|\\bgg\\b|goal/no goal|goal goal")
    private val COMBO_TOTAL = Regex("total|over|goals")
    private val COMBO_EXCLUDE = Regex(
        "team total|corner|card|booking|penalt|1x2|moneyline|match result|double|handicap|exact|odd/even|even|win to nil"
    )
    private val ALIASES = mapOf(
        "women" to "w", "woman" to "w", "fem" to "w", "feminino" to "w", "femenino" to "w", "ladies" to "w",
        "femminile" to "w", "st" to "saint", "utd" to "united", "intl" to "international", "int" to "international",
        "dep" to "deportivo", "atl" to "atletico", "ath" to "athletic", "sp" to "sporting", "nac" to "nacional",
        "res" to "reserves"
    )
    private val STOP = setOf(
        "fc", "cf", "sc", "ac", "as", "ssc", "afc", "fk", "sk", "bk", "if", "cd", "ud", "club", "de", "the",
        "la", "el", "los", "las", "del", "do", "da", "di", "and", "of", "y", "e", "du", "des", "le"
    )

    // ------------------------------------------------------------------ névkezelés és számok (tesztelhető)

    internal fun normName(s: String): String {
        var t = java.text.Normalizer.normalize(s.lowercase(Locale.ROOT).replace("&", " and "), java.text.Normalizer.Form.NFKD)
        t = t.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        t = t.replace(Regex("[^a-z0-9 ]"), " ")
        return t.split(" ").filter { it.isNotEmpty() }.map { ALIASES[it] ?: it }.filter { it !in STOP }.joinToString(" ")
    }

    private fun tokMatch(p: String, c: String): Boolean {
        if (c == p || c in p || p in c) return true
        return p.length >= 5 && c.length >= 5 && p.substring(0, 5) == c.substring(0, 5)
    }

    /** A Python difflib.SequenceMatcher.ratio() megfelelője (rövid szövegekre). */
    internal fun ratio(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val matches = matchingChars(a, 0, a.length, b, 0, b.length)
        return 2.0 * matches / (a.length + b.length)
    }

    private fun matchingChars(a: String, alo: Int, ahi: Int, b: String, blo: Int, bhi: Int): Int {
        if (alo >= ahi || blo >= bhi) return 0
        var best = 0
        var bi = alo
        var bj = blo
        var prev = IntArray(bhi - blo + 1)
        for (i in alo until ahi) {
            val cur = IntArray(bhi - blo + 1)
            for (j in blo until bhi) {
                if (a[i] == b[j]) {
                    val k = prev[j - blo] + 1
                    cur[j - blo + 1] = k
                    if (k > best) {
                        best = k
                        bi = i - k + 1
                        bj = j - k + 1
                    }
                }
            }
            prev = cur
        }
        if (best == 0) return 0
        return best + matchingChars(a, alo, bi, b, blo, bj) + matchingChars(a, bi + best, ahi, b, bj + best, bhi)
    }

    internal fun similarity(target: String, cand: String): Int {
        if (target.isEmpty() || cand.isEmpty()) return 0
        if (target == cand) return 100
        if (cand in target || target in cand) return 60
        val tp = target.split(" ").filter { it.length >= 2 }
        val cp = cand.split(" ").filter { it.length >= 2 }
        val common = tp.count { p -> cp.any { c -> tokMatch(p, c) } }
        var score = common * 25
        val r = ratio(target, cand)
        if (r >= 0.82) score = maxOf(score, 80) else if (r >= 0.7) score = maxOf(score, 50)
        return score
    }

    private fun todMinutes(ts: Double, tzMin: Int): Int = (((ts + tzMin * 60) % 86400) / 60).toInt()

    private fun todClose(a: Int, b: Int, tol: Int = 10): Boolean {
        val d = Math.abs(a - b) % 1440
        return minOf(d, 1440 - d) <= tol
    }

    private fun prim(e: JsonElement?): String? =
        if (e != null && e.isJsonPrimitive) e.asString else null

    internal fun num(e: JsonElement?): Double? {
        val s = prim(e) ?: return null
        val x = s.replace(',', '.').toDoubleOrNull() ?: return null
        return if (x > 1.0) Math.round(x * 1000.0) / 1000.0 else null
    }

    private fun fmtG(x: Double): String =
        if (x == Math.floor(x) && Math.abs(x) < 1e6) x.toLong().toString()
        else java.math.BigDecimal(x.toString()).stripTrailingZeros().toPlainString()

    internal fun lineOf(row: JsonObject): String? {
        for (k in arrayOf("hdp", "line", "total")) {
            if (row.has(k)) {
                val x = prim(row.get(k))?.replace(',', '.')?.toDoubleOrNull() ?: return null
                return fmtG(x)
            }
        }
        return null
    }

    internal fun parseDate(s: String?): Double? {
        if (s.isNullOrBlank()) return null
        var t = s.trim().replace(Regex("\\.\\d+"), "")
        t = if (t.endsWith("Z")) t.dropLast(1) + "+0000" else t.replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
        return try {
            val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US)
            f.timeZone = TimeZone.getTimeZone("UTC")
            f.parse(t)!!.time / 1000.0
        } catch (_: Exception) {
            null
        }
    }

    private fun labelKey(s: String): String = s.lowercase(Locale.ROOT).replace(Regex("\\s+"), "")

    private fun rowOutcomes(row: JsonObject): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        for ((k, v) in row.entrySet()) {
            if (k.lowercase(Locale.ROOT) in META) continue
            val o = num(v)
            if (o != null) out[labelKey(k)] = o
        }
        val label = arrayOf("name", "label", "selection", "outcome", "score")
            .firstNotNullOfOrNull { k -> prim(row.get(k))?.takeIf { it.isNotEmpty() } }.orEmpty()
        val price = arrayOf("odd", "odds", "price", "value").firstNotNullOfOrNull { k ->
            if (row.has(k)) num(row.get(k)) else null
        }
        if (label.isNotEmpty() && price != null) out[labelKey(label)] = price
        return out
    }

    private fun rowsOf(m: JsonObject): List<JsonObject> {
        val arr = m.get("odds")
        return if (arr != null && arr.isJsonArray) arr.asJsonArray.mapNotNull { if (it.isJsonObject) it.asJsonObject else null } else emptyList()
    }

    /** Egy iroda piacaiból tömör szerkezet (a szerver normalize_book-jának portja). */
    internal fun normalizeBook(markets: JsonElement?): TippmixBook {
        val list: List<JsonObject> = when {
            markets == null -> emptyList()
            markets.isJsonObject -> listOf(markets.asJsonObject)
            markets.isJsonArray -> markets.asJsonArray.mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
            else -> emptyList()
        }
        var x12: List<Double>? = null
        var dnb: List<Double>? = null
        var btts: List<Double>? = null
        val totals = LinkedHashMap<String, List<Double>>()
        val combos = LinkedHashMap<String, LinkedHashMap<String, Double>>()
        val other = LinkedHashMap<String, MutableList<TmOtherRow>>()
        val names = ArrayList<String>()
        var otherCount = 0

        for (m in list) {
            val name = prim(m.get("name"))?.trim().orEmpty()
            val n = name.lowercase(Locale.ROOT)
            val rows = rowsOf(m)
            if (name.isEmpty() || rows.isEmpty()) continue
            names += name
            val half = HALF.containsMatchIn(n)
            val combo = "&" in n || " and " in n
            if (!half && !combo) {
                val r0 = rows[0]
                if (n in setOf("ml", "moneyline", "1x2", "match result", "match winner")) {
                    val h = num(r0.get("home")); val d = num(r0.get("draw")); val a = num(r0.get("away"))
                    if (h != null && d != null && a != null) { x12 = listOf(h, d, a); continue }
                }
                if (n in setOf("draw no bet", "dnb")) {
                    val h = num(r0.get("home")); val a = num(r0.get("away"))
                    if (h != null && a != null) { dnb = listOf(h, a); continue }
                }
                if (n in setOf("totals", "total", "over/under", "goals over/under", "goal line")) {
                    for (r in rows) {
                        val ln = lineOf(r); val o = num(r.get("over")); val u = num(r.get("under"))
                        if (ln != null && o != null && u != null) totals[ln] = listOf(o, u)
                    }
                    continue
                }
                if (n in setOf("both teams to score", "btts")) {
                    val plain = rows.firstOrNull { lineOf(it) == null && num(it.get("yes")) != null && num(it.get("no")) != null }
                    if (plain != null) { btts = listOf(num(plain.get("yes"))!!, num(plain.get("no"))!!); continue }
                }
            }
            // Ismeretlen piacnév esetén a sor szerkezete dönt (kisebb ligáknál az iroda más elnevezést használhat)
            if (!half && !combo) {
                val r0 = rows[0]
                if (x12 == null && "no bet" !in n && "double" !in n) {
                    val h = num(r0.get("home")); val d = num(r0.get("draw")); val a = num(r0.get("away"))
                    if (h != null && d != null && a != null && lineOf(r0) == null) { x12 = listOf(h, d, a); continue }
                }
                if (btts == null && listOf("both teams", "btts", "gg", "goal/no goal", "goal / no goal", "goal goal").any { it in n }) {
                    val plain = rows.firstOrNull { lineOf(it) == null && num(it.get("yes")) != null && num(it.get("no")) != null }
                    if (plain != null) { btts = listOf(num(plain.get("yes"))!!, num(plain.get("no"))!!); continue }
                }
                if (listOf("total", "over/under", "over under", "goals").any { it in n } && "team" !in n) {
                    var got = false
                    for (r in rows) {
                        val ln = lineOf(r); val o = num(r.get("over")); val u = num(r.get("under"))
                        if (ln != null && o != null && u != null) {
                            if (!totals.containsKey(ln)) totals[ln] = listOf(o, u)
                            got = true
                        }
                    }
                    if (got) continue
                }
            }
            // bármi más (félidő, kombinált, hendikep, ...): általános alak, de korlátozva
            val comboOk = !half && COMBO_BTTS.containsMatchIn(n) && COMBO_TOTAL.containsMatchIn(n) && !COMBO_EXCLUDE.containsMatchIn(n)
            if (comboOk) {
                for (r in rows.take(MAX_ROWS)) {
                    val ln = lineOf(r)
                    for ((lab, o) in rowOutcomes(r)) {
                        val lab2 = lab.replace('_', '/')
                        if (COMBO_LABEL.matches(lab2) && ln != null) {
                            combos.getOrPut(ln) { LinkedHashMap() }.putIfAbsent(lab2, o)
                        }
                    }
                }
            }
            if (otherCount < MAX_OTHER_MARKETS || other.containsKey(name)) {
                val lst = ArrayList<TmOtherRow>()
                for (r in rows.take(MAX_ROWS)) {
                    val outs = rowOutcomes(r)
                    if (outs.isNotEmpty()) lst += TmOtherRow(lineOf(r), outs)
                }
                if (lst.isNotEmpty()) {
                    val prev = other[name]
                    if (prev != null) {
                        other[name] = (prev + lst).take(MAX_ROWS).toMutableList()
                    } else {
                        other[name] = lst
                        otherCount++
                    }
                }
            }
        }
        return TippmixBook(x12 = x12, dnb = dnb, btts = btts, totals = totals, combos = combos, names = names, other = other)
    }

    internal fun bookKey(name: String): String {
        val k = name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
        return if (k == "tippmixpro") "pro" else if (k == "tippmix") "tippmix" else k
    }

    internal fun normalizeEventOdds(ev: JsonObject): Map<String, TippmixBook> {
        val books = ev.get("bookmakers")
        val out = LinkedHashMap<String, TippmixBook>()
        if (books != null && books.isJsonObject) {
            for ((name, markets) in books.asJsonObject.entrySet()) out[bookKey(name)] = normalizeBook(markets)
        }
        return out
    }

    /** Meddig érvényes egy meccs szorzója (másodperc): a távoli meccsé hosszabb, a közelié rövidebb. */
    internal fun oddsTtlSeconds(eventTs: Double?, nowSec: Double): Double {
        if (eventTs == null || eventTs <= 0.0) return ODDS_TTL_DEFAULT_S.toDouble()
        val d = eventTs - nowSec
        return when {
            d < 0 -> 6 * 3600.0
            d > 24 * 3600 -> 12 * 3600.0
            d > 6 * 3600 -> 8 * 3600.0
            d > 2 * 3600 -> 4 * 3600.0
            else -> 2 * 3600.0
        }
    }

    // ------------------------------------------------------------------ állapot (a telefonon, fájlban is)

    private val lock = Any()
    private val gson = Gson()
    private var loaded = false
    private var index: List<TmEvent> = emptyList()
    private var indexAt = 0L
    private var byPair: Map<Pair<String, String>, TmEvent> = emptyMap()
    private val eventOdds = HashMap<String, Pair<Long, Map<String, TippmixBook>>>()
    private val notFound = HashMap<String, Long>()
    private val calls = ArrayDeque<Long>()
    private var cooldownUntil = 0L
    private var fails429 = 0
    private var lastCallAt = 0L
    private var lastSave = 0L
    var lastError: String = ""
        private set

    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    /** Be van állítva a kulcs? (a kulcs csak a telefonon tárolódik) */
    fun hasKey(context: Context): Boolean = ApiPreferences(context.applicationContext).oddsApiIoKey.isNotBlank()

    private fun file(context: Context) = File(context.applicationContext.cacheDir, "tippmix_local.json")

    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = file(context)
            if (!f.exists()) return
            val p = gson.fromJson(f.readText(), TmPersisted::class.java) ?: return
            val now = System.currentTimeMillis()
            index = p.index
            indexAt = p.indexAt
            byPair = index.associateBy { it.nh to it.na }
            p.eventOdds.forEach { (id, v) -> if (now - v.at < 24 * 3600 * 1000L) eventOdds[id] = v.at to v.books }
            p.calls.forEach { if (now - it <= 86_400_000L) calls.addLast(it) }
        } catch (e: Exception) {
            index = emptyList(); indexAt = 0L; byPair = emptyMap(); eventOdds.clear(); calls.clear()
        }
    }

    private fun save(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSave < SAVE_MIN_GAP_MS) return
        try {
            val p = TmPersisted(
                index, indexAt,
                eventOdds.mapValues { TmStoredOdds(it.value.first, it.value.second) },
                calls.toList()
            )
            val f = file(context)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(gson.toJson(p))
            tmp.renameTo(f)
            lastSave = now
        } catch (_: Exception) {
        }
    }

    private fun budgetOk(now: Long): Boolean {
        while (calls.isNotEmpty() && now - calls.first() > 86_400_000L) calls.removeFirst()
        val hour = calls.count { now - it <= 3_600_000L }
        return hour < HOUR_CAP && calls.size < DAY_CAP
    }

    /** A kvóta állása a beállító ablakhoz: (az elmúlt órában, az elmúlt napban használt kérések). */
    fun usage(context: Context): Pair<Int, Int> = synchronized(lock) {
        load(context)
        val now = System.currentTimeMillis()
        calls.count { now - it <= 3_600_000L } to calls.count { now - it <= 86_400_000L }
    }

    /** Egyetlen szolgáltatói kérés (a kulcs hibaüzenetbe és naplóba nem kerül); null hiba esetén. */
    private fun call(context: Context, path: String, params: Map<String, String>): JsonElement? {
        val key = ApiPreferences(context.applicationContext).oddsApiIoKey.trim()
        if (key.isEmpty()) { lastError = "nincs kulcs"; return null }
        val now0 = System.currentTimeMillis()
        if (cooldownUntil > now0) { lastError = "korlát (429)"; return null }
        if (!budgetOk(now0)) { lastError = "kvóta"; return null }
        var attempt = 0
        while (attempt < 2) {
            val now = System.currentTimeMillis()
            calls.addLast(now)
            val wait = MIN_CALL_GAP_MS - (now - lastCallAt)
            if (wait > 0) Thread.sleep(wait)
            lastCallAt = System.currentTimeMillis()
            try {
                val url = "$BASE/$path".toHttpUrl().newBuilder().apply {
                    params.forEach { (k, v) -> addQueryParameter(k, v) }
                    addQueryParameter("apiKey", key)
                }.build()
                http.newCall(Request.Builder().url(url).get().build()).execute().use { r ->
                    if (r.code == 200) {
                        fails429 = 0
                        return try {
                            JsonParser().parse(r.body?.string().orEmpty())
                        } catch (_: Exception) {
                            lastError = "nem JSON"
                            null
                        }
                    }
                    lastError = "HTTP ${r.code}"
                    if (r.code == 429) {
                        fails429++
                        var wait429 = minOf(COOLDOWN_BASE_MS * (1L shl minOf(fails429 - 1, 4)), COOLDOWN_MAX_MS)
                        r.header("Retry-After")?.toDoubleOrNull()?.let { ra ->
                            if (ra > 0 && ra * 1000 <= COOLDOWN_MAX_MS) wait429 = maxOf((ra * 1000).toLong(), 60_000L)
                        }
                        cooldownUntil = System.currentTimeMillis() + wait429
                        return null
                    }
                    if (r.code !in intArrayOf(500, 502, 503, 504)) return null
                }
            } catch (e: IOException) {
                lastError = "hálózati hiba"
            } catch (e: IllegalArgumentException) {
                lastError = "hibás kérés"
                return null
            }
            if (attempt == 0) Thread.sleep(1500)
            attempt++
        }
        return null
    }

    private fun eventList(data: JsonElement?): List<JsonObject> {
        var d = data
        if (d != null && d.isJsonObject) d = d.asJsonObject.get("data")
        if (d == null || !d.isJsonArray) return emptyList()
        return d.asJsonArray.mapNotNull { e ->
            if (e.isJsonObject && e.asJsonObject.get("id") != null && !e.asJsonObject.get("id").isJsonNull) e.asJsonObject else null
        }
    }

    private fun refreshIndex(context: Context, force: Boolean): Boolean {
        val nowMs = System.currentTimeMillis()
        if (index.isNotEmpty() && !force && nowMs - indexAt < INDEX_TTL_MS) return true
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val from = iso.format(java.util.Date(nowMs - 3 * 3600 * 1000L))
        val to = iso.format(java.util.Date(nowMs + INDEX_HOURS * 3600 * 1000L))
        val seen = LinkedHashMap<String, TmEvent>()
        var okAny = false
        for (book in arrayOf("Tippmix", "TippmixPRO")) {
            val data = call(
                context, "events",
                mapOf("sport" to "football", "status" to "pending", "bookmaker" to book, "limit" to "5000", "from" to from, "to" to to)
            ) ?: continue
            okAny = true
            for (e in eventList(data)) {
                val eid = e.get("id").asString
                if (eid in seen) continue
                val home = prim(e.get("home")).orEmpty()
                val away = prim(e.get("away")).orEmpty()
                val lg = e.get("league")
                val league = if (lg != null && lg.isJsonObject) prim(lg.asJsonObject.get("name")).orEmpty() else prim(lg).orEmpty()
                val date = prim(e.get("date"))
                seen[eid] = TmEvent(eid, home, away, date, parseDate(date), normName(home), normName(away), league)
            }
        }
        if (!okAny) return index.isNotEmpty()
        index = seen.values.toList()
        byPair = index.associateBy { it.nh to it.na }
        indexAt = nowMs
        notFound.clear()
        eventOdds.keys.retainAll(seen.keys)
        save(context, force = true)
        return true
    }

    internal fun matchEvent(events: List<TmEvent>, pair: Map<Pair<String, String>, TmEvent>, home: String, away: String,
                            ts: Double?, tod: Int?, tz: Int): TmEvent? {
        val th = normName(home)
        val ta = normName(away)
        val e0 = pair[th to ta]
        if (e0 != null && (ts == null || e0.ts == null || Math.abs(e0.ts - ts) <= 36 * 3600)) return e0
        var best: TmEvent? = null
        var bestScore = 0
        for (e in events) {
            if (ts != null && e.ts != null && Math.abs(e.ts - ts) > 36 * 3600) continue
            var sh = similarity(th, e.nh)
            var sa = similarity(ta, e.na)
            var swapped = false
            if (sh < 25 || sa < 25) {
                val sh2 = similarity(th, e.na)
                val sa2 = similarity(ta, e.nh)
                if (sh2 >= 25 && sa2 >= 25) { sh = sh2; sa = sa2; swapped = true } else continue
            }
            val base = sh + sa
            val timeOk = tod != null && e.ts != null && todClose(todMinutes(e.ts, tz), tod)
            // egyezés: erős névegyezés, vagy ugyanaz a kezdési idő + jó névegyezés (egy közös általános szó kevés)
            if (!(base >= 120 || (timeOk && base >= 85))) continue
            val score = base + (if (timeOk) 60 else 0) - (if (swapped) 10 else 0)
            if (score > bestScore) { best = e; bestScore = score }
        }
        return best
    }

    private fun fetchMulti(context: Context, ids: List<String>) {
        val data = call(context, "odds/multi", mapOf("eventIds" to ids.joinToString(","), "bookmakers" to BOOKMAKERS)) ?: return
        val now = System.currentTimeMillis()
        var arr: JsonElement? = data
        if (data.isJsonObject) arr = data.asJsonObject.get("data")
        val got = HashSet<String>()
        if (arr != null && arr.isJsonArray) {
            for (ev in arr.asJsonArray) {
                if (!ev.isJsonObject) continue
                val id = ev.asJsonObject.get("id")
                if (id == null || id.isJsonNull) continue
                val eid = id.asString
                eventOdds[eid] = now to normalizeEventOdds(ev.asJsonObject)
                got += eid
            }
        }
        // ami nem jött vissza, az üres találat
        ids.filter { it !in got }.forEach { eventOdds[it] = now to emptyMap() }
    }

    private fun eventText(e: TmEvent) = e.home + " – " + e.away + if (e.league.isNotBlank()) " (${e.league})" else ""

    /** A meccsekhez a Tippmix / TippmixPRO szorzók (meccsazonosító -> eredmény), ugyanolyan állapotokkal, mint a szerver. */
    fun lookup(context: Context, queries: List<TmQuery>): Map<String, TippmixOdds> =
        synchronized(lock) { lookupLocked(context, queries) }

    private fun lookupLocked(context: Context, queries: List<TmQuery>): Map<String, TippmixOdds> {
        val app = context.applicationContext
        load(app)
        val results = LinkedHashMap<String, TippmixOdds>()
        val valid = queries.take(MAX_MATCHES).filter { it.id.isNotBlank() && it.home.isNotBlank() && it.away.isNotBlank() }
        if (valid.isEmpty()) return results
        val now = System.currentTimeMillis()

        val indexOk = if (index.isNotEmpty()) {
            if (now - indexAt >= INDEX_TTL_MS) refreshIndex(app, force = true)
            true
        } else refreshIndex(app, force = true)
        if (!indexOk || index.isEmpty()) {
            val left = (Math.max(0L, cooldownUntil - now) / 60_000L).toInt() + 1
            val out = if (cooldownUntil > now)
                TippmixOdds("budget", message = "a szolgáltató ideiglenesen korlátoz (429), kb. $left perc múlva újra")
            else TippmixOdds("error", message = lastError.ifBlank { "eseménylista sikertelen" })
            valid.forEach { results[it.id] = out }
            return results
        }

        val mapping = LinkedHashMap<String, TmEvent>()
        val pending = ArrayList<String>()
        for (q in valid) {
            val nf = notFound[q.id]
            if (nf != null && now - nf < NOTFOUND_TTL_MS) { results[q.id] = TippmixOdds("notfound"); continue }
            val tod = q.hhmm?.takeIf { Regex("^\\d{1,2}:\\d{2}$").matches(it) }
                ?.let { it.substringBefore(':').toInt() * 60 + it.substringAfter(':').toInt() }
            val ev = matchEvent(index, byPair, q.home, q.away, null, tod, q.tzMin)
            if (ev == null) { notFound[q.id] = now; results[q.id] = TippmixOdds("notfound"); continue }
            mapping[q.id] = ev
            val c = eventOdds[ev.id]
            if (c == null || (now - c.first) / 1000.0 >= oddsTtlSeconds(ev.ts, now / 1000.0)) {
                if (ev.id !in pending) pending += ev.id
            }
        }
        // a legközelebb kezdődők kerülnek előre
        val tsOf = mapping.values.associate { it.id to (it.ts ?: 1e18) }
        pending.sortBy { tsOf[it] ?: 1e18 }
        // a kérést 10-esre töltjük fel más, hamarosan kezdődő, lejárt vagy hiányzó meccsekkel (ugyanannyi kvótáért több meccs)
        if (pending.isNotEmpty() && pending.size % MULTI_SIZE != 0) {
            val need = MULTI_SIZE - pending.size % MULTI_SIZE
            val have = pending.toSet()
            val nowSec = now / 1000.0
            val extras = index.filter { e ->
                e.id !in have && e.ts != null && nowSec - 3600 <= e.ts && e.ts <= nowSec + 36 * 3600 &&
                    (eventOdds[e.id] == null || (now - eventOdds[e.id]!!.first) / 1000.0 >= oddsTtlSeconds(e.ts, nowSec))
            }.sortedBy { it.ts }
            pending += extras.take(need).map { it.id }
        }
        val chunks = pending.chunked(MULTI_SIZE).take(MAX_MULTI_PER_CALL)
        for (chunk in chunks) {
            if (!budgetOk(System.currentTimeMillis()) || cooldownUntil > System.currentTimeMillis()) break
            fetchMulti(app, chunk)
        }
        for ((id, ev) in mapping) {
            val c = eventOdds[ev.id]
            if (c == null) {
                val limited = !budgetOk(System.currentTimeMillis()) || cooldownUntil > System.currentTimeMillis()
                results[id] = TippmixOdds(if (limited) "budget" else "pending", message = lastError)
                continue
            }
            val books = c.second
            results[id] = TippmixOdds(
                status = if (books.isEmpty()) "empty" else "ok",
                tippmix = books["tippmix"],
                pro = books["pro"],
                ageSec = ((now - c.first) / 1000L).toInt(),
                event = eventText(ev)
            )
        }
        if (pending.isNotEmpty()) save(app)
        return results
    }

    /** Egy mondat a beállító ablakhoz: van-e kulcs, és mennyi kérés fogyott. */
    fun statusText(context: Context): String {
        if (!hasKey(context)) return "Nincs kulcs megadva: a Tippmix-szorzók nem érhetők el."
        val (hour, day) = usage(context)
        return "Kulcs mentve. Kérések: az elmúlt órában $hour/$HOUR_CAP, a mai napon $day/$DAY_CAP." +
            (if (lastError.isNotBlank()) " Utolsó hiba: $lastError." else "")
    }
}
