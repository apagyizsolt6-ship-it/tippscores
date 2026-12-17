package com.example.tippscores.domain

import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvMatchTest {

    private val frame = PitchFrame(
        clock = "42:15", homeGoals = 0, awayGoals = 0, phase = PitchPhase.CORNER, homeSide = true, title = "Szöglet",
        homeColor = 0, awayColor = 0, ballX = 0.99f, ballY = 0.99f, clockSeconds = 2535, minute = 42
    )

    @Test
    fun formationsHaveElevenPlaces() {
        for (f in listOf("4-2-3-1", "3-5-2", "4-4-2", null, "hibás", "9-1-1")) {
            val s = TvMatch.shape(f)
            assertEquals(11, s.size)
            assertTrue(s.all { it.first in 0f..62f && it.second in 5f..63f })
        }
        // ismeretlen: 4-3-3
        assertEquals(TvMatch.shape("4-3-3"), TvMatch.shape("9-1-1"))
    }

    @Test
    fun realBallIsUsedAndMissingBallIsMarkedAsEstimate() {
        val real = TvMatch.spot(frame)
        assertFalse(real.estimated)
        assertEquals(103.95f, real.x, 0.01f)
        assertEquals(0.68f, real.y, 0.01f) // az adat y = 1 oldala van közel a kamerához
        val guess = TvMatch.spot(frame.copy(ballX = null, ballY = null, phase = PitchPhase.DANGER, homeSide = false))
        assertTrue(guess.estimated)
        assertTrue(guess.x < 25f)
    }

    @Test
    fun everybodyStaysOnThePitch() {
        val m = TvMatch()
        listOf(0.02f to 0.02f, 0.99f to 0.99f, 0.5f to 0.5f, 0.99f to 0.01f).forEach { (x, y) ->
            m.aim(TvMatch.spot(frame.copy(ballX = x, ballY = y)))
            repeat(150) {
                m.step(0.033f, 50f)
                assertTrue(m.men.all { it.x in -5f..110f && it.y in -2f..71f && it.speed < 9f })
                assertTrue(m.focus in 17f..88f && m.ballZ >= 0f)
            }
            assertEquals(x * 105f, m.ballX, 1.5f)
            assertEquals((1 - y) * 68f, m.ballY, 0.1f)
        }
    }

    @Test
    fun skyFollowsWeatherAndLocalTime() {
        assertEquals(TvSky.RAIN, TvWeather.sky("Light rain", "20:00", 10, 12))
        assertEquals(TvSky.SNOW, TvWeather.sky("Heavy snow showers", "20:00", 10, 12))
        assertEquals(TvSky.DAY, TvWeather.sky("Sunny", "2026-12-17 14:30", 10, 12))
        // 15:30-as kezdés decemberben a második félidőre besötétedik
        assertEquals(TvSky.NIGHT, TvWeather.sky("Clear", "15:30", 60, 12))
        assertEquals(TvSky.DAY, TvWeather.sky("Clear", "17:30", 30, 7))
        assertEquals(TvSky.NIGHT, TvWeather.sky(null, null, 10, 7))
    }

    @Test
    fun weatherLabel() {
        assertEquals("8 °C, eső", TvWeather.label("8 °C", "Moderate rain"))
        assertEquals("8 °C", TvWeather.label("8 °C", "???"))
        assertNull(TvWeather.label(null, null))
    }
}
