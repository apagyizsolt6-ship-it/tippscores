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
        }
    }

    fun showGoalNotification(
        context: Context,
        notificationId: Int,
        title: String,
        text: String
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

        val notification =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setVibrate(GoalFeedback.PATTERN)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (e: SecurityException) {
            // Nincs POST_NOTIFICATIONS engedély megadva - csendben elnyeljük.
            // A háttérellenőrzés legközelebb újra megpróbálja, ha időközben
            // megadták az engedélyt.
        }
    }
}
