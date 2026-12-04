package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.BotStore
import com.example.tippscores.data.local.PaperStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.BotEngine
import com.example.tippscores.domain.BotPlan
import com.example.tippscores.domain.ValueTip
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A Bot napi futása: a friss értékes tippekből javaslatot készít, papír-szelvényként rögzíti, és értesít. */
object BotRunner {

    private const val NOTIFICATION_ID = 9510

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    /** A keret Ft-ban; 0, ha nincs beállítva. */
    fun bankroll(context: Context): Double {
        val store = BankrollStore(context)
        return if (store.configured) BankrollStore.current(store.effectiveInitial, SlipStore(context).slips()) else 0.0
    }

    /** A javaslat papír-szelvénye (a valódi szelvénytől független azonosítóval). */
    fun paperSlip(plan: BotPlan): Slip = Slip(
        id = "paper-${plan.createdAt}",
        createdAt = plan.createdAt,
        stake = plan.stake,
        legs = plan.legs,
        name = "🤖 Bot (papír)",
        tags = listOf("🤖 Bot")
    )

    /**
     * Napi egyszeri javaslat. @return true, ha új javaslat készült.
     * [force] = kézi indítás: a mai javaslatot is újraszámolja.
     */
    fun run(context: Context, tips: List<ValueTip>, force: Boolean = false, notify: Boolean = true): Boolean {
        val app = context.applicationContext
        val store = BotStore(app)
        val config = store.config()
        if (!config.enabled && !force) return false
        val day = today()
        if (!force && store.lastDay == day) return false

        val now = System.currentTimeMillis()
        val plan = BotEngine.plan(tips, config, bankroll(app), day, now) ?: return false

        store.savePlan(plan)
        store.lastDay = day
        PaperStore(app).add(paperSlip(plan))

        if (notify) {
            val text = plan.legs.joinToString("\n") { it.label + " @" + String.format(Locale.US, "%.2f", it.odd) } +
                "\nSzorzó @" + String.format(Locale.US, "%.2f", plan.combinedOdd) + " • tét " + plan.stake + " Ft"
            NotificationHelper.showReminderNotification(
                app, NOTIFICATION_ID, "🤖 Bot-javaslat: ${plan.legs.size} lábas szelvény", text
            )
        }
        return true
    }
}
