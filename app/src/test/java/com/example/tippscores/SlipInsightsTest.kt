package com.example.tippscores

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.domain.SlipInsights
import org.junit.Assert.assertEquals
import org.junit.Test

class SlipInsightsTest {

    private fun leg(id: String, odd: Double, won: Boolean?) = SlipLeg(
        matchId = id,
        homeTeam = "H$id",
        awayTeam = "A$id",
        market = "Mérkőzés kimenetele (1X2)",
        outcome = "Hazai",
        odd = odd,
        modelProb = 0.5,
        marketProb = 0.5,
        won = won
    )

    /** Egy lábas szelvény: nyert vagy vesztett. */
    private fun slip(id: String, at: Long, stake: Int, odd: Double, won: Boolean?) =
        Slip(id, at, stake, listOf(leg(id, odd, won)))

    @Test
    fun empty_hasOnlyStartingPoint() {
        val i = SlipInsights.from(emptyList())
        assertEquals(0, i.settled)
        assertEquals(listOf(0.0), i.cumulative)
        assertEquals(0, i.currentStreak)
    }

    @Test
    fun openSlips_areIgnored() {
        val i = SlipInsights.from(listOf(slip("a", 1, 1000, 2.0, null)))
        assertEquals(0, i.settled)
    }

    @Test
    fun cumulative_followsCreationOrder() {
        val i = SlipInsights.from(
            listOf(
                slip("b", 2, 1000, 2.0, true),   // +1000
                slip("a", 1, 1000, 2.0, false),  // -1000
                slip("c", 3, 1000, 3.0, true)    // +2000
            )
        )
        assertEquals(listOf(0.0, -1000.0, 0.0, 2000.0), i.cumulative)
        assertEquals(3, i.settled)
        assertEquals(2, i.wins)
        assertEquals(66.6, i.winRatePercent, 0.1)
        assertEquals(2000.0, i.bestWin, 0.001)
        assertEquals(-1000.0, i.worstLoss, 0.001)
        assertEquals(2.333, i.avgOdd, 0.01)
    }

    @Test
    fun streaks_currentAndBest() {
        val i = SlipInsights.from(
            listOf(
                slip("1", 1, 1000, 2.0, true),
                slip("2", 2, 1000, 2.0, true),
                slip("3", 3, 1000, 2.0, true),
                slip("4", 4, 1000, 2.0, false),
                slip("5", 5, 1000, 2.0, false)
            )
        )
        assertEquals(-2, i.currentStreak)
        assertEquals(3, i.bestWinStreak)
    }

    @Test
    fun streak_winsAtTheEnd() {
        val i = SlipInsights.from(
            listOf(
                slip("1", 1, 1000, 2.0, false),
                slip("2", 2, 1000, 2.0, true),
                slip("3", 3, 1000, 2.0, true)
            )
        )
        assertEquals(2, i.currentStreak)
    }
}
