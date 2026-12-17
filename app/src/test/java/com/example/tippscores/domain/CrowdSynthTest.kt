package com.example.tippscores.domain

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class CrowdSynthTest {

    private fun loud(s: CrowdSynth, seconds: Float): Double {
        val block = ShortArray(1024)
        var sum = 0.0
        var n = 0
        repeat((seconds * CrowdSynth.RATE / 1024).toInt()) {
            s.fill(block)
            block.forEach { v -> sum += (v / 32768.0) * (v / 32768.0); n++ }
        }
        return sqrt(sum / n)
    }

    @Test
    fun goalIsMuchLouderThanTheMurmurAndDiesAway() {
        val s = CrowdSynth()
        s.mood = 0.15f
        loud(s, 3f)
        val calm = loud(s, 3f)
        s.mood = 0.9f
        loud(s, 2f)
        val danger = loud(s, 2f)
        s.mood = 0.15f
        s.goal()
        loud(s, 1f)
        val goal = loud(s, 2f)
        loud(s, 25f)
        val after = loud(s, 3f)
        println("csend=$calm veszely=$danger gol=$goal utana=$after")
        assertTrue(calm in 0.005..0.2)
        assertTrue(danger > calm * 1.5 && goal > calm * 2)
        assertTrue(goal < 0.6)
        assertTrue(after < calm * 1.4)
    }

    @Test
    fun effectsStayInRange() {
        val s = CrowdSynth()
        s.whistle(0.5f)
        s.kick()
        s.miss()
        val v = loud(s, 2f)
        assertTrue(v in 0.005..0.6)
    }
}
