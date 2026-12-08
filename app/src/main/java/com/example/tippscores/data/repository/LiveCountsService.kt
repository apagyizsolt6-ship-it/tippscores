package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.LiveCountsCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * A nyitott szelvényeken lévő, szögletre / lapra szóló tippek élő meccseinek számlálói. Csak azokat a meccseket
 * kéri le, ahol ilyen láb van és a meccs éppen megy; meccsenként legfeljebb percenként egyszer.
 */
object LiveCountsService {

    private const val TTL_MS = 55_000L
    private const val MAX_MATCHES = 6

    /** Az utolsó futás rövid összegzése a diagnosztikához. */
    @Volatile
    var lastInfo: String = ""
        private set

    /** @return a frissített meccsek száma */
    suspend fun refresh(context: Context, slips: List<Slip>, matches: List<Match>): Int {
        val app = context.applicationContext
        val prefs = ApiPreferences(app)
        if (prefs.statpalApiKey.trim().isEmpty() || ApiUsageStats.overBudget(app)) return 0

        val byId = matches.associateBy { it.id }
        val targets = slips.asSequence()
            .flatMap { it.legs.asSequence() }
            .filter { it.won == null && BetMarkets.needsStats(it.market, it.outcome) }
            .mapNotNull { byId[it.matchId] }
            .filter { it.isLive }
            .distinctBy { it.id }
            .filter { (LiveCountsCache.ageMs(it.id) ?: Long.MAX_VALUE) > TTL_MS }
            .take(MAX_MATCHES)
            .toList()
        if (targets.isEmpty()) return 0

        val repo = MatchDetailsRepository { prefs.statpalApiKey }
        var updated = 0
        for (m in targets) {
            if (ApiUsageStats.overBudget(app)) break
            val rec = try {
                withContext(Dispatchers.IO) {
                    ApiCallBreakdown.tag("Élő szöglet- és lapszám") { repo.fetchLiveStatRecord(m.leagueId, m.id) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("LiveCountsService", e)
                null
            }
            if (rec != null) {
                LiveCountsCache.put(m.id, rec)
                updated++
            }
            delay(200)
        }
        lastInfo = "$updated / ${targets.size} meccs frissítve"
        return updated
    }
}
