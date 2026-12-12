package com.example.tippscores.notifications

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
import com.example.tippscores.data.local.ApiPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Valós idejű gólértesítés: folyamatosan futó előtér-szolgáltatás, ami
 * ~20 mp-enként ellenőrzi a kedvenc / követett csapatok élő meccseit.
 * Állandó (halk) értesítés jelzi, hogy fut, és innen le is állítható.
 *
 * A telefon újraindítása után az app első megnyitásakor indul újra.
 */
class GoalWatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        if (intent?.action == ACTION_STOP) {
            ApiPreferences(applicationContext).realtimeGoalService = false
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground(buildNotification("Élő gólkövetés indul…"))

        if (loopJob == null) {
            loopJob = scope.launch { loop() }
        }

        return START_STICKY
    }

    private suspend fun loop() {
        var tick = 0
        var lastText = ""

        while (scope.isActive) {

            val prefs = ApiPreferences(applicationContext)

            if (!prefs.goalNotificationsEnabled || !prefs.realtimeGoalService) {
                stopSelf()
                return
            }

            val text = try {
                // Kezdőcsapat-ellenőrzés csak ~2 percenként (hogy ne fogyjon az API-keret).
                val watched = GoalChecker.run(applicationContext, withLineups = tick % 6 == 0)
                // Élő követett meccs alatt ébren tartja a processzort és a Wi-Fit (kikapcsolt kijelzőnél is)
                if (watched > 0) KeepAlive.hold(applicationContext) else KeepAlive.release()
                // Nincs benne óra: az értesítés szövege csak akkor változik, ha a követett meccsek száma változik,
                // így nem frissül (és nem jelez újra) 20 másodpercenként.
                if (watched > 0) "Élő követett meccsek: $watched" else "Nincs élő követett meccs"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KeepAlive.release()
                "Nincs kapcsolat – újrapróbálom…"
            }

            if (text != lastText) {
                lastText = text
                try {
                    NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(text))
                } catch (_: SecurityException) {
                    // Nincs értesítési engedély: a szolgáltatás ettől még fut.
                }
            }

            tick++
            delay(INTERVAL_MS)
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

    private fun buildNotification(text: String): Notification {

        ensureChannel(this)

        val openIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = openIntent?.let {
            PendingIntent.getActivity(
                this, 1, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val stopPending = PendingIntent.getService(
            this, 2,
            Intent(this, GoalWatchService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("⚽ Élő gólértesítés fut")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(0, "Leállítás", stopPending)
            .build()
    }

    override fun onDestroy() {
        KeepAlive.release()
        loopJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 7001
        private const val CHANNEL_ID = "goal_watch_service_v2"
        private const val OLD_CHANNEL_ID = "goal_watch_service"
        private const val ACTION_STOP = "com.example.tippscores.action.STOP_GOAL_WATCH"
        private const val INTERVAL_MS = 20_000L

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager =
                    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                // a régi csatorna hangbeállítása a telefonon megmaradhatott: új, csendes csatornát használunk
                if (manager.getNotificationChannel(OLD_CHANNEL_ID) != null) manager.deleteNotificationChannel(OLD_CHANNEL_ID)
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    manager.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ID,
                            "Élő gólkövetés (folyamatos)",
                            NotificationManager.IMPORTANCE_LOW
                        ).apply {
                            description = "Az állandó értesítés jelzi, hogy a valós idejű gólkövetés fut"
                            setShowBadge(false)
                            setSound(null, null)
                            enableVibration(false)
                            enableLights(false)
                        }
                    )
                }
            }
        }

        /** Elindítja a szolgáltatást (csak az előtérben lévő appból hívható). */
        fun start(context: Context) {
            val intent = Intent(context, GoalWatchService::class.java)
            androidx.core.content.ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GoalWatchService::class.java))
        }
    }
}
