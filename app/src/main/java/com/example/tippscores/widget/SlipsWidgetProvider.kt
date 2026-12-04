package com.example.tippscores.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import com.example.tippscores.R
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.RiskGuard
import java.util.Locale

/** Kezdőképernyő widget: a nyitott szelvények állása, a keret és a kockázati kép. */
class SlipsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            manager.updateAppWidget(id, build(context))
        }
    }

    companion object {

        fun refresh(context: Context) {
            try {
                val app = context.applicationContext
                val manager = AppWidgetManager.getInstance(app)
                val ids = manager.getAppWidgetIds(ComponentName(app, SlipsWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val views = build(app)
                for (id in ids) manager.updateAppWidget(id, views)
            } catch (_: Exception) {
            }
        }

        /** Egy nyitott szelvény egysoros összefoglalója. */
        internal fun describe(slip: Slip): String {
            val decided = slip.legs.count { it.won != null }
            val won = slip.legs.count { it.won == true }
            return slip.legs.size.toString() + " tipp @" + String.format(Locale.US, "%.2f", slip.combinedOdd) +
                " · " + slip.stake + " Ft\n" + decided + "/" + slip.legs.size + " eldőlt, " + won + " jó"
        }

        private fun build(context: Context): RemoteViews {
            val app = context.applicationContext
            val views = RemoteViews(app.packageName, R.layout.widget_slips)
            val lineIds = intArrayOf(R.id.slips_line1, R.id.slips_line2, R.id.slips_line3)

            var footer = ""
            try {
                val slips = SlipStore(app).slips()
                val open = slips.filter { it.status == SlipStatus.OPEN }.sortedByDescending { it.createdAt }

                for ((index, viewId) in lineIds.withIndex()) {
                    val slip = open.getOrNull(index)
                    views.setTextViewText(
                        viewId,
                        when {
                            slip != null -> describe(slip)
                            index == 0 -> "Nincs nyitott szelvény."
                            else -> ""
                        }
                    )
                }
                if (open.size > 3) footer += "+${open.size - 3} további · "

                val bankroll = BankrollStore(app)
                if (bankroll.configured) {
                    footer += "Keret: " +
                        String.format(Locale.US, "%.0f", BankrollStore.current(bankroll.effectiveInitial, slips)) + " Ft"
                    val risk = RiskGuard.snapshot(slips, bankroll.effectiveInitial)
                    risk.exposureShare?.let {
                        footer += " · kitettség " + String.format(Locale.US, "%.0f%%", it * 100)
                    }
                    if (risk.warnings.any { it.severity >= 2 }) footer += " ⚠"
                } else {
                    footer += "Állítsd be a keretet a Szelvény fülön."
                }
            } catch (_: Exception) {
            }
            views.setTextViewText(R.id.slips_footer, footer)

            // Koppintásra a Szelvény fül nyílik meg
            TipsWidgetProvider.openTab(app, 2, 21)?.let { pending ->
                views.setOnClickPendingIntent(R.id.slips_root, pending)
                views.setOnClickPendingIntent(R.id.slips_title, pending)
                for (viewId in lineIds) views.setOnClickPendingIntent(viewId, pending)
                views.setOnClickPendingIntent(R.id.slips_footer, pending)
            }
            return views
        }
    }
}
