package com.example.tippscores

import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.domain.BotConfig
import com.example.tippscores.domain.BotEngine
import com.example.tippscores.domain.BotPlan
import com.example.tippscores.domain.StakeMode
import com.example.tippscores.domain.StrategyLab
import com.example.tippscores.domain.StrategyRule
import com.example.tippscores.domain.ValueTip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrategyBotTest {

    private val market = "Mérkőzés kimenetele (1X2)"

    private fun logged(
        i: Int,
        odd: Double = 2.0,
        prob: Double = 0.55,
        win: Boolean = true,
        conf: Int = 60,
        mkt: String = market
    ) = LoggedValueTip(
        key = "k$i",
        matchId = "m$i",
        league = "Liga",
        homeTeam = "H",
        awayTeam = "V",
        market = mkt,
        outcome = "Hazai",
        odd = odd,
        prob = prob,
        createdAt = i * 1000L,
        // Hazai nyer: 1–0, különben 0–1
        finalHome = if (win) 1 else 0,
        finalAway = if (win) 0 else 1,
        conf = conf
    )

    private fun tip(
        id: String,
        odd: Double = 2.0,
        prob: Double = 0.6,
        confidence: Int = 70,
        mkt: String = market
    ) = ValueTip(
        matchId = id,
        leagueName = "Liga",
        homeTeam = "H$id",
        awayTeam = "V$id",
        kickoff = "20:00",
        market = mkt,
        outcome = "Hazai",
        modelProb = prob,
        marketProb = prob,
        odd = odd,
        bookmaker = null,
        confidence = confidence
    )

    // ---- szabály ----

    @Test
    fun ruleAcceptsAndDescribes() {
        val rule = StrategyRule(minEdgePct = 10, minOdd = 1.5, maxOdd = 3.0, minConfidence = 60, markets = setOf("1X2"))
        assertTrue(rule.accepts(tip("a", odd = 2.0, prob = 0.6, confidence = 70)))
        assertFalse(rule.accepts(tip("b", odd = 3.5, prob = 0.6)))
        assertFalse(rule.accepts(tip("c", odd = 2.0, prob = 0.5)))
        assertFalse(rule.accepts(tip("d", confidence = 40)))
        assertFalse(rule.accepts(tip("e", mkt = "Gólok száma")))
        assertTrue(rule.describe().contains("10%"))
        assertEquals("minden tipp", StrategyRule().describe())
        assertEquals(10, rule.toFilter().minEdgePct)
    }

    @Test
    fun ruleAcceptsLoggedTips() {
        val rule = StrategyRule(minEdgePct = 5, markets = setOf("BTTS"))
        assertTrue(rule.acceptsLogged(logged(1, mkt = "Mindkét csapat szerez gólt")))
        assertFalse(rule.acceptsLogged(logged(2)))
    }

    // ---- szimuláció ----

    @Test
    fun flatSimulationComputesRoiAndDrawdown() {
        // 4 fogadás @2.0: nyer, nyer, veszít, veszít -> profit 0
        val tips = listOf(logged(1), logged(2), logged(3, win = false), logged(4, win = false))
        val r = StrategyLab.simulate(tips, StrategyRule())
        assertEquals(4, r.bets)
        assertEquals(2, r.wins)
        assertEquals(0.0, r.profit, 1e-9)
        assertEquals(0.0, r.roiPercent, 1e-9)
        assertEquals(100.0, r.finalBank, 1e-9)
        assertEquals(102.0 - 100.0, r.curve[2] - 100.0, 1e-9)
        // csúcs 102 -> 100: ~1,96%
        assertEquals(2.0 / 102.0 * 100.0, r.maxDrawdownPct, 1e-6)
        assertEquals(5, r.curve.size)
    }

    @Test
    fun simulationSkipsUnsettledAndRuleMismatches() {
        val open = logged(1).copy(finalHome = null, finalAway = null)
        val r = StrategyLab.simulate(listOf(open, logged(2, odd = 4.0)), StrategyRule(maxOdd = 3.0))
        assertEquals(0, r.bets)
        assertEquals(0.0, r.roiPercent, 1e-9)
    }

    @Test
    fun kellyStakeIsCappedAndSkipsNegativeEdge() {
        val big = logged(1, odd = 3.0, prob = 0.9) // óriási érték: a tét a keret 3%-a
        val none = logged(2, odd = 2.0, prob = 0.3) // negatív érték: nincs tét
        val r = StrategyLab.simulate(listOf(big, none), StrategyRule(), StakeMode.KELLY)
        assertEquals(1, r.bets)
        assertEquals(3.0, r.staked, 1e-9)
        assertEquals(3.0 * 2.0, r.profit, 1e-9)
    }

    // ---- keresés ----

    @Test
    fun searchNeedsEnoughData() {
        val outcome = StrategyLab.search((1..20).map { logged(it) })
        assertFalse(outcome.enoughData)
        assertTrue(outcome.results.isEmpty())
        assertEquals(20, outcome.settled)
    }

    @Test
    fun searchFindsProfitableRuleAndSplitsTrainTest() {
        // A magas érték (prob 0,6 @2.0) tippek nyernek, az alacsony értékűek (prob 0,45) vesztenek
        val tips = (1..120).map { i ->
            if (i % 2 == 0) logged(i, odd = 2.0, prob = 0.6, win = i % 4 != 0, conf = 75)
            else logged(i, odd = 2.0, prob = 0.45, win = false, conf = 40)
        }
        val outcome = StrategyLab.search(tips)
        assertTrue(outcome.enoughData)
        assertTrue(outcome.results.isNotEmpty())
        val best = outcome.results.first()
        assertTrue(best.train.bets >= StrategyLab.MIN_TRAIN_BETS)
        assertTrue(best.train.roiPercent > outcome.baseline.roiPercent)
        assertTrue(best.test.bets > 0)
        assertEquals(best.all.bets, best.train.bets + best.test.bets)
    }

    // ---- Bot ----

    @Test
    fun botPicksBestPerMatchWithinRule() {
        val config = BotConfig(rule = StrategyRule(minEdgePct = 5), legs = 2)
        val tips = listOf(tip("a", prob = 0.6), tip("a", prob = 0.55), tip("b", prob = 0.62), tip("c", prob = 0.4))
        val picked = BotEngine.pick(tips, config)
        assertEquals(2, picked.size)
        assertEquals(setOf("a", "b"), picked.map { it.matchId }.toSet())
        assertTrue(BotEngine.pick(listOf(tip("a")), config).isEmpty())
    }

    @Test
    fun botStakeModes() {
        val flat = BotConfig(kelly = false, flatStake = 1000, dailyMaxStake = 800)
        assertEquals(800, BotEngine.stake(flat, 0.0, 3.0, 0.4))
        val flatNoCap = flat.copy(dailyMaxStake = 0)
        assertEquals(1000, BotEngine.stake(flatNoCap, 0.0, 3.0, 0.4))
        val kelly = BotConfig(kelly = true, dailyMaxStake = 0)
        assertEquals(0, BotEngine.stake(kelly, 0.0, 3.0, 0.4))
        assertTrue(BotEngine.stake(kelly, 100000.0, 3.0, 0.45) > 0)
    }

    @Test
    fun botPlanRequiresPositiveEdgeAndStake() {
        val config = BotConfig(rule = StrategyRule(minEdgePct = 5), legs = 2, kelly = false, flatStake = 1000)
        val plan = BotEngine.plan(listOf(tip("a"), tip("b")), config, 0.0, "2026-12-04", 1L)
        assertNotNull(plan)
        assertEquals(2, plan!!.legs.size)
        assertEquals(1000, plan.stake)
        assertEquals(BotEngine.STATUS_PENDING, plan.status)
        assertEquals(4.0, plan.combinedOdd, 1e-9)
        assertTrue(plan.edge > 0.0)
        assertNull(BotEngine.plan(listOf(tip("a")), config, 0.0, "d", 1L))
        assertEquals(BotPlan("d", 1L, plan.legs, 500).stake, 500)
    }
}
