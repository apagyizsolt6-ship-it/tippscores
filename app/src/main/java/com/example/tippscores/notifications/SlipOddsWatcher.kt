package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.remote.StatpalLeagueItem
import com.example.tippscores.data.repository.PreviewRepository
import kotlinx.coroutines.CancellationException
import java.util.Locale

/**
 * Háttérben (a 15 percenkénti workerből, legfeljebb félóránként):
 *  1. figyeli a nyitott szelvények még el nem kezdődött meccseinek szorzóját, és értesít,
 *     ha jelentősen jobb (vagy rosszabb) árat kapni, mint amin a szelvényt rögzítetted;
 *  2. lezárja az értékes tipp-napló meccseit akkor is, ha az app napok óta nincs megnyitva.
 */
object SlipOddsWatcher {

    private const val STATE_PREFS = "tippscores_slip_odds"
    private const val MIN_GAP_MS = 30 * 60 * 1000L
    private const val CHANGE_THRESHOLD = 0.08
    private const val MAX_LEAGUES_PER_RUN = 6
    private val FINISHED = setOf("FT", "AET", "PEN", "AP", "FINISHED")
    private val TIME = Regex("^\\d{1,2}:\\d{2}$")

    suspend fun run(context: Context) {
        val app = context.applicationContext
        val prefs = ApiPreferences(app)
        if (prefs.statpalApiKey.trim().isEmpty()) return
        if (ApiUsageStats.overBudget(app)) return

        val state = app.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - state.getLong("last_run", 0L) < MIN_GAP_MS) return

        val openSlips = SlipStore(app).slips().filter { it.status == SlipStatus.OPEN }
        val logStore = ValueTipLogStore(app)
        val needSettle = logStore.all().any {
            !it.isSettled && System.currentTimeMillis() - it.createdAt > 2 * 60 * 60 * 1000L
        }
        if (openSlips.isEmpty() && !needSettle) return

        state.edit().putLong("last_run", System.currentTimeMillis()).apply()

        val key = prefs.statpalApiKey.trim()
        val leagues = ArrayList<StatpalLeagueItem>()
        for (offset in intArrayOf(0, -1)) {
            try {
                val daily = NetworkModule.statpalApi.getDailyMatches(offset, key)
                leagues.addAll(daily.data?.leagues.orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        if (leagues.isEmpty()) return

        if (needSettle) settleValueLog(app, leagues, logStore)
        if (openSlips.isNotEmpty() && prefs.slipOddsNotify) watchOdds(app, leagues, openSlips, state)
    }

    // ----------------------------------------------------------
    // Értékes tipp napló lezárása
    // ----------------------------------------------------------

    private fun settleValueLog(
        context: Context,
        leagues: List<StatpalLeagueItem>,
        store: ValueTipLogStore
    ) {
        val finished = ArrayList<Match>()
        leagues.forEach { league ->
            league.matches.orEmpty().forEach { m ->
                val status = m.status?.trim()?.uppercase().orEmpty()
                if (status !in FINISHED) return@forEach
                val id = m.mainId?.takeIf { it.isNotBlank() } ?: return@forEach
                val h = m.home?.goals?.toIntOrNull() ?: return@forEach
                val a = m.away?.goals?.toIntOrNull() ?: return@forEach
                finished.add(
                    Match(
                        id = id,
                        leagueName = "",
                        leagueCountry = "",
                        homeTeam = m.home?.name.orEmpty(),
                        homeTeamLogo = "",
                        awayTeam = m.away?.name.orEmpty(),
                        awayTeamLogo = "",
                        homeScore = h,
                        awayScore = a,
                        status = "Vége",
                        isLive = false,
                        tipPrediction = null,
                        tipConfidence = null
                    )
                )
            }
        }
        if (finished.isNotEmpty()) store.settleFrom(finished)
    }

    // ----------------------------------------------------------
    // Szelvény-szorzók figyelése
    // ----------------------------------------------------------

    private suspend fun watchOdds(
        context: Context,
        leagues: List<StatpalLeagueItem>,
        slips: List<com.example.tippscores.data.local.Slip>,
        state: android.content.SharedPreferences
    ) {
        // matchId -> bajnokság azonosító, csak a még el nem kezdődött meccsekre
        val leagueOf = HashMap<String, String>()
        leagues.forEach { league ->
            val leagueId = league.id?.takeIf { it.isNotBlank() } ?: return@forEach
            league.matches.orEmpty().forEach { m ->
                val id = m.mainId?.takeIf { it.isNotBlank() } ?: return@forEach
                val status = m.status?.trim().orEmpty()
                val notStarted = status.isEmpty() || TIME.matches(status) || status.equals("NS", true)
                if (notStarted) leagueOf[id] = leagueId
            }
        }

        val legs = slips.flatMap { slip -> slip.legs.filter { it.won == null }.map { slip to it } }
            .filter { (_, leg) -> leg.matchId in leagueOf }
        if (legs.isEmpty()) return

        val prefs = ApiPreferences(context)
        val preview = PreviewRepository { prefs.statpalApiKey }
        val notified = HashSet(state.getStringSet("notified", emptySet()).orEmpty())

        val byMatch = legs.groupBy { (_, leg) -> leg.matchId }.entries.take(MAX_LEAGUES_PER_RUN * 3)
        for ((matchId, items) in byMatch) {
            val odds = try {
                preview.fetchPrematchOdds(
                    matchId, leagueOf[matchId], items.first().second.homeTeam, items.first().second.awayTeam
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: continue

            for ((slip, leg) in items) {
                val outcome = odds.markets.firstOrNull { it.title == leg.market }
                    ?.outcomes?.firstOrNull { it.label == leg.outcome } ?: continue
                val now = outcome.best
                if (now <= 1.0 || leg.odd <= 1.0) continue

                val change = now / leg.odd - 1.0
                val direction = when {
                    change >= CHANGE_THRESHOLD -> "up"
                    change <= -CHANGE_THRESHOLD -> "down"
                    else -> continue
                }
                val k = "odds:${slip.id}:$matchId:${leg.market}:${leg.outcome}:$direction:" +
                    String.format(Locale.US, "%.1f", now)
                if (k in notified) continue
                notified.add(k)

                val edge = leg.blendedProb * now - 1.0
                val title = if (direction == "up") "📈 Jobb szorzó a szelvényed tippjére"
                else "📉 Esett a szorzó a szelvényed tippjére"
                val text = "${leg.homeTeam} – ${leg.awayTeam}\n${leg.label}: " +
                    "${String.format(Locale.US, "%.2f", leg.odd)} → ${String.format(Locale.US, "%.2f", now)}" +
                    (outcome.bestBookmaker?.let { " ($it)" } ?: "") +
                    if (direction == "down" && edge < 0) "\nA modell szerint már nincs értéke." else ""
                NotificationHelper.showReminderNotification(
                    context, 9700 + (k.hashCode() and 0xFFFF), title, text
                )
            }
        }

        val trimmed = if (notified.size > 300) notified.toList().takeLast(200).toSet() else notified
        state.edit().putStringSet("notified", trimmed).apply()
    }
}
