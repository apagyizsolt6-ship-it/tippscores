package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.PinnedMatchStore
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.ValueScanConfig
import com.example.tippscores.data.remote.NetworkModule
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
 * Élő értékkereső értesítés: a kitűzött és a nyitott szelvényen lévő élő meccsekre (valamint a
 * kiválasztott keresési bajnokságokra) lekéri az élő szorzókat, és szól, ha a modell szerint
 * legalább [MIN_EDGE] a várható hozam. Szigorú korlátokkal, hogy ne fogyassza az API-keretet.
 */
object LiveValueNotifier {

    const val NOTIFICATION_BASE = 9830

    private const val MIN_EDGE = 0.08
    private const val MIN_PROB = 0.20
    private const val MAX_ODD = 6.0
    private const val MAX_MATCHES_PER_RUN = 3
    private const val MAX_NOTIFICATIONS_PER_DAY = 6
    private const val STATE = "tippscores_live_value"

    suspend fun run(context: Context) {
        val app = context.applicationContext
        val prefs = ApiPreferences(app)
        if (!prefs.liveValueNotify) return
        com.example.tippscores.data.local.SeasonHistoryStore.ensureLoaded(app)

        val key = prefs.statpalApiKey.trim()
        if (key.isEmpty() || ApiUsageStats.overBudget(app)) return

        val state = app.getSharedPreferences(STATE, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (state.getString("day", "") != today) {
            state.edit().putString("day", today).putInt("count", 0).putStringSet("sent", emptySet()).apply()
        }
        var count = state.getInt("count", 0)
        if (count >= MAX_NOTIFICATIONS_PER_DAY) return
        val sent = HashSet(state.getStringSet("sent", emptySet()).orEmpty())

        // Kiket figyelünk: kitűzött meccsek + a nyitott szelvények még nyitott lábai
        val watched = HashSet<String>()
        PinnedMatchStore(app).all().forEach { watched.add(it.id) }
        SlipStore(app).slips().filter { it.status == SlipStatus.OPEN }
            .forEach { slip -> slip.legs.filter { it.won == null }.forEach { watched.add(it.matchId) } }
        val leagues = ValueScanConfig(app).selectedLeagueIds
        if (watched.isEmpty() && leagues.isEmpty()) return

        val live = NetworkModule.statpalApi.getLiveMatches(key)
        val candidates = live.data?.leagues.orEmpty().flatMap { league ->
            league.matches.orEmpty().map { league to it }
        }.filter { (league, match) ->
            val id = match.mainId.orEmpty()
            id.isNotBlank() && !com.example.tippscores.data.local.LeagueBlocklist.isBlocked(app, league.id) &&
                (id in watched || league.id.orEmpty() in leagues)
        }.take(MAX_MATCHES_PER_RUN)
        if (candidates.isEmpty()) return

        val keyProvider: () -> String = { prefs.statpalApiKey }
        val preview = PreviewRepository(keyProvider)
        val standings = StandingsRepository(keyProvider)

        for ((league, match) in candidates) {
            if (count >= MAX_NOTIFICATIONS_PER_DAY) break
            val id = match.mainId.orEmpty()
            val home = match.home?.name.orEmpty()
            val away = match.away?.name.orEmpty()

            try {
                val odds = preview.fetchLiveOdds(id).odds ?: continue
                if (odds.stopped || odds.finished) continue

                val rows = standings.fetchStandings(league.id)
                if (rows.isEmpty()) continue // tabella nélkül nem becslünk élőben sem

                val prediction = MatchPredictor.predict(
                    PredictionInput(
                        homeTeam = home,
                        awayTeam = away,
                        homeTeamId = match.home?.id,
                        awayTeamId = match.away?.id,
                        standings = com.example.tippscores.domain.StandingGroups.forModel(rows, league.name.orEmpty(), home, match.home?.id, away, match.away?.id)
                    )
                )
                val value = LiveModel.evaluate(prediction, odds) ?: continue
                val best = value.lines
                    .filter { it.edge >= MIN_EDGE && it.modelProb >= MIN_PROB && it.odd <= MAX_ODD }
                    .maxByOrNull { it.edge } ?: continue

                val k = "$id|${best.label}"
                if (k in sent) continue
                sent.add(k)
                count++
                state.edit().putInt("count", count).putStringSet("sent", sent).apply()

                NotificationHelper.showReminderNotification(
                    app,
                    NOTIFICATION_BASE + (id.hashCode() and 0xFFF),
                    "⚡ Értékes élő szorzó",
                    "$home ${value.homeGoals}–${value.awayGoals} $away (${value.minute}')\n" +
                        best.label + " @" + String.format(Locale.US, "%.2f", best.odd) +
                        " • a modell " + String.format(Locale.US, "%.0f", best.modelProb * 100) +
                        "%, várható hozam +" + String.format(Locale.US, "%.0f", best.edge * 100) + "%\n" +
                        "Piros lapot és a játék képét a modell nem látja: ellenőrizd az irodánál."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("LiveValueNotifier", e)
            }
        }
    }
}
