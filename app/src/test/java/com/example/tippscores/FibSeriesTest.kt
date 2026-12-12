package com.example.tippscores

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.domain.FibConfig
import com.example.tippscores.domain.FibSeries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FibSeriesTest {

    private fun leg(won: Boolean?, voided: Boolean = false, odd: Double = 3.0) = SlipLeg(
        matchId = "m", homeTeam = "H", awayTeam = "A",
        market = "Fogadáskészítő", outcome = "Igen + Több mint 3,5",
        odd = odd, modelProb = 0.3, marketProb = 0.3, won = won, voided = voided
    )

    private fun slip(t: Long, stake: Int, won: Boolean?, tag: String = "1GG35", voided: Boolean = false) =
        Slip("s$t", t, stake, listOf(leg(won, voided)), tags = listOf(tag))

    private val cfg = FibConfig(label = "1GG35", unit = 1000)

    @Test
    fun levels_skipSecondOne() {
        val expected = listOf(1L, 2L, 3L, 5L, 8L, 13L, 21L, 34L)
        expected.forEachIndexed { i, e -> assertEquals(e, FibSeries.units(i + 1)) }
        assertEquals(987L, FibSeries.units(15))
    }

    @Test
    fun winResetsLevel_lossRaises() {
        val s = listOf(
            slip(1, 1000, false), slip(2, 2000, false), slip(3, 3000, true), slip(4, 1000, false)
        )
        val st = FibSeries.replay(s, cfg)
        assertEquals(2, st.level)
        assertEquals(1000.0, st.cumLoss, 0.001)
        assertEquals(1, st.wins)
    }

    @Test
    fun voidKeepsLevel_openIsPending() {
        val s = listOf(slip(1, 1000, false), slip(2, 2000, true, voided = true), slip(3, 2000, null))
        val st = FibSeries.replay(s, cfg)
        assertEquals(2, st.level)
        assertNotNull(st.pending)
    }

    @Test
    fun otherTagIgnored() {
        val st = FibSeries.replay(listOf(slip(1, 1000, false, tag = "2GG35")), cfg)
        assertEquals(1, st.level)
        assertNull(st.pending)
    }

    @Test
    fun recoveryFromLevel16() {
        val losses = (1..15).map { slip(it.toLong(), FibSeries.baseStake(it, 1000).toInt(), false) }
        val st = FibSeries.replay(losses, cfg)
        assertEquals(16, st.level)
        val adv = FibSeries.advice(st, cfg, 3.0)
        assertTrue(adv.recovery)
        assertTrue(adv.stake * 2.0 >= st.cumLoss)
        assertTrue(adv.netIfWin!! >= 0.0)
    }
}
