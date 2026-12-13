package com.example.tippscores

import com.example.tippscores.data.local.TabOrder
import com.example.tippscores.data.local.UiLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabOrderTest {

    @Test
    fun unsavedScope_keepsDefaultOrder() {
        val d = listOf("a", "b", "c")
        assertEquals(d, TabOrder.order("teszt-nincs-mentve", d))
    }

    @Test
    fun statsGroup_isOrderableAndComplete() {
        val g = UiLayout.groups.first { it.scope == "stats" }
        assertEquals(UiLayout.STATS_TITLES.size, g.items.size)
        assertTrue(g.items.all { it.key.startsWith("stats:") })
        assertEquals(g.items.map { it.key }, UiLayout.ordered("stats"))
    }

    @Test
    fun navGroup_keepsMatchListFixed() {
        val g = UiLayout.groups.first { it.scope == "nav" }
        assertTrue(UiLayout.NAV_ALL in g.fixed)
        assertEquals(UiLayout.NAV_ALL, UiLayout.ordered("nav").first())
    }
}
