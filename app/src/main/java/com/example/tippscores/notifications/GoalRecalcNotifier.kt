package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.LeagueBlocklist
import com.example.tippscores.data.repository.PreviewRepository
import com.example.tippscores.data.repository.StandingsRepository
import com.example.tippscores.domain.LiveModel
import com.example.tippscores.domain.MatchPredictor
import com.example.tippscores.domain.PredictionInput
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Gól után újraszámolt élő esélyek: ha egy követett meccsen gól esik, lekéri az élő szorzókat,
 * és egy értesítésben megmutatja a frissített 1X2 esélyeket és a legjobb értékű szorzót.
 * Szigorú napi korlát, API-keret-ellenőrzés és bajnokság-tiltólista védi a keretet.
 */
object GoalRecalcNotifier {

    const val NOTIFICATION_BASE = 9850

    private const val MAX_PER_DAY = 8
    private const val MIN_EDGE = 0.05
    private const val STATE = "tippscores_goal_recalc"

    suspend fun afterGoal(
        context: Context,
        leagueId: String?,
        matchId: String?,
        homeName: String,
        awayName: String,
        homeTeamId: String?,
        awayTeamId: String?
    ) {
        val app = context.applicationContext
        val prefs = ApiPreferences(app)
        if (!prefs.goalRecalcNotify) return
        if (matchId.isNullOrBlank() || leagueId.isNullOrBlank()) return
        com.example.tippscores.data.local.SeasonHistoryStore.ensureLoaded(app)
        if (prefs.statpalApiKey.trim().isEmpty() || ApiUsageStats.overBudget(app)) return
        if (LeagueBlocklist.isBlocked(app, leagueId)) return

        val state = app.getSharedPreferences(STATE, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (state.getString("day", "") != today) {
            state.edit().putString("day", today).putInt("count", 0).apply()
        }
        val count = state.getInt("count", 0)
        if (count >= MAX_PER_DAY) return

        try {
            val keyProvider: () -> String = { prefs.statpalApiKey }
            val odds = PreviewRepository(keyProvider).fetchLiveOdds(matchId).odds ?: return
            if (odds.stopped || odds.finished) return

            val rows = StandingsRepository(keyProvider).fetchStandings(leagueId)
            if (rows.isEmpty()) return

            val prediction = MatchPredictor.predict(
                PredictionInput(
                    homeTeam = homeName,
                    awayTeam = awayName,
                    homeTeamId = homeTeamId,
                    awayTeamId = awayTeamId,
                    standings = com.example.tippscores.domain.StandingGroups.forModel(rows, "", homeName, homeTeamId, awayName, awayTeamId)
                )
            )
            val value = LiveModel.evaluate(prediction, odds) ?: return

            val result = value.lines.filter { it.label.startsWith("1X2: ") }
            val probsText = result.joinToString(" • ") {
                it.label.removePrefix("1X2: ") + " " + String.format(Locale.US, "%.0f", it.modelProb * 100) + "%"
            }
            val best = value.lines.filter { it.edge >= MIN_EDGE && it.modelProb >= 0.20 && it.odd <= 6.0 }
                .maxByOrNull { it.edge }

            val body = StringBuilder()
            body.append("$homeName ${value.homeGoals}–${value.awayGoals} $awayName (${value.minute}')")
            if (probsText.isNotEmpty()) body.append("\nÚj esélyek: ").append(probsText)
            if (best != null) {
                body.append("\n⚡ ").append(best.label).append(" @")
                    .append(String.format(Locale.US, "%.2f", best.odd))
                    .append(" • várható hozam +")
                    .append(String.format(Locale.US, "%.0f", best.edge * 100)).append("%")
            } else {
                body.append("\nNincs kiugró értékű szorzó a gól után.")
            }

            state.edit().putInt("count", count + 1).apply()
            NotificationHelper.showReminderNotification(
                app,
                NOTIFICATION_BASE + (matchId.hashCode() and 0xFFF),
                "📊 Gól után újraszámolva",
                body.toString()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("GoalRecalcNotifier", e)
        }
    }
}
