package com.example.tippscores.data.local

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Az app által elküldött StatPal-lekérdezések napi számlálója (csak a valódi hálózati
 * kérések, a gyorsítótárból kiszolgáltak nem). A szerver oldali számláló a Beállításokban
 * külön látszik; ez a helyi, naponkénti bontást adja.
 */
object ApiUsageStats {

    private const val PREFS = "tippscores_api_usage"
    private const val KEEP_DAYS = 30

    private val dayFormat = SimpleDateFormat("yyyyMMdd", Locale.US)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(offsetDays: Int = 0): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -offsetDays)
        return "d_" + dayFormat.format(cal.time)
    }

    @Synchronized
    fun record(context: Context) {
        val p = prefs(context)
        val k = key()
        p.edit().putInt(k, p.getInt(k, 0) + 1).apply()
    }

    fun today(context: Context): Int = prefs(context).getInt(key(), 0)

    /** Az elmúlt napok (régebbi → újabb): (felirat, darab). */
    fun lastDays(context: Context, days: Int): List<Pair<String, Int>> {
        val p = prefs(context)
        val label = SimpleDateFormat("MM.dd.", Locale.getDefault())
        return (days - 1 downTo 0).map { back ->
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, -back)
            label.format(Date(cal.timeInMillis)) to p.getInt(key(back), 0)
        }
    }

    /** Régi napok törlése (ritkán hívjuk). */
    @Synchronized
    fun prune(context: Context) {
        val p = prefs(context)
        val limit = "d_" + dayFormat.format(
            Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -KEEP_DAYS) }.time
        )
        val editor = p.edit()
        p.all.keys.filter { it.startsWith("d_") && it < limit }.forEach { editor.remove(it) }
        editor.apply()
    }

    /** Igaz, ha a beállított napi keretet (0 = nincs korlát) a mai használat elérte. */
    fun overBudget(context: Context): Boolean {
        val budget = ApiPreferences(context.applicationContext).dailyApiBudget
        return budget > 0 && today(context) >= budget
    }
}
