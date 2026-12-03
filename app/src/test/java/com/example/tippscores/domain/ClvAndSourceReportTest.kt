package com.example.tippscores.domain

import com.example.tippscores.data.local.CalibrationEntry
import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.data.local.SuggestionEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClvAndSourceReportTest {

    private val hour = 60 * 60 * 1000L

    private fun tip(i: Int, firstOdd: Double, odd: Double, home: Int?, away: Int?) = LoggedValueTip(
        key = "m$i|Mérkőzés kimenetele (1X2)|Hazai", matchId = "m$i", league = "L",
        homeTeam = "H", awayTeam = "A", market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai",
        odd = odd, prob = 0.5, createdAt = 0L, finalHome = home, finalAway = away,
        firstOdd = firstOdd, seen = 3, updatedAt = 2 * hour
    )

    @Test
    fun clvSplitsPositiveAndNegative() {
        val tips = listOf(
            tip(1, 2.2, 2.0, 2, 0),   // CLV +10%, nyert
            tip(2, 2.2, 2.0, 0, 1),   // CLV +10%, vesztett
            tip(3, 2.2, 2.0, 1, 0),   // CLV +10%, nyert
            tip(4, 1.8, 2.0, 0, 0)    // CLV -10%, vesztett
        )
        val report = ClvReport.build(tips)
        assertEquals(4, report.samples)
        assertEquals(3, report.positive.count)
        assertEquals(2, report.positive.wins)
        assertEquals(1, report.negative.count)
        assertTrue(report.byMarket.isNotEmpty())
    }

    @Test
    fun emptyClvReport() {
        assertTrue(ClvReport.build(emptyList()).isEmpty)
    }

    @Test
    fun sourceReportSplitsByMask() {
        // 20 meccs forrással (jó jóslat), 20 nélküle (rossz jóslat)
        val good = (1..20).map {
            CalibrationEntry(
                matchId = "g$it", createdAt = 1L, pH = 0.8, pD = 0.1, pA = 0.1,
                finalHome = 2, finalAway = 0, src = SourceReport.STANDINGS
            )
        }
        val bad = (1..20).map {
            CalibrationEntry(
                matchId = "b$it", createdAt = 1L, pH = 0.4, pD = 0.3, pA = 0.3,
                finalHome = 2, finalAway = 0, src = 0
            )
        }
        val report = SourceReport.build(good + bad)
        val standings = report.sources.first { it.label.contains("Tabella") }
        assertTrue(standings.improvement > 0.0)
        assertEquals(20, standings.withCount)
    }

    @Test
    fun suggestionOutcomeNeedsAllLegsWonOrOneLost() {
        val won = tip(1, 2.0, 2.0, 1, 0)
        val lost = tip(2, 2.0, 2.0, 0, 1)
        val open = tip(3, 2.0, 2.0, null, null)
        val byKey = listOf(won, lost, open).associateBy { it.key }

        fun entry(vararg t: LoggedValueTip) = SuggestionEntry("id", 0L, "x", t.map { it.key }, 4.0)

        assertEquals(true, SuggestionReport.outcome(entry(won, won), byKey))
        assertEquals(false, SuggestionReport.outcome(entry(won, lost), byKey))
        assertEquals(null, SuggestionReport.outcome(entry(won, open), byKey))
    }

    @Test
    fun minutesUntilParsesLocalTime() {
        val now = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 18); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(30, com.example.tippscores.notifications.SlipOddsWatcher.minutesUntil("18:30", now))
        assertEquals(null, com.example.tippscores.notifications.SlipOddsWatcher.minutesUntil("LIVE", now))
    }
}
