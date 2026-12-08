package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.ValueTip
import com.example.tippscores.domain.toSlipLeg
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Az értékes tipp értesítés „Szelvényre” gombja: az app megnyitása nélkül a szelvény
 * piszkozatába teszi az értesítésben szereplő tippeket, és az értesítést visszajelzésre cseréli.
 */
class SlipDraftReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val json = intent.getStringExtra(EXTRA_LEGS) ?: return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)

        val legs: List<SlipLeg> = try {
            val type = object : TypeToken<List<SlipLeg>>() {}.type
            Gson().fromJson<List<SlipLeg>?>(json, type).orEmpty().filterNotNull()
        } catch (e: Exception) {
            AppLog.warn("SlipDraftReceiver", e)
            emptyList()
        }
        if (legs.isEmpty()) return

        val store = SlipStore(context)
        legs.forEach { store.addToDraft(it) }
        val total = store.draft().size

        val lines = legs.joinToString("\n") { leg ->
            "• ${leg.homeTeam} – ${leg.awayTeam}: ${leg.outcome} @ " +
                String.format(java.util.Locale.US, "%.2f", leg.odd)
        }
        NotificationHelper.showReminderNotification(
            context.applicationContext,
            notificationId,
            "✅ Szelvényre téve (${legs.size} tipp)",
            lines + "\nA piszkozaton most $total tipp van. A szorzó a jelzéskori érték: " +
                "leadás előtt ellenőrizd az irodánál."
        )
    }

    companion object {
        private const val EXTRA_LEGS = "legs_json"
        private const val EXTRA_NOTIFICATION_ID = "notification_id"

        /** A „Szelvényre” gomb művelete a megadott tippekhez; null, ha nincs tipp. */
        fun action(
            context: Context,
            notificationId: Int,
            tips: List<ValueTip>,
            labelOverride: String? = null
        ): NotificationCompat.Action? {
            if (tips.isEmpty()) return null
            val app = context.applicationContext
            val intent = Intent(app, SlipDraftReceiver::class.java).apply {
                putExtra(EXTRA_LEGS, Gson().toJson(tips.map { it.toSlipLeg() }))
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
            val pending = PendingIntent.getBroadcast(
                app,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val label = labelOverride
                ?: if (tips.size == 1) "➕ Szelvényre" else "➕ Mind a ${tips.size} szelvényre"
            return NotificationCompat.Action.Builder(android.R.drawable.ic_input_add, label, pending).build()
        }
    }
}
