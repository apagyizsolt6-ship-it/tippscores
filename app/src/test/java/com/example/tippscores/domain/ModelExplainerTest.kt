package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelExplainerTest {

    @Test
    fun absenceShowsUpAsFactorWithNegativeHomeDelta() {
        val input = PredictionInput(homeTeam = "A", awayTeam = "B", homeAbsence = 6.0)
        val full = MatchPredictor.predict(input)
        val explanation = ModelExplainer.explain(input, full)
        val factor = explanation.factors.firstOrNull { it.title == "Hiányzók" }
        assertTrue(factor != null)
        assertTrue(factor!!.homeDelta < 0.0)
    }

    @Test
    fun noDataMeansNoFactors() {
        val input = PredictionInput(homeTeam = "A", awayTeam = "B")
        val explanation = ModelExplainer.explain(input, MatchPredictor.predict(input))
        assertEquals(0, explanation.factors.size)
    }
}
