package com.example.tippscores

import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.domain.BookmakerReport
import com.example.tippscores.domain.MonthlyReport
import com.example.tippscores.domain.SuggestedSlip
import com.example.tippscores.domain.ValueTip
import com.example.tippscores.domain.WeekendPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeekendPlannerTest {

    private fun tip(id: String, odd: Double, prob: Double) = ValueTip(
        matchId = id, leagueName = "L", homeTeam = "H$id", awayTeam = "A$id", kickoff = "",
        market = "1X2", outcome = "Hazai", modelProb = prob, marketProb = prob - 0.05,
        odd = odd, bookmaker = "X", confidence = 80
    )

    @Test
    fun noBankrollGivesEmptyPlan() {
        val plan = WeekendPlanner.plan(emptyList(), 0.0, 0.25f, 0, 0, 0)
        assertTrue(plan.isEmpty)
    }

    @Test
    fun overlappingMatchesAreNotReused() {
        val a = SuggestedSlip("A", "", listOf(tip("1", 2.0, 0.6), tip("2", 2.0, 0.6)))
        val b = SuggestedSlip("B", "", listOf(tip("2", 2.0, 0.6), tip("3", 2.0, 0.6)))
        val plan = WeekendPlanner.plan(listOf(a, b), 100000.0, 0.25f, 0, 0, 0)
        assertEquals(1, plan.items.size)
    }

    @Test
    fun totalRespectsExposureCap() {
        val a = SuggestedSlip("A", "", listOf(tip("1", 3.0, 0.5), tip("2", 3.0, 0.5)))
        val plan = WeekendPlanner.plan(listOf(a), 10000.0, 1.0f, 1900, 0, 0)
        assertTrue(plan.totalStake <= 100)
    }

    private fun logged(bm: String?, won: Boolean, at: Long) = LoggedValueTip(
        key = "k$at$bm$won", matchId = "m", league = "L", homeTeam = "H", awayTeam = "A",
        market = "1X2", outcome = "Hazai", odd = 2.0, prob = 0.5, createdAt = at,
        finalHome = if (won) 1 else 0, finalAway = 0, bookmaker = bm
    )

    @Test
    fun bookmakerReportGroupsAndFiltersSmallGroups() {
        val tips = (1..3).map { logged("Bet365", true, it.toLong()) } + logged("Rare", true, 9L)
        val report = BookmakerReport.build(tips)
        assertEquals(1, report.rows.size)
        assertEquals(3, report.rows[0].count)
    }

    @Test
    fun monthlyReportNeedsMinimumPerMonth() {
        val tips = (1..2).map { logged("B", true, 1_700_000_000_000L + it) }
        assertTrue(MonthlyReport.build(tips).isEmpty)
    }
}
