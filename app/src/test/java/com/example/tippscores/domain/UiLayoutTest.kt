package com.example.tippscores.domain

import com.example.tippscores.data.local.UiLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiLayoutTest {
    @Test
    fun keysAreUnique() {
        val keys = UiLayout.groups.flatMap { g -> g.items.map { it.key } }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun presetsUseKnownKeys() {
        val keys = UiLayout.groups.flatMap { g -> g.items.map { it.key } }.toSet()
        UiLayout.presets.forEach { (_, hidden) -> assertTrue(keys.containsAll(hidden)) }
    }

    @Test
    fun defaultPresetShowsEverything() {
        assertTrue(UiLayout.presets.first().second.isEmpty())
    }
}
