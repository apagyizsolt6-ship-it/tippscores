package com.example.tippscores

import com.example.tippscores.data.local.LoggedPrediction
import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.domain.HistMatch
import com.example.tippscores.domain.LeagueHub
import com.example.tippscores.domain.SeasonAggregator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeagueHubTest {

    private fun hist(goalsHome: Int, goalsAway: Int, n: Int = 120) =
        SeasonAggregator.aggregate(
            "L", "Liga",
            listOf("2024" to (0 until n).map {
                val h = "T${it % 10}"; val a = "T${(it + 1 + it / 10) % 10}".let { x -> if (x == h) "T9" else x }
                HistMatch(h, h, a, a, goalsHome, goalsAway)
            }),
            1L
        )

    @Test
    fun tagsDescribeHighScoringHomeLeague() {
        val tags = LeagueHub.profileTags(hist(3, 1))
        assertTrue(tags.any { it.contains("Gólgazdag") })
        assertTrue(tags.any { it.contains("Hazai-barát") })
        assertTrue(LeagueHub.profileTags(null).isEmpty())
    }

    @Test
    fun hintsMentionOverWhenCommon() {
        val hints = LeagueHub.marketHints(hist(3, 1))
        assertTrue(hints.any { it.contains("2,5 feletti") })
        assertTrue(LeagueHub.marketHints(hist(1, 0, 10)).isEmpty())
    }

    @Test
    fun currentGoalsNeedsEnoughGames() {
        assertNull(LeagueHub.currentGoalsPerTeam(null))
        val rows = (1..6).map { StandingRow(position = it, team = "T$it", played = 10, goalsFor = 14, goalsAgainst = 12) }
        assertEquals(1.4, LeagueHub.currentGoalsPerTeam(rows)!!, 1e-9)
        assertNull(LeagueHub.currentGoalsPerTeam(rows.take(3)))
    }

    @Test
    fun strengthsFilterToCurrentTeams() {
        val h = hist(2, 1)
        val rows = listOf(StandingRow(position = 1, team = "T1", played = 5))
        val (att, def) = LeagueHub.strengths(h, rows)
        assertTrue(att.all { it.name == "T1" })
        assertTrue(def.size <= 1)
        assertTrue(LeagueHub.strengths(null, null).first.isEmpty())
    }

    @Test
    fun mineCountsSettledOnlyAndHidesRoiWhenSmall() {
        val tips = (1..3).map {
            LoggedValueTip(
                key = "k$it", matchId = "m$it", league = "Premier League", homeTeam = "A", awayTeam = "B",
                market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai", odd = 2.0, prob = 0.5, createdAt = 1L,
                finalHome = if (it == 1) 2 else 0, finalAway = 1
            )
        } + LoggedValueTip(
            key = "open", matchId = "m9", league = "Premier League", homeTeam = "A", awayTeam = "B",
            market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai", odd = 2.0, prob = 0.5, createdAt = 1L
        )
        val leg = SlipLeg("m1", "A", "B", leagueName = "premier league", market = "x", outcome = "y", odd = 3.0,
            modelProb = 0.4, marketProb = 0.3, won = true)
        val slip = Slip(id = "s", createdAt = 1L, stake = 100, legs = listOf(leg, leg.copy(won = null)))
        val m = LeagueHub.mine("Premier League", emptyList<LoggedPrediction>(), tips, listOf(slip))
        assertEquals(3, m.tips)
        assertEquals(1, m.tipWins)
        assertEquals(1.0 - 2.0, m.tipProfit, 1e-9)
        assertNull(m.tipRoi)
        assertEquals(1, m.legs)
        assertEquals(2.0, m.legProfit, 1e-9)
        assertNotNull(m)
        assertTrue(m.hasAnything)
        assertTrue(!LeagueHub.mine("Más Liga", emptyList(), tips, listOf(slip)).hasAnything)
    }
}
