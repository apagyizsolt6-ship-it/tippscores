package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BetMarketsTest {

    @Test
    fun doubleChanceEvaluation() {
        val m = BetMarkets.DOUBLE_CHANCE
        assertEquals(true, SlipStore.evaluate(m, BetMarkets.DC_HOME, 1, 1))
        assertEquals(false, SlipStore.evaluate(m, BetMarkets.DC_HOME, 0, 1))
        assertEquals(true, SlipStore.evaluate(m, BetMarkets.DC_AWAY, 0, 0))
        assertEquals(false, SlipStore.evaluate(m, BetMarkets.DC_NO_DRAW, 2, 2))
        assertEquals(true, SlipStore.evaluate(m, BetMarkets.DC_NO_DRAW, 2, 0))
    }

    @Test
    fun goalLineEvaluation() {
        val m = BetMarkets.LINE_PREFIX + "1,5"
        assertEquals(true, SlipStore.evaluate(m, "Több mint 1,5", 1, 1))
        assertEquals(false, SlipStore.evaluate(m, "Több mint 1,5", 1, 0))
        assertEquals(true, SlipStore.evaluate(m, "Kevesebb mint 1,5", 0, 1))
        assertEquals(true, SlipStore.evaluate(BetMarkets.LINE_PREFIX + "3,5", "Több mint 3,5", 3, 1))
        assertEquals(true, SlipStore.evaluate(BetMarkets.LINE_PREFIX + "0,5", "Kevesebb mint 0,5", 0, 0))
        assertNull(SlipStore.evaluate(m, "Valami", 1, 1))
    }

    @Test
    fun builderEvaluation() {
        val m = BetMarkets.BUILDER
        val o = "Hazai + Több mint 1,5 + Igen"
        assertEquals(true, SlipStore.evaluate(m, o, 2, 1))
        assertEquals(false, SlipStore.evaluate(m, o, 2, 0))
        assertEquals(false, SlipStore.evaluate(m, o, 1, 2))
        assertNull(SlipStore.evaluate(m, "Hazai + Ismeretlen", 2, 1))
    }

    @Test
    fun feasibility() {
        assertFalse(BetMarkets.feasible(listOf("Hazai", "Vendég")))
        assertFalse(BetMarkets.feasible(listOf("Hazai", "Kevesebb mint 0,5")))
        assertTrue(BetMarkets.feasible(listOf("Hazai", "Több mint 2,5", "Igen")))
    }

    @Test
    fun jointProbabilityIsCorrelated() {
        val lh = 1.6
        val la = 1.1
        val home = BetMarkets.jointProbability(listOf("Hazai"), lh, la)
        val over = BetMarkets.jointProbability(listOf("Több mint 2,5"), lh, la)
        val both = BetMarkets.jointProbability(listOf("Hazai", "Több mint 2,5"), lh, la)
        assertTrue(both < minOf(home, over))
        assertEquals(1.0, BetMarkets.jointProbability(listOf("Hazai vagy döntetlen", "Vendég vagy döntetlen", "Hazai vagy vendég").take(0), lh, la), 1e-6)
    }

    @Test
    fun fitRecoversLambdas() {
        val g = BetMarkets.jointProbability(listOf("Hazai"), 1.8, 0.9)
        val d = BetMarkets.jointProbability(listOf("Döntetlen"), 1.8, 0.9)
        val a = BetMarkets.jointProbability(listOf("Vendég"), 1.8, 0.9)
        val o = BetMarkets.jointProbability(listOf("Több mint 2,5"), 1.8, 0.9)
        val (lh, la) = BetMarkets.fitLambdas(g, d, a, o)
        assertEquals(1.8, lh, 0.25)
        assertEquals(0.9, la, 0.25)
    }

    @Test
    fun estimatedOddRespectsMarginAndBounds() {
        assertEquals(1.84, BetMarkets.estimatedOdd(0.5), 0.001)
        assertEquals(1.01, BetMarkets.estimatedOdd(0.999), 0.001)
        assertEquals(1.01, BetMarkets.estimatedOdd(0.0), 0.001)
    }
}
