package com.example.tippscores.data.repository

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.TeamStatsStore
import com.example.tippscores.domain.LeagueStatRecords
import com.example.tippscores.domain.MatchStatRecord
import com.example.tippscores.domain.TeamStatPriors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * A bajnokságok lejátszott meccseinek szöglet- és lapadata. A StatPal „Get Match Details By League”
 * végpontja (leagues/{id}/matches/stats?date=DD.MM.YYYY) naponként adja a meccseket, ezért az app a
 * múlt napokat egyenként, visszafelé tölti le, és bővülő nyilvántartást vezet (melyik napot töltötte már le).
 */
object TeamStatsService {

    /** Ennyi napra visszamenőleg tölti fel az adatot. */
    private const val BACKFILL_DAYS = 35

    /** Egy bajnokságból egy futásban legfeljebb ennyi napot kér. */
    private const val DATES_PER_LEAGUE_RUN = 7
    private const val UNAVAILABLE_TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val MAX_RECORDS_PER_LEAGUE = 900

    @Volatile
    private var running = false

    /** Az utolsó futás összegzése. */
    @Volatile
    var lastInfo: String = ""
        private set

    /** Az utolsó futás ligánkénti és naponkénti összegzései (legfeljebb 6). */
    @Volatile
    var recentInfo: List<String> = emptyList()
        private set

    /** Azok a bajnokságok, amelyeknél ebben a munkamenetben hálózati hiba volt (nem próbáljuk újra azonnal). */
    private val failedThisSession = HashSet<String>()

    val isRunning: Boolean get() = running

    private fun dateString(daysAgo: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_YEAR, -daysAgo)
        return SimpleDateFormat("dd.MM.yyyy", Locale.US).format(c.time)
    }

    /**
     * A hiányzó napok letöltése a megadott sorrendű bajnokságokra, összesen legfeljebb [maxCalls] hívással.
     * @return azoknak a hívásoknak a száma, amelyek új statisztikát hoztak
     */
    suspend fun refreshIfDue(
        context: Context,
        leagueIds: List<String>,
        maxCalls: Int = 10,
        force: Boolean = false,
        /** Azok a játéknapok is kellenek, amelyeknél a lesek és szabálytalanságok száma még nincs meg. */
        withCounts: Boolean = false
    ): Int {
        if (running) return 0
        val app = context.applicationContext
        val key = ApiPreferences(app).statpalApiKey.trim()
        if (key.isEmpty() || ApiUsageStats.overBudget(app)) return 0

        running = true
        try {
            return withContext(Dispatchers.IO) { refresh(app, leagueIds, maxCalls, force, withCounts) }
        } finally {
            running = false
        }
    }

    private suspend fun refresh(app: Context, leagueIds: List<String>, maxCalls: Int, force: Boolean, withCounts: Boolean): Int {
        TeamStatsStore.ensureLoaded(app)
        val stored = TeamStatsStore.load(app).associateBy { it.leagueId }.toMutableMap()
        val now = System.currentTimeMillis()
        val dates = (1..BACKFILL_DAYS).map { dateString(it) }

        val prefs = ApiPreferences(app)
        val repo = MatchDetailsRepository { prefs.statpalApiKey }
        val infos = ArrayList<String>()
        var calls = 0
        var gained = 0
        var changed = false

        for (leagueId in leagueIds.filter { it.isNotBlank() }.distinct()) {
            if (calls >= maxCalls || ApiUsageStats.overBudget(app)) break
            val state = stored[leagueId] ?: LeagueStatRecords(leagueId, emptyList(), 0L)
            if (state.unavailable && !force && now - state.updatedAt < UNAVAILABLE_TTL_MS) continue
            if (leagueId in failedThisSession && !force) continue

            val done = state.doneDates.orEmpty().toMutableSet()
            var todo = dates.filter { it !in done }.take(DATES_PER_LEAGUE_RUN)
            if (todo.isEmpty() && force) todo = dates.take(2)
            val counted = state.countDates.orEmpty().toMutableSet()
            if (withCounts) {
                // Előbb azok a napok, amelyeken biztosan volt meccs
                val played = state.records.mapNotNull { it.playedOn }.toSet()
                todo = dates.filter { it !in counted }.sortedBy { d -> if (d.split(".").reversed().joinToString("") in played) 0 else if (d !in done) 1 else 2 }
                    .filter { d -> d !in done || d.split(".").reversed().joinToString("") in played }.take(10)
            }
            if (todo.isEmpty()) continue

            val merged = LinkedHashMap<String, MatchStatRecord>()
            state.records.forEach { merged[it.matchId] = it }
            var okCalls = 0
            var notFound = 0
            var gainedHere = false

            // Első találkozás a bajnoksággal: egy dátum nélküli próba. A részletes statisztika csak egyes
            // bajnokságokhoz érhető el; ha a próba 404, a bajnokságot egyetlen hívással kihagyjuk.
            if (state.updatedAt == 0L && state.records.isEmpty()) {
                calls++
                val probe = try {
                    ApiCallBreakdown.tag("Szöglet- és lapadatok") { repo.fetchLeagueStatRecords(leagueId, null) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("TeamStatsService", e)
                    null
                }
                infos += "ma " + repo.lastStatRecordInfo
                if (probe == null) {
                    val code = repo.lastStatRecordHttp
                    if (code == 404 || code == 403 || code == 400) {
                        stored[leagueId] = LeagueStatRecords(leagueId, emptyList(), now, emptyList(), true)
                        changed = true
                    } else {
                        failedThisSession += leagueId
                    }
                    delay(250)
                    continue
                }
                // A gólok és lapok listája csak a szelvényekhez kell (SlipFacts), a tárolt rekordot nem növeljük vele
                probe.forEach { merged[it.matchId] = slim(it) }
                if (probe.isNotEmpty()) gainedHere = true
                delay(250)
            }

            for (d in todo) {
                if (calls >= maxCalls || ApiUsageStats.overBudget(app)) break
                calls++
                val fresh = try {
                    ApiCallBreakdown.tag("Szöglet- és lapadatok") { repo.fetchLeagueStatRecords(leagueId, d) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("TeamStatsService", e)
                    null
                }
                infos += "$d " + repo.lastStatRecordInfo
                val http = repo.lastStatRecordHttp
                if (fresh != null) {
                    okCalls++
                    done += d
                    counted += d
                    if (fresh.isNotEmpty()) gainedHere = true
                    fresh.forEach { merged[it.matchId] = slim(it) }
                } else if (http == 404) {
                    // Vagy nincs aznap meccs, vagy a bajnokságnak nincs statisztikája: a napot késznek vesszük
                    notFound++
                    done += d
                    counted += d
                } else {
                    failedThisSession += leagueId
                    break
                }
                delay(250)
            }

            val unavailable = okCalls == 0 && notFound >= 3 && merged.isEmpty()
            stored[leagueId] = LeagueStatRecords(
                leagueId = leagueId,
                records = merged.values.toList().takeLast(MAX_RECORDS_PER_LEAGUE),
                updatedAt = now,
                doneDates = if (unavailable) emptyList() else done.toList(),
                unavailable = unavailable,
                countDates = counted.toList()
            )
            changed = true
            if (gainedHere) gained++
        }

        lastInfo = infos.takeLast(6).joinToString(" | ")
        recentInfo = infos.takeLast(6)
        if (changed) {
            TeamStatsStore.save(app, stored.values)
            TeamStatPriors.set(stored.values)
        }
        return gained
    }

    /** Csak a csapatátlagokhoz kellő számok maradnak: a gólok és lapok listája a szelvény lezárásához kell, itt csak a helyet foglalná. */
    private fun slim(r: MatchStatRecord): MatchStatRecord = r.copy(
        facts = r.facts?.counts?.filterKeys { it in KEEP }?.takeIf { it.isNotEmpty() }?.let { com.example.tippscores.domain.MatchFacts(counts = it) }
    )
    private val KEEP = setOf("Les", "Szabálytalanság", "Kaput eltaláló lövés")

    /** Az összes tárolt bajnokság azonosítója. */
    fun storedIds(context: Context): List<String> = TeamStatsStore.load(context).map { it.leagueId }

    fun summary(): List<com.example.tippscores.domain.TeamStatIndex> =
        TeamStatPriors.all().sortedByDescending { maxOf(it.cornerMatches, it.cardMatches) }
}
