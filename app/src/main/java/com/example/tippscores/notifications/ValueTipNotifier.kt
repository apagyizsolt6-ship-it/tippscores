package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.localization.FeaturedLeagues
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.repository.ValueScanService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Háttérfeladat (a 15 percenkénti GoalCheckWorkerből): a napi meccseket végignézi,
 * naplózza a modell jóslatait (automatikus jóslat-naplózás), és reggel értesítést küld,
 * ha értékes tippet talált.
 */
object ValueTipNotifier {

    private const val NOTIFICATION_ID = 9500
    private const val SCAN_GAP_MS = 3 * 60 * 60 * 1000L

    /** Ha az erős tipp értesítés be van kapcsolva, sűrűbben keresünk. */
    private const val STRONG_SCAN_GAP_MS = 2 * 60 * 60 * 1000L

    suspend fun run(context: Context) {
        val appContext = context.applicationContext
        val prefs = ApiPreferences(appContext)

        val notify = prefs.valueTipNotify
        val auto = prefs.autoPredictionLog
        val strong = prefs.strongTipNotify
        val drop = prefs.oddsDropNotify
        val bot = try {
            com.example.tippscores.data.local.BotStore(appContext).config().enabled
        } catch (e: Exception) {
            AppLog.warn("ValueTipNotifier", e)
            false
        }
        if (!notify && !auto && !strong && !drop && !bot) return
        if (prefs.statpalApiKey.trim().isEmpty()) return

        if (com.example.tippscores.data.local.ApiUsageStats.overBudget(appContext)) return

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour < 7 || hour >= 22) return

        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val notifyDue = notify && prefs.lastValueNotifyDay != today && hour >= 8
        val scanGap = if (strong || drop) STRONG_SCAN_GAP_MS else SCAN_GAP_MS
        val scanDue = System.currentTimeMillis() - prefs.lastAutoScanAt >= scanGap

        if (!notifyDue && !scanDue) return

        val matches = loadTodayUpcoming(prefs.statpalApiKey.trim())
        if (matches.isEmpty()) return

        // Szezon-adatok: a mai meccsek bajnokságaihoz (hívásonként néhány), a keresés előtt
        try {
            com.example.tippscores.data.local.SeasonHistoryStore.ensureLoaded(appContext)
            com.example.tippscores.data.repository.SeasonHistoryService.refreshIfDue(
                appContext, matches.mapNotNull { it.leagueId }.distinct(), maxLeagues = 3
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("ValueTipNotifier", e)
        }

        val scan = ValueScanService.run(appContext, matches)

        // Bot: napi javaslat (saját hibakezeléssel)
        try {
            BotRunner.run(appContext, scan.tips)
        } catch (e: Exception) {
            AppLog.warn("ValueTipNotifier", e)
        }

        if (strong) {
            try {
                StrongTipAlerts.process(appContext, scan)
            } catch (e: Exception) {
                AppLog.warn("ValueTipNotifier", e)
                // az értesítés hibája nem akaszthatja meg a többit
            }
        }

        if (notifyDue) {
            val tipsAll = com.example.tippscores.data.local.ValueFilterStore(appContext).load().apply(scan.tips)
            if (tipsAll.isNotEmpty()) {
                val safe = com.example.tippscores.domain.SlipPresets.build(
                    com.example.tippscores.domain.SlipPreset.SAFE, tipsAll
                )
                val top = tipsAll.take(5)
                val lines = top.withIndex().joinToString("\n") { (index, tip) ->
                    val pick = when {
                        tip.market.contains("1X2") -> when (tip.outcome) {
                            "Hazai" -> "${tip.homeTeam} nyer"
                            "Vendég" -> "${tip.awayTeam} nyer"
                            else -> "Döntetlen"
                        }
                        else -> tip.outcome
                    }
                    "${index + 1}. ${tip.homeTeam} – ${tip.awayTeam}: $pick @ " +
                        String.format(Locale.US, "%.2f", tip.odd)
                }

                NotificationHelper.showReminderNotification(
                    context = appContext,
                    notificationId = NOTIFICATION_ID,
                    title = "💎 Ma ${tipsAll.size} értékes tipp – a Top ${top.size}",
                    text = lines,
                    action = if (safe.isNotEmpty()) {
                        SlipDraftReceiver.action(
                            appContext, NOTIFICATION_ID, safe, "🛡 Biztonságos ${safe.size}-as szelvényre"
                        )
                    } else {
                        SlipDraftReceiver.action(appContext, NOTIFICATION_ID, top.take(3))
                    }
                )
                prefs.lastValueNotifyDay = today
            } else if (hour >= 18) {
                // Aznapra már nem keresünk tovább
                prefs.lastValueNotifyDay = today
            }
        }
    }

    /** A mai, még el nem kezdődött meccsek (a daily végpontból, a Match modell minimális kitöltésével). */
    internal suspend fun loadTodayUpcoming(key: String): List<Match> {
        val response = NetworkModule.statpalApi.getDailyMatches(offset = 0, accessKey = key)
        val leagues = response.data?.leagues.orEmpty()
        val timeRegex = Regex("""^\d{1,2}:\d{2}$""")

        return leagues.flatMap { league ->
            val full = league.name?.trim().orEmpty()
            val parts = full.split(":", limit = 2)
            val rawCountry = parts.getOrNull(0)?.trim().orEmpty().ifEmpty { league.country.orEmpty() }
            val rawLeague = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() } ?: full
            val preset = FeaturedLeagues.presetOrder(rawCountry, rawLeague)

            league.matches.orEmpty().mapNotNull { m ->
                val id = m.mainId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val home = m.home?.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val away = m.away?.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null

                val status = m.status.orEmpty().trim().uppercase()
                val notStarted = status == "NS" || status.isEmpty() || timeRegex.matches(status)
                if (!notStarted) return@mapNotNull null

                Match(
                    id = id,
                    leagueName = rawLeague,
                    leagueCountry = rawCountry,
                    leagueId = league.id,
                    presetOrder = preset,
                    homeTeam = home,
                    homeTeamId = m.home?.id,
                    homeTeamLogo = "",
                    awayTeam = away,
                    awayTeamId = m.away?.id,
                    awayTeamLogo = "",
                    homeScore = null,
                    awayScore = null,
                    status = m.time.orEmpty(),
                    isLive = false,
                    tipPrediction = null,
                    tipConfidence = null
                )
            }
        }
    }
}
