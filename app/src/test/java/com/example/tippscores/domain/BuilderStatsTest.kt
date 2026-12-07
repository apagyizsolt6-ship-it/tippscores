package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuilderStatsTest {

    private fun leg(outcome: String, won: Boolean?, score: String?, prob: Double = 0.4, voided: Boolean = false) = SlipLeg(
        matchId = "m" + outcome.hashCode() + score,
        homeTeam = "A", awayTeam = "B",
        market = BetMarkets.BUILDER, outcome = outcome,
        odd = 2.5, modelProb = prob, marketProb = 0.4,
        won = won, score = score, voided = voided
    )

    private fun slip(vararg legs: SlipLeg) = Slip(id = "s", createdAt = 0L, stake = 1000, legs = legs.toList())

    @Test
    fun countsWinsAndModelGap() {
        val s = BuilderStats.from(
            listOf(
                slip(
                    leg("Hazai + Több mint 1,5", true, "2–0", 0.5),
                    leg("Hazai + Igen", false, "1–0", 0.3),
                    leg("Hazai + Igen", null, null),
                    leg("Hazai + Igen", true, "1–1", 0.4, voided = true)
                )
            )
        )
        assertEquals(2, s.total)
        assertEquals(1, s.wins)
        assertEquals(0.4, s.avgModelProb, 1e-9)
        assertEquals(50.0, s.hitPercent, 1e-9)
        assertEquals(2, s.byPartCount.first().legs)
    }

    @Test
    fun findsTheLinkThatBreaksCombos() {
        val legs = (1..4).map { leg("Hazai + Igen", false, "1–0") } + leg("Hazai + Igen", true, "2–1")
        val s = BuilderStats.from(listOf(slip(*legs.toTypedArray())))
        val bttsKey = s.parts.first { it.label == "Mindkét csapat gól" }
        assertEquals(5, bttsKey.legs)
        assertEquals(4, bttsKey.failed)
        assertTrue(s.parts.first().failPercent >= s.parts.last().failPercent)
    }

    @Test
    fun ignoresOtherMarkets() {
        val other = leg("Hazai", true, "1–0").copy(market = "Mérkőzés kimenetele (1X2)")
        assertEquals(0, BuilderStats.from(listOf(slip(other))).total)
    }

    @Test
    fun roiIsComputedFromOdds() {
        // leg(): odd a segédfüggvény szerint; két láb, egy nyert egy bukott
        val s = BuilderStats.from(listOf(slip(leg("Hazai + Igen", true, "2–1", 0.5), leg("Hazai + Igen", false, "0–0", 0.5))))
        assertEquals(2, s.total)
        assertTrue(s.actualRoiPercent > -100.0 && s.actualRoiPercent < 1000.0)
        assertTrue(s.expectedRoiPercent > -100.0)
    }
}
