package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.ValueTipLogStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** A nap összefoglalója: a lezárt értékes tippek és a ma feladott szelvények. */
data class DaySummary(
    val tipsSettled: Int,
    val tipsWon: Int,
    /** 1 egységes tétekkel számolt hozam. */
    val tipsProfit: Double,
    val slipsPlaced: Int,
    val slipsSettled: Int,
    val slipsOpen: Int,
    val slipsProfit: Double,
    /** Aktuális keret; null, ha nincs beállítva. */
    val bankroll: Double?
) {
    val isEmpty: Boolean get() = tipsSettled == 0 && slipsPlaced == 0

    fun title(): String = "🌙 A mai nap összefoglalója"

    fun text(): String {
        val parts = mutableListOf<String>()
        if (tipsSettled > 0) {
            parts += "Értékes tippek: $tipsWon/$tipsSettled bejött (" + signed(tipsProfit, 2) + " egység)"
        }
        if (slipsPlaced > 0) {
            var s = "Szelvények: $slipsPlaced feladva"
            if (slipsSettled > 0) s += ", " + signed(slipsProfit, 0) + " Ft lezárva"
            if (slipsOpen > 0) s += ", $slipsOpen még nyitott"
            parts += s
        }
        if (bankroll != null) parts += "Keret: " + String.format(Locale.US, "%.0f", bankroll) + " Ft"
        return parts.joinToString(" • ")
    }

    private fun signed(v: Double, decimals: Int): String =
        (if (v >= 0) "+" else "") + String.format(Locale.US, "%.${decimals}f", v)
}

object DailySummary {

    const val NOTIFICATION_ID = 9820
    private const val FROM_HOUR = 21

    /** Tiszta számítás (tesztelhető): a megadott nap kezdete óta keletkezett tippekből és szelvényekből. */
    fun build(
        dayStart: Long,
        tips: List<LoggedValueTip>,
        slips: List<Slip>,
        bankroll: Double?
    ): DaySummary {
        val todaysTips = tips.filter { it.createdAt >= dayStart && it.won != null }
        val won = todaysTips.count { it.won == true }
        val profit = todaysTips.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 }

        val todaysSlips = slips.filter { it.createdAt >= dayStart }
        val settled = todaysSlips.filter { it.status != SlipStatus.OPEN }
        return DaySummary(
            tipsSettled = todaysTips.size,
            tipsWon = won,
            tipsProfit = profit,
            slipsPlaced = todaysSlips.size,
            slipsSettled = settled.size,
            slipsOpen = todaysSlips.size - settled.size,
            slipsProfit = settled.sumOf { it.profit ?: 0.0 },
            bankroll = bankroll
        )
    }

    fun dayStart(now: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun run(context: Context) {
        val appContext = context.applicationContext
        val prefs = ApiPreferences(appContext)
        if (!prefs.dailySummaryNotify) return

        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        if (cal.get(Calendar.HOUR_OF_DAY) < FROM_HOUR) return

        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        if (prefs.lastDailySummaryDay == today) return

        val slips = SlipStore(appContext).slips()
        val bankrollStore = BankrollStore(appContext)
        val bankroll =
            if (bankrollStore.configured) BankrollStore.current(bankrollStore.effectiveInitial, slips) else null

        val summary = build(dayStart(now), ValueTipLogStore(appContext).all(), slips, bankroll)

        // Akkor is megjegyezzük a napot, ha nincs mit jelenteni: ne próbálkozzon 15 percenként.
        prefs.lastDailySummaryDay = today
        if (summary.isEmpty) return

        NotificationHelper.showReminderNotification(
            appContext, NOTIFICATION_ID, summary.title(), summary.text()
        )
    }
}
