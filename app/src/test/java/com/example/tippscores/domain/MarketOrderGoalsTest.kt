package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MarketOrderGoalsTest {
    @Test
    fun mainGoalLineSitsBetweenOtherLines() {
        val titles = listOf("Gólszám 3,5", "Gólok száma (2,5)", "Gólszám 1,5", "Gólszám 0,5", "Mindkét csapat szerez gólt")
        val sorted = com.example.tippscores.ui.components.MarketOrderTestAccess.sort(titles)
        assertEquals(
            listOf("Gólszám 0,5", "Gólszám 1,5", "Gólok száma (2,5)", "Gólszám 3,5", "Mindkét csapat szerez gólt"),
            sorted
        )
    }
}
