package com.example.tippscores.domain

import com.example.tippscores.data.model.FormMatch
import java.util.Calendar
import java.util.TimeZone

/**
 * Pihenőnapok: hány napja játszott utoljára a csapat. A sűrű menetrend (3 nap vagy kevesebb)
 * kissé csökkenti a várható gólokat; a hatás szándékosan kicsi (legfeljebb 4,5%).
 */
object RestDays {

    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** "03.12.2025" (nap.hó.év) -> napkezdet UTC-ben; null, ha nem értelmezhető. */
    fun parseDate(text: String): Long? {
        val parts = text.trim().split(".")
        if (parts.size < 3) return null
        val d = parts[0].trim().toIntOrNull() ?: return null
        val m = parts[1].trim().toIntOrNull() ?: return null
        val y = parts[2].trim().take(4).toIntOrNull() ?: return null
        if (y < 2000 || m !in 1..12 || d !in 1..31) return null
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.clear()
        cal.set(y, m - 1, d)
        return cal.timeInMillis
    }

    /** Napok a legutóbbi (nem jövőbeli) meccs óta; null, ha nincs értelmezhető dátum. */
    fun daysSinceLast(matches: List<FormMatch>, now: Long): Int? {
        val last = matches.mapNotNull { parseDate(it.date) }.filter { it <= now }.maxOrNull() ?: return null
        val days = ((now - last) / DAY_MS).toInt()
        // 0 nap = a mai meccs eredménye már a formában van: nem pihenőnap-adat
        return if (days in 1..30) days else null
    }

    /** A várható gólok szorzója: 1 nap 0,955, 2 nap 0,97, 3 nap 0,985, 4+ nap 1,0. */
    fun factor(days: Int?): Double {
        if (days == null || days >= 4) return 1.0
        return 1.0 - 0.015 * (4 - days.coerceAtLeast(1)).coerceIn(0, 3)
    }
}
