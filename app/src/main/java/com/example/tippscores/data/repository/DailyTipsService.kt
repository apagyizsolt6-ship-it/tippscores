package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.AdvisorLogStore
import com.example.tippscores.data.local.DailyTipLogStore
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.AdvisorStats
import com.example.tippscores.domain.DailyTipsEngine
import com.example.tippscores.domain.DtLevel
import com.example.tippscores.domain.DtResult

/**
 * A Napi tippek összerakása az alkalmazásban tárolt adatokból: az Esélyes motor tippjei, a mért szorzók
 * (szorzónapló), a ma már megjelent tippek (stabil lista) és a piaconként mért megbízhatóság.
 * A fül és a háttér-értesítő ugyanezt használja, így mindkettő ugyanazt a listát látja.
 */
object DailyTipsService {

    fun compute(
        context: Context,
        picks: List<AdvisorPick>,
        upcomingIds: Set<String>,
        level: DtLevel
    ): DtResult {
        val app = context.applicationContext
        val history = try {
            OddsHistoryStore.all(app)
        } catch (_: Exception) {
            emptyMap()
        }
        val oddOf: (AdvisorPick) -> Double? = { p ->
            val market = p.slipMarket
            val outcome = p.slipOutcome
            if (market == null || outcome == null) null else {
                val key = OddsHistoryStore.key(market, outcome)
                history[p.matchId].orEmpty().asReversed()
                    .firstNotNullOfOrNull { it.odds[key] }
                    ?.takeIf { it > 1.0 }
            }
        }
        val kept = try {
            DailyTipLogStore(app).keptToday(level)
        } catch (_: Exception) {
            emptySet()
        }
        val factors = try {
            AdvisorStats.groupFactors(AdvisorLogStore(app).all())
        } catch (_: Exception) {
            emptyMap()
        }
        return DailyTipsEngine.build(
            picks = picks,
            level = level,
            upcomingIds = upcomingIds,
            oddOf = oddOf,
            kept = kept,
            groupFactor = { g -> factors[g.key] ?: 1.0 }
        )
    }
}
