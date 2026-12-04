package com.example.tippscores.data.local

import android.content.Context
import java.util.Calendar

/**
 * Csendes órák: a megadott időszakban az app nem küld értesítést (éjszakai némítás).
 * Az éjfélen átnyúló sáv is megadható (pl. 23:00 – 07:00).
 */
object QuietHours {
    const val PREFS = "tippscores_quiet_hours"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = prefs(context).getBoolean("on", false)
    fun setEnabled(context: Context, v: Boolean) = prefs(context).edit().putBoolean("on", v).apply()

    /** A sáv kezdő órája (0–23). */
    fun startHour(context: Context): Int = prefs(context).getInt("start", 23)
    fun setStartHour(context: Context, h: Int) = prefs(context).edit().putInt("start", ((h % 24) + 24) % 24).apply()

    /** A sáv záró órája (0–23): ekkor már újra szólhat az app. */
    fun endHour(context: Context): Int = prefs(context).getInt("end", 7)
    fun setEndHour(context: Context, h: Int) = prefs(context).edit().putInt("end", ((h % 24) + 24) % 24).apply()

    /** Átengedi-e a gól, piros lap és egyéb meccsesemény-értesítéseket a csendes órákban is. */
    fun allowGoals(context: Context): Boolean = prefs(context).getBoolean("goals", false)
    fun setAllowGoals(context: Context, v: Boolean) = prefs(context).edit().putBoolean("goals", v).apply()

    /** Igaz, ha az adott óra a [start, end) sávba esik; ha a kettő egyenlő, nincs csendes sáv. */
    fun isQuiet(hour: Int, start: Int, end: Int): Boolean = when {
        start == end -> false
        start < end -> hour in start until end
        else -> hour >= start || hour < end
    }

    /** Igaz, ha az értesítést most el kell nyomni. [goal]: meccsesemény-értesítés (gól, lap, kezdés…). */
    fun mutes(context: Context, goal: Boolean, now: Long = System.currentTimeMillis()): Boolean {
        if (!enabled(context)) return false
        if (goal && allowGoals(context)) return false
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        return isQuiet(cal.get(Calendar.HOUR_OF_DAY), startHour(context), endHour(context))
    }
}
