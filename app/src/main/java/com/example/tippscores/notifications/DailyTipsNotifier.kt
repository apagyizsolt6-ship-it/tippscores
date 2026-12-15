package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.DailyTipLogStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.remote.StatpalMatchItem
import com.example.tippscores.data.repository.AdvisorService
import com.example.tippscores.data.repository.DailyOddsRefresher
import com.example.tippscores.data.repository.DailyTipsService
import com.example.tippscores.domain.DtLevel
import com.example.tippscores.domain.DtLogged
import com.example.tippscores.domain.DtTip
import com.example.tippscores.domain.ListFilter
import kotlinx.coroutines.CancellationException
import java.util.Calendar
import java.util.Locale

/**
 * A Napi tippek értesítései, a fülön kiválasztott szinten (alapból kikapcsolt):
 * - új tippek: napközben (9 és 21 óra között), legfeljebb másfél óránként ellenőriz, csak a még nem látott
 *   tippekről jelez, egyszerre legfeljebb 3-at ír ki; közben a jelöltek szorzóit is méri;
 * - eredmények: ha a nyitott tippek meccsei véget értek, egy összesítőben jelzi, mi jött be és mi nem.
 */
object DailyTipsNotifier {

    private const val NOTIFICATION_ID = 9850
    private const val RESULT_NOTIFICATION_ID = 9851
    private const val FROM_HOUR = 9
    private const val UNTIL_HOUR = 21
    private const val MIN_GAP_MS = 90L * 60 * 1000
    private const val RESULT_GAP_MS = 25L * 60 * 1000
    private const val DAILY_LIST_GAP_MS = 60L * 60 * 1000
    private const val MAX_LINES = 3
    private const val MAX_RESULT_LINES = 5
    private const val BACKGROUND_LEAGUES = 6
    private val FINISHED = setOf("FT", "AET", "PEN", "AP", "FINISHED")

    suspend fun run(context: Context) {
        val app = context.applicationContext
        val prefs = ApiPreferences(app)
        if (!prefs.dailyTipsNotify) return
        val key = prefs.statpalApiKey.trim()
        if (key.isEmpty() || ApiUsageStats.overBudget(app)) return

        try {
            notifyResults(app, prefs, key)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("DailyTipsNotifier", e)
        }
        notifyNewTips(app, prefs, key)
    }

    private suspend fun notifyNewTips(app: Context, prefs: ApiPreferences, key: String) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour < FROM_HOUR || hour >= UNTIL_HOUR) return
        val now = System.currentTimeMillis()
        if (now - prefs.lastDailyTipsRun < MIN_GAP_MS) return
        prefs.lastDailyTipsRun = now

        val matches = ValueTipNotifier.loadTodayUpcoming(key)
        if (matches.isEmpty()) return

        val result = try {
            AdvisorService.run(app, matches, maxLeagues = 10)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("DailyTipsNotifier", e)
            return
        }

        val level = DtLevel.of(prefs.dailyTipsLevel)
        val upcomingIds = matches.filter { ListFilter.isUpcoming(it) }.map { it.id }.toSet()

        // Előbb a szorzók mérése: ettől több tipp kap mért szorzót, és a zárószorzó-követés is frissül
        try {
            DailyOddsRefresher.run(app, result.picks, upcomingIds, BACKGROUND_LEAGUES)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("DailyTipsNotifier", e)
        }

        val store = DailyTipLogStore(app)
        try {
            store.updateClosing(upcomingIds, { id, k -> DailyTipsService.latestOdd(app, id, k) })
        } catch (e: Exception) {
            AppLog.warn("DailyTipsNotifier", e)
        }

        val computed = DailyTipsService.compute(app, result.picks, upcomingIds, level)
        if (computed.tips.isEmpty()) return

        val fresh = try {
            store.logShown(level, computed.tips, now) { DailyTipsService.oddKey(it) }
        } catch (e: Exception) {
            AppLog.warn("DailyTipsNotifier", e)
            return
        }
        if (fresh.isEmpty()) return

        // Az értékes tippek előre, azon belül a lista sorrendje
        val shown = fresh.sortedByDescending { it.valued }.take(MAX_LINES)
        val title = if (fresh.size == 1) "${level.icon} Új napi tipp (${level.label})" else "${level.icon} ${fresh.size} új napi tipp (${level.label})"
        val text = shown.joinToString("\n") { "• " + line(it) } +
            (if (fresh.size > shown.size) "\n… és ${fresh.size - shown.size} további a fülön" else "")
        NotificationHelper.showReminderNotification(app, NOTIFICATION_ID, title, text)
    }

    private fun line(t: DtTip): String {
        val p = t.pick
        val prob = String.format(Locale.US, "%.0f%%", p.prob * 100)
        val odd = t.odd?.let { " @ " + String.format(Locale.US, "%.2f", it) }.orEmpty()
        return "${p.home} – ${p.away}: ${p.label} ($prob$odd)"
    }

    private data class Score(val home: Int, val away: Int)

    /** Lezárt meccsek eredménye alapján kiértékeli a nyitott tippeket, és összesítőben értesít. */
    private suspend fun notifyResults(app: Context, prefs: ApiPreferences, key: String) {
        val store = DailyTipLogStore(app)
        val level = DtLevel.of(prefs.dailyTipsLevel)
        val now = System.currentTimeMillis()
        val open = store.all().filter { !it.isSettled && now - it.createdAt < 36L * 60 * 60 * 1000 }
        if (open.isEmpty()) return

        val state = app.getSharedPreferences(DailyTipLogStore.PREFS, Context.MODE_PRIVATE)
        if (now - state.getLong("last_result_check", 0L) < RESULT_GAP_MS) return
        state.edit().putLong("last_result_check", now).apply()

        val wanted = open.map { it.matchId }.toSet()
        val finished = HashMap<String, Score>()

        fun absorb(items: List<StatpalMatchItem>) {
            items.forEach { m ->
                val id = m.mainId?.takeIf { it.isNotBlank() } ?: return@forEach
                if (id !in wanted) return@forEach
                val status = m.status?.trim()?.uppercase().orEmpty()
                if (status !in FINISHED) return@forEach
                val h = m.home?.goals?.toIntOrNull() ?: return@forEach
                val a = m.away?.goals?.toIntOrNull() ?: return@forEach
                finished[id] = Score(h, a)
            }
        }

        val live = NetworkModule.statpalApi.getLiveMatches(key)
        absorb(live.data?.leagues.orEmpty().flatMap { it.matches.orEmpty() })

        // A már lejátszott meccsek a napi listából derülnek ki (óránként legfeljebb egyszer kérjük le)
        if (wanted.any { it !in finished } && now - state.getLong("last_result_daily", 0L) >= DAILY_LIST_GAP_MS) {
            state.edit().putLong("last_result_daily", now).apply()
            for (offset in intArrayOf(0, -1)) {
                try {
                    val daily = NetworkModule.statpalApi.getDailyMatches(offset, key)
                    absorb(daily.data?.leagues.orEmpty().flatMap { it.matches.orEmpty() })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("DailyTipsNotifier", e)
                }
                if (wanted.all { it in finished }) break
            }
        }
        if (finished.isEmpty()) return

        val finishedMatches = finished.map { (id, sc) ->
            Match(
                id = id,
                leagueName = "",
                leagueCountry = "",
                homeTeam = "",
                homeTeamLogo = "",
                awayTeam = "",
                awayTeamLogo = "",
                homeScore = sc.home,
                awayScore = sc.away,
                status = "Vége",
                isLive = false,
                tipPrediction = null,
                tipConfidence = null
            )
        }
        val newly: List<DtLogged> = store.settleNew(finishedMatches).filter { it.level == level.name }
        if (newly.isEmpty()) return

        val won = newly.count { it.result == true }
        val lost = newly.size - won
        val title = "${level.icon} Napi tippek: " + listOfNotNull(
            if (won > 0) "$won bejött" else null,
            if (lost > 0) "$lost elbukott" else null
        ).joinToString(", ")
        val lines = newly.sortedByDescending { it.result == true }.take(MAX_RESULT_LINES).joinToString("\n") { e ->
            (if (e.result == true) "✅ " else "❌ ") + "${e.home} – ${e.away}: ${e.label}" +
                (if (e.odd > 1.0) " @ " + String.format(Locale.US, "%.2f", e.odd) else "")
        } + (if (newly.size > MAX_RESULT_LINES) "\n… és ${newly.size - MAX_RESULT_LINES} további" else "")
        NotificationHelper.showReminderNotification(app, RESULT_NOTIFICATION_ID, title, lines)
    }
}
