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

    @Test
    fun fibAndSlipGroups_areOrderable() {
        val fib = UiLayout.groups.first { it.scope == "fib" }
        assertTrue(UiLayout.FIB_SERIES in fib.fixed)
        assertEquals(fib.items.map { it.key }, UiLayout.ordered("fib"))
        val slip = UiLayout.groups.first { it.scope == "slip" }
        assertTrue(slip.items.any { it.key == UiLayout.SLIP_BANKROLL })
        assertTrue(slip.items.any { it.key == "slip:📐 Piac-mérleg" })
        assertEquals(slip.items.map { it.key }, UiLayout.ordered("slip"))
    }

    @Test
    fun listLiveSlipMain_groupsAreOrderable() {
        assertEquals(6, UiLayout.groups.first { it.scope == "list" }.items.size)
        assertEquals(4, UiLayout.groups.first { it.scope == "live" }.items.size)
        val main = UiLayout.groups.first { it.scope == "slipMain" }
        assertEquals(listOf(UiLayout.SLIP_SAVED, UiLayout.SLIP_OPEN, UiLayout.SLIP_TODAY), main.items.map { it.key })
        assertEquals(main.items.map { it.key }, UiLayout.ordered("slipMain"))
    }

    @Test
    fun groupsForTab_findsTheRightGroups() {
        assertTrue(UiLayout.groupsForTab("LIST").any { it.scope == "list" })
        assertTrue(UiLayout.groupsForTab("LIVE").any { it.scope == "live" })
        assertTrue(UiLayout.groupsForTab("FIB").any { it.scope == "fib" })
        assertTrue(UiLayout.groupsForTab("SLIP").any { it.scope == "slip" })
        assertTrue(UiLayout.groupsForTab("STATS").any { it.scope == "stats" })
    }

    @Test
    fun cardHome_groupsAreOrderable() {
        assertTrue(UiLayout.groupsForTab("CARD").any { it.scope == "card" })
        assertEquals(listOf(UiLayout.CARD_TABS, UiLayout.CARD_FILTERS), UiLayout.ordered("card"))
        assertTrue(UiLayout.groupsForTab("LIST").none { it.scope == "card" })
    }
}
