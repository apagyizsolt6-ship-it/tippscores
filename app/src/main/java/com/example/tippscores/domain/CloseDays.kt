package com.example.tippscores.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Melyik napok meccslistáját kell lekérni, hogy a nyitott tippek lezárhatók legyenek. */
object CloseDays {
    /** [kickoff]: a kezdés, ha ismert; [placed]: a szelvény feladása. */
    class Leg(val kickoff: Long?, val placed: Long)

    private const val MIN = 60_000L
    /** Ennyivel a kezdés után lehet először vége a meccsnek. */
    private const val PLAY_MS = 100 * MIN

    fun dateOf(now: Long, offset: Int): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, offset) }.time)

    private fun offsetOf(now: Long, at: Long): Int {
        fun noon(t: Long) = Calendar.getInstance().apply { time = Date(t); set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        return Math.round((noon(at) - noon(now)) / 86_400_000.0).toInt()
    }

    /** [last]: mikor kérte utoljára az adott dátumot (yyyyMMdd); 0, ha még nem. A legfrissebb nap van elöl. */
    fun due(legs: List<Leg>, now: Long, last: (String) -> Long): List<Int> {
        val days = LinkedHashSet<Int>()
        // Ismeretlen kezdésnél lehet, hogy a meccs még hátra van: azért nem kérdez sűrűn
        var sure = false
        legs.forEach { l ->
            val at = l.kickoff
            if (at != null) {
                if (now - at < PLAY_MS) return@forEach
                val d = offsetOf(now, at)
                days += d
                if (d == 0) sure = true
                // Az éjfél utáni meccs az adatforrásnál még az előző naphoz tartozhat
                if (Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.HOUR_OF_DAY) < 3) days += d - 1
            } else for (d in offsetOf(now, l.placed).coerceIn(-7, 0)..0) days += d
        }
        return days.filter { it in -7..0 }.sortedDescending().filter { d ->
            now - last(dateOf(now, d)) >= (if (d == 0) (if (sure) 10 else 60) * MIN else if (d == -1) 30 * MIN else 360 * MIN)
        }
    }
}
