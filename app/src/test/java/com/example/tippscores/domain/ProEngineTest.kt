package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProEngineTest {

    private fun pick(
        id: String, league: String = "L$id", prob: Double = 0.72, quality: Int = 70,
        key: String = "1X2:H", group: AdvisorGroup = AdvisorGroup.RESULT,
        eh: Double = 1.9, ea: Double = 0.8, tier: LeagueTier = LeagueTier.MAJOR
    ) = AdvisorPick(
        matchId = id, leagueId = league, leagueLabel = "HU • $league", home = "H$id", away = "A$id",
        status = "18:00", top5 = false, key = key, group = group, label = "Teszt", prob = prob,
        quality = quality, reasons = emptyList(), leagueTier = tier, expHome = eh, expAway = ea
    )

    @Test
    fun simulation_isDeterministicAndNormalised() {
        val a = ScoreSim.simulate(1.5, 1.1, 70, LeagueTier.MAJOR, 42L, listOf("1X2:H"))
        val b = ScoreSim.simulate(1.5, 1.1, 70, LeagueTier.MAJOR, 42L, listOf("1X2:H"))
        assertEquals(a.homeWin, b.homeWin, 1e-12)
        assertEquals(1.0, a.homeWin + a.draw + a.awayWin, 0.01)
        assertEquals(1.0, a.goalDist.sum(), 0.01)
        assertTrue(a.homeWin > a.awayWin)
    }

    @Test
    fun simulation_symmetricAndOverMatchesPoisson() {
        val s = ScoreSim.simulate(1.35, 1.35, 70, LeagueTier.MAJOR, 7L, listOf("OU25:O"))
        assertEquals(s.homeWin, s.awayWin, 0.02)
        assertTrue(s.over25 in 0.45..0.60)
        val band = s.picks.getValue("OU25:O")
        assertTrue(band.low < band.mean && band.mean < band.high)
    }

    @Test
    fun weakerDataMeansWiderBand() {
        val good = ScoreSim.simulate(1.8, 0.9, 90, LeagueTier.TOP5, 3L, listOf("1X2:H")).picks.getValue("1X2:H")
        val weak = ScoreSim.simulate(1.8, 0.9, 20, LeagueTier.MINOR, 3L, listOf("1X2:H")).picks.getValue("1X2:H")
        assertTrue(weak.width > good.width)
    }

    @Test
    fun staking_kellyIsCappedAndConservative() {
        val s = Staking.advise(0.6, 70, 2.0)
        assertEquals(0.2, s.edge ?: 0.0, 1e-9)
        assertEquals(3.0, s.units, 1e-9)               // 0,25 Kelly = 5%, a korlát 3%
        assertEquals(0.0, Staking.advise(0.4, 70, 2.0).units, 1e-9)   // nincs előny
        assertEquals(1.0, Staking.advise(0.70, 60, null).units, 1e-9)
        assertTrue(Staking.minOdds(0.6) > 1.0 / 0.6)
    }

    @Test
    fun staking_dailyCap() {
        val scaled = Staking.scaleToCap(listOf(3.0, 3.0, 2.0))
        assertTrue(scaled.sum() <= Staking.DAILY_CAP_UNITS + 0.5)
        assertEquals(listOf(1.0, 1.0), Staking.scaleToCap(listOf(1.0, 1.0)))
    }

    @Test
    fun board_oneEntryPerMatchAndLeagueCap() {
        val picks = (1..8).map { pick("m$it", league = if (it <= 4) "SAME" else "L$it") } +
            pick("m1", key = "OU25:O", group = AdvisorGroup.GOALS)
        val board = DailyBoardBuilder.build(picks)
        assertTrue(board.entries.size <= DailyBoardBuilder.MAX_ENTRIES)
        assertEquals(board.entries.size, board.entries.map { it.pick.matchId }.distinct().size)
        assertTrue(board.entries.count { it.pick.leagueId == "SAME" } <= 2)
        val pf = board.portfolio!!
        assertEquals(1.0, pf.hitDist.sum(), 1e-9)
        assertTrue(pf.totalUnits <= Staking.DAILY_CAP_UNITS + 0.5)
        assertTrue(board.verdict != BoardVerdict.SKIP)
    }

    @Test
    fun board_weakDayIsSkipped() {
        val picks = (1..4).map { pick("w$it", prob = 0.56, quality = 30) }
        val board = DailyBoardBuilder.build(picks)
        assertTrue(board.entries.isEmpty())
        assertEquals(BoardVerdict.SKIP, board.verdict)
        assertEquals(null, board.portfolio)
    }
}
