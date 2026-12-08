package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.AdvisorLogStore
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.repository.AdvisorService
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.TipAdvisor
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Reggeli értesítés az Esélyes tippekről: naponta egyszer (8 és 11 óra között), a nap legerősebb,
 * kalibrált esélyű tippjeivel. Alapból kikapcsolt; a napi API-keretet figyeli, és a tippeket
 * a „saját mérés” naplójába is rögzíti.
 */
object AdvisorMorningNotifier {

    const val NOTIFICATION_ID = 9840
    private const val FROM_HOUR = 8
    private const val UNTIL_HOUR = 11

    suspend fun run(context: Context) {
        val app = context.applicationContext
        val prefs = ApiPreferences(app)
        if (!prefs.advisorMorningNotify) return
        val key = prefs.statpalApiKey.trim()
        if (key.isEmpty() || ApiUsageStats.overBudget(app)) return

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour < FROM_HOUR || hour > UNTIL_HOUR) return

        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (prefs.lastAdvisorNotifyDay == today) return

        val matches = ValueTipNotifier.loadTodayUpcoming(key)
        if (matches.isEmpty()) return

        val result = try {
            AdvisorService.run(app, matches, maxLeagues = 10)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("AdvisorMorningNotifier", e)
            return
        }

        try {
            val logStore = AdvisorLogStore(app)
            logStore.logNew(result.picks)
            logStore.logBoardFrom(result.picks)
        } catch (e: Exception) {
            AppLog.warn("AdvisorMorningNotifier", e)
        }

        val top = TipAdvisor.top(result.picks, limit = 3)
        if (top.isEmpty()) {
            // Ha reggelre nincs elég erős tipp, a nap hátralevő részére nem próbáljuk újra
            if (hour >= UNTIL_HOUR) prefs.lastAdvisorNotifyDay = today
            return
        }

        val lines = top.withIndex().joinToString("\n") { (i, p) -> "${i + 1}. ${line(p)}" }
        val combo = TipAdvisor.safeCombo(result.picks)
        val extra = if (combo != null) {
            "\n🛡️ Biztonságos hármas: " + pct(combo.prob) + " együtt"
        } else {
            ""
        }

        NotificationHelper.showReminderNotification(
            context = app,
            notificationId = NOTIFICATION_ID,
            title = "🎯 A nap legerősebb tippjei",
            text = lines + extra
        )
        prefs.lastAdvisorNotifyDay = today
    }

    private fun line(p: AdvisorPick): String =
        "${p.home} – ${p.away}: ${p.label} (" + pct(p.prob) + ")"

    private fun pct(v: Double): String = String.format(Locale.US, "%.0f%%", v * 100.0)
}
