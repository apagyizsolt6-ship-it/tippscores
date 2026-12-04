package com.example.tippscores

import com.example.tippscores.domain.HistMatch
import com.example.tippscores.domain.HistoryNames
import com.example.tippscores.domain.HistoryPriors
import com.example.tippscores.domain.IndexedHistory
import com.example.tippscores.domain.MatchPredictor
import com.example.tippscores.domain.PredictionInput
import com.example.tippscores.domain.SeasonAggregator
import com.example.tippscores.domain.SeasonParser
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonHistoryTest {

    @After
    fun tearDown() = HistoryPriors.clear()

    private fun m(h: String, a: String, hg: Int, ag: Int) = HistMatch(h, h, a, a, hg, ag)

    /** 10 csapat körmérkőzés oda-vissza = 90 meccs; kétszer = 180. Az "A" csapat sokat lő. */
    private fun season(): List<HistMatch> {
        val teams = ('A'..'J').map { it.toString() }
        val out = ArrayList<HistMatch>()
        for (h in teams) for (a in teams) if (h != a) {
            val hg = if (h == "A") 3 else 1
            val ag = if (a == "A") 2 else 1
            out.add(m(h, a, hg, ag))
        }
        return out
    }

    private fun league() = SeasonAggregator.aggregate("L1", "Liga", listOf("2024-2025" to season(), "2023-2024" to season()), 1L)

    @Test
    fun parserReadsSingleMatchObjectAndFtGoals() {
        val json = """{"matches":{"tournament":{"is_current":"False","league":"Premier League","season":"2024/2025",
            "week":{"match":{"status":"FT","home":{"id":"1","name":"Arsenal","score":"9"},"away":{"id":"2","name":"Chelsea","score":"9"},
            "ft":{"home_goals":"2","away_goals":"1"}}}}}}"""
        val p = SeasonParser.parse(JsonParser.parseString(json).asJsonObject)
        assertEquals(1, p.matches.size)
        assertEquals(2, p.matches[0].homeGoals)
        assertEquals(1, p.matches[0].awayGoals)
        assertEquals(false, p.isCurrent)
        assertEquals("Premier League", p.leagueName)
    }

    @Test
    fun parserSkipsUnfinishedAndDetectsCurrent() {
        val json = """{"x":{"is_current":"True","week":[{"match":[
            {"status":"18:30","home":{"id":"1","name":"A"},"away":{"id":"2","name":"B"}},
            {"status":"FT","home":{"id":"1","name":"A","score":"1"},"away":{"id":"2","name":"B","score":"0"}}]}]}}"""
        val p = SeasonParser.parse(JsonParser.parseString(json).asJsonObject)
        assertEquals(1, p.matches.size)
        assertEquals(true, p.isCurrent)
    }

    @Test
    fun parseSeasonsHandlesArrayAndObject() {
        val json = """{"seasons":{"league":[
            {"id":"10","name":"X","matches":{"season":[{"name":"2023/2024"},{"name":"2024/2025"}]}},
            {"id":"11","name":"Y","matches":{"season":{"name":"2025"}}}]}}"""
        val r = SeasonParser.parseSeasons(JsonParser.parseString(json).asJsonObject)
        assertEquals(listOf("2024/2025", "2023/2024"), r["10"])
        assertEquals(listOf("2025"), r["11"])
        assertEquals("2024-2025", SeasonParser.queryName("2024/2025"))
    }

    @Test
    fun aggregatorCountsAndWeights() {
        val l = league()
        assertEquals(180, l.matches)
        assertEquals(90 * 1.0 + 90 * 0.7, l.weight, 1e-9)
        assertTrue(l.isUsable)
        assertTrue(l.avgGoalsPerTeam > 1.0)
        val small = SeasonAggregator.aggregate("S", "s", listOf("2024" to season().take(20)), 1L)
        assertFalse(small.isUsable)
    }

    @Test
    fun homeAdvantageWithinBoundsAndAwayConsistent() {
        val idx = IndexedHistory(league())
        assertTrue(idx.homeAdvantage in 1.0..1.3)
        assertEquals(0.99, idx.homeAdvantage * idx.awayFactor, 1e-9)
    }

    @Test
    fun strengthRewardsAttack() {
        val idx = IndexedHistory(league())
        val a = idx.strength("A", null)
        val b = idx.strength("B", null)
        assertNotNull(a); assertNotNull(b)
        assertTrue(a!!.first > b!!.first)
        assertNull(idx.strength("Nincs ilyen", null))
    }

    @Test
    fun namesNormalize() {
        assertTrue(HistoryNames.same("Újpest FC", "ujpest fc"))
        assertTrue(HistoryNames.same("Manchester United", "Manchester United FC"))
        assertFalse(HistoryNames.same("Roma", "Lazio"))
    }

    @Test
    fun lookupNeedsBothTeamsInSameLeague() {
        HistoryPriors.set(listOf(league()))
        assertNotNull(HistoryPriors.lookup("A", "B"))
        assertNull(HistoryPriors.lookup("A", "Idegen"))
    }

    @Test
    fun predictorUsesHistoryAndSwitchesOff() {
        val input = PredictionInput(homeTeam = "A", awayTeam = "B")
        val base = MatchPredictor.predict(input)
        assertFalse(base.usedHistory)

        HistoryPriors.set(listOf(league()))
        val with = MatchPredictor.predict(input)
        assertTrue(with.usedHistory)
        assertTrue(with.expectedHomeGoals != base.expectedHomeGoals)
        assertEquals(1.0, with.homeWin + with.draw + with.awayWin, 1e-6)

        val without = MatchPredictor.predict(input.copy(useHistory = false))
        assertFalse(without.usedHistory)
        assertEquals(base.homeWin, without.homeWin, 1e-12)
    }
}
