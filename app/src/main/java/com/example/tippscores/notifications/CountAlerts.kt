package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.repository.LiveCountsService
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.LiveCountsCache

/** Egy élő meccs a gólkövető lekérdezésből (a szelvény lábának meccs-azonosítójával egyezik). */
class LiveRef(val id: String, val leagueId: String?, val home: String, val away: String, val minute: Int? = null)

/**
 * Háttérben követi a nyitott szelvényeken lévő szögletre / lapra szóló tippeket, és értesít a mérföldköveknél:
 * „bejött” (a „több mint” vonalat átlépte), „elbukott” (a „kevesebb mint” vonalat átlépte) és „már csak 1 kell /
 * még 1 és elbukik”. Minden mérföldkőről meccsenként és tippenként csak egyszer jelez.
 */
object CountAlerts {

    private const val PREFS = "tippscores_count_alerts"
    private const val MAX_KEYS = 400

    suspend fun check(context: Context, live: List<LiveRef>) {
        try {
            val app = context.applicationContext
            if (!ApiPreferences(app).notifyCountMilestones || live.isEmpty()) return

            val slips = SlipStore(app).slips().filter { it.status == SlipStatus.OPEN && !it.isCashedOut }
            val legs = slips.flatMap { it.legs }.filter { it.won == null && BetMarkets.needsStats(it.market, it.outcome) }
            if (legs.isEmpty()) return

            // A láb meccse a hírfolyamban: azonosító + csapatnév (a StatPal azonosítója néha több meccsé is)
            val byFeed = live.groupBy { com.example.tippscores.domain.MatchIds.feedId(it.id) }
            fun refOf(leg: com.example.tippscores.data.local.SlipLeg): LiveRef? =
                byFeed[com.example.tippscores.domain.MatchIds.feedId(leg.matchId)].orEmpty()
                    .firstOrNull { NotifyScope.sameTeams(leg.homeTeam, leg.awayTeam, it.home, it.away) }
            val targets = legs.mapNotNull { refOf(it) }.distinctBy { it.id }.map { it.id to it.leagueId }
            if (targets.isEmpty()) return
            LiveCountsService.refreshIds(app, targets)

            val state = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (state.all.size > MAX_KEYS) state.edit().clear().apply()
            val editor = state.edit()
            var changed = false

            for (leg in legs.distinctBy { it.matchId + "|" + it.market + "|" + it.outcome }) {
                val ref = refOf(leg) ?: continue
                val rec = LiveCountsCache.get(ref.id) ?: LiveCountsCache.get(leg.matchId) ?: continue
                val partList = when {
                    BetMarkets.isCountMarket(leg.market) -> listOf(BetMarkets.countMarketPart(leg.market, leg.outcome))
                    else -> BetMarkets.parts(leg.outcome)
                }
                for (part in partList) {
                    val (over, line) = BetMarkets.countOverLine(part) ?: continue
                    val v = BetMarkets.countValue(part, rec) ?: continue
                    val isCorner = part.contains("szöglet", ignoreCase = true) || part.startsWith(BetMarkets.CORNER)
                    val kind = com.example.tippscores.domain.MoreMarkets.line(part)?.kind
                    val isCard = kind == null && !isCorner || kind == com.example.tippscores.domain.MoreMarkets.Kind.CARD
                    val what = if (isCard) "lap" else kind?.team ?: "szöglet"
                    val icon = if (isCorner) "📐" else if (isCard) "🟨" else "📊"
                    val unit = if (isCard) " pont" else ""

                    val status = when {
                        over && v > line -> "won"
                        !over && v > line -> "lost"
                        v.toDouble() == line - 0.5 -> "near"
                        else -> null
                    } ?: continue

                    val key = leg.matchId + "|" + part
                    if (state.getString(key, null) == status) continue
                    // „won” / „lost” után nincs több jelzés; „near” csak egyszer
                    val prev = state.getString(key, null)
                    if (prev == "won" || prev == "lost") continue
                    editor.putString(key, status)
                    changed = true

                    val match = "${ref.home} – ${ref.away}"
                    val partText = BetMarkets.describePart(part, ref.home, ref.away)
                    val (title, text) = when {
                        status == "won" -> "$icon Bejött a $what tipped" to "$match\n✓ $partText ($v$unit)"
                        status == "lost" -> "❌ Elbukott a $what tipped" to "$match\n✗ $partText (már $v$unit)"
                        over -> "$icon Már csak 1 $what kell" to "$match\n$partText – jelenleg $v$unit"
                        else -> "⚠ Még 1 $what, és elbukik" to "$match\n$partText – jelenleg $v$unit"
                    }
                    if (!AppForeground.inForeground) {
                        NotificationHelper.showGoalNotification(
                            context = app,
                            notificationId = ("cnt|$key").hashCode() and 0x3FFFFFFF,
                            title = title,
                            text = text,
                            kind = EventKind.INFO
                        )
                    }
                }
            }
            if (changed) editor.apply()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("CountAlerts", e)
        }
    }
}
