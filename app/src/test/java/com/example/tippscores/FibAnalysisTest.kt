package com.example.tippscores

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.domain.FibAnalysis
import com.example.tippscores.domain.FibConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FibAnalysisTest {

    private fun slip(t: Long, won: Boolean, odd: Double = 3.0, league: String = "L") = Slip(
        "s$t", t, 1000,
        listOf(
            SlipLeg(
                matchId = "m$t", homeTeam = "H", awayTeam = "A", leagueName = league,
                market = "Fogadáskészítő", outcome = "Igen + Több mint 3,5",
                odd = odd, modelProb = 0.3, marketProb = 0.3, won = won
            )
        ),
        tags = listOf("S1")
    )

    private val cfg = FibConfig(label = "S1")

    @Test
    fun hitStats_breakEven() {
        val s = listOf(slip(1, false), slip(2, true), slip(3, false), slip(4, false))
        val h = FibAnalysis.hit(s, cfg)
        assertEquals(4, h.n)
        assertEquals(1, h.wins)
        assertEquals(0.25, h.rate, 1e-9)
        assertEquals(1.0 / 3.0, h.breakEven, 1e-9)
    }

    @Test
    fun leagueBucket_marksBad() {
        val s = (1L..4L).map { slip(it, false, league = "X") }
        assertTrue(FibAnalysis.byLeague(s, cfg).first { it.label == "X" }.bad)
    }

    @Test
    fun simulation_isMonotonicInHitRate() {
        val low = FibAnalysis.simulate(0.2, 3.0, 1000)
        val high = FibAnalysis.simulate(0.45, 3.0, 1000)
        assertTrue(low.pReach8 > high.pReach8)
        assertTrue(low.medianBalance < high.medianBalance)
    }

    @Test
    fun estimate_returnsProbability() {
        val p = FibAnalysis.ggOverEstimate(1.9, 1.9, 0.4, 0.3, 3.5)
        assertNotNull(p)
        assertTrue(p!! in 0.0..1.0)
        assertNull(FibAnalysis.ggOverEstimate(null, 1.9, 0.4, 0.3, 3.5))
    }

    @Test
    fun csv_hasHeaderAndRows() {
        val lines = FibAnalysis.csv(listOf(slip(1, false), slip(2, true)), cfg).trim().lines()
        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("datum;"))
    }
}
