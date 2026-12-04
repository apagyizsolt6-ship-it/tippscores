package com.example.tippscores

import com.example.tippscores.data.local.LoggedPrediction
import com.example.tippscores.data.local.OddsPoint
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ListOdds
import com.example.tippscores.domain.CashOutAdvice
import com.example.tippscores.domain.CashOutVerdict
import com.example.tippscores.domain.LeagueAccuracy
import com.example.tippscores.domain.LegClv
import com.example.tippscores.domain.LineupDiff
import com.example.tippscores.domain.ListMarks
import com.example.tippscores.domain.OddsMoves
import com.example.tippscores.domain.TiltCheck
import com.example.tippscores.domain.YearlyReport
import com.example.tippscores.notifications.MyMatches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ListExtrasTest {

    private val market = "Mérkőzés kimenetele (1X2)"

    private fun leg(
        matchId: String = "m1",
        outcome: String = "Hazai",
        odd: Double = 2.0,
        won: Boolean? = null,
        home: String = "Alfa",
        away: String = "Béta"
    ) = SlipLeg(
        matchId = matchId, homeTeam = home, awayTeam = away, leagueName = "Liga", market = market,
        outcome = outcome, odd = odd, modelProb = 0.5, marketProb = 0.5, won = won
    )

    private fun slip(id: String, at: Long, stake: Int, won: Boolean?, bookmaker: String? = null) = Slip(
        id = id,
        createdAt = at,
        stake = stake,
        legs = listOf(leg(matchId = id, won = won)),
        bookmaker = bookmaker
    )

    private fun point(at: Long, home: Double) = OddsPoint(at, mapOf("$market|Hazai" to home))

    private fun finishedMatch(id: String) = Match(
        id = id, leagueName = "Liga", leagueCountry = "Ország", homeTeam = "Alfa", homeTeamLogo = "",
        awayTeam = "Béta", awayTeamLogo = "", homeScore = 1, awayScore = 0, status = "FT", isLive = false,
        tipPrediction = null, tipConfidence = null
    )

    // ---- szorzómozgás ----

    @Test
    fun oddsMoveDetectsDirectionAboveThreshold() {
        val base = ListOdds(2.00, 3.40, 3.50)
        val now = ListOdds(1.80, 3.45, 3.80)
        val move = OddsMoves.between(base, now)
        assertNotNull(move)
        assertEquals(-1, move!!.home)
        assertEquals(0, move.draw)
        assertEquals(1, move.away)
        assertNull(OddsMoves.between(base, ListOdds(2.01, 3.41, 3.49)))
        assertNull(OddsMoves.between(null, now))
    }

    // ---- CLV ----

    @Test
    fun legClvIsPositiveWhenTakenOddBeatsClosing() {
        val points = listOf(point(1L, 2.20), point(2L, 2.00))
        val clv = LegClv.of(leg(odd = 2.20), points)
        assertEquals(0.10, clv!!, 1e-9)
        assertNull(LegClv.of(leg(odd = 2.20), listOf(point(1L, 2.0))))
        assertNull(LegClv.of(leg(odd = 2.20, outcome = "Vendég"), points))
        assertEquals(-0.10, LegClv.of(leg(odd = 1.80), points)!!, 1e-9)
    }

    @Test
    fun marksCarryClvForStartedMatches() {
        val m = finishedMatch("m1")
        val s = slip("m1", 1L, 1000, true)
        val withClv = ListMarks.compute(
            listOf(m), emptyList(), emptySet(), emptySet(),
            history = mapOf("m1" to listOf(point(1L, 2.4), point(2L, 2.0))),
            allSlips = listOf(s)
        )
        assertNotNull(withClv["m1"]?.clv)
        assertTrue(withClv["m1"]!!.any)
        val without = ListMarks.compute(listOf(m), emptyList(), emptySet(), emptySet())
        assertTrue(without.isEmpty())
    }

    // ---- cash-out ajánlat ----

    @Test
    fun cashOutAdviceBands() {
        assertEquals(CashOutVerdict.TAKE, CashOutAdvice.evaluate(1100.0, 1000.0)!!.verdict)
        assertEquals(CashOutVerdict.HOLD, CashOutAdvice.evaluate(800.0, 1000.0)!!.verdict)
        assertEquals(CashOutVerdict.FAIR, CashOutAdvice.evaluate(1020.0, 1000.0)!!.verdict)
        assertNull(CashOutAdvice.evaluate(1000.0, null))
        assertNull(CashOutAdvice.evaluate(0.0, 1000.0))
        assertEquals(10.0, CashOutAdvice.evaluate(1100.0, 1000.0)!!.diffPercent, 1e-9)
    }

    // ---- tilt ----

    @Test
    fun tiltDetectedWhenStakesRiseAfterLosses() {
        val h = 60L * 60 * 1000
        val slips = listOf(
            slip("a", 0 * h, 1000, false),
            slip("b", 2 * h, 3000, false),
            slip("c", 4 * h, 3000, false),
            slip("d", 6 * h, 3000, true),
            slip("e", 8 * h, 1000, true),
            slip("f", 10 * h, 1000, true),
            slip("g", 12 * h, 1000, true)
        )
        val report = TiltCheck.analyze(slips)
        assertEquals(4, report.streak)
        assertTrue(report.enoughData)
        assertTrue(report.tilting)
        assertTrue(report.ratio > 1.3)
    }

    @Test
    fun noTiltWithFlatStakesAndStreakSign() {
        val h = 60L * 60 * 1000
        val slips = (0 until 8).map { slip("s$it", it * 2 * h, 1000, it % 2 == 0) }
        val report = TiltCheck.analyze(slips)
        assertFalse(report.tilting)
        assertEquals(-1, report.streak)
        assertEquals(0, TiltCheck.analyze(emptyList()).streak)
    }

    // ---- éves riport ----

    @Test
    fun yearlyReportGroupsByMonthAndBookmaker() {
        fun at(year: Int, month: Int): Long = Calendar.getInstance().apply {
            clear(); set(year, month - 1, 10, 12, 0)
        }.timeInMillis
        val slips = listOf(
            slip("a", at(2026, 1), 1000, true, "Tipico"),
            slip("b", at(2026, 1), 1000, false, "Tipico"),
            slip("c", at(2026, 3), 2000, true, "Bet365"),
            slip("d", at(2025, 5), 500, false),
            slip("e", at(2026, 4), 1000, null)
        )
        assertEquals(listOf(2026, 2025), YearlyReport.years(slips))
        val report = YearlyReport.build(slips, 2026)
        assertEquals(3, report.slips)
        assertEquals(2, report.wins)
        assertEquals(2, report.months[0].slips)
        assertEquals(1, report.months[2].slips)
        assertEquals(0, report.months[3].slips)
        assertEquals(2, report.bookmakers.size)
        assertEquals(4000.0, report.staked, 1e-9)
        assertTrue(report.bestMonth!!.month == 3)
        assertTrue(YearlyReport.build(slips, 2024).isEmpty)
    }

    // ---- ligánkénti pontosság ----

    private fun prediction(league: String, pH: Double, pD: Double, pA: Double, fh: Int?, fa: Int?) = LoggedPrediction(
        matchId = "x", homeTeam = "H", awayTeam = "V", league = league, pHome = pH, pDraw = pD, pAway = pA,
        expectedHome = 1.5, expectedAway = 1.0, over25 = 0.6, btts = 0.5, topHome = 1, topAway = 0,
        createdAt = 0L, finalHome = fh, finalAway = fa
    )

    @Test
    fun leagueAccuracyNeedsSamplesAndComputesBrier() {
        val good = (0 until 5).map { prediction("Jó liga", 0.8, 0.1, 0.1, 2, 0) }
        val few = (0 until 3).map { prediction("Kevés", 0.8, 0.1, 0.1, 2, 0) }
        val unsettled = (0 until 6).map { prediction("Nyitott", 0.8, 0.1, 0.1, null, null) }
        val rows = LeagueAccuracy.build(good + few + unsettled)
        assertEquals(1, rows.size)
        val r = rows.first()
        assertEquals("Jó liga", r.league)
        assertEquals(100.0, r.hitPercent, 1e-9)
        assertEquals(0.06, r.brier, 1e-9)
        assertTrue(r.beatsChance)
    }

    // ---- kezdőcsapat ----

    @Test
    fun lineupDiffFindsPlayersMissingFromConfirmed() {
        val projected = (1..11).map { "Játékos $it" }
        val confirmed = (2..11).map { "játékos $it " } + "Új Játékos"
        assertEquals(listOf("Játékos 1"), LineupDiff.missing(projected, confirmed))
        assertTrue(LineupDiff.missing(emptyList(), confirmed).isEmpty())
        assertTrue(LineupDiff.missing(projected, confirmed.take(5)).isEmpty())
    }

    // ---- „Nálam” értesítés ----

    @Test
    fun myMatchesRecognisesTeamsInText() {
        val legs = listOf(leg(home = "Alfa FC", away = "Béta SC"), leg(matchId = "m2", home = "Gamma", away = "Delta"))
        val hit = MyMatches.legsIn("⚽ Gól! Alfa FC 1–0 Béta SC", legs)
        assertEquals(1, hit.size)
        assertTrue(MyMatches.legsIn("Valami más meccs", legs).isEmpty())
        assertTrue(MyMatches.legsIn("Alfa FC", listOf(leg(home = "", away = ""))).isEmpty())
        assertTrue(MyMatches.pinnedIn("Gól: Gamma", listOf("Gamma" to "Delta")))
        assertFalse(MyMatches.pinnedIn("Gól: Omega", listOf("Gamma" to "Delta")))
        assertEquals("Hazai @2.10", MyMatches.legText(leg(odd = 2.1)))
    }
}
