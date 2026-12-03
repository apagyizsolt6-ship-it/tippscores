package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OddsMathTest {

    @Test
    fun devigPowerSumsToOne() {
        val probs = OddsMath.devigPower(listOf(1.80, 3.60, 4.50))
        assertEquals(1.0, probs.sum(), 1e-6)
        assertTrue(probs.all { it in 0.0..1.0 })
    }

    @Test
    fun devigKeepsOrdering() {
        val probs = OddsMath.devigPower(listOf(1.50, 4.00, 7.00))
        assertTrue(probs[0] > probs[1])
        assertTrue(probs[1] > probs[2])
    }

    @Test
    fun medianOfOddCount() {
        assertEquals(2.0, OddsMath.median(listOf(1.0, 2.0, 9.0)), 1e-9)
    }

    @Test
    fun withinBandAcceptsCloseAndRejectsFar() {
        assertTrue(OddsMath.withinBand(2.05, 2.00))
        assertFalse(OddsMath.withinBand(3.50, 2.00))
    }

    @Test
    fun overProbabilityGrowsWithLambda() {
        val low = OddsMath.overProbability(1.8)
        val high = OddsMath.overProbability(3.2)
        assertTrue(high > low)
        assertTrue(low in 0.0..1.0 && high in 0.0..1.0)
    }
}
