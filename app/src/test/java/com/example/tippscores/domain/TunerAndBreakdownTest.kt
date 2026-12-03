package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedValueTip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TunerAndBreakdownTest {

    private fun tip(i: Int, odd: Double, conf: Int, home: Int, away: Int) = LoggedValueTip(
        key = "m$i|Mérkőzés kimenetele (1X2)|Hazai", matchId = "m$i", league = "L",
        homeTeam = "H", awayTeam = "A", market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai",
        odd = odd, prob = 0.5, createdAt = 1_700_000_000_000L + i * 3_600_000L,
        finalHome = home, finalAway = away, conf = conf
    )

    /** 60 tipp: a magas megbízhatóságúak mind nyertek, az alacsonyak mind vesztettek. */
    private fun sample(): List<LoggedValueTip> =
        (1..30).map { tip(it, 2.0, 80, 2, 0) } + (31..60).map { tip(it, 2.0, 40, 0, 1) }

    @Test
    fun tunerPrefersHighConfidenceWhenItWins() {
        val result = FilterTuner.tune(sample())
        assertTrue(result.enough)
        assertEquals(60, result.baseline.count)
        assertTrue(result.best.isNotEmpty())
        assertTrue(result.best.first().minConfidence >= 50)
        assertTrue(result.best.first().roiPercent > result.baseline.roiPercent)
    }

    @Test
    fun tunerNeedsEnoughSamples() {
        val result = FilterTuner.tune((1..10).map { tip(it, 2.0, 80, 2, 0) })
        assertTrue(!result.enough)
    }

    @Test
    fun breakdownHasSectionsWithCorrectCounts() {
        val sections = PerformanceBreakdown.build(sample())
        val byConf = sections.first { it.title.startsWith("Megbízhatóság") }
        assertEquals(60, byConf.buckets.sumOf { it.count })
        val high = byConf.buckets.first { it.label == "75 felett" }
        assertEquals(30, high.wins)
        assertEquals(100.0, high.roiPercent, 1e-9)
    }

    @Test
    fun breakdownOfEmptyIsEmpty() {
        assertTrue(PerformanceBreakdown.build(emptyList()).isEmpty())
    }
}
