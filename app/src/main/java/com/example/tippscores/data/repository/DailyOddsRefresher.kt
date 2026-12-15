package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.domain.AdvisorPick
import kotlinx.coroutines.CancellationException

/**
 * A Napi tippek szorzómérése: a nap legjobb jelöltjeinek meccseire (bajnokságonként egy kéréssel) friss, teljes
 * piaclistát kér (1X2, gólok, mindkét csapat gól, kétesély), és beírja a szorzónaplóba. Ettől több tipp kap mért
 * szorzót, és a kezdéshez közeli mérésekből készül a zárószorzó-követés.
 * A kérések száma korlátos: kérésenként legfeljebb [maxLeagues] bajnokság, és a fél órán belül mért meccs kimarad.
 */
object DailyOddsRefresher {

    private const val FRESH_MS = 30L * 60 * 1000
    private const val DEFAULT_MAX_LEAGUES = 8
    private const val MIN_CANDIDATE_PROB = 0.40

    private var repo: PreviewRepository? = null
    private var repoKey: String = ""

    private fun repository(key: String): PreviewRepository {
        val cached = repo
        if (cached != null && repoKey == key) return cached
        // Egyetlen példány: a bajnokság szorzóinak 30 perces gyorsítótára így megmarad a meccsek között
        val created = PreviewRepository { key }
        repo = created
        repoKey = key
        return created
    }

    /** @return a most mért meccsek száma */
    suspend fun run(
        context: Context,
        picks: List<AdvisorPick>,
        upcomingIds: Set<String>,
        maxLeagues: Int = DEFAULT_MAX_LEAGUES
    ): Int {
        val app = context.applicationContext
        val key = ApiPreferences(app).statpalApiKey.trim()
        if (key.isEmpty() || ApiUsageStats.overBudget(app)) return 0

        val now = System.currentTimeMillis()
        val history = try {
            OddsHistoryStore.all(app)
        } catch (_: Exception) {
            emptyMap()
        }

        // Meccsenként a legjobb esély; csak értelmes jelölt, még nem kezdődött, nincs friss mérése
        val best = LinkedHashMap<String, AdvisorPick>()
        picks.filter { it.matchId in upcomingIds && it.prob >= MIN_CANDIDATE_PROB && !it.leagueId.isNullOrBlank() }
            .sortedByDescending { it.prob }
            .forEach { p -> if (!best.containsKey(p.matchId)) best[p.matchId] = p }
        val due = best.values.filter { p ->
            val last = history[p.matchId].orEmpty().lastOrNull()
            last == null || now - last.at >= FRESH_MS
        }
        if (due.isEmpty()) return 0

        // Bajnokságonként csoportosítva (a legjobb jelölt sorrendjében): egy liga egy kérés
        val byLeague = LinkedHashMap<String, MutableList<AdvisorPick>>()
        due.forEach { p -> byLeague.getOrPut(p.leagueId.orEmpty()) { mutableListOf() } += p }

        val repository = repository(key)
        val recorded = ArrayList<Pair<String, OddsInfo>>()
        ApiCallBreakdown.tag("Napi tippek szorzómérése") {
            for ((leagueId, list) in byLeague.entries.take(maxLeagues)) {
                for (p in list) {
                    try {
                        val odds = repository.fetchPrematchOdds(p.matchId, leagueId, p.home, p.away)
                        if (odds != null) recorded += p.matchId to odds
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLog.warn("DailyOddsRefresher", e)
                    }
                }
            }
        }
        if (recorded.isNotEmpty()) {
            try {
                OddsHistoryStore.recordAll(app, recorded)
            } catch (e: Exception) {
                AppLog.warn("DailyOddsRefresher", e)
            }
        }
        return recorded.size
    }
}
