package com.example.tippscores.domain

import com.example.tippscores.data.model.LiveOdds
import com.example.tippscores.data.model.LiveOddsLine
import com.example.tippscores.data.model.LiveOddsMarket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveModelTest {

    @Test
    fun parsesMinuteAndScore() {
        assertEquals(67, LiveModel.parseMinute("67'"))
        assertEquals(47, LiveModel.parseMinute("45+2"))
        assertNull(LiveModel.parseMinute("HT"))
        assertEquals(1 to 0, LiveModel.parseScore("1-0"))
        assertEquals(2 to 2, LiveModel.parseScore("2:2"))
        assertNull(LiveModel.parseScore("?"))
    }

    @Test
    fun outcomeProbabilitiesSumToOne() {
        val (h, d, a) = LiveModel.outcomeProbabilities(1, 0, 0.8, 0.6)
        assertEquals(1.0, h + d + a, 1e-6)
        assertTrue(h > a)
    }

    @Test
    fun leadLateMeansAlmostCertainWin() {
        val lh = LiveModel.remainingLambda(1.5, 88)
        val la = LiveModel.remainingLambda(1.2, 88)
        val (h, _, _) = LiveModel.outcomeProbabilities(2, 0, lh, la)
        assertTrue(h > 0.97)
    }

    @Test
    fun overIsCertainWhenAlreadyReached() {
        assertEquals(1.0, LiveModel.overProbability(2, 1, 0.5, 0.5, 2.5), 1e-9)
    }

    @Test
    fun evaluateRecognisesResultAndTotals() {
        val prediction = MatchPredictor.predict(PredictionInput(homeTeam = "A", awayTeam = "B"))
        val odds = LiveOdds(
            minute = "60'", score = "1-0",
            markets = listOf(
                LiveOddsMarket(
                    "1", "Fulltime Result", false,
                    listOf(
                        LiveOddsLine("a", "1", 1.5, false),
                        LiveOddsLine("b", "X", 4.0, false),
                        LiveOddsLine("c", "2", 7.0, false)
                    )
                ),
                LiveOddsMarket(
                    "2", "Over/Under", false,
                    listOf(
                        LiveOddsLine("d", "Over", 2.0, false, handicap = "2.5"),
                        LiveOddsLine("e", "Under", 1.8, false, handicap = "2.5")
                    )
                )
            )
        )
        val value = LiveModel.evaluate(prediction, odds)
        assertTrue(value != null)
        assertEquals(2, value!!.recognizedMarkets)
        assertEquals(5, value.lines.size)
    }
}
