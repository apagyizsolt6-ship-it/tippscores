package com.example.tippscores

import com.example.tippscores.data.repository.TippmixBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TippmixBookTest {

    private val book = TippmixBook(
        x12 = listOf(3.85, 3.5, 1.71),
        btts = listOf(1.65, 1.99),
        totals = mapOf("2.5" to listOf(1.9, 1.95), "3.5" to listOf(3.1, 1.3)),
        combos = mapOf(
            "2.5" to mapOf("yes/over" to 1.92, "no/under" to 2.32),
            "3.5" to mapOf("yes/under" to 3.1)
        )
    )

    @Test
    fun x12AndBtts() {
        assertEquals(3.85, book.valueFor("Mérkőzés kimenetele (1X2)", "Hazai")!!, 1e-9)
        assertEquals(1.71, book.valueFor("Mérkőzés kimenetele (1X2)", "Vendég")!!, 1e-9)
        assertEquals(1.99, book.valueFor("Mindkét csapat szerez gólt", "Nem")!!, 1e-9)
        assertNull(book.valueFor("Mérkőzés kimenetele (1X2)", "Valami"))
    }

    @Test
    fun goalLines() {
        assertEquals(1.9, book.valueFor("Gólok száma (2,5)", "Több mint 2,5")!!, 1e-9)
        assertEquals(1.95, book.valueFor("Gólok száma (2,5)", "Kevesebb mint 2,5")!!, 1e-9)
        assertEquals(1.3, book.valueFor("Gólszám 3,5", "Kevesebb mint 3,5")!!, 1e-9)
    }

    @Test
    fun combos() {
        assertEquals(1.92, book.valueFor("Fogadáskészítő", "Igen + Több mint 2,5")!!, 1e-9)
        assertEquals(2.32, book.valueFor("Fogadáskészítő", "Nem + Kevesebb mint 2,5")!!, 1e-9)
        assertEquals(3.1, book.valueFor("Fogadáskészítő", "Igen + Kevesebb mint 3,5")!!, 1e-9)
        assertNull(book.valueFor("Fogadáskészítő", "Nem + Több mint 3,5"))
        assertNull(book.valueFor("Fogadáskészítő", "Hazai"))
    }

    @Test
    fun emptyBook() {
        assertTrue(TippmixBook().isEmpty)
        assertFalse(book.isEmpty)
        assertNull(TippmixBook().valueFor("Gólok száma (2,5)", "Több mint 2,5"))
    }
}
