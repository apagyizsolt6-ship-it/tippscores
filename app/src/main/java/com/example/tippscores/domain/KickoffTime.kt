package com.example.tippscores.domain

import java.util.Calendar

/** A meccslista kezdési időinek ("21:00") és élő perceinek ("65'") értelmezése. */
object KickoffTime {

    private val TIME = Regex("^(\\d{1,2}):(\\d{2})$")

    /**
     * Hány perc van a „HH:mm” kezdésig. Ha az idő 3 óránál régebben elmúlt, a következő napra érti
     * (pl. este 22:30-kor a 01:00 másnap éjjel). Ha már most kellene kezdődnie, 0. Null, ha nem időpont.
     */
    fun minutesUntil(status: String, now: Calendar): Int? {
        val m = TIME.matchEntire(status.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h > 23 || min > 59) return null
        val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        var diff = h * 60 + min - nowMin
        if (diff < -180) diff += 24 * 60
        return diff.coerceAtLeast(0)
    }

    /**
     * Mint a [minutesUntil], de a NYERS API-státuszra ("18:30" = UTC). Időzónától független: a pillanatnyi
     * UTC percből számol, így a téli/nyári időszámítás sem téveszti meg.
     */
    fun minutesUntilUtc(status: String, nowMillis: Long = System.currentTimeMillis()): Int? {
        val m = TIME.matchEntire(status.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h > 23 || min > 59) return null
        val nowUtcMin = Math.floorMod(nowMillis / 60_000L, 24 * 60L).toInt()
        var diff = h * 60 + min - nowUtcMin
        if (diff < -180) diff += 24 * 60
        return diff.coerceAtLeast(0)
    }

    /**
     * Hány perce kellett volna kezdődnie a „HH:mm” meccsnek ma (a mai napon belül); null, ha nem időpont
     * vagy a kezdés még nem jött el. Az eredmény nélkül maradt, már rég elkezdődött meccsek felismerésére.
     */
    fun minutesSinceKickoff(status: String, now: Calendar): Int? {
        val m = TIME.matchEntire(status.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h > 23 || min > 59) return null
        val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val diff = nowMin - (h * 60 + min)
        return if (diff > 0) diff else null
    }

    /** Az élő állapot perce ("65'" -> 65); null, ha nem szám (pl. "HT"). */
    fun liveMinute(status: String): Int? =
        status.trim().removeSuffix("'").substringBefore('+').toIntOrNull()

    /** Emberi szöveg a hátralévő percekből. */
    fun format(minutes: Int): String = when {
        minutes <= 0 -> "most kezdődik"
        minutes < 60 -> "$minutes perc múlva"
        minutes % 60 == 0 -> "${minutes / 60} óra múlva"
        else -> "${minutes / 60} óra ${minutes % 60} perc múlva"
    }
}
