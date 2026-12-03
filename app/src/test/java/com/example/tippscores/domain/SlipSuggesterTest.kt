package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipSuggesterTest {

    private fun tip(
        matchId: String,
        odd: Double = 2.0,
        model: Double = 0.58,
        market: Double = 0.50,
        confidence: Int = 80,
        outcome: String = "Hazai"
    ) = ValueTip(
        matchId = matchId,
        leagueName = "Liga",
        homeTeam = "A$matchId",
        awayTeam = "B$matchId",
        kickoff = "20:00",
        market = "Mérkőzés kimenetele (1X2)",
        outcome = outcome,
        modelProb = model,
        marketProb = market,
        odd = odd,
        bookmaker = null,
        confidence = confidence
    )

    @Test
    fun onePerMatch() {
        val tips = listOf(tip("1"), tip("1", outcome = "Vendég", odd = 2.2), tip("2"))
        assertEquals(2, SlipSuggester.bestPerMatch(tips).size)
    }

    @Test
    fun tooFewTipsGiveNoSuggestion() {
        assertTrue(SlipSuggester.suggest(listOf(tip("1"))).isEmpty())
    }

    @Test
    fun safeSlipUsesTwoDistinctMatches() {
        val slips = SlipSuggester.suggest(listOf(tip("1"), tip("2"), tip("3")))
        val safe = slips.firstOrNull { it.name.contains("Biztonságos") }
        assertTrue(safe != null)
        assertEquals(2, safe!!.legs.size)
        assertEquals(2, safe.legs.map { it.matchId }.toSet().size)
    }

    @Test
    fun combinedValuesAreProducts() {
        val slip = SuggestedSlip("x", "", listOf(tip("1", odd = 2.0), tip("2", odd = 1.5)))
        assertEquals(3.0, slip.combinedOdd, 1e-9)
        assertEquals(slip.legs[0].blendedProb * slip.legs[1].blendedProb, slip.chance, 1e-9)
    }
}
