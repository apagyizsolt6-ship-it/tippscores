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
import com.example.tippscores.domain.OddsMove
import com.example.tippscores.domain.OddsMoves
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

/** A meccslista sorában mutatott 1 / X / 2 szorzók. */
data class ListOdds(val home: Double, val draw: Double, val away: Double) {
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

    fun get(matchId: String): ListOdds? = odds[matchId]

    /** A szorzó mozgása az első látott értékhez képest; null, ha nincs érdemi változás. */
    fun move(matchId: String): OddsMove? = OddsMoves.between(baseline[matchId], odds[matchId])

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

    /** Tárolt szorzókból tölt, API-hívás nélkül. */
    fun seed(context: Context, matches: List<Match>) {
        val app = context.applicationContext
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
