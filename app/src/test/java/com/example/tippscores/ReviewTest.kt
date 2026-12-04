package com.example.tippscores

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.domain.LeagueRecord
import com.example.tippscores.domain.WhatIf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ReviewTest {

    private fun leg(id: String, odd: Double, won: Boolean?, league: String = "L") = SlipLeg(
        matchId = id, homeTeam = "H$id", awayTeam = "A$id", leagueName = league,
        market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai",
        odd = odd, modelProb = 0.5, marketProb = 0.5, won = won
    )

    @Test
    fun whatIf_singleLostLeg() {
        val slip = Slip("s", 0L, 1000, listOf(leg("1", 2.0, true), leg("2", 1.5, true), leg("3", 3.0, false)))
        val r = WhatIf.forSlip(slip)
        assertNotNull(r)
        assertEquals("3", r!!.culprit.matchId)
        assertEquals(3000.0, r.payoutWithout, 0.001)
        assertEquals(2000.0, r.profitWithout, 0.001)
    }

    @Test
    fun whatIf_twoLostLegs_isNull() {
        val slip = Slip("s", 0L, 1000, listOf(leg("1", 2.0, false), leg("2", 1.5, false)))
        assertNull(WhatIf.forSlip(slip))
    }

    @Test
    fun whatIf_wonSlip_isNull() {
        val slip = Slip("s", 0L, 1000, listOf(leg("1", 2.0, true), leg("2", 1.5, true)))
        assertNull(WhatIf.forSlip(slip))
    }

    @Test
    fun leagueRecord_unitsAndMinimum() {
        val slips = listOf(
            Slip("a", 1L, 1000, listOf(leg("1", 2.0, true, "A-liga"), leg("2", 2.0, true, "A-liga"), leg("3", 2.0, false, "A-liga"))),
            Slip("b", 2L, 1000, listOf(leg("4", 2.0, false, "B-liga"), leg("5", 2.0, false, "B-liga"), leg("6", 2.0, false, "B-liga"))),
            Slip("c", 3L, 1000, listOf(leg("7", 2.0, true, "C-liga")))
        )
        val stats = LeagueRecord.from(slips)
        assertEquals(2, stats.size) // a C-liga csak 1 láb: kimarad
        assertEquals("A-liga", stats[0].league)
        assertEquals(1.0, stats[0].units, 0.001) // +1 +1 −1
        assertEquals("B-liga", stats[1].league)
        assertEquals(-3.0, stats[1].units, 0.001)
        assertEquals(67.0, stats[0].hitRatePercent, 0.5)
    }
}
