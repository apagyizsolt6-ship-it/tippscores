package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipLiveInsightTest {

    private fun leg(market: String, outcome: String, allOdds: String? = null) = SlipLeg(
        matchId = "1", homeTeam = "A", awayTeam = "B", market = market, outcome = outcome,
        odd = 2.0, modelProb = 0.5, marketProb = 0.5, allOdds = allOdds
    )

    @Test
    fun needOverGoals() {
        assertEquals("Még 2 gól kell (jelenleg 1)", SlipLiveInsights.need(leg("Gólok 2,5", "Több mint 2,5"), 1, 0))
        assertTrue(SlipLiveInsights.need(leg("Gólok 2,5", "Több mint 2,5"), 2, 1)!!.startsWith("Bejött"))
    }

    @Test
    fun needHomeWinWhenTrailing() {
        val t = SlipLiveInsights.need(leg("Mérkőzés kimenetele (1X2)", "Hazai"), 0, 1)!!
        assertTrue(t.startsWith("Még 2 hazai gól"))
    }

    @Test
    fun liveProbabilityMonotonicWithLead() {
        val l = leg("Mérkőzés kimenetele (1X2)", "Hazai")
        val ahead = SlipLiveInsights.liveProbability(l, 1, 0, 0.5, 0.4)!!
        val level = SlipLiveInsights.liveProbability(l, 0, 0, 0.5, 0.4)!!
        assertTrue(ahead > level)
    }

    @Test
    fun fitFromOneXTwoFavoursHome() {
        val l = leg("Mérkőzés kimenetele (1X2)", "Hazai", "Hazai=1.60;Döntetlen=4.00;Vendég=5.50")
        val (h, a) = SlipLiveInsights.fit(l)
        assertNotNull(h)
        assertTrue(h > a)
    }

    @Test
    fun bttsNoWhenBothScoredIsLost() {
        val t = SlipLiveInsights.need(leg("Mindkét csapat szerez gólt", "Nem"), 1, 1)!!
        assertTrue(t.startsWith("Elbukott"))
    }
}
