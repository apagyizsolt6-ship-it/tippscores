package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.FibStore
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.FibSeries
import java.util.Calendar

/**
 * Fibonacci-emlékeztető: ha egy sorozat félúton áll (nem az 1. szinten), nincs nyitott szelvénye,
 * naponta egyszer (10 és 20 óra között) jelzi a következő szintet és tétet.
 */
object FibReminder {

    fun run(context: Context) {
        val app = context.applicationContext
        val now = Calendar.getInstance()
        val hour = now.get(Calendar.HOUR_OF_DAY)
        if (hour < 10 || hour >= 20) return
        val cfgs = FibStore(app).all().filter { it.remind }
        if (cfgs.isEmpty()) return

        val day = now.get(Calendar.YEAR) * 1000 + now.get(Calendar.DAY_OF_YEAR)
        val prefs = app.getSharedPreferences("tippscores_fib_remind", Context.MODE_PRIVATE)
        val slips = SlipStore(app).slips()
        val edit = prefs.edit()
        var any = false
        for (cfg in cfgs) {
            if (prefs.getInt("day_" + cfg.label, 0) == day) continue
            val st = FibSeries.replay(slips, cfg)
            if (st.pending != null || st.level <= 1) continue
            val adv = FibSeries.advice(st, cfg, null)
            // A fék fölött nem buzdít a következő tétre
            if (com.example.tippscores.domain.FibBrake.over(adv.stake.toLong(), FibStore(app).brake())) continue
            val next = (if (adv.recovery) "legalább " else "") + FibSeries.money(adv.stake.toDouble())
            NotificationHelper.showReminderNotification(
                app, 9800 + (cfg.label.hashCode() and 0xFFF),
                "🔢 #${cfg.label}: ma még nincs feladva",
                "${st.level}. szint, következő tét: $next" + (adv.warning?.let { "\n$it" } ?: "")
            )
            edit.putInt("day_" + cfg.label, day)
            any = true
        }
        if (any) edit.apply()
    }
}
