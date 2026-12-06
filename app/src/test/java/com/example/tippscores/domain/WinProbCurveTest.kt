package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WinProbCurveTest {

    private fun build(events: List<CurveEvent>, end: Int = 90, eh: Double = 1.5, ea: Double = 1.5) =
        WinProbCurveBuilder.build(eh, ea, events, end, "Hazai", "Vendég")

    @Test
    fun noEvents_symmetricAndNormalised() {
        val c = build(emptyList())
        assertEquals(91, c.points.size)
        val p0 = c.points.first()
        assertEquals(p0.home, p0.away, 1e-9)
        c.points.forEach { assertEquals(1.0, it.home + it.draw + it.away, 0.01) }
        // a meccs végére a döntetlen esélye 0–0-nál egyre nagyobb
        assertTrue(c.points.last().draw > p0.draw)
        assertTrue(c.impacts.isEmpty())
    }

    @Test
    fun homeGoal_raisesHomeChanceAndIsExplained() {
        val c = build(listOf(CurveEvent(60f, CurveKind.GOAL, true, "Kovács")))
        assertTrue(c.points[60].home > c.points[59].home + 0.2)
        assertEquals(1, c.homeGoals)
        assertEquals(1, c.impacts.size)
        assertTrue(c.impacts[0].text.contains("⚽"))
        assertTrue(c.impacts[0].text.contains("Kovács"))
        assertTrue(c.impacts[0].text.contains("→"))
    }

    @Test
    fun redCard_lowersTheTeamsChance() {
        val withRed = build(listOf(CurveEvent(30f, CurveKind.RED, true)))
        val without = build(emptyList())
        assertTrue(withRed.points[60].home < without.points[60].home)
        assertTrue(withRed.points[60].away > without.points[60].away)
        assertTrue(withRed.impacts[0].text.contains("🟥"))
    }

    @Test
    fun lateTwoGoalLead_isNearlyDecided() {
        val c = build(
            listOf(CurveEvent(10f, CurveKind.GOAL, true), CurveEvent(50f, CurveKind.GOAL, true)),
            end = 80
        )
        assertTrue(c.nowHome > 0.95)
        assertEquals(2, c.homeGoals)
        assertEquals(0, c.awayGoals)
    }

    @Test
    fun bothScore_isCertainWhenBothHaveScored() {
        assertEquals(1.0, WinProbCurveBuilder.bothScore(1, 1, 0.3, 0.3), 1e-12)
        assertTrue(WinProbCurveBuilder.bothScore(0, 0, 1.0, 1.0) < 0.5)
        assertTrue(WinProbCurveBuilder.bothScore(1, 0, 1.0, 1.0) in 0.55..0.7)
    }

    @Test
    fun eventsAfterEnd_areIgnored() {
        val c = build(listOf(CurveEvent(70f, CurveKind.GOAL, false)), end = 40)
        assertEquals(0, c.awayGoals)
        assertTrue(c.impacts.isEmpty())
    }
}
