package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.OddsAlertStore
import com.example.tippscores.data.repository.PreviewRepository
import kotlinx.coroutines.CancellationException

/**
 * A szorzóriasztások háttérellenőrzése (a 15 percenkénti GoalCheckWorker hívja).
 * Ha egy kimenetel legjobb szorzója átlépte a határt, helyi értesítést küld,
 * és a riasztást törli (egyszer szól).
 */
object OddsAlertChecker {

    private const val MAX_AGE_MS = 5L * 24 * 60 * 60 * 1000
    private const val NOTIFICATION_BASE = 9000

    /** Biztosítja, hogy a 15 percenkénti háttérfeladat fusson (ugyanaz, mint a gólértesítésé). */
    fun ensureScheduled(context: Context) {
        val request = PeriodicWorkRequestBuilder<GoalCheckWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            "goal_check",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    suspend fun run(context: Context) {
        val appContext = context.applicationContext
        val store = OddsAlertStore(appContext)
        store.purgeOlderThan(MAX_AGE_MS)

        val alerts = store.all()
        if (alerts.isEmpty()) return

        val prefs = ApiPreferences(appContext)
        if (prefs.statpalApiKey.trim().isEmpty()) return

        // Egy repository a futásra: a bajnokság szorzói így csak egyszer töltődnek le.
        val repository = PreviewRepository { prefs.statpalApiKey }

        alerts.groupBy { it.matchId }.forEach { (matchId, matchAlerts) ->
            try {
                val first = matchAlerts.first()
                val odds = repository.fetchPrematchOdds(matchId, first.leagueId) ?: return@forEach

                // Ha a meccs már elkezdődött, a meccs előtti szorzó nem érvényes: a riasztás megszűnik.
                if (odds.isLive) {
                    matchAlerts.forEach { store.remove(it.id) }
                    return@forEach
                }

                val outcomes = odds.markets.flatMap { it.outcomes }

                matchAlerts.forEach { alert ->
                    val outcome = outcomes.firstOrNull { it.label == alert.outcomeLabel }
                        ?: return@forEach

                    val current = outcome.best
                    val reached =
                        if (alert.above) current >= alert.threshold else current <= alert.threshold

                    if (reached) {
                        val direction = if (alert.above) "elérte" else "leesett"
                        NotificationHelper.showReminderNotification(
                            context = appContext,
                            notificationId = NOTIFICATION_BASE + (alert.id.hashCode() and 0xFFF),
                            title = "📈 Szorzóriasztás: ${alert.homeTeam} – ${alert.awayTeam}",
                            text = "${alert.outcomeLabel}: a legjobb szorzó $direction " +
                                "a ${format(alert.threshold)} határt (most ${format(current)}" +
                                (outcome.bestBookmaker?.let { ", $it" } ?: "") + ")."
                        )
                        store.remove(alert.id)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("OddsAlertChecker", e)
                // Egy meccs hibája nem akaszthatja meg a többit.
            }
        }
    }

    private fun format(value: Double): String =
        String.format(java.util.Locale.US, "%.2f", value)
}
