package com.example.tippscores

import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.AdvisorGroup
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.AdvisorSettle
import com.example.tippscores.domain.AdvisorStats
import com.example.tippscores.domain.CountModel
import com.example.tippscores.domain.LeagueTier
import com.example.tippscores.domain.LeagueStatRecords
import com.example.tippscores.domain.LoggedAdvisorPick
import com.example.tippscores.domain.MatchPredictor
import com.example.tippscores.domain.MatchStatRecord
import com.example.tippscores.domain.PredictionInput
import com.example.tippscores.domain.QualityTier
import com.example.tippscores.domain.TeamStatIndex
import com.example.tippscores.domain.TipAdvisor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TipAdvisorTest {

    private fun records(n: Int = 60): List<MatchStatRecord> {
        val teams = (0..5).map { "T$it" }
        return (0 until n).map { i ->
            val h = teams[i % 6]
            val a = teams[(i + 1 + i / 6) % 6].let { if (it == h) teams[(i + 2) % 6] else it }
            MatchStatRecord(
                matchId = "m$i", homeId = h, homeName = h, awayId = a, awayName = a,
                homeCorners = if (h == "T0") 8 else 5, awayCorners = if (a == "T0") 6 else 4,
                homeYellow = 2, awayYellow = 2, homeRed = 0, awayRed = 0
            )
        }
    }

    private fun index(n: Int = 60) = TeamStatIndex(LeagueStatRecords("L1", records(n), 1L))

    private fun match(id: String = "x1") = Match(
        id = id, leagueName = "Premier League", leagueCountry = "ENGLAND", leagueId = "L1", presetOrder = 0,
        homeTeam = "T0", homeTeamLogo = "", awayTeam = "T1", awayTeamLogo = "",
        homeScore = null, awayScore = null, status = "18:30", isLive = false,
        tipPrediction = null, tipConfidence = null
    )

    @Test
    fun countModelIsMonotoneAndBounded() {
        val a = CountModel.over(10.0, 8.5, CountModel.CORNER_DISPERSION)
        val b = CountModel.over(10.0, 9.5, CountModel.CORNER_DISPERSION)
        val c = CountModel.over(10.0, 10.5, CountModel.CORNER_DISPERSION)
        assertTrue(a > b && b > c)
        assertTrue(b in 0.4..0.65)
        assertTrue(CountModel.over(4.5, 3.5, 1.0) in 0.0..1.0)
    }

    @Test
    fun indexExpectsMoreCornersForCornerHeavyTeam() {
        val idx = index()
        val withT0 = idx.corners("T0", "T1")!!
        val without = idx.corners("T2", "T3")!!
        assertTrue(withT0.total > without.total)
        assertNull(idx.corners("T0", "Ismeretlen"))
        assertNotNull(idx.cards("T0", "T1"))
    }

    @Test
    fun indexNeedsEnoughMatches() {
        val small = TeamStatIndex(LeagueStatRecords("L1", records(20), 1L))
        assertFalse(small.isUsable)
        assertNull(small.corners("T0", "T1"))
    }

    @Test
    fun picksCoverGoalMarketsAndCountMarkets() {
        val m = match()
        val p = MatchPredictor.predict(PredictionInput(homeTeam = "T0", awayTeam = "T1"))
        val picks = TipAdvisor.picksFor(m, p, 10.0, index())
        val groups = picks.map { it.group }.toSet()
        assertTrue(AdvisorGroup.RESULT in groups)
        assertTrue(AdvisorGroup.DOUBLE in groups)
        assertTrue(AdvisorGroup.GOALS in groups)
        assertTrue(AdvisorGroup.BTTS in groups)
        assertTrue(AdvisorGroup.CORNERS in groups)
        assertEquals(picks.size, picks.map { it.key }.toSet().size)
        assertTrue(picks.all { it.top5 })
        val noStats = TipAdvisor.picksFor(m, p, 10.0, null)
        assertTrue(noStats.none { it.group == AdvisorGroup.CORNERS || it.group == AdvisorGroup.CARDS })
    }

    @Test
    fun qualityTiersFollowSampleSize() {
        assertEquals(QualityTier.WEAK, QualityTier.of(TipAdvisor.countQuality(0)))
        assertEquals(QualityTier.GOOD, QualityTier.of(TipAdvisor.countQuality(10)))
    }

    @Test
    fun settleEvaluatesAllMarkets() {
        assertEquals(true, AdvisorSettle.evaluate("1X2:H", 2, 1, null))
        assertEquals(false, AdvisorSettle.evaluate("1X2:D", 2, 1, null))
        assertEquals(true, AdvisorSettle.evaluate("DC:X2", 1, 1, null))
        assertEquals(false, AdvisorSettle.evaluate("DC:12", 0, 0, null))
        assertEquals(true, AdvisorSettle.evaluate("OU25:O", 2, 1, null))
        assertEquals(true, AdvisorSettle.evaluate("BTTS:N", 2, 0, null))
        val rec = MatchStatRecord("m", "a", "A", "b", "B", 6, 5, 2, 3, 0, 1)
        assertEquals(true, AdvisorSettle.evaluate("COR:O:10.5", 0, 0, rec))
        assertEquals(true, AdvisorSettle.evaluate("CRD:O:5.5", 0, 0, rec))
        assertNull(AdvisorSettle.evaluate("COR:O:10.5", 0, 0, null))
    }

    @Test
    fun bandsGroupByProbability() {
        fun e(prob: Double, hit: Boolean) = LoggedAdvisorPick(
            key = "k$prob$hit${System.nanoTime()}", matchId = "m", league = "L", home = "A", away = "B",
            group = "1X2", label = "x", prob = prob, quality = 70, createdAt = 1L, result = hit
        )
        val list = listOf(e(0.65, true), e(0.66, false), e(0.72, true), e(0.55, true))
        val bands = AdvisorStats.bands(list)
        assertEquals(1, bands.first { it.label.startsWith("50") }.count)
        val mid = bands.first { it.label.startsWith("60") }
        assertEquals(2, mid.count)
        assertEquals(1, mid.hits)
        assertEquals(50.0, mid.hitPercent, 1e-9)
        assertEquals(Pair(4, 3), AdvisorStats.overall(list))
    }

    @Test
    fun topKeepsBestPickPerMatchAboveThresholds() {
        fun pick(id: String, prob: Double, quality: Int) = AdvisorPick(
            matchId = id, leagueId = "L", leagueLabel = "x", home = "A", away = "B", status = "18:30", top5 = false,
            key = "1X2:H", group = AdvisorGroup.RESULT, label = "A nyer", prob = prob, quality = quality, reasons = emptyList()
        )
        val top = TipAdvisor.top(listOf(pick("a", 0.70, 80), pick("a", 0.64, 80), pick("b", 0.80, 30), pick("c", 0.60, 90)))
        assertEquals(listOf("a"), top.map { it.matchId })
        assertEquals(0.70, top[0].prob, 1e-9)
    }

    @Test
    fun calibrationPullsProbabilitiesTowardHalfAndRespectsCaps() {
        val strongTop = TipAdvisor.calibrate(0.80, 80, LeagueTier.TOP5, AdvisorGroup.RESULT)
        val weakMinor = TipAdvisor.calibrate(0.80, 40, LeagueTier.MINOR, AdvisorGroup.RESULT)
        assertTrue(strongTop < 0.80)
        assertTrue(weakMinor < strongTop)
        assertEquals(0.5, TipAdvisor.calibrate(0.5, 70, LeagueTier.TOP5, AdvisorGroup.RESULT), 1e-9)
        assertTrue(TipAdvisor.calibrate(0.99, 100, LeagueTier.TOP5, AdvisorGroup.RESULT) <= 0.90)
        assertTrue(TipAdvisor.calibrate(0.99, 100, LeagueTier.TOP5, AdvisorGroup.DOUBLE) <= 0.92)
        assertTrue(TipAdvisor.calibrate(0.7, 70, LeagueTier.STANDARD, AdvisorGroup.GOALS) <
            TipAdvisor.calibrate(0.8, 70, LeagueTier.STANDARD, AdvisorGroup.GOALS))
    }

    @Test
    fun leagueTierRecognisesYouthAndTopLeagues() {
        val base = match()
        assertEquals(LeagueTier.TOP5, LeagueTier.of(base))
        val minor = base.copy(presetOrder = -1, leagueName = "Liga 3", homeTeam = "Tbilisi 2025", awayTeam = "Gardabani")
        assertEquals(LeagueTier.MINOR, LeagueTier.of(minor))
        val reserve = base.copy(presetOrder = -1, leagueName = "Oberliga", homeTeam = "Dusseldorf II")
        assertEquals(LeagueTier.MINOR, LeagueTier.of(reserve))
        val major = base.copy(presetOrder = -1, leagueName = "Eredivisie", homeTeam = "Ajax", awayTeam = "PSV")
        assertEquals(LeagueTier.MAJOR, LeagueTier.of(major))
        val plain = base.copy(presetOrder = -1, leagueName = "Valami Liga", homeTeam = "Alpha", awayTeam = "Beta")
        assertEquals(LeagueTier.STANDARD, LeagueTier.of(plain))
    }

    @Test
    fun adviceHasOneHeadlinePerMatchAndItIsTheTopRank() {
        val p = MatchPredictor.predict(PredictionInput(homeTeam = "T0", awayTeam = "T1"))
        val picks = TipAdvisor.picksFor(match("a"), p, 10.0, index()) + TipAdvisor.picksFor(match("b"), p, 10.0, index())
        val advices = TipAdvisor.advice(picks)
        assertEquals(2, advices.size)
        advices.forEach { a ->
            assertTrue(a.others.all { it.rank <= a.headline.rank + 1e-12 })
            assertEquals(picks.count { it.matchId == a.matchId }, a.all.size)
        }
    }

    @Test
    fun safeComboNeedsThreeDifferentMatches() {
        fun pick(id: String, prob: Double) = AdvisorPick(
            matchId = id, leagueId = "L", leagueLabel = "x", home = "A", away = "B", status = "18:30", top5 = false,
            key = "1X2:H", group = AdvisorGroup.RESULT, label = "A nyer", prob = prob, quality = 70, reasons = emptyList()
        )
        assertNull(TipAdvisor.safeCombo(listOf(pick("a", 0.8), pick("b", 0.75))))
        val combo = TipAdvisor.safeCombo(listOf(pick("a", 0.8), pick("b", 0.75), pick("c", 0.7), pick("d", 0.5)))!!
        assertEquals(3, combo.legs.size)
        assertEquals(0.8 * 0.75 * 0.7, combo.prob, 1e-9)
        assertTrue(combo.fairOdds > 1.0)
    }

    @Test
    fun fairOddsAndConvictionFollowProbabilityAndQuality() {
        fun pick(prob: Double, quality: Int, tier: LeagueTier = LeagueTier.STANDARD) = AdvisorPick(
            matchId = "m", leagueId = "L", leagueLabel = "x", home = "A", away = "B", status = "18:30", top5 = false,
            key = "1X2:H", group = AdvisorGroup.RESULT, label = "A nyer", prob = prob, quality = quality,
            reasons = emptyList(), leagueTier = tier
        )
        assertEquals(1.25, pick(0.8, 70).fairOdds, 1e-9)
        assertTrue(pick(0.85, 85).confidence > pick(0.6, 40).confidence)
        assertEquals(com.example.tippscores.domain.Conviction.LEAN, pick(0.55, 30).conviction)
        assertTrue(pick(0.85, 90, LeagueTier.MINOR).conviction != com.example.tippscores.domain.Conviction.STRONG)
    }
}
