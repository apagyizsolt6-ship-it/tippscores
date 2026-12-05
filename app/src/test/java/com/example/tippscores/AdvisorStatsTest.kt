package com.example.tippscores

import com.example.tippscores.domain.AdvisorStats
import com.example.tippscores.domain.LoggedAdvisorPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvisorStatsTest {

    private fun entry(group: String, league: String, prob: Double, won: Boolean?, at: Long = 1_000L, i: Int = 0) =
        LoggedAdvisorPick(
            key = "m$i|$group:x",
            matchId = "m$i",
            league = league,
            home = "A",
            away = "B",
            group = group,
            label = "tipp",
            prob = prob,
            quality = 70,
            createdAt = at,
            result = won
        )

    @Test
    fun overconfidentGroupGetsPenaltyOnlyWithEnoughSamples() {
        // 25 tipp 80%-os esélyel, de csak 12 jött be: túl magabiztos
        val bad = (0 until 25).map { entry("COR", "Liga", 0.80, it < 12, i = it) }
        val factors = AdvisorStats.groupFactors(bad)
        assertTrue((factors["COR"] ?: 1.0) < 1.0)
        assertTrue((factors["COR"] ?: 0.0) >= 0.85)

        // kevés minta: nincs szorzó
        val few = (0 until 10).map { entry("COR", "Liga", 0.80, it < 3, i = it) }
        assertTrue(AdvisorStats.groupFactors(few).isEmpty())
    }

    @Test
    fun reliableGroupKeepsFactorOne() {
        val good = (0 until 30).map { entry("1X2", "Liga", 0.70, it < 21, i = it) }
        assertEquals(1.0, AdvisorStats.groupFactors(good)["1X2"] ?: 1.0, 1e-9)
    }

    @Test
    fun byLeagueCountsOnlySettledAndRespectsMinimum() {
        val list = (0 until 6).map { entry("1X2", "Anglia • PL", 0.6, it % 2 == 0, i = it) } +
            (10 until 12).map { entry("1X2", "Kis liga", 0.6, true, i = it) } +
            entry("1X2", "Anglia • PL", 0.6, null, i = 99)
        val rows = AdvisorStats.byLeague(list, minCount = 3)
        assertEquals(1, rows.size)
        assertEquals(6, rows[0].count)
        assertEquals(3, rows[0].hits)
    }

    @Test
    fun weeklyReturnsRequestedNumberOfWeeksOldestFirst() {
        val now = 1_700_000_000_000L
        val weeks = AdvisorStats.weekly(listOf(entry("1X2", "L", 0.6, true, at = now - 1000L)), weeks = 6, now = now)
        assertEquals(6, weeks.size)
        assertEquals(1, weeks.last().count)
    }
}
