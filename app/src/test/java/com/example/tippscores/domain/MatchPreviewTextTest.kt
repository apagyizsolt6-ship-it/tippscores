package com.example.tippscores.domain

import com.example.tippscores.data.model.HeadToHeadMatch
import com.example.tippscores.data.model.StandingRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchPreviewTextTest {

    private val prediction = ModelPrediction(
        homeWin = 0.55, draw = 0.25, awayWin = 0.20,
        expectedHomeGoals = 1.7, expectedAwayGoals = 0.9,
        over25 = 0.55, bothTeamsScore = 0.52,
        topScores = listOf(ScoreChance(2, 1, 0.11)),
        usedStandings = true, usedForm = true, usedVenueForm = false, usedHeadToHead = true
    )

    @Test
    fun favouriteAndGoalsParagraphs() {
        val p = MatchPreviewText.build("Alfa", "Béta", prediction, null, null, emptyList())
        assertTrue(p.first().text.contains("Alfa a favorit"))
        assertTrue(p.any { it.title == "Gólok" && it.text.contains("2–1") })
    }

    @Test
    fun headToHeadCounted() {
        val h2h = listOf(
            HeadToHeadMatch(homeTeam = "Alfa", awayTeam = "Béta", homeScore = "2", awayScore = "0"),
            HeadToHeadMatch(homeTeam = "Béta", awayTeam = "Alfa", homeScore = "1", awayScore = "1"),
            HeadToHeadMatch(homeTeam = "Béta", awayTeam = "Alfa", homeScore = "3", awayScore = "1")
        )
        val p = MatchPreviewText.build("Alfa", "Béta", prediction, null, null, h2h)
        val t = p.first { it.title == "Egymás ellen" }.text
        assertTrue(t.contains("Alfa 1-szer nyert"))
        assertTrue(t.contains("Béta 1-szer"))
    }

    @Test
    fun findRowByName() {
        val rows = listOf(StandingRow(position = 3, team = "Alfa FC"))
        assertEquals(3, MatchPreviewText.findRow(rows, "Alfa", null)?.position)
    }
}
