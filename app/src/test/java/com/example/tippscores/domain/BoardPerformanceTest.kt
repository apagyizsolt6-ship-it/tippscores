package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardPerformanceTest {

    private fun e(
        key: String, board: Boolean, result: Boolean?, prob: Double = 0.7,
        units: Double = 0.0, odds: Double = 0.0, low: Double = 0.62, at: Long = 1000L
    ) = LoggedAdvisorPick(
        key = key, matchId = key, league = "HU • NB I", home = "H", away = "A", group = "1X2", label = "Tipp",
        prob = prob, quality = 70, createdAt = at, result = result,
        board = board, units = units, low = low, odds = odds, boardAt = if (board) at else 0L
    )

    @Test
    fun emptyWhenNoBoardEntries() {
        assertNull(BoardPerformance.of(listOf(e("a", false, true))))
    }

    @Test
    fun hitRateYieldAndComparison() {
        val log = listOf(
            e("1", true, true, units = 1.0, odds = 2.0),     // +1,0
            e("2", true, false, units = 1.0, odds = 1.8),    // -1,0
            e("3", true, true, units = 2.0, odds = 1.5),     // +1,0
            e("4", true, null),                              // nyitott
            e("5", false, true, prob = 0.65, at = 2000L),
            e("6", false, false, prob = 0.65, at = 2000L),
            e("7", false, false, prob = 0.52, at = 2000L)    // 58% alatt: nem számít
        )
        val t = BoardPerformance.of(log)
        assertNotNull(t)
        t!!
        assertEquals(3, t.settled)
        assertEquals(2, t.hits)
        assertEquals(1, t.open)
        assertEquals(3, t.oddsCount)
        assertEquals(4.0, t.staked, 1e-9)
        assertEquals(1.0, t.profit, 1e-9)
        assertEquals(25.0, t.yieldPercent!!, 1e-9)
        assertEquals(2, t.restSettled)
        assertEquals(1, t.restHits)
        assertTrue(t.hitPercent > t.restPercent)
    }

    @Test
    fun oldEntriesWithoutOddsHaveNoYield() {
        val t = BoardPerformance.of(listOf(e("1", true, true), e("2", true, false)))!!
        assertNull(t.yieldPercent)
        assertEquals(2, t.settled)
    }
}
