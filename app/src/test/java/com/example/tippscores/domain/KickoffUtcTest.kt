package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class KickoffUtcTest {

    private fun utc(h: Int, m: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 5, h, m, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun rawStatusIsUtc_notDeviceLocal() {
        // 15:30 UTC-kor a 16:00 UTC-s kezdés 30 perc, függetlenül az időzónától
        assertEquals(30, KickoffTime.minutesUntilUtc("16:00", utc(15, 30)))
        assertEquals(90, KickoffTime.minutesUntilUtc("17:00", utc(15, 30)))
    }

    @Test
    fun alreadyStartedAndNextDay() {
        assertEquals(0, KickoffTime.minutesUntilUtc("15:00", utc(15, 30)))
        assertEquals(60, KickoffTime.minutesUntilUtc("00:30", utc(23, 30)))
        assertNull(KickoffTime.minutesUntilUtc("LIVE", utc(15, 30)))
        assertNull(KickoffTime.minutesUntilUtc("25:00", utc(15, 30)))
    }

    @Test
    fun independentOfDefaultTimeZone() {
        val old = TimeZone.getDefault()
        try {
            for (id in listOf("Europe/Budapest", "America/New_York", "Asia/Tokyo")) {
                TimeZone.setDefault(TimeZone.getTimeZone(id))
                assertEquals(id, 45, KickoffTime.minutesUntilUtc("16:15", utc(15, 30)))
            }
        } finally {
            TimeZone.setDefault(old)
        }
    }
}
