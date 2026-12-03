package com.example.tippscores

import com.example.tippscores.data.local.SlipLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipLegOddsTest {

    private fun leg(allOdds: String?) = SlipLeg(
        matchId = "1", homeTeam = "A", awayTeam = "B", market = "Mérkőzés kimenetele (1X2)",
        outcome = "Hazai", odd = 2.1, modelProb = 0.5, marketProb = 0.45, allOdds = allOdds
    )

    @Test
    fun parsesAllOutcomes() {
        val list = leg("Hazai=2.10;Döntetlen=3.40;Vendég=3.20").marketOutcomes
        assertEquals(3, list.size)
        assertEquals("Döntetlen" to 3.40, list[1])
    }

    @Test
    fun oldLegsHaveNoOutcomes() {
        assertTrue(leg(null).marketOutcomes.isEmpty())
        assertTrue(leg("hibás").marketOutcomes.isEmpty())
    }
}
