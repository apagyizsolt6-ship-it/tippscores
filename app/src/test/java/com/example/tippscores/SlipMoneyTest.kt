package com.example.tippscores

import com.example.tippscores.data.local.QuietHours
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.domain.MonthlyGoal
import com.example.tippscores.domain.ProfitCalendar
import com.example.tippscores.domain.SlipBookmakers
import com.example.tippscores.domain.TeamRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SlipMoneyTest {

    private fun leg(
        id: String,
        odd: Double,
        won: Boolean?,
        outcome: String = "Hazai",
        market: String = "Mérkőzés kimenetele (1X2)",
        home: String = "H$id",
        away: String = "A$id",
        voided: Boolean = false
    ) = SlipLeg(
        matchId = id, homeTeam = home, awayTeam = away, leagueName = "L",
        market = market, outcome = outcome,
        odd = odd, modelProb = 0.5, marketProb = 0.5, won = won, voided = voided
    )

    private fun at(year: Int, month: Int, day: Int, hour: Int = 12): Long =
        Calendar.getInstance().apply { clear(); set(year, month, day, hour, 0, 0) }.timeInMillis

    // ---- Cash-out ----

    @Test
    fun cashOut_belowStake_isLossWithRealProfit() {
        val slip = Slip("s", 0L, 1000, listOf(leg("1", 2.0, null), leg("2", 2.0, null)), cashOut = 730.0)
        assertEquals(SlipStatus.LOST, slip.status)
        assertEquals(730.0, slip.payout, 0.001)
        assertEquals(-270.0, slip.profit!!, 0.001)
        assertTrue(slip.isCashedOut)
    }

    @Test
    fun cashOut_aboveStake_isWin() {
        val slip = Slip("s", 0L, 1000, listOf(leg("1", 2.0, null)), cashOut = 1800.0)
        assertEquals(SlipStatus.WON, slip.status)
        assertEquals(800.0, slip.profit!!, 0.001)
    }

    @Test
    fun cashOut_zero_losesTheStake() {
        val slip = Slip("s", 0L, 1000, listOf(leg("1", 2.0, null)), cashOut = 0.0)
        assertEquals(SlipStatus.LOST, slip.status)
        assertEquals(-1000.0, slip.profit!!, 0.001)
    }

    @Test
    fun noCashOut_staysOpen() {
        val slip = Slip("s", 0L, 1000, listOf(leg("1", 2.0, null)))
        assertEquals(SlipStatus.OPEN, slip.status)
        assertNull(slip.profit)
    }

    // ---- Érvénytelen láb ----

    @Test
    fun voidLeg_countsAsOneOdd() {
        // Az érvénytelen láb a tárolóban 1,00 szorzóval és nyertként szerepel
        val slip = Slip("s", 0L, 1000, listOf(leg("1", 2.0, true), leg("2", 1.0, true, voided = true)))
        assertEquals(SlipStatus.WON, slip.status)
        assertEquals(2.0, slip.combinedOdd, 0.001)
        assertEquals(1000.0, slip.profit!!, 0.001)
    }

    @Test
    fun allLegsVoid_refundsStake() {
        val slip = Slip("s", 0L, 1000, listOf(leg("1", 1.0, true, voided = true)))
        assertEquals(SlipStatus.WON, slip.status)
        assertEquals(0.0, slip.profit!!, 0.001)
    }

    // ---- Naptár ----

    @Test
    fun calendar_groupsByDayAndSkipsOpen() {
        val won = Slip("a", at(2026, Calendar.DECEMBER, 2), 1000, listOf(leg("1", 2.0, true)))
        val lost = Slip("b", at(2026, Calendar.DECEMBER, 2, 18), 500, listOf(leg("2", 2.0, false)))
        val open = Slip("c", at(2026, Calendar.DECEMBER, 3), 700, listOf(leg("3", 2.0, null)))
        val other = Slip("d", at(2026, Calendar.NOVEMBER, 30), 700, listOf(leg("4", 2.0, true)))

        val days = ProfitCalendar.month(listOf(won, lost, open, other), 2026, Calendar.DECEMBER)
        assertEquals(1, days.size)
        assertEquals(2, days[2]!!.slips)
        assertEquals(500.0, days[2]!!.profit, 0.001)
    }

    @Test
    fun calendar_layout() {
        assertEquals(31, ProfitCalendar.daysIn(2026, Calendar.DECEMBER))
        assertEquals(28, ProfitCalendar.daysIn(2026, Calendar.FEBRUARY))
        // 2026. december 1. kedd: egy üres cella (hétfő) előzi meg
        assertEquals(1, ProfitCalendar.leadingBlanks(2026, Calendar.DECEMBER))
    }

    // ---- Csapat-mérleg ----

    @Test
    fun teamRecord_attributesBackedTeamOnly() {
        val slips = listOf(
            Slip("1", 0L, 1000, listOf(leg("1", 2.0, true, home = "Alfa", away = "Béta"))),
            Slip("2", 0L, 1000, listOf(leg("2", 3.0, false, outcome = "Vendég", home = "Alfa", away = "Béta"))),
            Slip("3", 0L, 1000, listOf(leg("3", 2.5, true, home = "Alfa", away = "Gamma")))
        )
        val stats = TeamRecord.from(slips, minLegs = 2).associateBy { it.team }
        // Alfa: 1. láb nyert (hazai), 3. láb nyert; a 2. láb a Béta (vendég) tippje
        assertEquals(2, stats["Alfa"]!!.legs)
        assertEquals(2, stats["Alfa"]!!.wins)
        assertEquals(2.5, stats["Alfa"]!!.units, 0.001)
        assertNull(stats["Béta"]) // csak 1 láb
        assertNull(stats["Gamma"])
    }

    @Test
    fun teamRecord_otherMarketsCountForBothTeams_andVoidSkipped() {
        val slips = listOf(
            Slip("1", 0L, 1000, listOf(leg("1", 1.8, true, outcome = "Több mint 2,5", market = "Gólok", home = "X", away = "Y"))),
            Slip("2", 0L, 1000, listOf(leg("2", 1.8, false, outcome = "Igen", market = "Mindkét csapat lő", home = "X", away = "Y"))),
            Slip("3", 0L, 1000, listOf(leg("3", 1.0, true, outcome = "Hazai", home = "X", away = "Y", voided = true)))
        )
        val stats = TeamRecord.from(slips, minLegs = 2).associateBy { it.team }
        assertEquals(2, stats["X"]!!.legs)
        assertEquals(2, stats["Y"]!!.legs)
        assertEquals(-0.2, stats["X"]!!.units, 0.001)
    }

    // ---- Iroda ----

    @Test
    fun bookmakers_groupSettledSlipsWithCashOut() {
        val slips = listOf(
            Slip("1", 0L, 1000, listOf(leg("1", 2.0, true)), bookmaker = "Tippmix"),
            Slip("2", 0L, 1000, listOf(leg("2", 2.0, null)), bookmaker = "Tippmix", cashOut = 400.0),
            Slip("3", 0L, 1000, listOf(leg("3", 2.0, null)), bookmaker = "Bet365"),
            Slip("4", 0L, 1000, listOf(leg("4", 2.0, false)))
        )
        val stats = SlipBookmakers.from(slips)
        assertEquals(1, stats.size) // a Bet365 szelvény nyitott
        assertEquals("Tippmix", stats[0].name)
        assertEquals(2, stats[0].slips)
        assertEquals(2000.0, stats[0].staked, 0.001)
        assertEquals(2400.0, stats[0].returned, 0.001)
        assertEquals(400.0, stats[0].profit, 0.001)
        assertEquals(1, SlipBookmakers.missing(slips)) // a 4. szelvényhez nincs iroda
    }

    // ---- Havi cél ----

    @Test
    fun monthlyGoal_progressAndPace() {
        val now = at(2026, Calendar.DECEMBER, 15)
        val slips = listOf(
            Slip("1", at(2026, Calendar.DECEMBER, 2), 1000, listOf(leg("1", 2.0, true))),
            Slip("2", at(2026, Calendar.NOVEMBER, 28), 1000, listOf(leg("2", 2.0, true)))
        )
        val p = MonthlyGoal.progress(slips, 10_000, now)
        assertEquals(1000.0, p.profit, 0.001)
        assertEquals(17, p.daysLeft)
        assertEquals(9000.0, p.remaining, 0.001)
        assertFalse(p.reached)
        assertFalse(p.onPace) // a 15. napra a cél ~4 839 Ft lenne
        assertNotNull(p.neededPerDay)
        assertEquals(9000.0 / 17, p.neededPerDay!!, 0.001)
        assertEquals(10.0, p.percent, 0.001)
    }

    @Test
    fun monthlyGoal_reached() {
        val now = at(2026, Calendar.DECEMBER, 15)
        val slips = listOf(Slip("1", at(2026, Calendar.DECEMBER, 2), 1000, listOf(leg("1", 6.0, true))))
        val p = MonthlyGoal.progress(slips, 4000, now)
        assertTrue(p.reached)
        assertNull(p.neededPerDay)
        assertEquals(100.0, p.percent, 0.001)
    }

    // ---- Csendes órák ----

    @Test
    fun quietHours_wrapAroundMidnight() {
        assertTrue(QuietHours.isQuiet(23, 23, 7))
        assertTrue(QuietHours.isQuiet(2, 23, 7))
        assertFalse(QuietHours.isQuiet(7, 23, 7))
        assertFalse(QuietHours.isQuiet(12, 23, 7))
    }

    @Test
    fun quietHours_sameDayAndEmpty() {
        assertTrue(QuietHours.isQuiet(13, 12, 15))
        assertFalse(QuietHours.isQuiet(15, 12, 15))
        assertFalse(QuietHours.isQuiet(5, 8, 8))
    }
}
