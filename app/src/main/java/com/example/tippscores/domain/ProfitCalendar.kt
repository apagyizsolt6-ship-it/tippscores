package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import java.util.Calendar

/** Egy nap összesítése a profit naptárban. */
data class CalendarDay(val day: Int, val profit: Double, val slips: Int)

/** Napi eredmények egy hónapra: a lezárt szelvények a leadásuk napján számítanak. */
object ProfitCalendar {

    /** A hónap napjai, amelyeken volt lezárt szelvény. A hónap 0 alapú (Calendar.MONTH). */
    fun month(slips: List<Slip>, year: Int, month: Int): Map<Int, CalendarDay> {
        val cal = Calendar.getInstance()
        val out = HashMap<Int, CalendarDay>()
        slips.forEach { slip ->
            val profit = slip.profit ?: return@forEach
            cal.timeInMillis = slip.createdAt
            if (cal.get(Calendar.YEAR) != year || cal.get(Calendar.MONTH) != month) return@forEach
            val d = cal.get(Calendar.DAY_OF_MONTH)
            val old = out[d]
            out[d] = CalendarDay(d, (old?.profit ?: 0.0) + profit, (old?.slips ?: 0) + 1)
        }
        return out
    }

    fun daysIn(year: Int, month: Int): Int {
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(year, month, 1)
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    /** Hány üres cella előzi meg a hónap elsejét, ha a hét hétfővel kezdődik (hétfő = 0). */
    fun leadingBlanks(year: Int, month: Int): Int {
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(year, month, 1)
        return (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
    }

    /** Legkorábbi hónap, amelyben van lezárt szelvény: (év, hónap); null, ha nincs. */
    fun earliest(slips: List<Slip>): Pair<Int, Int>? {
        val first = slips.filter { it.profit != null }.minOfOrNull { it.createdAt } ?: return null
        val cal = Calendar.getInstance()
        cal.timeInMillis = first
        return cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
    }
}
