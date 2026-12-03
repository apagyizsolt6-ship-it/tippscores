package com.example.tippscores.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object NotificationHelper {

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
        text: String
    ) {
        show(context, CHANNEL_ID, notificationId, title, text, vibrate = true)
    }

    fun showReminderNotification(
        context: Context,
        notificationId: Int,
        title: String,
        text: String
    ) {
        show(context, REMINDER_CHANNEL_ID, notificationId, title, text, vibrate = false)
    }

    /** Értesítés, amelynek koppintása a megadott Intentet indítja (pl. megosztási ablakot). */
    fun showWithIntent(
        context: Context,
        notificationId: Int,
        title: String,
        text: String,
        intent: Intent
    ) {
        ensureChannel(context)
        val pending = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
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
        vibrate: Boolean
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
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setPriority(
                    if (vibrate) NotificationCompat.PRIORITY_HIGH
                    else NotificationCompat.PRIORITY_DEFAULT
                )
                .setCategory(
                    if (vibrate) NotificationCompat.CATEGORY_EVENT
                    else NotificationCompat.CATEGORY_REMINDER
                )
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)

        if (vibrate) {
            builder.setVibrate(GoalFeedback.PATTERN)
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
