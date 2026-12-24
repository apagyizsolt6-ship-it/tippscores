package com.example.tippscores.notifications

import com.example.tippscores.data.localization.TeamNames
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.tippscores.data.local.ApiPreferences

/** Az esemény fajtája: mindegyikhez külön hang/rezgés profil állítható. */
enum class EventKind(val label: String, val pattern: LongArray) {
    GOAL("Gól", GoalFeedback.PATTERN),
    RED("Piros lap", longArrayOf(0, 500, 150, 500)),
    INFO("Kezdés, félidő, vége", longArrayOf(0, 200)),
    /** A kedvenc csapatod gólja, piros lapja, vége: saját, jól megkülönböztethető rezgés. */
    FAV("Kedvenc csapat", longArrayOf(0, 120, 80, 120, 80, 400)),
    /** Olyan meccs eseménye, amely a nyitott szelvényeden szerepel (nincs egyértelmű irány): hosszabb, nyomatékos minta. */
    SLIP("Szelvényes meccs", longArrayOf(0, 300, 100, 300, 100, 600)),
    /** A szelvényed javára esett (pl. a tipped felé vivő gól): rövid, emelkedő, vidám minta. */
    SLIP_GOOD("Szelvényes meccs: jó hír", longArrayOf(0, 80, 60, 80, 60, 220)),
    /** A szelvényed ellen esett: lassabb, nehéz, kettős minta. */
    SLIP_BAD("Szelvényes meccs: rossz hír", longArrayOf(0, 450, 220, 450))
}

object NotificationHelper {

    /** Hang/rezgés profilok: 0 = néma, 1 = rezgés, 2 = hang + rezgés, 3 = csak hang. */
    val SOUND_PROFILES = listOf("🔕 Néma", "📳 Rezgés", "🔔 Hang + rezgés", "🔊 Csak hang")

    /** Az értesítés címéből találja ki az esemény fajtáját (a hívóhelyek változtatása nélkül). */
    fun kindFromTitle(title: String): EventKind = when {
        title.contains("🟥") -> EventKind.RED
        title.contains("⚽") -> EventKind.GOAL
        else -> EventKind.INFO
    }

    fun profileFor(context: Context, kind: EventKind): Int {
        val prefs = ApiPreferences(context.applicationContext)
        return when (kind) {
            EventKind.GOAL -> prefs.goalSoundProfile
            EventKind.RED -> prefs.redCardSoundProfile
            EventKind.INFO -> prefs.infoSoundProfile
            EventKind.FAV -> prefs.favSoundProfile
            EventKind.SLIP, EventKind.SLIP_GOOD, EventKind.SLIP_BAD -> prefs.slipSoundProfile
        }.coerceIn(0, 3)
    }

    private fun eventChannelId(kind: EventKind, profile: Int) = "ev_${kind.name.lowercase()}_$profile"

    /** A profilhoz tartozó csatorna (az Android csatornát utólag nem módosíthat, ezért profilonként külön van). */
    private fun ensureEventChannel(context: Context, kind: EventKind, profile: Int): String {
        val id = eventChannelId(kind, profile)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(id) == null) {
                val importance =
                    if (profile == 0) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_HIGH
                val channel = NotificationChannel(id, kind.label + " – " + SOUND_PROFILES[profile], importance).apply {
                    description = "Hang és rezgés: " + SOUND_PROFILES[profile]
                    val vibrate = profile == 1 || profile == 2
                    val sound = profile == 2 || profile == 3
                    enableVibration(vibrate)
                    if (vibrate) vibrationPattern = kind.pattern
                    if (sound) {
                        setSound(
                            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                    } else {
                        setSound(null, null)
                    }
                }
                manager.createNotificationChannel(channel)
            }
        }
        return id
    }

    // Új csatorna-azonosító: a rezgésminta egy már létező csatornán utólag nem módosítható.
    const val CHANNEL_ID = "goal_alerts_v2"

    // Meccs előtti emlékeztetők: halkabb, nem rezeg gól-ritmusban.
    const val REMINDER_CHANNEL_ID = "match_reminders"

    fun ensureChannel(context: Context) {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (manager.getNotificationChannel(CHANNEL_ID) == null) {

                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Gólértesítések",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description =
                        "Értesítés, ha egy kedvenc meccsen vagy kedvenc csapatnál gól születik"
                    enableVibration(true)
                    vibrationPattern = GoalFeedback.PATTERN
                }

                manager.createNotificationChannel(channel)
            }

            if (manager.getNotificationChannel(REMINDER_CHANNEL_ID) == null) {

                val channel = NotificationChannel(
                    REMINDER_CHANNEL_ID,
                    "Meccs előtti emlékeztetők",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description =
                        "Emlékeztető a kedvenc meccseid és követett csapataid kezdése előtt"
                }

                manager.createNotificationChannel(channel)
            }
        }
    }

    fun showGoalNotification(
        context: Context,
        notificationId: Int,
        title: String,
        text: String,
        kind: EventKind = kindFromTitle(title)
    ) {
        if (com.example.tippscores.data.local.QuietHours.mutes(context, goal = true)) return
        // Ha ugyanez az esemény a helyi ellenőrzésből és a szerverről is megjön, csak az első jelenik meg
        if (NotificationDedupe.isDuplicate(notificationId, text)) return
        val profile = profileFor(context, kind)
        val channelId = ensureEventChannel(context, kind, profile)
        show(
            context, channelId, notificationId, title, text,
            vibrate = profile == 1 || profile == 2,
            pattern = kind.pattern,
            sound = profile == 2 || profile == 3,
            silent = profile == 0
        )
    }

    fun showReminderNotification(
        context: Context,
        notificationId: Int,
        title: String,
        text: String,
        action: NotificationCompat.Action? = null
    ) {
        if (com.example.tippscores.data.local.QuietHours.mutes(context, goal = false)) return
        show(context, REMINDER_CHANNEL_ID, notificationId, title, text, vibrate = false, action = action)
    }

    /** Értesítés, amelynek koppintása a megadott Intentet indítja (pl. megosztási ablakot). */
    fun showWithIntent(
        context: Context,
        notificationId: Int,
        title: String,
        text: String,
        intent: Intent
    ) {
        if (com.example.tippscores.data.local.QuietHours.mutes(context, goal = false)) return
        ensureChannel(context)
        val pending = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
            .setContentTitle(TeamNames.fix(title))
            .setContentText(TeamNames.fix(text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(TeamNames.fix(text)))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(pending)
            .setAutoCancel(true)
        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (e: SecurityException) {
            // Nincs értesítési engedély: csendben kihagyjuk.
        }
    }

    private fun show(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        text: String,
        vibrate: Boolean,
        pattern: LongArray = GoalFeedback.PATTERN,
        sound: Boolean = false,
        silent: Boolean = false,
        action: NotificationCompat.Action? = null
    ) {

        ensureChannel(context)

        // Koppintásra megnyitja az appot.
        val launchIntent = context.packageManager
            .getLaunchIntentForPackage(context.packageName)
            ?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }

        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context,
                notificationId,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val builder =
            NotificationCompat.Builder(context, channelId)
                .setContentTitle(TeamNames.fix(title))
                .setContentText(TeamNames.fix(text))
                .setStyle(NotificationCompat.BigTextStyle().bigText(TeamNames.fix(text)))
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setPriority(
                    when {
                        silent -> NotificationCompat.PRIORITY_LOW
                        vibrate || sound -> NotificationCompat.PRIORITY_HIGH
                        else -> NotificationCompat.PRIORITY_DEFAULT
                    }
                )
                .setCategory(
                    if (vibrate) NotificationCompat.CATEGORY_EVENT
                    else NotificationCompat.CATEGORY_REMINDER
                )
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)

        if (action != null) {
            builder.addAction(action)
        }
        // Belépési zárnál kérhető: zárolt telefonon csak általános szöveg látszik
        try {
            com.example.tippscores.data.local.AppLock.load(context)
            if (com.example.tippscores.data.local.AppLock.hideAmounts) {
                builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(
                    NotificationCompat.Builder(context, channelId).setSmallIcon(android.R.drawable.ic_dialog_info)
                        .setContentTitle("TippScores").setContentText("Új értesítés").build()
                )
            }
        } catch (_: Exception) {
        }
        if (vibrate) {
            builder.setVibrate(pattern)
        }
        if (sound) {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (e: SecurityException) {
            // Nincs POST_NOTIFICATIONS engedély megadva - csendben elnyeljük.
            // A háttérellenőrzés legközelebb újra megpróbálja, ha időközben
            // megadták az engedélyt.
        }
    }
}
