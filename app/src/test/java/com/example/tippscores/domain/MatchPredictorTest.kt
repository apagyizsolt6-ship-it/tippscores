package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchPredictorTest {

    @Test
    fun outcomeProbabilitiesSumToOne() {
        val p = MatchPredictor.predict(PredictionInput(homeTeam = "A", awayTeam = "B"))
        assertEquals(1.0, p.homeWin + p.draw + p.awayWin, 0.02)
    }

    @Test
    fun homeAdvantageMakesHomeFavouriteOnEqualTeams() {
        val p = MatchPredictor.predict(PredictionInput(homeTeam = "A", awayTeam = "B"))
        assertTrue(p.homeWin > p.awayWin)
    }

    @Test
    fun homeAbsencesLowerHomeChance() {
        val base = MatchPredictor.predict(PredictionInput(homeTeam = "A", awayTeam = "B"))
        val hurt = MatchPredictor.predict(PredictionInput(homeTeam = "A", awayTeam = "B", homeAbsence = 6.0))
        assertTrue(hurt.homeWin < base.homeWin)
    }

    @Test
    fun goalFactorRaisesOver25() {
        val base = MatchPredictor.predict(PredictionInput(homeTeam = "A", awayTeam = "B"))
        val more = MatchPredictor.predict(
            PredictionInput(
                homeTeam = "A", awayTeam = "B",
                leagueFactors = LeagueFactors(goal = 1.2, home = 1.0, draw = 1.0, samples = 100)
            )
        )
        assertTrue(more.over25 > base.over25)
    }
}
