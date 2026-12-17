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
            // az új adat helyére legkésőbb 2,2 mp alatt odaér, és pontrúgásnál ott is marad
            repeat(75) { m.step(0.033f, 50f) }
            assertEquals(x * 105f, m.ballX, 1.5f)
            assertEquals((1 - y) * 68f, m.ballY, 1.5f)
            repeat(400) {
                m.step(0.033f, 50f)
                assertTrue(m.men.all { it.x in -5f..110f && it.y in -5f..73f && it.speed < 11f })
                assertTrue(m.focus in 17f..88f && m.ballZ >= 0f)
                assertTrue(m.ballX in -2f..107f && m.ballY in -2f..70f)
            }
        }
    }

    @Test
    fun playGoesOnBetweenTwoUpdatesNearTheRealPlace() {
        val m = TvMatch()
        m.aim(TvMatch.spot(frame.copy(ballX = 0.5f, ballY = 0.5f, phase = PitchPhase.POSSESSION)))
        var way = 0f
        repeat(450) { // 15 mp
            val x = m.ballX
            val y = m.ballY
            m.step(0.033f, 50f)
            way += kotlin.math.hypot(m.ballX - x, m.ballY - y)
            assertTrue(kotlin.math.hypot(m.ballX - 52.5f, m.ballY - 34f) < 32f)
        }
        assertTrue("megtett út: $way", way > 60f)
    }

    @Test
    fun keeperDivesOnlyForAShot() {
        val m = TvMatch()
        m.aim(TvMatch.spot(frame.copy(phase = PitchPhase.SHOT, title = "Lövés kapu mellé", ballX = 0.85f, ballY = 0.5f)))
        var dived = false
        var tackles = 0
        repeat(90) { m.step(0.033f, 50f); if (m.men.any { it.keeper && !it.home && it.dive > 0f }) dived = true }
        assertTrue(dived)
        m.aim(TvMatch.spot(frame.copy(phase = PitchPhase.POSSESSION, ballX = 0.4f, ballY = 0.5f)))
        repeat(60) { m.step(0.033f, 50f) }
        repeat(900) {
            m.step(0.033f, 50f)
            assertTrue(m.men.none { it.dive > 0f })
            if (m.men.any { it.slide > 0.9f }) tackles++
        }
        assertTrue(tackles > 0)
    }

    @Test
    fun goalOnlyComesFromData() {
        val m = TvMatch()
        m.aim(TvMatch.spot(frame.copy(phase = PitchPhase.SHOT, ballX = 0.9f, ballY = 0.5f)))
        repeat(400) { m.step(0.033f, 50f); assertTrue((m.ballX < 105f || kotlin.math.abs(m.ballY - 34f) > 3.66f) && m.men.none { it.cheer }) }
        m.aim(TvMatch.spot(frame.copy(phase = PitchPhase.GOAL)))
        repeat(200) { m.step(0.033f, 50f) }
        assertTrue(m.ballX > 105f)
        assertEquals(10, m.men.count { it.cheer && it.home })
    }

    @Test
    fun skyFollowsWeatherAndLocalTime() {
        assertEquals(TvSky.RAIN, TvWeather.sky("Light rain", "20:00", 10, 12))
        assertEquals(TvSky.SNOW, TvWeather.sky("Heavy snow showers", "20:00", 10, 12))
        assertEquals(TvSky.FOG, TvWeather.sky("Mist", "14:00", 10, 12))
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
