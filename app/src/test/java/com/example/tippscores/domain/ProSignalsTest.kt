package com.example.tippscores.domain

import com.example.tippscores.data.local.OddsPoint
import com.example.tippscores.data.model.StandingRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProSignalsTest {

    private fun row(form: String?, played: Int = 20, points: Int = 28) =
        StandingRow(position = 5, team = "X", played = played, points = points, form = form)

    private fun pick(id: String, market: String? = "1X2", outcome: String? = "Hazai") = AdvisorPick(
        matchId = id, leagueId = "L1", leagueLabel = "HU • L1", home = "H$id", away = "A$id",
        status = "18:00", top5 = false, key = "1X2:H", group = AdvisorGroup.RESULT, label = "Teszt",
        prob = 0.72, quality = 70, reasons = emptyList(), slipMarket = market, slipOutcome = outcome,
        leagueTier = LeagueTier.MAJOR, expHome = 1.9, expAway = 0.8
    )

    @Test
    fun form_readsLastFiveAndComparesToSeason() {
        val f = ProSignals.formRead(row("LLWWWWW"))!!
        assertEquals("WWWWW", f.letters)
        assertEquals(3.0, f.ppgRecent, 1e-9)
        assertEquals(1.4, f.ppgSeason, 1e-9)
        assertTrue(f.delta > 1.0)
        assertEquals("Gy-Gy-Gy-Gy-Gy", f.hu)
    }

    @Test
    fun form_needsEnoughData() {
        assertNull(ProSignals.formRead(row("WW")))
        assertNull(ProSignals.formRead(row(null)))
        assertNull(ProSignals.formRead(row("WWWWW", played = 2)))
        assertNull(ProSignals.formRead(null))
    }

    @Test
    fun formFactors_areCappedAndSymmetric() {
        val hot = ProSignals.formRead(row("WWWWW", points = 20))!!
        val cold = ProSignals.formRead(row("LLLLL", points = 40))!!
        val (h, a) = ProSignals.formFactors(hot, cold)
        assertTrue(h > 1.0 && h <= 1.11)
        assertTrue(a < 1.0 && a >= 0.89)
        val (n1, n2) = ProSignals.formFactors(null, null)
        assertEquals(1.0, n1, 1e-12)
        assertEquals(1.0, n2, 1e-12)
    }

    @Test
    fun oddsTrend_fallingAndRising() {
        val pts = listOf(
            OddsPoint(1L, mapOf("1X2|Hazai" to 2.00)),
            OddsPoint(2L, mapOf("1X2|Hazai" to 1.80))
        )
        assertEquals(-0.10, ProSignals.oddsTrend(pts, "1X2", "Hazai")!!, 1e-9)
        assertNull(ProSignals.oddsTrend(pts.take(1), "1X2", "Hazai"))
        assertNull(ProSignals.oddsTrend(pts, "1X2", "Vendég"))
        assertNull(ProSignals.oddsTrend(pts, null, null))
        assertTrue(ProSignals.trendScoreFactor(-0.10) > 1.0)
        assertTrue(ProSignals.trendScoreFactor(0.10) < 1.0)
        assertEquals(1.06, ProSignals.trendScoreFactor(-0.5), 1e-9)
        assertEquals(1.0, ProSignals.trendScoreFactor(null), 1e-12)
        assertNotNull(ProSignals.trendLine(-0.10))
        assertNull(ProSignals.trendLine(0.01))
    }

    @Test
    fun board_trendInfluencesRankingAndRisks() {
        val picks = listOf(pick("1"), pick("2"))
        val board = DailyBoardBuilder.build(picks, trend = { p -> if (p.matchId == "2") -0.10 else null })
        val first = board.entries.first()
        assertEquals("2", first.pick.matchId)
        assertEquals(-0.10, first.trend!!, 1e-9)

        val against = DailyBoardBuilder.build(picks, trend = { p -> if (p.matchId == "1") 0.10 else null })
        val e = against.entries.first { it.pick.matchId == "1" }
        assertTrue(e.risks.any { it.contains("piac ellenünk mozog") })
    }

    @Test
    fun why_includesSignalsAndQuality() {
        val p = pick("1").copy(
            reasons = listOf(
                "${ProSignals.TAG_FORM} Fradi Gy-Gy-D-V-Gy",
                "${ProSignals.TAG_ABSENCE} Fradi: Kovács"
            )
        )
        val lines = ProText.why(p, 0.66, 0.78, -0.08, null)
        assertTrue(lines.any { it.startsWith("Forma:") })
        assertTrue(lines.any { it.startsWith("Hiányzók:") })
        assertTrue(lines.any { it.startsWith("Oddsmozgás:") })
        assertTrue(lines.any { it.contains("adatminőség") })
    }
}
