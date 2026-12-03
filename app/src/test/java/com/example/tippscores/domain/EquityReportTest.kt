package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EquityReportTest {

    private fun bet(at: Long, profit: Double, stake: Double = 100.0) = SettledBet(at, stake, profit)

    @Test
    fun emptyListGivesEmptyReport() {
        assertTrue(EquityReport.build(emptyList()).isEmpty)
    }

    @Test
    fun totalAndDrawdown() {
        val report = EquityReport.build(
            listOf(
                bet(1, 100.0), bet(2, -50.0), bet(3, -50.0), bet(4, -100.0),
                bet(5, 200.0), bet(6, -30.0), bet(7, -30.0), bet(8, -30.0)
            )
        )
        assertEquals(10.0, report.total, 1e-9)
        // csúcs: +100, mélypont: -100  =>  200 visszaesés
        assertEquals(200.0, report.maxDrawdown, 1e-9)
        assertEquals(8, report.count)
        assertEquals(2, report.wins)
    }

    @Test
    fun losingStreakIsNegative() {
        val report = EquityReport.build(listOf(bet(1, 50.0), bet(2, -10.0), bet(3, -10.0), bet(4, -10.0)))
        assertEquals(-3, report.streak)
    }

    @Test
    fun roiUsesStaked() {
        val report = EquityReport.build(listOf(bet(1, 50.0, 100.0), bet(2, -100.0, 100.0)))
        assertEquals(-25.0, report.roiPercent, 1e-9)
    }
}
