package com.example.tippscores

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.domain.CashOut
import com.example.tippscores.domain.LegNow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CashOutTest {

    private fun leg(id: String, odd: Double = 2.0) = SlipLeg(
        matchId = id, homeTeam = "H$id", awayTeam = "A$id",
        market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai",
        odd = odd, modelProb = 0.5, marketProb = 0.5
    )

    private fun slip() = Slip("s", 0L, 1000, listOf(leg("1"), leg("2")))

    @Test
    fun wonLeg_andPendingLeg() {
        // 4000 * 0,5 * 0,92
        val v = CashOut.estimate(slip(), listOf(LegNow.WON, LegNow.PENDING))
        assertEquals(1840.0, v!!, 0.001)
    }

    @Test
    fun lostLeg_hasNoCashOut() {
        assertNull(CashOut.estimate(slip(), listOf(LegNow.LOST, LegNow.PENDING)))
    }

    @Test
    fun winning_isWorthMoreThanLosing() {
        val up = CashOut.estimate(slip(), listOf(LegNow.WON, LegNow.WINNING))!!
        val down = CashOut.estimate(slip(), listOf(LegNow.WON, LegNow.LOSING))!!
        assertTrue(up > down)
    }

    @Test
    fun neverAboveFullPayout() {
        val v = CashOut.estimate(slip(), listOf(LegNow.WON, LegNow.WON))!!
        assertTrue(v <= 4000.0)
    }

    @Test
    fun systemSlip_isNull() {
        val s = Slip("s", 0L, 1000, listOf(leg("1"), leg("2"), leg("3")), system = "Trixie", systemSizes = listOf(2, 3))
        assertNull(CashOut.estimate(s, listOf(LegNow.PENDING, LegNow.PENDING, LegNow.PENDING)))
    }
}
