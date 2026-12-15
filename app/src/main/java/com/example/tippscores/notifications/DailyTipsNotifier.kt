package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.DailyTipLogStore
import com.example.tippscores.data.repository.AdvisorService
import com.example.tippscores.data.repository.DailyTipsService
import com.example.tippscores.domain.DtLevel
import com.example.tippscores.domain.DtTip
import com.example.tippscores.domain.ListFilter
import kotlinx.coroutines.CancellationException
import java.util.Calendar
import java.util.Locale

/**
 * Értesítés a Napi tippek új tippjeiről, a fülön kiválasztott szinten. Napközben (9 és 21 óra között)
 * legfeljebb másfél óránként ellenőriz, csak a még nem látott tippekről jelez (a fülön már megjelent
 * tipp nem számít újnak), és egyszerre legfeljebb 3-at ír ki. Alapból kikapcsolt.
 */
object DailyTipsNotifier {

    private const val NOTIFICATION_ID = 9850
    private const val FROM_HOUR = 9
    private const val UNTIL_HOUR = 21
    private const val MIN_GAP_MS = 90L * 60 * 1000
    private const val MAX_LINES = 3

    suspend fun run(context: Context) {
        val app = context.applicationContext
        val prefs = ApiPreferences(app)
        if (!prefs.dailyTipsNotify) return
        val key = prefs.statpalApiKey.trim()
        if (key.isEmpty() || ApiUsageStats.overBudget(app)) return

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
        val computed = DailyTipsService.compute(app, result.picks, upcomingIds, level)
        if (computed.tips.isEmpty()) return

        val fresh = try {
            DailyTipLogStore(app).logShown(level, computed.tips, now)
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
}
