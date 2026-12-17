package com.example.tippscores.domain

import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import com.example.tippscores.data.model.PitchStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PitchHeatTest {

    private fun s(min: Int, h: Int, a: Int, shots: Int = 0) = PitchHeat.Sample(min * 60, h, a, shots)

    private val frame = PitchFrame(
        clock = "42:15", homeGoals = 0, awayGoals = 0, phase = PitchPhase.THROW_IN, homeSide = false, title = "Bedobás",
        homeColor = 0, awayColor = 0, stats = listOf(PitchStat("Lövés", 3, 2), PitchStat("Veszélyes", 35, 12)),
        clockSeconds = 42 * 60 + 15, minute = 42
    )

    @Test
    fun heatUsesTheLastTenMinutes() {
        var list = emptyList<PitchHeat.Sample>()
        // 50. percig csendes, utána percenként két hazai támadás
        for (m in 40..50) list = PitchHeat.add(list, s(m, 10, 10))
        val quiet = PitchHeat.heat(list, false)!!
        assertEquals(1, quiet.level)
        for (m in 51..61) list = PitchHeat.add(list, s(m, 10 + 2 * (m - 50), 10))
        val hot = PitchHeat.heat(list, false)!!
        assertTrue(hot.level >= 4)
        assertEquals(0, hot.away)
        assertTrue(hot.minutes in 10..11)
        assertEquals(0, PitchHeat.heat(list, true)!!.level)
    }

    @Test
    fun firstLookFallsBackToTheMatchAverage() {
        val h = PitchHeat.heat(listOf(s(46, 32, 27, 4)), false)!!
        assertEquals(3, h.level)
        assertEquals(0, h.minutes)
        assertEquals(
            "A meccsen eddig: Persib 35, Johor 12 veszélyes támadás.", PitchHeat.insight(h, frame, "Persib", "Johor")
        )
        assertEquals(
            "Utolsó 10 perc: Persib 9, Johor 2 veszélyes támadás.",
            PitchHeat.insight(PitchHeat.Heat(4, 2f, 10, 9, 2), frame, "Persib", "Johor")
        )
    }

    @Test
    fun timeNeverGoesBackAtTheSecondHalf() {
        val extra = PitchHeat.sample(frame.copy(clockSeconds = 48 * 60, minute = 45), null)!!
        assertEquals(45 * 60 + 59, extra.second)
        val second = PitchHeat.sample(frame.copy(clockSeconds = 45 * 60 + 10, minute = 46), extra)!!
        assertEquals(45 * 60 + 59, second.second)
        assertNull(PitchHeat.sample(frame.copy(stats = emptyList()), null))
    }

    @Test
    fun orderIsHotFirstAndStable() {
        fun h(level: Int, rate: Float) = PitchHeat.Heat(level, rate, 10, 0, 0)
        val heats = mapOf("a" to h(3, 1.5f), "b" to h(0, 3f), "c" to h(3, 1.6f), "d" to h(4, 2.2f))
        assertEquals(listOf("d", "a", "c", "b", "x"), PitchHeat.order(listOf("a", "x", "b", "c", "d"), heats))
        // csak 7%-kal forróbb: nem veszi át az első helyet
        assertEquals(listOf("a", "c"), PitchHeat.order(listOf("a", "c"), heats))
    }

    @Test
    fun cornerForecast() {
        val corners = LivePitch.countOf(BetMarkets.CORNER, 'T')!!
        val f = PitchHeat.forecast(8, corners, 67, over = 10)!!
        assertEquals("9–12", f.range)
        assertEquals("jó úton", f.verdict)
        assertEquals("nehéz", PitchHeat.forecast(4, corners, 80, over = 10)!!.verdict)
        assertEquals("jó úton", PitchHeat.forecast(4, corners, 80, atMost = 9)!!.verdict)
        assertNull(PitchHeat.forecast(8, corners, 100, over = 10))
        assertNull(PitchHeat.forecast(8, corners, null))
    }

    @Test
    fun onlyCountableOpenTipsGetAForecast() {
        val rec = MatchStatRecord(
            matchId = "x", homeId = "", homeName = "", awayId = "", awayName = "", homeCorners = 5, awayCorners = 3,
            homeYellow = 1, awayYellow = 0, homeRed = 0, awayRed = 0
        )
        fun f(p: String) = PitchHeat.forecast(LivePitch.part(p, 1, 0, rec, "A", "B"), 60)
        assertTrue(f("Szöglet: Több mint 9,5") != null)
        assertTrue(f("Hazai szöglet: Több mint 6,5") != null)
        assertTrue(f("Több mint 2,5") != null)
        assertNull(f("Szöglet: Több mint 5,5")) // már bejött
        assertNull(f("Igen"))
        assertNull(f("Hazai"))
    }

    @Test
    fun cancelledGoalIsReported() {
        assertNull(LivePitch.news(-1, 1, -1, 3))
        assertEquals("Gól!", LivePitch.news(0, 1, 3, 4))
        assertEquals("Gól visszavonva", LivePitch.news(1, 0, 10, 10))
        assertEquals("Szöglet", LivePitch.news(1, 1, 3, 4))
        assertNull(LivePitch.news(1, 1, 4, 4))
    }

    @Test
    fun deepBlueIsLighterOnTheDarkStage() {
        val c = LivePitch.onCard(0xFF0046A8.toInt(), true)
        assertTrue(((c shr 16) and 255) > 60 && ((c shr 8) and 255) > 110)
        assertEquals(0xFFFF8000.toInt(), LivePitch.onCard(0xFFFF8000.toInt(), true))
    }

    @Test
    fun standRows() {
        val c = PitchHeat.stand(
            listOf(LivePitch.Bar(0, 3, 1f, true), LivePitch.Bar(3, 6, -0.05f, false), LivePitch.Bar(6, 9, 0f, false)), 9
        )
        assertEquals(listOf(9, -1, 0), c.map { it.rows })
        assertTrue(c[0].average)
    }

    @Test
    fun captionAndProjection() {
        assertEquals("Johor: bedobás", PitchHeat.caption(frame, "Persib", "Johor"))
        assertEquals("Szünet", PitchHeat.caption(frame.copy(homeSide = null, title = "Szünet"), "P", "J"))
        assertEquals(0.5f, PitchHeat.project(0.5f, 0.3f).first, 1e-4f)
        assertEquals(0.94f, PitchHeat.project(0f, 1f).second, 1e-4f)
        assertTrue(PitchHeat.project(0f, 0f).first > PitchHeat.project(0f, 1f).first)
        assertEquals(0f, PitchHeat.danger(frame), 0f)
    }
}
