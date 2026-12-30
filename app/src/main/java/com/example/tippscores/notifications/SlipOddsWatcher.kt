package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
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

    /** Kezdés előtt ennyi percen belül szigorúbb a szorzófigyelés, és a hiányzókat is ellenőrizzük. */
    private const val IMMINENT_MINUTES = 60
    private const val IMMINENT_THRESHOLD = 0.05

    /** Kezdés előtt ennyi percen belül egyszer emlékeztet a szelvény tippjére (akkor is, ha a szorzó nem változott). */
    private const val KICKOFF_REMINDER_MINUTES = 45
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
        val paperStale = try {
            com.example.tippscores.data.local.PaperStore(app).hasStale()
        } catch (e: Exception) {
            AppLog.warn("SlipOddsWatcher", e)
            false
        }
        if (openSlips.isEmpty() && !needSettle && !paperStale) return

        state.edit().putLong("last_run", System.currentTimeMillis()).apply()

        val key = prefs.statpalApiKey.trim()
        val leagues = ArrayList<StatpalLeagueItem>()
        for (offset in intArrayOf(0, -1)) {
            try {
                val daily = NetworkModule.statpalApi.getDailyMatches(offset, key)
                leagues.addAll(daily.data?.leagues.orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("SlipOddsWatcher", e)
            }
        }
        if (leagues.isEmpty()) return

        if (needSettle || paperStale) settleValueLog(app, leagues, logStore)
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
        // A Bot papír-szelvényei (a hosszú ideje eredmény nélküli lábak érvénytelenek lesznek)
        try {
            com.example.tippscores.data.local.PaperStore(context).settleFrom(finished)
        } catch (e: Exception) {
            AppLog.warn("SlipOddsWatcher", e)
        }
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
        // matchId -> hány perc van a kezdésig (csak ha a státusz kezdési időpont, pl. "18:30")
        val minutesLeft = HashMap<String, Int>()
        // A lábak a StatPal-azonosító szerint; a csapatnévnek is egyeznie kell (az azonosító néha több meccsé is)
        val legsByFeed = slips.flatMap { it.legs }.filter { it.won == null }
            .groupBy { com.example.tippscores.domain.MatchIds.feedId(it.matchId) }
        leagues.forEach { league ->
            val leagueId = league.id?.takeIf { it.isNotBlank() } ?: return@forEach
            league.matches.orEmpty().forEach { m ->
                val id = m.mainId?.takeIf { it.isNotBlank() } ?: return@forEach
                val status = m.status?.trim().orEmpty()
                val notStarted = status.isEmpty() || TIME.matches(status) || status.equals("NS", true)
                if (notStarted) {
                    val mins = com.example.tippscores.domain.KickoffTime.minutesUntilUtc(status)
                    legsByFeed[id].orEmpty()
                        .filter { NotifyScope.sameTeams(it.homeTeam, it.awayTeam, m.home?.name.orEmpty(), m.away?.name.orEmpty()) }
                        .forEach { leg ->
                            leagueOf[leg.matchId] = leagueId
                            if (mins != null) minutesLeft[leg.matchId] = mins
                        }
                }
            }
        }

        val legs = slips.flatMap { slip -> slip.legs.filter { it.won == null }.map { slip to it } }
            .filter { (_, leg) -> leg.matchId in leagueOf }
        if (legs.isEmpty()) return

        val prefs = ApiPreferences(context)
        val preview = PreviewRepository { prefs.statpalApiKey }
        val sidelinedRepo = com.example.tippscores.data.repository.SidelinedRepository { prefs.statpalApiKey }
        val notified = HashSet(state.getStringSet("notified", emptySet()).orEmpty())

        val byMatch = legs.groupBy { (_, leg) -> leg.matchId }.entries.take(MAX_LEAGUES_PER_RUN * 3)
        for ((matchId, items) in byMatch) {
            val odds = try {
                preview.fetchPrematchOdds(
                    matchId, leagueOf[matchId], items.first().second.homeTeam, items.first().second.awayTeam
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("SlipOddsWatcher", e)
                null
            } ?: continue

            val minsToKick = minutesLeft[matchId]
            val imminent = (minsToKick ?: Int.MAX_VALUE) in 0..IMMINENT_MINUTES

            // Egy meccs = egy értesítés: a több szelvényen szereplő azonos tippeket összevonjuk
            val distinct = items.map { it.second }.distinctBy { it.market to it.outcome }
            val slipList = items.map { it.first }.distinctBy { it.id }
            val totalStake = slipList.sumOf { it.stake.toLong() }

            // Kezdés előtti emlékeztető: egyszer meccsenként
            val kickKey = "kick:$matchId"
            if (minsToKick != null && minsToKick in 0..KICKOFF_REMINDER_MINUTES && kickKey !in notified) {
                val lines = distinct.mapNotNull { leg ->
                    val now = odds.markets.firstOrNull { it.title == leg.market }
                        ?.outcomes?.firstOrNull { it.label == leg.outcome }?.best ?: return@mapNotNull null
                    if (now <= 1.0 || leg.odd <= 1.0) return@mapNotNull null
                    val diff = now / leg.odd - 1.0
                    val diffText = if (kotlin.math.abs(diff) >= 0.02) {
                        " (${if (diff > 0) "+" else ""}${String.format(Locale.US, "%.0f", diff * 100)}%)"
                    } else ""
                    "${leg.label}: ${String.format(Locale.US, "%.2f", leg.odd)} → ${String.format(Locale.US, "%.2f", now)}$diffText"
                }
                if (lines.isNotEmpty()) {
                    notified.add(kickKey)
                    val stakeText = String.format(Locale.US, "%,d", totalStake).replace(',', ' ')
                    val slipText = if (slipList.size == 1) {
                        "Szelvény: ${slipList[0].legs.size} tipp, tét $stakeText Ft"
                    } else {
                        "${slipList.size} nyitott szelvényen, összes tét $stakeText Ft"
                    }
                    NotificationHelper.showReminderNotification(
                        context,
                        9700 + (kickKey.hashCode() and 0xFFFF),
                        "⏱ ${if (minsToKick <= 1) "Most kezdődik" else "$minsToKick perc múlva kezdődik"}: " +
                            if (slipList.size == 1) "a szelvényed tippje" else "a szelvényeid tippje",
                        "${distinct[0].homeTeam} – ${distinct[0].awayTeam}\n" + lines.joinToString("\n") + "\n" + slipText
                    )
                }
            }

            for (leg in distinct) {
                if (imminent) checkAbsence(context, sidelinedRepo, leg, notified)

                val outcome = odds.markets.firstOrNull { it.title == leg.market }
                    ?.outcomes?.firstOrNull { it.label == leg.outcome } ?: continue
                val now = outcome.best
                if (now <= 1.0 || leg.odd <= 1.0) continue

                val change = now / leg.odd - 1.0
                val threshold = if (imminent) IMMINENT_THRESHOLD else CHANGE_THRESHOLD
                val direction = when {
                    change >= threshold -> "up"
                    change <= -threshold -> "down"
                    else -> continue
                }
                val k = "odds:$matchId:${leg.market}:${leg.outcome}:$direction:" +
                    String.format(Locale.US, "%.1f", now)
                if (k in notified) continue
                notified.add(k)

                val edge = leg.blendedProb * now - 1.0
                val title = (if (imminent) "⏰ Mindjárt kezdődik: " else "") +
                    (if (direction == "up") "📈 Jobb szorzó a szelvényed tippjére"
                    else "📉 Esett a szorzó a szelvényed tippjére")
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

    /** Hány perc van a "HH:mm" kezdésig, HA az idő a készülék helyi idejében van. A nyers API-státusz UTC: ahhoz KickoffTime.minutesUntilUtc kell. */
    internal fun minutesUntil(status: String, now: Long = System.currentTimeMillis()): Int? {
        if (!TIME.matches(status.trim())) return null
        val parts = status.trim().split(":")
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour > 23 || minute > 59) return null
        val c = java.util.Calendar.getInstance()
        c.timeInMillis = now
        c.set(java.util.Calendar.HOUR_OF_DAY, hour)
        c.set(java.util.Calendar.MINUTE, minute)
        c.set(java.util.Calendar.SECOND, 0)
        c.set(java.util.Calendar.MILLISECOND, 0)
        return ((c.timeInMillis - now) / 60_000L).toInt()
    }

    /**
     * Kezdés előtti hiányzó-ellenőrzés: ha a szelvényen a hazai / vendég győzelemre tett csapatnak
     * sok hiányzója van, egyszer figyelmeztet.
     */
    private suspend fun checkAbsence(
        context: Context,
        repo: com.example.tippscores.data.repository.SidelinedRepository,
        leg: com.example.tippscores.data.local.SlipLeg,
        notified: MutableSet<String>
    ) {
        if (!leg.market.contains("1X2") || (leg.outcome != "Hazai" && leg.outcome != "Vendég")) return
        val k = "abs:${leg.matchId}:${leg.outcome}"
        if (k in notified) return

        val sidelined = try {
            repo.lookup(
                Match(
                    id = leg.matchId, leagueName = "", leagueCountry = "",
                    homeTeam = leg.homeTeam, homeTeamLogo = "",
                    awayTeam = leg.awayTeam, awayTeamLogo = "",
                    homeScore = null, awayScore = null, status = "", isLive = false,
                    tipPrediction = null, tipConfidence = null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("SlipOddsWatcher", e)
            null
        } ?: return

        val team = if (leg.outcome == "Hazai") sidelined.home else sidelined.away
        if (team.load < 2.0 && team.confirmed < 3) return

        notified.add(k)
        NotificationHelper.showReminderNotification(
            context,
            9700 + (k.hashCode() and 0xFFFF),
            "🩹 Hiányzók a szelvényed tippjénél",
            "${leg.homeTeam} – ${leg.awayTeam}\n${leg.label}: " + team.describe() +
                "\nÉrdemes újragondolni a tippet."
        )
    }
}
