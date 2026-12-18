package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveComfortTest {

    @Test
    fun automaticSaverFollowsTheBattery() {
        val auto = LiveComfort.Saver.AUTO
        assertFalse(LiveComfort.saving(auto, powerSave = false, level = 80, charging = false))
        assertTrue(LiveComfort.saving(auto, powerSave = false, level = 15, charging = false))
        assertFalse(LiveComfort.saving(auto, powerSave = false, level = 15, charging = true))
        assertTrue(LiveComfort.saving(auto, powerSave = true, level = 80, charging = false))
        // Ismeretlen töltöttségnél nem kapcsol be magától
        assertFalse(LiveComfort.saving(auto, powerSave = false, level = 0, charging = false))
        assertFalse(LiveComfort.saving(LiveComfort.Saver.OFF, powerSave = true, level = 5, charging = false))
        assertTrue(LiveComfort.saving(LiveComfort.Saver.ON, powerSave = false, level = 100, charging = true))
    }

    @Test
    fun saverDrawsAndAsksLess() {
        val normal = 15_000_000L
        assertEquals(normal, LiveComfort.frameGap(normal, saving = false, still = true))
        assertTrue(LiveComfort.frameGap(normal, saving = true, still = false) > normal)
        assertTrue(LiveComfort.frameGap(normal, true, true) > LiveComfort.frameGap(normal, true, false))
        assertTrue(LiveComfort.pollMs(true) > LiveComfort.pollMs(false))
    }

    @Test
    fun sameGoalBuzzesOnce() {
        val once = LiveComfort.Once(keep = 2)
        assertTrue(once.first("a 1:0"))
        assertFalse(once.first("a 1:0"))
        assertTrue(once.first("a 2:0"))
        assertTrue(once.first("b 0:1"))
    }
}
