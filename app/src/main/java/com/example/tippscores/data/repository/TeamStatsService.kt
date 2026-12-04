package com.example.tippscores.data.repository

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

/**
 * A bajnokságok lejátszott meccseinek szöglet- és lapadata (leagues/{id}/matches/stats), csapatonként
 * összesítve. A tippajánló szöglet- és lappiacai ebből számolnak. Az újabb meccsek a korábbiakhoz adódnak.
 */
object TeamStatsService {

    private const val TTL_MS = 2L * 24 * 60 * 60 * 1000
    private const val MAX_RECORDS_PER_LEAGUE = 900

    @Volatile
    private var running = false

    /** Az utolsó letöltés összegzése (a kártyán látszik, hogy a válasz feldolgozható volt-e). */
    @Volatile
    var lastInfo: String = ""
        private set

    /** Az utolsó futás ligánkénti összegzései (legfeljebb 6). */
    @Volatile
    var recentInfo: List<String> = emptyList()
        private set

    /** Azok a bajnokságok, amelyeknél ebben a munkamenetben hálózati hiba volt (nem próbáljuk újra azonnal). */
    private val failedThisSession = HashSet<String>()

    val isRunning: Boolean get() = running

    /**
     * A hiányzó vagy 2 napnál régebbi bajnokságok frissítése, legfeljebb [maxLeagues] bajnokság hívásonként.
     * @return a frissített bajnokságok száma
     */
    suspend fun refreshIfDue(
        context: Context,
        leagueIds: List<String>,
        maxLeagues: Int = 3,
        force: Boolean = false
    ): Int {
        if (running) return 0
        val app = context.applicationContext
        val key = ApiPreferences(app).statpalApiKey.trim()
        if (key.isEmpty() || ApiUsageStats.overBudget(app)) return 0

        running = true
        try {
            return withContext(Dispatchers.IO) { refresh(app, leagueIds, maxLeagues, force) }
        } finally {
            running = false
        }
    }

    private suspend fun refresh(app: Context, leagueIds: List<String>, maxLeagues: Int, force: Boolean): Int {
        TeamStatsStore.ensureLoaded(app)
        val stored = TeamStatsStore.load(app).associateBy { it.leagueId }.toMutableMap()
        val now = System.currentTimeMillis()

        val due = leagueIds.filter { it.isNotBlank() }.distinct()
            .filter { force || (now - (stored[it]?.updatedAt ?: 0L) > TTL_MS && it !in failedThisSession) }
            .take(maxLeagues)
        if (due.isEmpty()) return 0

        val prefs = ApiPreferences(app)
        val repo = MatchDetailsRepository { prefs.statpalApiKey }
        var updated = 0
        val infos = ArrayList<String>()
        for (leagueId in due) {
            if (ApiUsageStats.overBudget(app)) break
            val fresh = try {
                ApiCallBreakdown.tag("Szöglet- és lapadatok") { repo.fetchLeagueStatRecords(leagueId) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            infos += repo.lastStatRecordInfo
            if (fresh == null) {
                val http = repo.lastStatRecordHttp
                if (http == 404 || http == 403 || http == 400) {
                    // Ehhez a bajnoksághoz nincs statisztika: üres bejegyzéssel jelöljük, hogy ne ezt kérjük újra és újra
                    stored[leagueId] = LeagueStatRecords(leagueId, stored[leagueId]?.records.orEmpty(), now)
                } else {
                    failedThisSession += leagueId
                }
                delay(300)
                continue
            }

            val merged = LinkedHashMap<String, MatchStatRecord>()
            stored[leagueId]?.records.orEmpty().forEach { merged[it.matchId] = it }
            fresh.forEach { merged[it.matchId] = it }
            val records = merged.values.toList().takeLast(MAX_RECORDS_PER_LEAGUE)
            stored[leagueId] = LeagueStatRecords(leagueId, records, now)
            if (fresh.isNotEmpty()) updated++
            delay(300)
        }

        lastInfo = infos.joinToString(" | ")
        recentInfo = infos.takeLast(6)
        TeamStatsStore.save(app, stored.values)
        TeamStatPriors.set(stored.values)
        return updated
    }

    /** Az összes tárolt bajnokság azonosítója. */
    fun storedIds(context: Context): List<String> = TeamStatsStore.load(context).map { it.leagueId }

    fun summary(): List<com.example.tippscores.domain.TeamStatIndex> =
        TeamStatPriors.all().sortedByDescending { maxOf(it.cornerMatches, it.cardMatches) }
}
