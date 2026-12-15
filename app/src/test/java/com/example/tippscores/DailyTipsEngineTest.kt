package com.example.tippscores

import com.example.tippscores.domain.AdvisorGroup
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.DailyTipsEngine
import com.example.tippscores.domain.DtLevel
import com.example.tippscores.domain.DtTuner
import com.example.tippscores.domain.DtLogged
import com.example.tippscores.domain.DtTrack
import com.example.tippscores.domain.LeagueTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyTipsEngineTest {

    private fun pick(
        match: String,
        prob: Double,
        quality: Int = 70,
        group: AdvisorGroup = AdvisorGroup.GOALS,
        key: String = "OU25:O",
        league: String = "L1",
        tier: LeagueTier = LeagueTier.STANDARD
    ) = AdvisorPick(
        matchId = match, leagueId = league, leagueLabel = "Orszag • Liga", home = "A$match", away = "B$match",
        status = "20:00", top5 = false, key = key, group = group, label = "tipp $key", prob = prob,
        quality = quality, reasons = emptyList(), slipMarket = "Gólok (2,5)", slipOutcome = "Több mint 2,5",
        leagueTier = tier
    )

    private fun ids(vararg m: String): Set<String> = m.toSet()

    @Test
    fun safeLevelKeepsValuedPickInOddsBand() {
        val picks = listOf(pick("m1", 0.78))
        val res = DailyTipsEngine.build(picks, DtLevel.SAFE, ids("m1"), { 1.55 })
        assertEquals(1, res.tips.size)
        val tip = res.tips[0]
        assertTrue(tip.valued)
        assertEquals(0.78 * 1.55 - 1.0, tip.ev!!, 1e-9)
    }

    @Test
    fun oddsOutsideBandDropTheTip() {
        val picks = listOf(pick("m1", 0.78))
        val tooShort = DailyTipsEngine.build(picks, DtLevel.SAFE, ids("m1"), { 1.10 })
        assertTrue(tooShort.tips.isEmpty())
        val tooLong = DailyTipsEngine.build(picks, DtLevel.SAFE, ids("m1"), { 2.40 })
        assertTrue(tooLong.tips.isEmpty())
    }

    @Test
    fun noMeasuredOddsMeansChanceOnly() {
        val picks = listOf(pick("m1", 0.78))
        val res = DailyTipsEngine.build(picks, DtLevel.SAFE, ids("m1"), { null })
        assertEquals(1, res.tips.size)
        assertFalse(res.tips[0].valued)
        assertNull(res.tips[0].odd)
        assertNull(res.tips[0].ev)
    }

    @Test
    fun negativeValueIsDropped() {
        // 72% esély, 1,30 szorzó: 0,72 * 1,30 - 1 < 0
        val picks = listOf(pick("m1", 0.72))
        val res = DailyTipsEngine.build(picks, DtLevel.SAFE, ids("m1"), { 1.30 })
        assertTrue(res.tips.isEmpty())
    }

    @Test
    fun startedMatchesAreDropped() {
        val picks = listOf(pick("m1", 0.78), pick("m2", 0.80))
        val res = DailyTipsEngine.build(picks, DtLevel.SAFE, ids("m2"), { null })
        assertEquals(listOf("m2"), res.tips.map { it.pick.matchId })
    }

    @Test
    fun onlyOneTipPerMatch() {
        val picks = listOf(
            pick("m1", 0.75, key = "OU25:O"),
            pick("m1", 0.82, group = AdvisorGroup.DOUBLE, key = "DC:1X")
        )
        val res = DailyTipsEngine.build(picks, DtLevel.SAFE, ids("m1"), { null })
        assertEquals(1, res.tips.size)
        assertEquals("DC:1X", res.tips[0].pick.key)
    }

    @Test
    fun minorLeagueAndCountMarketsAreExcludedFromSafe() {
        val minor = pick("m1", 0.80, tier = LeagueTier.MINOR)
        val corners = pick("m2", 0.80, group = AdvisorGroup.CORNERS, key = "COR:O:9.5")
        val res = DailyTipsEngine.build(listOf(minor, corners), DtLevel.SAFE, ids("m1", "m2"), { null })
        assertTrue(res.tips.isEmpty())
    }

    @Test
    fun levelsSeparateByProbability() {
        val p = pick("m1", 0.62)
        assertTrue(DailyTipsEngine.build(listOf(p), DtLevel.SAFE, ids("m1"), { null }).tips.isEmpty())
        assertEquals(1, DailyTipsEngine.build(listOf(p), DtLevel.BALANCED, ids("m1"), { null }).tips.size)
        assertTrue(DailyTipsEngine.build(listOf(p), DtLevel.BOLD, ids("m1"), { null }).tips.isEmpty())
    }

    @Test
    fun shownTipHasLooserEdge() {
        val p = pick("m1", 0.68)
        assertTrue(DailyTipsEngine.build(listOf(p), DtLevel.SAFE, ids("m1"), { null }).tips.isEmpty())
        val kept = setOf(p.fullKey)
        assertEquals(1, DailyTipsEngine.build(listOf(p), DtLevel.SAFE, ids("m1"), { null }, kept).tips.size)
    }

    @Test
    fun leagueIsLimitedToThreeTips() {
        val picks = (1..6).map { pick("m$it", 0.80 - it * 0.001, league = "same") }
        val res = DailyTipsEngine.build(picks, DtLevel.SAFE, ids("m1", "m2", "m3", "m4", "m5", "m6"), { null })
        assertEquals(3, res.tips.size)
    }

    @Test
    fun comboNeedsThreeLegsAndMultipliesOdds() {
        val picks = listOf(pick("m1", 0.80), pick("m2", 0.78, league = "L2"), pick("m3", 0.76, league = "L3"))
        val res = DailyTipsEngine.build(picks, DtLevel.SAFE, ids("m1", "m2", "m3"), { 1.50 })
        val combo = res.combo
        assertNotNull(combo)
        assertEquals(3, combo!!.legs.size)
        assertEquals(1.5 * 1.5 * 1.5, combo.odd!!, 1e-9)
        assertEquals(0.80 * 0.78 * 0.76, combo.prob, 1e-9)

        val two = DailyTipsEngine.build(picks.take(2), DtLevel.SAFE, ids("m1", "m2"), { 1.50 })
        assertNull(two.combo)
    }

    @Test
    fun orderIsStableForEqualScores() {
        val picks = listOf(pick("m2", 0.75, league = "L2"), pick("m1", 0.75, league = "L1"))
        val a = DailyTipsEngine.build(picks, DtLevel.SAFE, ids("m1", "m2"), { null }).tips.map { it.key }
        val b = DailyTipsEngine.build(picks.reversed(), DtLevel.SAFE, ids("m1", "m2"), { null }).tips.map { it.key }
        assertEquals(a, b)
    }

    @Test
    fun boldLevelNeedsMeasuredOdds() {
        val p = pick("m1", 0.45)
        assertTrue(DailyTipsEngine.build(listOf(p), DtLevel.BOLD, ids("m1"), { null }).tips.isEmpty())
        val withOdds = DailyTipsEngine.build(listOf(p), DtLevel.BOLD, ids("m1"), { 2.80 })
        assertEquals(1, withOdds.tips.size)
        assertTrue(withOdds.tips[0].valued)
    }

    @Test
    fun yieldUsesAverageOfModelAndMarket() {
        // modell 0,44, piac 0,24, szorzó 4,10: átlag 0,34 -> 0,34 * 4,1 - 1 = 0,394; csak a modellel 0,804
        val p = pick("m1", 0.44)
        val tip = DailyTipsEngine.build(listOf(p), DtLevel.BOLD, ids("m1"), { 4.10 }, marketProbOf = { 0.24 }).tips.single()
        assertEquals(0.34 * 4.10 - 1.0, tip.ev!!, 1e-9)
        assertEquals(0.44 * 4.10 - 1.0, tip.rawEv!!, 1e-9)
        assertTrue(tip.suspicious)
    }

    @Test
    fun estimatedOddIsNotValuedButFiltersByBand() {
        val p = pick("m1", 0.80, group = AdvisorGroup.DOUBLE, key = "DC:1X")
        val ok = DailyTipsEngine.build(listOf(p), DtLevel.SAFE, ids("m1"), { null }, estimatedOddOf = { 1.40 }).tips.single()
        assertFalse(ok.valued)
        assertNull(ok.odd)
        assertNull(ok.ev)
        assertEquals(1.40, ok.estOdd!!, 1e-9)
        val tooShort = DailyTipsEngine.build(listOf(p), DtLevel.SAFE, ids("m1"), { null }, estimatedOddOf = { 1.10 })
        assertTrue(tooShort.tips.isEmpty())
    }

    private fun logged(prob: Double, won: Boolean?, odd: Double = 0.0, i: Int = 0) = DtLogged(
        key = "BALANCED|m$i|OU25:O", level = "BALANCED", matchId = "m$i", league = "L", home = "A", away = "B",
        group = "OU25", label = "tipp", prob = prob, quality = 70, odd = odd, valued = odd > 0.0,
        createdAt = 1_000L, result = won
    )

    @Test
    fun trackCountsHitsAndYield() {
        val list = listOf(
            logged(0.6, true, 2.0, 1),
            logged(0.6, false, 2.0, 2),
            logged(0.6, true, 0.0, 3),
            logged(0.6, null, 2.0, 4)
        )
        val t = DtTrack.of(list)
        assertEquals(3, t.settled)
        assertEquals(2, t.hits)
        assertEquals(2, t.oddsCount)
        // egységtét: +1,0 és -1,0 = 0
        assertEquals(0.0, t.yieldPercent!!, 1e-9)
        assertTrue(t.verdict.contains("Kevés"))
    }

    @Test
    fun tunerRaisesThresholdForUnderperformingGroup() {
        val list = (1..25).map { logged(0.65, it <= 12, 0.0, it) }
        val tuning = DtTuner.of(list)
        assertEquals(0.10, tuning.bump["OU25"]!!, 1e-9)
        assertEquals(1, tuning.notes.size)
    }

    @Test
    fun tunerLeavesSmallOrHealthySamplesAlone() {
        val small = (1..10).map { logged(0.65, false, 0.0, it) }
        assertTrue(DtTuner.of(small).bump.isEmpty())
        val healthy = (1..30).map { logged(0.65, it <= 20, 0.0, it) }
        assertTrue(DtTuner.of(healthy).bump.isEmpty())
    }

    @Test
    fun bumpRaisesTheProbabilityThreshold() {
        val p = pick("m1", 0.72)
        assertEquals(1, DailyTipsEngine.build(listOf(p), DtLevel.SAFE, ids("m1"), { null }).tips.size)
        assertTrue(DailyTipsEngine.build(listOf(p), DtLevel.SAFE, ids("m1"), { null }, bump = { 0.05 }).tips.isEmpty())
    }

    @Test
    fun bucketsNeedAtLeastFiveSettledTips() {
        val few = (1..4).map { logged(0.65, true, 0.0, it) }
        assertTrue(DtTuner.buckets(few).isEmpty())
        val enough = (1..6).map { logged(0.65, it <= 4, 0.0, it) }
        val b = DtTuner.buckets(enough).single()
        assertEquals(6, b.n)
        assertEquals(4 * 100.0 / 6, b.hitPercent, 1e-9)
    }

    @Test
    fun closingLineValueIsMeasuredOnlyWithRealSecondMeasurement() {
        val hour = 3_600_000L
        val list = listOf(
            logged(0.6, null, 2.0, 1).copy(closeOdd = 1.8, closeAt = 1_000L + hour),
            logged(0.6, null, 2.0, 2).copy(closeOdd = 2.2, closeAt = 1_000L + hour),
            logged(0.6, null, 2.0, 3).copy(closeOdd = 1.5, closeAt = 1_000L + 60_000L)
        )
        val t = DtTrack.of(list)
        assertEquals(2, t.clvCount)
        assertEquals(1, t.clvBeat)
        assertEquals(((2.0 / 1.8 - 1.0) + (2.0 / 2.2 - 1.0)) / 2.0 * 100.0, t.clvAvgPercent!!, 1e-9)
    }
}
