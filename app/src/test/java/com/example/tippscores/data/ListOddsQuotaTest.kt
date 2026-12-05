package com.example.tippscores.data

import com.example.tippscores.data.repository.ListOddsService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListOddsQuotaTest {

    private val hour = 60 * 60 * 1000L

    @Test
    fun newDayAlwaysAllowed() {
        val now = System.currentTimeMillis()
        assertTrue(ListOddsService.allowed(0, 0, 0L, now))
        assertTrue(ListOddsService.allowed(ListOddsService.dayKey(now) - 1, 5, now, now))
    }

    @Test
    fun atMostTwoPerDay_withGap() {
        val now = System.currentTimeMillis()
        val day = ListOddsService.dayKey(now)
        assertFalse(ListOddsService.allowed(day, 1, now - hour, now))
        assertTrue(ListOddsService.allowed(day, 1, now - 6 * hour, now))
        assertFalse(ListOddsService.allowed(day, 2, now - 20 * hour, now))
    }

    @Test
    fun limitIsTwo() {
        assertEquals(2, ListOddsService.MAX_FETCHES_PER_DAY)
    }
}
