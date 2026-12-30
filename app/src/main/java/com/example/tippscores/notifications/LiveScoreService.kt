package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.PinnedMatch
import com.example.tippscores.data.local.PinnedMatchStore
import com.example.tippscores.domain.SlipLiveView
import com.example.tippscores.domain.SlipLiveSummary
import com.example.tippscores.domain.LiveScore
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.remote.StatpalMatchItem
import com.example.tippscores.data.util.JsonX
import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

/**
 * Rögzített élő eredmény: egy folyamatosan frissülő értesítés az értesítési sávban a
 * kiválasztott meccsek állásával, percével és az utolsó eseménnyel. Az app megnyitása
 * nélkül is látszik (a lezárt képernyőn is). A lefutott meccset pár perc után magától leveszi.
 */
class LiveScoreService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null

    // Mikor lett vége a meccsnek (id -> idő), hogy kis idő után levegyük
    private val finishedAt = HashMap<String, Long>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        if (intent?.action == ACTION_STOP) {
            PinnedMatchStore(applicationContext).clear()
            ApiPreferences(applicationContext).slipTrackerOn = false
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground(
            buildNotification(
                title = "📌 Élő eredmény",
                text = "Adatok betöltése…",
                bigText = null
            )
        )

        if (loopJob == null) {
            loopJob = scope.launch { loop() }
        }

        return START_STICKY
    }

    private suspend fun loop() {
        val store = PinnedMatchStore(applicationContext)

        while (scope.isActive) {

            val pinned = store.all()
            val slipMode = ApiPreferences(applicationContext).slipTrackerOn
            val openSlips = if (slipMode) {
                try {
                    SlipStore(applicationContext).slips().filter { it.status == SlipStatus.OPEN }
                } catch (e: Exception) {
                    AppLog.warn("LiveScoreService", e)
                    emptyList()
                }
            } else emptyList()

            if (pinned.isEmpty() && openSlips.isEmpty()) {
                stopSelf()
                return
            }

            var allQuiet = false

            try {
                val key = ApiPreferences(applicationContext).statpalApiKey.trim()
                val byFeed = HashMap<String, MutableList<StatpalMatchItem>>()

                if (key.isNotEmpty()) {
                    val response = NetworkModule.statpalApi.getLiveMatches(key)
                    response.data?.leagues.orEmpty().forEach { league ->
                        league.matches.orEmpty().forEach { match ->
                            match.mainId?.takeIf { it.isNotBlank() }?.let { byFeed.getOrPut(it) { ArrayList() }.add(match) }
                        }
                    }
                }
                // Ugyanazt az azonosítót több meccs is kaphatja: a csapatnév dönti el, melyik a miénk
                fun find(id: String, home: String, away: String): StatpalMatchItem? {
                    val list = byFeed[com.example.tippscores.domain.MatchIds.feedId(id)].orEmpty()
                    return list.firstOrNull { NotifyScope.sameTeams(home, away, it.home?.name.orEmpty(), it.away?.name.orEmpty()) }
                }

                val now = System.currentTimeMillis()
                val lines = mutableListOf<Line>()

                pinned.forEach { pin ->
                    val match = find(pin.id, pin.homeTeam, pin.awayTeam)
                    val line = if (match == null) {
                        Line(
                            headline = "${pin.homeTeam} – ${pin.awayTeam}",
                            detail = "még nincs élő adat",
                            finished = false,
                            started = false
                        )
                    } else {
                        describe(match, pin)
                    }
                    lines += line

                    if (line.finished) {
                        val since = finishedAt.getOrPut(pin.id) { now }
                        if (now - since > FINISHED_KEEP_MS) {
                            store.remove(pin.id)
                            finishedAt.remove(pin.id)
                        }
                    }
                }

                // Nyitott szelvények élő állása (ha a szelvénykövetés be van kapcsolva)
                val scores = HashMap<String, LiveScore>()
                openSlips.forEach { slip ->
                    slip.legs.forEach { leg ->
                        val m = find(leg.matchId, leg.homeTeam, leg.awayTeam) ?: return@forEach
                        val h = m.home?.goals?.toIntOrNull() ?: return@forEach
                        val a = m.away?.goals?.toIntOrNull() ?: return@forEach
                        val status = (m.status ?: "").trim().uppercase()
                        val isMinute = Regex("^\\d+(\\+\\d+)?$").matches(status)
                        scores[leg.matchId] = LiveScore(
                            home = h,
                            away = a,
                            finished = status in FINISHED,
                            status = status,
                            live = isMinute || status in HALF_TIME
                        )
                    }
                }
                val slipViews = openSlips.map { SlipLiveSummary.build(it, scores) }

                allQuiet = lines.none { it.started && !it.finished } && slipViews.none { it.anyLive }
                updateNotification(lines, slipViews)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Hálózati hiba: a legutóbbi értesítés marad, újrapróbáljuk.
            }

            // Ha egyik meccs sem fut éppen, ritkábban kérdezünk.
            delay(if (allQuiet) QUIET_INTERVAL_MS else INTERVAL_MS)
        }
    }

    // ------------------------------------------------------------

    private class Line(
        val headline: String,
        val detail: String,
        val finished: Boolean,
        val started: Boolean,
        /** Az aktuális játékperc (0..90 közé vágva a folyamatjelzőhöz); null, ha nem fut. */
        val minute: Int? = null
    )

    private fun describe(match: StatpalMatchItem, pin: PinnedMatch): Line {
        val home = match.home?.name ?: pin.homeTeam
        val away = match.away?.name ?: pin.awayTeam
        val hs = match.home?.goals?.toIntOrNull()
        val aws = match.away?.goals?.toIntOrNull()

        val status = (match.status ?: "").trim().uppercase()
        val finished = status in FINISHED
        val halfTime = status in HALF_TIME
        val minute = Regex("^\\d+(\\+\\d+)?$").matches(status)
        val started = finished || halfTime || minute

        val statusText = when {
            finished -> "Vége"
            halfTime -> "Félidő"
            minute -> "$status'"
            else -> "Kezdés: ${localKickoff(match.time)}"
        }

        val minuteNumber = if (minute) Regex("^\\d+").find(status)?.value?.toIntOrNull() else null
        val score = if (started && hs != null && aws != null) "$hs – $aws" else "–"
        val lastEvent = lastEvent(match)

        return Line(
            headline = "$home  $score  $away",
            detail = statusText + (lastEvent?.let { "  •  $it" } ?: ""),
            finished = finished,
            started = started,
            minute = minuteNumber
        )
    }

    /** A legutóbbi gól vagy piros lap a feed eseményeiből, pl. "⚽ Tanaka 75'". */
    private fun lastEvent(match: StatpalMatchItem): String? {
        var bestMinute = -1
        var best: String? = null

        JsonX.objects(JsonX.obj(match.events)?.get("event")).forEach { e ->
            val type = JsonX.text(e, "type")?.lowercase().orEmpty()
            val icon = when {
                type.contains("red") -> "🟥"
                type.contains("goal") && !type.contains("miss") -> "⚽"
                else -> return@forEach
            }
            val player = JsonX.text(e, "player") ?: return@forEach
            val minute = JsonX.toInt(JsonX.text(e, "minute")) ?: 0
            if (minute >= bestMinute) {
                bestMinute = minute
                best = "$icon $player $minute'"
            }
        }
        return best
    }

    /** A StatPal UTC-ben megadott kezdési ideje a telefon helyi idejében. */
    private fun localKickoff(utcTime: String?): String {
        val m = Regex("^(\\d{1,2}):(\\d{2})").find(utcTime.orEmpty().trim()) ?: return "?"
        val hh = m.groupValues[1].toIntOrNull() ?: return "?"
        val mm = m.groupValues[2].toIntOrNull() ?: return "?"

        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.HOUR_OF_DAY, hh)
            set(Calendar.MINUTE, mm)
            set(Calendar.SECOND, 0)
        }
        val local = Calendar.getInstance().apply { timeInMillis = cal.timeInMillis }
        return String.format("%02d:%02d", local.get(Calendar.HOUR_OF_DAY), local.get(Calendar.MINUTE))
    }

    // ------------------------------------------------------------

    private fun updateNotification(lines: List<Line>, slipViews: List<SlipLiveView> = emptyList()) {
        val notification =
            if (slipViews.isNotEmpty()) {
                val big = StringBuilder()
                slipViews.forEachIndexed { i, v ->
                    if (i > 0) big.append("\n\n")
                    big.append(v.title).append('\n').append(v.headline)
                    v.lines.forEach { big.append('\n').append(it) }
                }
                if (lines.isNotEmpty()) {
                    big.append("\n\n📌 Rögzített meccsek")
                    lines.forEach { big.append('\n').append(it.headline).append("  ").append(it.detail) }
                }
                buildNotification(
                    title = if (slipViews.size == 1) slipViews.first().title else "🧾 Nyitott szelvények (${slipViews.size})",
                    text = slipViews.first().headline,
                    bigText = big.toString()
                )
            } else if (lines.size == 1) {
                val l = lines.first()
                buildNotification(title = l.headline, text = l.detail, bigText = null, minute = l.minute)
            } else {
                val big = lines.joinToString("\n") { "${it.headline}\n   ${it.detail}" }
                buildNotification(
                    title = "📌 Rögzített meccsek (${lines.size})",
                    text = lines.joinToString("  |  ") { it.headline },
                    bigText = big
                )
            }

        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Nincs értesítési engedély: a szolgáltatás ettől még fut.
        }
    }

    private fun startAsForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(title: String, text: String, bigText: String?, minute: Int? = null): Notification {

        ensureChannel(this)

        val openIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = openIntent?.let {
            PendingIntent.getActivity(
                this, 3, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val stopPending = PendingIntent.getService(
            this, 4,
            Intent(this, LiveScoreService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .apply {
                if (bigText != null) setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            }
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .setColor(ThemeSettings.accent.toArgb())
            .apply {
                // Egy futó meccsnél folyamatjelző mutatja, hol tart a játék (90 percig)
                if (minute != null) setProgress(90, minute.coerceIn(0, 90), false)
            }
            .addAction(0, "Leállítás", stopPending)
            .build()
    }

    override fun onDestroy() {
        loopJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 7002
        private const val CHANNEL_ID = "pinned_live_score"
        private const val ACTION_STOP = "com.example.tippscores.action.STOP_LIVE_SCORE"
        private const val INTERVAL_MS = 15_000L
        private const val QUIET_INTERVAL_MS = 60_000L
        private const val FINISHED_KEEP_MS = 3 * 60_000L

        private val FINISHED = setOf("FT", "AET", "PEN", "AP", "FINISHED")
        private val HALF_TIME = setOf("HT", "HALF TIME", "HALFTIME", "PAUSE", "PAUSED")

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager =
                    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    manager.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ID,
                            "Rögzített élő eredmény",
                            NotificationManager.IMPORTANCE_LOW
                        ).apply {
                            description = "Folyamatosan frissülő állás az értesítési sávban"
                            setShowBadge(false)
                        }
                    )
                }
            }
        }

        /** Elindítja (vagy frissíti) a szolgáltatást; csak az előtérben lévő appból hívható. */
        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, LiveScoreService::class.java)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LiveScoreService::class.java))
        }
    }
}
