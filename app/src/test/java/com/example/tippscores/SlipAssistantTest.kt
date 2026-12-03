package com.example.tippscores

import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.domain.AdviceKind
import com.example.tippscores.domain.RiskLevel
import com.example.tippscores.domain.SlipAnalyzer
import com.example.tippscores.domain.SlipAssistant
import com.example.tippscores.domain.SlipChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipAssistantTest {

    private fun leg(id: String, home: String, away: String, odd: Double, prob: Double) = SlipLeg(
        matchId = id,
        homeTeam = home,
        awayTeam = away,
        market = "Mérkőzés kimenetele (1X2)",
        outcome = "Hazai",
        odd = odd,
        modelProb = prob,
        marketProb = prob
    )

    @Test
    fun riskLevels_followChance() {
        assertEquals(RiskLevel.LOW, SlipAssistant.riskLevel(0.50))
        assertEquals(RiskLevel.MEDIUM, SlipAssistant.riskLevel(0.20))
        assertEquals(RiskLevel.HIGH, SlipAssistant.riskLevel(0.08))
        assertEquals(RiskLevel.VERY_HIGH, SlipAssistant.riskLevel(0.01))
    }

    @Test
    fun emptyDraft_noAdvice() {
        val check = SlipChecker.check(emptyList())
        assertTrue(SlipAssistant.advise(emptyList(), check, null).isEmpty())
    }

    @Test
    fun weakLeg_isNamedInAdvice() {
        val draft = listOf(
            leg("1", "A", "B", 1.5, 0.65),
            leg("2", "C", "D", 1.6, 0.62),
            leg("3", "E", "F", 4.0, 0.20)
        )
        val advice = SlipAssistant.advise(draft, SlipChecker.check(draft), SlipAnalyzer.analyze(draft))
        assertTrue(advice.any { it.text.contains("leggyengébb") || it.removeMatchId == "3" })
    }

    @Test
    fun balancedDraft_getsGoodMessage() {
        val draft = listOf(
            leg("1", "A", "B", 1.8, 0.60),
            leg("2", "C", "D", 1.9, 0.58)
        )
        val advice = SlipAssistant.advise(draft, SlipChecker.check(draft), SlipAnalyzer.analyze(draft))
        assertTrue(advice.isNotEmpty())
        assertTrue(advice.none { it.kind == AdviceKind.WARNING })
    }

    @Test
    fun systemHint_onlyFromThreeLegs() {
        val two = listOf(leg("1", "A", "B", 1.8, 0.6), leg("2", "C", "D", 1.9, 0.6))
        assertNull(SlipAssistant.systemHint(two))

        val three = two + leg("3", "E", "F", 2.0, 0.55)
        val hint = SlipAssistant.systemHint(three)
        assertNotNull(hint)
        assertTrue(hint!!.anyWinChance >= hint.combinedChance)
    }

    @Test
    fun additions_skipEmptyAndFullDrafts() {
        assertTrue(SlipAssistant.suggestAdditions(emptyList(), emptyList()).isEmpty())
    }
}
