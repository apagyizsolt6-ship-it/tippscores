package com.example.tippscores.domain

import com.example.tippscores.data.local.CalibrationEntry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustLearnerTest {

    @Test
    fun tooFewEntriesGiveNoWeights() {
        assertTrue(TrustLearner.learn(emptyList()).isEmpty)
    }

    @Test
    fun informativeModelGetsHighWeight() {
        // A modell mindig a hazai győzelmet várja erősebben a piacnál, és az be is jön.
        val entries = (1..100).map { i ->
            CalibrationEntry(
                matchId = "m$i",
                createdAt = i.toLong(),
                pH = 0.80, pD = 0.10, pA = 0.10,
                qH = 0.50, qD = 0.25, qA = 0.25,
                finalHome = 2, finalAway = 0
            )
        }
        val weights = TrustLearner.learn(entries)
        val estimate = weights.lookup("1X2", 0.50)
        assertNotNull(estimate)
        assertTrue(estimate!!.weight > 0.5)
    }

    @Test
    fun uselessModelGetsLowWeight() {
        // A modell a piaccal ellentétes irányba tér el, és téved: a súly 0-ra szorul.
        val entries = (1..100).map { i ->
            CalibrationEntry(
                matchId = "m$i",
                createdAt = i.toLong(),
                pH = 0.80, pD = 0.10, pA = 0.10,
                qH = 0.50, qD = 0.25, qA = 0.25,
                finalHome = 0, finalAway = 2
            )
        }
        val estimate = TrustLearner.learn(entries).lookup("1X2", 0.50)
        assertNotNull(estimate)
        assertTrue(estimate!!.weight < 0.1)
    }
}
