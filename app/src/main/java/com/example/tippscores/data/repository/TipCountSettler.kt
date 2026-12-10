package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.TeamStatsStore
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.MatchStatRecord
import com.example.tippscores.domain.TeamStatPriors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * A lejátszott meccsek tényleges szöglet-/lapszámát beírja a naplózott értékes tippekbe,
 * így a szöglet- és lap tippek is bekerülnek a Riport visszamérésébe és a tanulásba.
 * Előbb a letöltött bajnoki statisztikából keres, és csak ha ott nincs, kér le (körönként legfeljebb 6 meccset).
 */
object TipCountSettler {

    private const val MAX_FETCH = 6

    /** @return a lezárt (szöglet-/lapszámot kapott) meccsek száma */
    suspend fun run(context: Context): Int {
        val app = context.applicationContext
        val store = ValueTipLogStore(app)
        val pending = store.pendingCounts()
        if (pending.isEmpty()) return 0

        try {
            TeamStatsStore.ensureLoaded(app)
        } catch (_: Exception) {
        }

        var settled = 0
        var fetches = 0
        val repo by lazy {
            val prefs = ApiPreferences(app)
            MatchDetailsRepository { prefs.statpalApiKey }
        }

        for ((matchId, entries) in pending.groupBy { it.matchId }) {
            val needCards = entries.any { BetMarkets.isCardMarket(it.market) }
            val needCorners = entries.any { !BetMarkets.isCardMarket(it.market) }

            fun complete(r: MatchStatRecord?): Boolean =
                r != null && (!needCards || (r.homeCards != null && r.awayCards != null)) &&
                    (!needCorners || (r.homeCorners != null && r.awayCorners != null))

            var rec: MatchStatRecord? = TeamStatPriors.recordFor(matchId)?.takeIf { complete(it) }

            if (rec == null) {
                val leagueId = entries.firstNotNullOfOrNull { it.leagueId }
                if (leagueId.isNullOrBlank() || fetches >= MAX_FETCH) continue
                if (ApiPreferences(app).statpalApiKey.isBlank() || ApiUsageStats.overBudget(app)) continue
                fetches++
                rec = try {
                    withContext(Dispatchers.IO) {
                        ApiCallBreakdown.tag("Szöglet-/lapszám a lezárt tippekhez") {
                            repo.fetchLiveStatRecord(leagueId, matchId)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("TipCountSettler", e)
                    null
                }?.takeIf { complete(it) }
                delay(200)
            }

            if (rec != null && store.applyCounts(matchId, rec)) settled++
        }
        return settled
    }
}
