package com.example.tippscores.domain

import com.example.tippscores.data.model.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SplashPlanTest {
    private fun match(id: String, live: Boolean) = Match(
        id = id, leagueName = "L", leagueCountry = "", presetOrder = -1, homeTeam = "A", homeTeamLogo = "", awayTeam = "B", awayTeamLogo = "",
        homeScore = null, awayScore = null, status = "20:30", isLive = live, tipPrediction = null, tipConfidence = null, isFavorite = false
    )

    @Test
    fun aMaiNapSora() {
        val day = listOf(match("1", true), match("2", false), match("3", false))
        assertNull(SplashPlan.today(emptyList(), setOf("1")))
        assertEquals(3, SplashPlan.today(day, emptySet())!!.count)
        assertEquals("1 most is megy, 2 a szelvényeden", SplashPlan.today(day, setOf("2", "3", "99"))!!.note)
        assertEquals("1 most is megy", SplashPlan.today(day, emptySet())!!.note)
        assertEquals("", SplashPlan.today(day.drop(1), emptySet())!!.note)
    }
}
