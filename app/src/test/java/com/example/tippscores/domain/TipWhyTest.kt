package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TipWhyTest {
    @Test
    fun rovidIndoklas() {
        assertEquals(
            "A szorzó 6%-ot esett: a piac is ebbe az irányba mozog. Az ellenfélnél sok a hiányzó. Figyelj: a tippelt csapatnál több a hiányzó.",
            TipWhy.line(
                listOf(
                    "✓ 14 iroda szorzója alapján", "✓ A szorzó 6%-ot esett: a piac is ebbe az irányba mozog", "✓ Az ellenfélnél sok a hiányzó",
                    "✓ A várt gólszám egyezik a piaccal", "⚠ A tippelt csapatnál több a hiányzó"
                )
            )
        )
        assertEquals("", TipWhy.line(listOf("✓ 14 iroda szorzója alapján")))
        assertEquals("Figyelj: csak 3 iroda: vékony piac.", TipWhy.line(listOf("⚠ Csak 3 iroda: vékony piac")))
    }

    @Test
    fun mennyiKellAzArhoz() {
        assertEquals("55% kell az árhoz, ez 6 ponttal több", TipWhy.gap(0.61, 1.83))
        assertEquals("56% kellene az árhoz, ez 6 ponttal kevesebb", TipWhy.gap(0.50, 1.80))
        assertEquals("Pont ennyi kell az árhoz", TipWhy.gap(0.50, 2.0))
        assertEquals("", TipWhy.gap(0.5, null))
    }
}
