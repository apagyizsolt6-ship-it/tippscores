package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingFindTest {
    @Test
    fun ekezetNelkulIsTalal() {
        assertTrue(SettingFind.matches("ertesites gol", "Értesítés gólnál"))
        assertTrue(SettingFind.matches("BETŰ", "Betűméret"))
        assertFalse(SettingFind.matches("gol lap", "Értesítés gólnál"))
        assertFalse(SettingFind.matches("  ", "bármi"))
    }

    @Test
    fun allapot() {
        assertTrue(SettingFind.problems(true, true, true, true).isEmpty())
        // Kikapcsolt gólértesítésnél az engedély nem hiba
        assertTrue(SettingFind.problems(true, false, false, false).isEmpty())
        assertEquals(1, SettingFind.problems(true, true, false, false).size)
        assertEquals(2, SettingFind.problems(false, true, true, false).size)
    }

    @Test
    fun cimJelNelkul() {
        assertEquals("Alsó sáv", SettingFind.title("🔻 Alsó sáv"))
        assertEquals("Áttekintő fül", SettingFind.title("📊 Áttekintő fül"))
    }
}
