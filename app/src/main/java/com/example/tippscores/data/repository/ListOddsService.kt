package com.example.tippscores.data.repository

import com.example.tippscores.data.local.AppLog
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.notifications.TippmixWatcher
import com.example.tippscores.domain.OddsMove
import com.example.tippscores.domain.OddsMoves
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

/** A meccslista sorában mutatott 1 / X / 2 szorzók. */
data class ListOdds(
    val home: Double,
    val draw: Double,
    val away: Double,
    /** A szorzó forrása: "" = a szolgáltató átlaga/legjobbja (StatPal), "T" = Tippmix, "P" = TippmixPRO. */
    val src: String = ""
) {
    /** A legkisebb szorzó (a favorit) sorszáma: 0 = hazai, 1 = döntetlen, 2 = vendég. */
    val favourite: Int
        get() = when (minOf(home, draw, away)) {
            home -> 0
            draw -> 1
            else -> 2
        }

    /** A három szorzóból számolt, árrés nélküli valószínűségek (hazai, döntetlen, vendég). */
    fun fairProbabilities(): Triple<Double, Double, Double> {
        val h = 1.0 / home
        val d = 1.0 / draw
        val a = 1.0 / away
        val sum = h + d + a
        return Triple(h / sum, d / sum, a / sum)
    }
}

object ListOddsParser {

    /** A mérkőzés kimenetele (1X2) piac legjobb szorzói; null, ha nincs teljes hármas. */
    fun fromOddsInfo(info: OddsInfo?): ListOdds? {
        val market = info?.markets?.firstOrNull { it.title.contains("1X2") } ?: return null
        fun best(label: String): Double? =
            market.outcomes.firstOrNull { it.label == label }?.best?.takeIf { it > 1.0 }
        return build(best("Hazai"), best("Döntetlen"), best("Vendég"))
    }

    /** Egy tárolt pillanatfelvételből ("piac|kimenetel" -> szorzó). */
    fun fromHistory(snapshot: Map<String, Double>): ListOdds? {
        fun find(outcome: String): Double? =
            snapshot.entries.firstOrNull { it.key.contains("1X2") && it.key.endsWith("|$outcome") }
                ?.value?.takeIf { it > 1.0 }
        return build(find("Hazai"), find("Döntetlen"), find("Vendég"))
    }

    private fun build(h: Double?, d: Double?, a: Double?): ListOdds? =
        if (h != null && d != null && a != null) ListOdds(h, d, a) else null
}

/**
 * A listában mutatott szorzók forrása. Először a tárolt szorzókból tölt (nincs API-hívás), utána a
 * még hiányzó bajnokságokat tölti be egyesével: a StatPal egy bajnokság összes közelgő meccsének
 * szorzóit egy kéréssel adja. A lista ÉRDEKÉBEN bajnokságonként naponta legfeljebb [MAX_FETCHES_PER_DAY]
 * kérés megy ki (a másodikra legalább [MIN_GAP_MS] várakozás után), az app újraindítása után is:
 * a számláló és a kapott szorzók a telefonon maradnak.
 */
object ListOddsService {

    /** Egy bajnokság szorzóit naponta ennyiszer kérjük le a listához. */
    internal const val MAX_FETCHES_PER_DAY = 2

    /** Két lekérés között legalább ennyi idő telik el (így a második tényleg a nap későbbi részére esik). */
    internal const val MIN_GAP_MS = 5 * 60 * 60 * 1000L

    /** Sikertelen lekérés után ennyit várunk az újrapróbálással (nem számít bele a napi keretbe). */
    private const val RETRY_MS = 15 * 60 * 1000L

    private const val PREFS = "tippscores_list_odds"
    private const val KEY_ODDS = "odds"
    private const val MAX_STORED = 1500

    private val odds = ConcurrentHashMap<String, ListOdds>()
    private val retryAfter = ConcurrentHashMap<String, Long>()

    /** Az első látott szorzók (a tárolt szorzótörténet első pontja): ehhez képest mutatjuk a mozgást. */
    private val baseline = ConcurrentHashMap<String, ListOdds>()
    private var repo: PreviewRepository? = null

    /** A telefonra mentett szorzók (beszúrási sorrendben, a régiek esnek ki). */
    private val stored = LinkedHashMap<String, ListOdds>()
    private var storedLoaded = false

    /** Változáskor nő: a Compose ennek olvasásával frissíti a sorokat. */
    var version by mutableStateOf(0)
        private set

    /** A Tippmix / TippmixPRO szorzói (ha megvannak, ezek jelennek meg a listán a StatPal helyett). */
    private val tippmix = ConcurrentHashMap<String, ListOdds>()
    private val tmBaseline = ConcurrentHashMap<String, ListOdds>()
    private val tmFetched = ConcurrentHashMap<String, Long>()
    private val tmStored = LinkedHashMap<String, Pair<ListOdds, ListOdds>>()
    private var tmLoaded = false
    private const val KEY_TM = "tippmix"
    private const val MAX_TM_STORED = 800
    private const val TM_REFRESH_MS = 3 * 60 * 60 * 1000L

    fun get(matchId: String): ListOdds? = tippmix[matchId] ?: odds[matchId]

    /** A lista egyéb piacai (G/G, gólvonalak) a Tippmix / PRO adatból; a [loadTippmix] tölti. */
    class ListBook(val btts: List<Double>?, val totals: Map<String, List<Double>>, val yesOver: Map<String, Double> = emptyMap())

    private val books = ConcurrentHashMap<String, ListBook>()
    private val booksStored = LinkedHashMap<String, ListBook>()
    private var booksLoaded = false
    private const val KEY_BOOKS = "books2"
    private const val MAX_BOOKS = 800

    fun book(matchId: String): ListBook? = books[matchId]

    /** Tippmix + TippmixPRO összefésülve: ami az egyiknél hiányzik (pl. G/G + 2,5), azt a másikból vesszük. */
    private fun bookOf(r: TippmixOdds): ListBook? {
        val src = listOfNotNull(r.pro?.takeIf { !it.isEmpty }, r.tippmix?.takeIf { !it.isEmpty })
        if (src.isEmpty()) return null
        val btts = src.firstNotNullOfOrNull { b -> b.btts?.takeIf { it.size == 2 && it.all { v -> v > 1.0 } } }
        val tot = LinkedHashMap<String, List<Double>>()
        src.forEach { b ->
            b.totals.forEach { (line, v) -> if (line !in tot && v.size == 2 && v.all { x -> x > 1.0 }) tot[line] = v }
        }
        val yo = LinkedHashMap<String, Double>()
        for (line in listOf("2.5", "3.5")) {
            // Hihetőségi szűrő: a „G/G + több” szorzó nem lehet kisebb, mint a G/G igen vagy a több szorzója,
            // és nem lehet jóval nagyobb a kettő szorzatánál (ha mindkettő ismert). Ami kilóg, hibás/kevert adat.
            val yes = btts?.getOrNull(0)
            val over = tot[line]?.getOrNull(0)
            val v = src.firstNotNullOfOrNull { b ->
                b.combos[line]?.get("yes/over")?.takeIf { c ->
                    c > 1.0 &&
                        (yes == null || c >= yes * 0.97) &&
                        (over == null || c >= over * 0.97) &&
                        (yes == null || over == null || c <= yes * over * 1.2)
                }
            }
            if (v != null) yo[line] = v
        }
        return if (btts == null && tot.isEmpty() && yo.isEmpty()) null else ListBook(btts, tot, yo)
    }

    @Synchronized
    private fun ensureBooks(context: Context) {
        if (booksLoaded) return
        booksLoaded = true
        val raw = try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BOOKS, null)
        } catch (e: Exception) {
            AppLog.warn("ListOddsService", e)
            null
        } ?: return
        raw.lineSequence().forEach { line ->
            val p = line.split("\t")
            if (p.size != 3 && p.size != 4) return@forEach
            val btts = p[1].split(",").mapNotNull { it.toDoubleOrNull() }.takeIf { it.size == 2 }
            val tot = LinkedHashMap<String, List<Double>>()
            p[2].split(";").forEach { part ->
                val kv = part.split("=")
                if (kv.size != 2) return@forEach
                val v = kv[1].split(",").mapNotNull { it.toDoubleOrNull() }
                if (v.size == 2) tot[kv[0]] = v
            }
            val yo = LinkedHashMap<String, Double>()
            if (p.size == 4) p[3].split(";").forEach { part ->
                val kv = part.split("=")
                val v = kv.getOrNull(1)?.toDoubleOrNull()
                if (kv.size == 2 && v != null) yo[kv[0]] = v
            }
            if (btts != null || tot.isNotEmpty() || yo.isNotEmpty()) booksStored[p[0]] = ListBook(btts, tot, yo)
        }
    }

    @Synchronized
    private fun persistBooks(context: Context, ids: Collection<String>) {
        ensureBooks(context)
        ids.forEach { id ->
            val b = books[id] ?: return@forEach
            booksStored.remove(id)
            booksStored[id] = b
        }
        while (booksStored.size > MAX_BOOKS) {
            val first = booksStored.keys.firstOrNull() ?: break
            booksStored.remove(first)
        }
        val text = booksStored.entries.joinToString("\n") { (id, b) ->
            id + "\t" + (b.btts?.joinToString(",") ?: "") + "\t" +
                b.totals.entries.joinToString(";") { (k, v) -> k + "=" + v.joinToString(",") } + "\t" +
                b.yesOver.entries.joinToString(";") { (k, v) -> "$k=$v" }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_BOOKS, text).apply()
    }

    /**
     * Ha a Tippmix valamelyik 1X2 szorzója legalább 7%-kal magasabb a StatPal (piaci) szorzónál:
     * (kimenetel indexe 0..2, eltérés %-ban). Különben null. Csak két, már betöltött szám összevetése.
     */
    fun edge(matchId: String): Pair<Int, Int>? {
        val t = tippmix[matchId] ?: return null
        val s = odds[matchId] ?: return null
        val ratios = doubleArrayOf(t.home / s.home - 1.0, t.draw / s.draw - 1.0, t.away / s.away - 1.0)
        var best = 0
        for (i in 1..2) if (ratios[i] > ratios[best]) best = i
        return if (ratios[best] >= 0.07) best to Math.round(ratios[best] * 100).toInt().coerceAtMost(99) else null
    }

    /** A szorzó mozgása az első látott értékhez képest; null, ha nincs érdemi változás. */
    fun move(matchId: String): OddsMove? {
        val t = tippmix[matchId]
        return if (t != null) OddsMoves.between(tmBaseline[matchId], t)
        else OddsMoves.between(baseline[matchId], odds[matchId])
    }

    // ---------------- napi keret ----------------

    internal fun dayKey(now: Long): Int {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    }

    /** Lekérhető-e ma még a bajnokság szorzója: [day, count, lastAt] alapján. Tiszta függvény (tesztelhető). */
    internal fun allowed(day: Int, count: Int, lastAt: Long, now: Long): Boolean {
        if (day != dayKey(now)) return true
        if (count >= MAX_FETCHES_PER_DAY) return false
        return now - lastAt >= MIN_GAP_MS
    }

    private fun fetchState(context: Context, leagueId: String): Triple<Int, Int, Long> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("f_$leagueId", null)
            ?: return Triple(0, 0, 0L)
        val p = raw.split(":")
        return Triple(p.getOrNull(0)?.toIntOrNull() ?: 0, p.getOrNull(1)?.toIntOrNull() ?: 0, p.getOrNull(2)?.toLongOrNull() ?: 0L)
    }

    private fun saveFetch(context: Context, leagueId: String, now: Long) {
        val (day, count, _) = fetchState(context, leagueId)
        val today = dayKey(now)
        val newCount = if (day == today) count + 1 else 1
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("f_$leagueId", "$today:$newCount:$now").apply()
    }

    // ---------------- mentett szorzók ----------------

    @Synchronized
    private fun ensureStored(context: Context) {
        if (storedLoaded) return
        storedLoaded = true
        val raw = try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ODDS, null)
        } catch (e: Exception) {
            AppLog.warn("ListOddsService", e)
            null
        } ?: return
        raw.lineSequence().forEach { line ->
            val p = line.split(",")
            if (p.size != 4) return@forEach
            val h = p[1].toDoubleOrNull() ?: return@forEach
            val d = p[2].toDoubleOrNull() ?: return@forEach
            val a = p[3].toDoubleOrNull() ?: return@forEach
            if (h > 1.0 && d > 1.0 && a > 1.0) stored[p[0]] = ListOdds(h, d, a)
        }
    }

    @Synchronized
    private fun persist(context: Context, updates: Map<String, ListOdds>) {
        ensureStored(context)
        updates.forEach { (id, o) ->
            stored.remove(id)
            stored[id] = o
        }
        while (stored.size > MAX_STORED) {
            val first = stored.keys.firstOrNull() ?: break
            stored.remove(first)
        }
        val text = stored.entries.joinToString("\n") { (id, o) -> "$id,${o.home},${o.draw},${o.away}" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ODDS, text).apply()
    }

    // ---------------- Tippmix szorzók ----------------

    @Synchronized
    private fun ensureTmStored(context: Context) {
        if (tmLoaded) return
        tmLoaded = true
        val raw = try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TM, null)
        } catch (e: Exception) {
            AppLog.warn("ListOddsService", e)
            null
        } ?: return
        raw.lineSequence().forEach { line ->
            val p = line.split(",")
            if (p.size != 8) return@forEach
            val v = listOf(1, 2, 3, 5, 6, 7).map { p[it].toDoubleOrNull() ?: return@forEach }
            if (v.any { it <= 1.0 }) return@forEach
            tmStored[p[0]] = ListOdds(v[0], v[1], v[2], p[4]) to ListOdds(v[3], v[4], v[5], p[4])
        }
    }

    @Synchronized
    private fun persistTm(context: Context, ids: Collection<String>) {
        ensureTmStored(context)
        ids.forEach { id ->
            val now = tippmix[id] ?: return@forEach
            val base = tmBaseline[id] ?: now
            tmStored.remove(id)
            tmStored[id] = now to base
        }
        while (tmStored.size > MAX_TM_STORED) {
            val first = tmStored.keys.firstOrNull() ?: break
            tmStored.remove(first)
        }
        val text = tmStored.entries.joinToString("\n") { (id, pair) ->
            val (n, b) = pair
            "$id,${n.home},${n.draw},${n.away},${n.src},${b.home},${b.draw},${b.away}"
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_TM, text).apply()
    }

    /** Tárolt Tippmix szorzók betöltése a listához (API-hívás nélkül). */
    private fun seedTippmix(context: Context, matches: List<Match>): Boolean {
        ensureTmStored(context)
        ensureBooks(context)
        var changed = false
        synchronized(this) {
            matches.forEach { m ->
                if (!books.containsKey(m.id)) {
                    booksStored[m.id]?.let { books[m.id] = it; changed = true }
                }
                if (!tippmix.containsKey(m.id)) {
                    tmStored[m.id]?.let { (n, b) ->
                        tippmix[m.id] = n
                        tmBaseline[m.id] = b
                        changed = true
                    }
                }
            }
        }
        return changed
    }

    internal fun pickTippmix(r: com.example.tippscores.data.repository.TippmixOdds): ListOdds? {
        r.pro?.x12?.takeIf { it.size == 3 }?.let { return ListOdds(it[0], it[1], it[2], "P") }
        r.tippmix?.x12?.takeIf { it.size == 3 }?.let { return ListOdds(it[0], it[1], it[2], "T") }
        return null
    }

    /**
     * A meccsek Tippmix (ennek hiányában TippmixPRO) 1X2 szorzóinak betöltése a családi szerverről; a szerver
     * 10 meccset kér egy szolgáltatói kéréssel, és 3 órán át tárolja, ezért a telefon is csak ritkán kérdez.
     * Ha a szerver nincs beállítva, vagy a meccsre nincs adat, a listán marad a StatPal szorzó.
     */
    suspend fun loadTippmix(context: Context, matches: List<Match>) {
        val app = context.applicationContext
        if (!TippmixOddsService.available(app)) return
        val now = System.currentTimeMillis()
        val todo = matches.filter { ListFilter.isUpcoming(it) && now - (tmFetched[it.id] ?: 0L) > TM_REFRESH_MS }
        if (todo.isEmpty()) return
        val updatedIds = HashSet<String>()
        val bookIds = HashSet<String>()
        var changed = false
        for (chunk in todo.chunked(40)) {
            val results = try {
                withContext(Dispatchers.IO) { TippmixOddsService.getMany(app, chunk) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("ListOddsService", e)
                break
            }
            if (results.isEmpty()) break
            var stop = false
            chunk.forEach { m ->
                val r = results[m.id] ?: return@forEach
                if (r.status == "error" || r.status == "budget") stop = true
                if (r.status in setOf("ok", "empty", "notfound")) tmFetched[m.id] = now
                bookOf(r)?.let { nb ->
                    books[m.id] = nb
                    bookIds.add(m.id)
                    changed = true
                }
                val picked = pickTippmix(r) ?: return@forEach
                if (!tmBaseline.containsKey(m.id)) tmBaseline[m.id] = picked
                if (tippmix[m.id] != picked) {
                    tippmix[m.id] = picked
                    updatedIds.add(m.id)
                    changed = true
                }
            }
            if (stop) break
            delay(200)
        }
        if (updatedIds.isNotEmpty()) {
            try {
                persistTm(app, updatedIds)
            } catch (e: Exception) {
                AppLog.warn("ListOddsService", e)
            }
        }
        if (bookIds.isNotEmpty()) {
            try {
                persistBooks(app, bookIds)
            } catch (e: Exception) {
                AppLog.warn("ListOddsService", e)
            }
        }
        // A kedvenc / követett meccseket a háttérfigyelő is nézi (szorzómozgás-riasztás)
        try {
            TippmixWatcher.register(
                app,
                matches.filter { (it.isFavorite || it.isHomeTeamFollowed || it.isAwayTeamFollowed) && tippmix.containsKey(it.id) }
                    .map { it to tippmix.getValue(it.id) }
            )
        } catch (e: Exception) {
            AppLog.warn("ListOddsService", e)
        }
        if (changed) version++
    }

    /** Tárolt szorzókból tölt, API-hívás nélkül. */
    fun seed(context: Context, matches: List<Match>) {
        val app = context.applicationContext
        try {
            if (seedTippmix(app, matches)) version++
        } catch (e: Exception) {
            AppLog.warn("ListOddsService", e)
        }
        val needed = matches.filter { ListFilter.isUpcoming(it) && (!odds.containsKey(it.id) || !baseline.containsKey(it.id)) }
        if (needed.isEmpty()) return
        var changed = false
        try {
            ensureStored(app)
            synchronized(this) {
                needed.forEach { m ->
                    if (!odds.containsKey(m.id)) stored[m.id]?.let {
                        odds[m.id] = it
                        changed = true
                    }
                }
            }
        } catch (e: Exception) {
            AppLog.warn("ListOddsService", e)
        }
        val history = try {
            OddsHistoryStore.all(app)
        } catch (e: Exception) {
            AppLog.warn("ListOddsService", e)
            if (changed) version++
            return
        }
        needed.forEach { m ->
            val points = history[m.id].orEmpty()
            if (!baseline.containsKey(m.id)) {
                points.firstOrNull()?.odds?.let { ListOddsParser.fromHistory(it) }?.let {
                    baseline[m.id] = it
                    changed = true
                }
            }
            if (!odds.containsKey(m.id)) {
                points.lastOrNull()?.odds?.let { ListOddsParser.fromHistory(it) }?.let {
                    odds[m.id] = it
                    changed = true
                }
            }
        }
        if (changed) version++
    }

    /**
     * A hiányzó bajnokságok szorzóinak betöltése egyesével, legfeljebb [maxLeagues] bajnokság.
     * Csak azt a bajnokságot kérjük, amelyre ma még van lekérési keret.
     */
    suspend fun load(context: Context, matches: List<Match>, maxLeagues: Int = 25) {
        val app = context.applicationContext
        val repository = repo ?: PreviewRepository { ApiPreferences(app).statpalApiKey }.also { repo = it }

        val groups = matches
            .filter { ListFilter.isUpcoming(it) && !it.leagueId.isNullOrBlank() }
            .groupBy { it.leagueId.orEmpty() }

        var requested = 0
        for ((leagueId, list) in groups) {
            if (requested >= maxLeagues) break
            val now = System.currentTimeMillis()
            if (now < (retryAfter[leagueId] ?: 0L)) continue
            val (day, count, lastAt) = fetchState(app, leagueId)
            if (!allowed(day, count, lastAt, now)) continue
            requested++

            var changed = false
            var gotAny = false
            val recorded = ArrayList<Pair<String, OddsInfo>>()
            val fresh = HashMap<String, ListOdds>()
            for (m in list) {
                val info = try {
                    ApiCallBreakdown.tag("Szorzók a meccslistán") {
                        repository.fetchPrematchOdds(m.id, leagueId, m.homeTeam, m.awayTeam)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("ListOddsService", e)
                    null
                }
                if (info != null) {
                    recorded.add(m.id to info)
                    gotAny = true
                }
                ListOddsParser.fromOddsInfo(info)?.let {
                    if (!baseline.containsKey(m.id)) baseline[m.id] = it
                    fresh[m.id] = it
                    if (odds[m.id] != it) {
                        odds[m.id] = it
                        changed = true
                    }
                }
            }
            // A szorzómozgás-napló is gyarapszik (egyetlen mentés bajnokságonként)
            try {
                OddsHistoryStore.recordAll(app, recorded)
            } catch (e: Exception) {
                AppLog.warn("ListOddsService", e)
            }
            if (gotAny) {
                // csak a sikeres lekérés számít bele a napi keretbe
                saveFetch(app, leagueId, System.currentTimeMillis())
                try {
                    persist(app, fresh)
                } catch (e: Exception) {
                    AppLog.warn("ListOddsService", e)
                }
            } else {
                retryAfter[leagueId] = System.currentTimeMillis() + RETRY_MS
            }
            if (changed) version++
            delay(250)
        }
    }
}
