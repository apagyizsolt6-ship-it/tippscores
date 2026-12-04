package com.example.tippscores.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.tippscores.R
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.ValueTier
import com.example.tippscores.domain.ValueTip
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Kezdőképernyő widget: a legutóbbi keresés három legjobb értékes tippje, a nyitott szelvények
 * száma és a keret. A keresés végén frissül (nem hív API-t, a már kiszámolt adatokat mutatja).
 */
class TipsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            manager.updateAppWidget(id, build(context))
        }
    }

    companion object {
        /** A MainActivity ezt olvassa: melyik Tippek-fület nyissa meg (1 = Értékes tippek, 2 = Szelvény). */
        const val EXTRA_TIPS_TAB = "open_tips_tab"

        private const val PREFS = "tippscores_widget"
        private const val KEY_LINES = "lines"
        private const val KEY_AT = "at"
        private const val SEP = "\u001F"

        /** A keresés eredményéből elmenti a három legjobb tippet, és frissíti a widgeteket. */
        fun publish(context: Context, tips: List<ValueTip>) {
            try {
                val top = tips
                    .filter { it.tier != ValueTier.SUSPICIOUS && it.edge > 0.0 }
                    .sortedByDescending { it.rank }
                    .take(3)
                val lines = top.map { tip ->
                    val outcome = if (tip.market.contains("1X2")) {
                        when (tip.outcome) {
                            "Hazai" -> tip.homeTeam
                            "Vendég" -> tip.awayTeam
                            else -> "Döntetlen"
                        }
                    } else {
                        tip.market.substringBefore(" (") + ": " + tip.outcome
                    }
                    val edge = Math.round(tip.edge * 100).toInt()
                    tip.kickoff + " " + tip.homeTeam + " – " + tip.awayTeam + SEP +
                        outcome + " @" + String.format(Locale.US, "%.2f", tip.odd) +
                        " · " + (if (edge >= 0) "+" else "") + edge + "% · " + tip.confidence + " pont"
                }
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_LINES, lines.joinToString("\n"))
                    .putLong(KEY_AT, System.currentTimeMillis())
                    .apply()
                refresh(context)
            } catch (_: Exception) {
            }
        }

        /** Újrarajzolja az összes kihelyezett widgetet (pl. szelvény leadása után). */
        fun refresh(context: Context) {
            try {
                val app = context.applicationContext
                val manager = AppWidgetManager.getInstance(app)
                val ids = manager.getAppWidgetIds(ComponentName(app, TipsWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val views = build(app)
                for (id in ids) manager.updateAppWidget(id, views)
            } catch (_: Exception) {
            }
        }

        /** Az app megnyitása a megadott Tippek-fülön; a requestCode különbözteti meg a PendingIntenteket. */
        internal fun openTab(context: Context, tab: Int, requestCode: Int): PendingIntent? {
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_TIPS_TAB, tab)
            } ?: return null
            return PendingIntent.getActivity(
                context, requestCode, launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun build(context: Context): RemoteViews {
            val app = context.applicationContext
            val views = RemoteViews(app.packageName, R.layout.widget_tips)
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

            val lines = (prefs.getString(KEY_LINES, "") ?: "")
                .split("\n").filter { it.isNotBlank() }
            val ids = intArrayOf(R.id.widget_tip1, R.id.widget_tip2, R.id.widget_tip3)

            for ((index, viewId) in ids.withIndex()) {
                val line = lines.getOrNull(index)
                if (line == null) {
                    views.setTextViewText(
                        viewId,
                        if (index == 0) "Még nincs friss tipp – nyisd meg az appot a kereséshez." else ""
                    )
                } else {
                    views.setTextViewText(viewId, line.replace(SEP, "\n"))
                }
            }

            var footer = ""
            try {
                val slips = SlipStore(app).slips()
                val open = slips.count { it.status == SlipStatus.OPEN }
                footer += "Nyitott szelvény: $open"
                val bankroll = BankrollStore(app)
                if (bankroll.configured) {
                    footer += " · Keret: " +
                        String.format(Locale.US, "%.0f", BankrollStore.current(bankroll.effectiveInitial, slips)) + " Ft"
                }
            } catch (_: Exception) {
            }
            val at = prefs.getLong(KEY_AT, 0L)
            if (at > 0L) {
                footer += " · frissítve " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))
            }
            views.setTextViewText(R.id.widget_footer, footer)

            // Koppintásra a megfelelő képernyő nyílik: a tippekre az Értékes tippek, a láblécre a Szelvény fül
            openTab(app, 1, 11)?.let { pending ->
                views.setOnClickPendingIntent(R.id.widget_root, pending)
                views.setOnClickPendingIntent(R.id.widget_title, pending)
                for (viewId in ids) views.setOnClickPendingIntent(viewId, pending)
            }
            openTab(app, 2, 12)?.let { views.setOnClickPendingIntent(R.id.widget_footer, it) }
            return views
        }
    }
}
