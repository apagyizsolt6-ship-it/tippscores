package com.example.tippscores.notifications

import com.example.tippscores.data.local.LoggedValueTip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailySummaryTest {

    private fun tip(at: Long, home: Int?, away: Int?, odd: Double = 2.0) = LoggedValueTip(
        key = "k$at", matchId = "m$at", league = "L", homeTeam = "H", awayTeam = "A",
        market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai",
        odd = odd, prob = 0.55, createdAt = at, finalHome = home, finalAway = away
    )

    @Test
    fun emptyDayIsEmpty() {
        assertTrue(DailySummary.build(1000L, emptyList(), emptyList(), null).isEmpty)
    }

    @Test
    fun countsOnlyTodaysSettledTips() {
        val tips = listOf(
            tip(500L, 2, 0),    // tegnapi: nem számít
            tip(1500L, 2, 0),   // nyert: +1,0
            tip(1600L, 0, 1),   // vesztett: -1
            tip(1700L, null, null) // nincs lezárva
        )
        val summary = DailySummary.build(1000L, tips, emptyList(), null)
        assertEquals(2, summary.tipsSettled)
        assertEquals(1, summary.tipsWon)
        assertEquals(0.0, summary.tipsProfit, 1e-9)
    }
}
