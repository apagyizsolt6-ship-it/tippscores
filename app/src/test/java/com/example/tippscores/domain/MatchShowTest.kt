package com.example.tippscores.domain

import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.PitchEvent
import com.example.tippscores.data.model.PitchEventKind
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchShowTest {

    private fun frame(home: Int, away: Int, events: List<PitchEvent> = emptyList()) = PitchFrame(
        clock = "67:10", homeGoals = home, awayGoals = away, phase = PitchPhase.ATTACK, homeSide = true,
        title = "Támadás", homeColor = 1, awayColor = 2, events = events
    )

    private fun goal(minute: Int, home: Boolean) = PitchEvent("$minute'", minute, PitchEventKind.GOAL, home, "Gól")

    @Test
    fun latestGoalNeedsToKnowWhoScored() {
        assertNull(ShowGoal.latest(frame(0, 0), null))
        assertNull(ShowGoal.latest(frame(2, 1), null))
        assertTrue(ShowGoal.latest(frame(1, 0), null)!!.home)
        val known = ShowGoal.latest(frame(1, 1, listOf(goal(10, true), goal(55, false))), null)!!
        assertFalse(known.home)
        assertEquals(55, known.minute)
        // Az új gól még nincs a listában: az előző perce nem kerülhet rá
        val fresh = ShowGoal.latest(frame(2, 1, listOf(goal(10, true), goal(55, false))), true)!!
        assertTrue(fresh.home)
        assertNull(fresh.minute)
    }

    @Test
    fun scorerOnlyWhenTheListIsComplete() {
        val g = ShowGoal(true, null, 2, 1)
        val old = listOf(
            MatchEvent("10", "A", "Nagy Béla", type = "Gól"), MatchEvent("30", "A", "Kis Pál", type = "Sárga lap"),
            MatchEvent("40", "A", "Kis Pál", type = "Gól", detail = "VAR: törölve"),
            MatchEvent("55", "B", "John Smith", type = "Tizenegyes gól")
        )
        assertNull(ShowGoal.named(g, old).player)
        val all = ShowGoal.named(g, old + MatchEvent("90+2", "A", "Virgil van Dijk", type = "Gól"))
        assertEquals("Virgil van Dijk", all.player)
        assertEquals(90, all.minute)
    }

    @Test
    fun shortNamesAndNumbers() {
        assertEquals("van Dijk", ShowGoal.shortName("Virgil van Dijk"))
        assertEquals("Smith", ShowGoal.shortName("J. Smith"))
        assertEquals("Kovács", ShowGoal.shortName("Kovács A."))
        assertEquals("Neymar", ShowGoal.shortName("Neymar"))
        val names = listOf("John Smith", "Adam Smith", "Virgil van Dijk")
        val numbers = listOf("9", "7", "4")
        assertEquals("4", ShowGoal.number("V. van Dijk", names, numbers))
        assertEquals("9", ShowGoal.number("John Smith", names, numbers))
        assertNull(ShowGoal.number("P. Smith", names, numbers))
    }

    @Test
    fun ballGoesFromTheShotIntoTheNet() {
        val out = FloatArray(3)
        for (spot in listOf(null, 0.1f to 0.8f, 0.95f to 0.2f, 0.5f to 0.5f)) for (home in listOf(true, false)) {
            val s = GoalScene.of(spot, home, ShowGoal(home, 1, 1, 0))
            var last = -1f
            for (i in 0..100) {
                s.ball(i / 100f, out)
                assertTrue(out[0] >= last && out[2] >= 0f)
                last = out[0]
            }
            assertTrue(out[0] > 105f && out[1] in 30.34f..37.66f)
            s.ball(GoalScene.IN, out)
            assertTrue("${out[2]}", out[2] < 2.44f)
            // A kapufák síkján a kapun belül halad át
            assertEquals(7, s.actors(0.5f, 1f).size)
        }
    }

    @Test
    fun paceIsSteadyAndCameraSeesTheBall() {
        var last = -1f
        for (i in 0..200) {
            val k = GoalScene.pace(i / 200f)
            assertTrue(k >= last && k - last < 0.02f || last < 0f)
            last = k
        }
        val eye = FloatArray(3)
        val target = FloatArray(3)
        val ball = FloatArray(3)
        val cam = FreeCamera(195f, 262f)
        for (spot in listOf(null, 0.9f to 0.8f, 0.93f to 0.25f, 0.75f to 0.5f)) for (side in listOf(true, false)) for (i in 0..100) {
            val k = i / 100f
            val s = GoalScene.of(spot, true, ShowGoal(true, 1, 1, 0))
            val zoom = s.camera(k, side, eye, target)
            cam.look(eye, target, zoom)
            s.ball(k, ball)
            assertTrue("$spot $side $k", cam.at(ball[0], ball[1], ball[2]))
            assertTrue("$spot $side $k x=${cam.x} y=${cam.y}", cam.x in 10f..380f && cam.y in 60f..500f)
        }
    }

    @Test
    fun introSkipsTeamsWithoutLineups() {
        assertEquals(IntroScene.READY, IntroScene.TITLE.next(false))
        assertEquals(IntroScene.HOME, IntroScene.TITLE.next(true))
        assertNull(IntroScene.READY.next(true))
    }
}
