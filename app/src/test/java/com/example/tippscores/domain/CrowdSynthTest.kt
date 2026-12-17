package com.example.tippscores.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class CrowdSynthTest {

    private val file = listOf("src/main/assets/stadion.bin", "app/src/main/assets/stadion.bin").map { File(it) }.first { it.exists() }
    private val clips = CrowdClips.read(file.readBytes())
    private val s = CrowdSynth(clips)

    private fun loud(seconds: Float): Double {
        val block = ShortArray(2048)
        var sum = 0.0
        var n = 0
        repeat((seconds * CrowdSynth.RATE / 1024).toInt()) {
            s.fill(block)
            block.forEach { sum += (it / 32768.0) * (it / 32768.0) }
            n += block.size
        }
        return sqrt(sum / n)
    }

    @Test
    fun recordingsAreComplete() {
        assertEquals(3, clips.misses.size)
        assertTrue(clips.calm.size > 15 * CrowdSynth.RATE && clips.goal.size > 10 * CrowdSynth.RATE)
        assertTrue(file.length() < 2_000_000)
    }

    @Test
    fun dangerAndGoalStandOut() {
        s.mood = 0.15f
        loud(3f)
        val calm = loud(6f)
        s.mood = 0.85f
        loud(2f)
        val danger = loud(4f)
        s.goal()
        loud(1f)
        val goal = loud(3f)
        assertTrue("$calm $danger $goal", calm > 0.04 && danger > calm * 1.2 && goal > danger * 1.3 && goal < 0.6)
        s.mood = 0.15f
        loud(40f)
        assertTrue(loud(6f) < calm * 1.25)
    }

    @Test
    fun missDuringTheGoalPartyIsIgnored() {
        val other = CrowdSynth(clips)
        val a = ShortArray(2048)
        val b = ShortArray(2048)
        s.goal()
        other.goal()
        repeat(120) { i ->
            if (i == 40) s.miss()
            s.fill(a)
            other.fill(b)
            assertArrayEquals(b, a)
        }
    }

    @Test
    fun loopsHaveNoClickAtTheSeam() {
        for (loop in listOf(clips.calm.left, clips.calm.right, clips.tense.left, clips.tense.right)) {
            var step = 0
            for (i in 1 until loop.size) step = maxOf(step, abs(loop[i] - loop[i - 1]))
            assertTrue(abs(loop[0] - loop[loop.size - 1]) <= step)
        }
    }
}
