package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.PinnedMatchStore
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TeamStatsStore
import com.example.tippscores.data.repository.LiveCountsService
import com.example.tippscores.domain.CountEngine
import com.example.tippscores.domain.LiveChance
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.MatchStatRecord
import com.example.tippscores.domain.MoreMarkets
import com.example.tippscores.domain.RefereeCache
import com.example.tippscores.domain.RefereeFactor
import com.example.tippscores.domain.TeamStatPriors
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Egy élő tempó-jelzés (a Mai tippek „Élőben” fülének és az értesítésnek). */
class PaceSignal(
    val matchId: String, val home: String, val away: String, val kind: MoreMarkets.Kind,
    val pace: LiveChance.Pace, val at: Long
) {
    val label: String get() = "${kind.total} ${line(pace.line)} felett"
    companion object {
        fun line(v: Double): String = String.format(Locale.US, "%.1f", v).replace('.', ',')
    }
}

/** Az utóbbi élő jelzések, memóriában (legfeljebb 2 órásak). */
object LivePaceStore {
    private val map = ConcurrentHashMap<String, PaceSignal>()
    fun put(s: PaceSignal) {
        map[s.matchId + "|" + s.kind.name] = s
    }
    fun recent(now: Long = System.currentTimeMillis()): List<PaceSignal> {
        map.entries.removeAll { now - it.value.at > 2 * 3_600_000L }
        return map.values.sortedByDescending { it.at }
    }
}

/**
 * Élő tempó-jelzés: a követett élő meccseken (kitűzött, kedvenc, vagy nyitott szelvényen lévő) a szabálytalanság, szöglet,
 * les és lap tempóját nézi. Ha a meccs előtti szokásos vonal „felett” esélye a tempó szerint legalább 80%, és még nem jött
 * be, egyszer szól, a valós szorzóval (ettől feljebb éri meg élőben).
 */
object LivePaceAlerts {

    private const val PREFS = "tippscores_live_pace"
    private const val MAX_PER_DAY = 8
    private val KINDS = listOf(MoreMarkets.Kind.FOUL, MoreMarkets.Kind.CORNER, MoreMarkets.Kind.OFFSIDE, MoreMarkets.Kind.CARD)

    /** A darabszám egy élő rekordból. */
    fun now(kind: MoreMarkets.Kind, rec: MatchStatRecord): Int? = CountEngine.totals(kind, listOf(rec)).firstOrNull()

    /** A jelzések kiszámolása egy élő meccsre (értesítés nélkül); a [LivePaceStore]-ba is beteszi. */
    fun signals(context: Context, id: String, leagueId: String?, home: String, away: String, minute: Int): List<PaceSignal> {
        try { TeamStatsStore.ensureLoaded(context.applicationContext) } catch (_: Exception) { }
        val idx = TeamStatPriors.get(leagueId) ?: return emptyList()
        val rec = LiveCountsCache.get(id) ?: return emptyList()
        val ref = RefereeCache.get(id)?.let { RefereeFactor.of(it, idx.league.records) }
        val out = ArrayList<PaceSignal>()
        for (kind in KINDS) {
            val pre = idx.expect(kind, home, away, null, null)?.let { RefereeFactor.adjust(it, kind, ref) } ?: continue
            if (pre.sample < 4) continue
            val v = now(kind, rec) ?: continue
            val disp = CountEngine.dispersion(kind, CountEngine.totals(kind, idx.league.records))
            val p = LiveChance.signal(v, minute, pre, kind, disp) ?: continue
            val s = PaceSignal(id, home, away, kind, p, System.currentTimeMillis())
            LivePaceStore.put(s)
            out += s
        }
        return out
    }

    suspend fun check(context: Context, live: List<LiveRef>) {
        try {
            val app = context.applicationContext
            val prefs = ApiPreferences(app)
            if (!prefs.livePaceNotify || live.isEmpty()) return
            val watched = HashSet<String>()
            try { PinnedMatchStore(app).all().forEach { watched.add(it.id) } } catch (_: Exception) { }
            watched.addAll(prefs.favoriteMatchIds)
            SlipStore(app).slips().filter { it.status == SlipStatus.OPEN }.forEach { s -> s.legs.forEach { watched.add(it.matchId) } }
            val targets = live.filter { it.id in watched && (it.minute ?: 0) >= LiveChance.MIN_MINUTE }.take(6)
            if (targets.isEmpty()) return
            LiveCountsService.refreshIds(app, targets.map { it.id to it.leagueId })

            val state = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val today = java.text.SimpleDateFormat("yyyyMMdd", Locale.US).format(java.util.Date())
            if (state.getString("day", "") != today) state.edit().clear().putString("day", today).apply()
            var count = state.getInt("count", 0)
            val editor = state.edit()
            for (t in targets) {
                for (s in signals(app, t.id, t.leagueId, t.home, t.away, t.minute ?: continue)) {
                    val key = "sent|${t.id}|${s.kind.name}"
                    if (state.getBoolean(key, false) || count >= MAX_PER_DAY) continue
                    editor.putBoolean(key, true)
                    count++
                    if (!AppForeground.inForeground) {
                        NotificationHelper.showGoalNotification(
                            context = app,
                            notificationId = ("pace|$key").hashCode() and 0x3FFFFFFF,
                            title = "📈 Élő jelzés: ${t.home} – ${t.away}",
                            text = "${s.pace.minute}' · már ${s.pace.now} ${s.kind.team.lowercase(Locale("hu"))}. A ${s.label} most " +
                                "${Math.round(s.pace.prob * 100)}% eséllyel jön be: ${String.format(Locale.US, "%.2f", s.pace.fair).replace('.', ',')} felett megéri.",
                            kind = EventKind.INFO
                        )
                    }
                }
            }
            editor.putInt("count", count).apply()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("LivePaceAlerts", e)
        }
    }
}
