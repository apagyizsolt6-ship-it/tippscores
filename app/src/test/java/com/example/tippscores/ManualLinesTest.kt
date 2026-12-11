package com.example.tippscores

import com.example.tippscores.data.repository.TippmixBook
import com.example.tippscores.domain.BetMarkets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ManualLinesTest {

    @Test
    fun highGoalLinesAreSettled() {
        assertEquals(true, BetMarkets.evaluate("Gólszám 6,5", "Több mint 6,5", 4, 3))
        assertEquals(false, BetMarkets.evaluate("Gólszám 6,5", "Több mint 6,5", 3, 3))
        assertEquals(true, BetMarkets.evaluate("Gólszám 5,5", "Kevesebb mint 5,5", 2, 2))
        assertEquals(true, BetMarkets.evaluate("Gólszám 0,5", "Több mint 0,5", 1, 0))
    }

    @Test
    fun cornerMarketNeedsStats() {
        assertNull(BetMarkets.evaluate(BetMarkets.CORNER_MARKET, "Több mint 9,5", 1, 0, null))
    }

    @Test
    fun tippmixTotalsLookupForAnyGoalLine() {
        val book = TippmixBook(totals = mapOf("4.5" to listOf(3.1, 1.3)))
        assertEquals(3.1, book.valueFor("Gólszám 4,5", "Több mint 4,5")!!, 1e-9)
        assertEquals(1.3, book.valueFor("Gólszám 4,5", "Kevesebb mint 4,5")!!, 1e-9)
        assertNull(book.valueFor("Gólszám 6,5", "Több mint 6,5"))
    }
}
