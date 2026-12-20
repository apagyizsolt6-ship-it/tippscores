package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketCatalogTest {
    private fun entry(n: String) = MarketCatalog.ALL.single { it.name == n }

    /** Minden választható piacból, minden kimenetellel, félidővel és csapattal értelmes tipp lesz. */
    @Test fun mindenPiacErtelmes() {
        MarketCatalog.ALL.forEach { e ->
            val outcomes = when (val i = e.input) {
                is MarketInput.Pick -> i.options
                is MarketInput.Line -> listOf("Több, mint ", "Kevesebb, mint ").flatMap { w -> (if (i.quarter) listOf(0.5, 1.0, 1.75, 2.25) else listOf(0.5, i.start, i.start + 3)).map { w + MarketCatalog.number(it) } }
                is MarketInput.Handicap -> (if (i.quarter) listOf("Hazai", "Vendég") else listOf("Hazai", "Vendég", "Döntetlen - (Hazai")).flatMap { s ->
                    (if (i.quarter) listOf(-1.25, -0.5, 0.0, 0.25, 1.0) else listOf(-2.0, -1.0, 1.0)).map { v -> if (s.startsWith("D")) "$s ${MarketCatalog.signed(v)})" else "$s (${MarketCatalog.signed(v)})" }
                }
                is MarketInput.Range -> listOf("2", "1-3", "0-1", "4+")
                is MarketInput.Score -> listOf("0:0", "3:1")
                is MarketInput.Minutes -> listOf("Igen", "Nem")
                is MarketInput.Player -> listOf(if (i.line) "Kai Havertz: Több, mint 1,5" else "Kai Havertz")
            }
            for (o in outcomes) for (h in if (e.half) listOf(null, 1, 2) else listOf(null)) for (t in if (e.team) listOf(null, "Hazai", "Vendég") else listOf(null)) {
                val p = MarketCatalog.parts(e, o, t, h, "Kai Havertz", "0:00-14:59")
                assertNotNull("${e.name}: $o, $h, $t", p)
                val hand = p!!.any { MoreMarkets.byHand(it) }
                assertEquals("${e.name}: $p", e.note.contains("te zárod le"), hand)
                if (h != null) assertTrue("${e.name}: $p", p.all { it.startsWith("$h. félidő: ") })
            }
        }
    }

    @Test fun tippek() {
        assertEquals(listOf("Hazai szabálytalanság: Több mint 9,5"), MarketCatalog.parts(entry("Szabálytalanságok száma"), "Több, mint 9,5", "Hazai"))
        assertEquals(listOf("2. félidő: Vendég -0,25"), MarketCatalog.parts(entry("Ázsiai hendikep"), "Vendég (-0,25)", null, 2))
        assertEquals(listOf("1-15. perc: Több mint 0,5"), MarketCatalog.parts(entry("Lesz gól az adott percekben"), "Igen", minutes = "0:00-14:59"))
        assertNull(MarketCatalog.parts(entry("Gólszerző"), "", player = ""))
    }

    @Test fun kereses() {
        assertEquals("Szabálytalanságok száma", MarketCatalog.find("szabály").first().name)
        assertEquals("Hendikep", MarketCatalog.find("hendi").first().name)
        assertEquals("Félidő/végeredmény", MarketCatalog.find("félidő").first().name)
        assertTrue(MarketCatalog.find("szöglet hendi").any { it.name == "Szöglet hendikep" })
        assertEquals("Szabálytalanságok száma", MarketCatalog.find("szabájtalan").first().name)
        assertTrue(MarketCatalog.find("xyzxyz").isEmpty())
        assertEquals("Szabálytalanságok száma", MarketCatalog.find("", "Szabalyt nsagok szama 22,5: Több, mint 22,5").first().name)
        assertEquals(MarketCatalog.ALL.size, MarketCatalog.find("").size)
    }

    @Test fun jelentes() {
        assertEquals("Több, mint 22,5", ScanReport.clean("Több, mint 22,5"))
        assertEquals("14357 1X2 + Gólszám 1,5", ScanReport.clean("14357 1X2 + Gólszám 1,5"))
        assertEquals("2026.05.03. 20:45", ScanReport.clean("2026.05.03. 20:45"))
        assertEquals("0.000,- Ft", ScanReport.clean("2.000,- Ft"))
        assertEquals("Szelvény száma: 0000000", ScanReport.clean("Szelvény száma: 4604311"))
        assertEquals("000 000 000", ScanReport.clean("298 742 416"))
        val s = ReadSlip(listOf(ReadLeg("Roma", "Lazio", null, null, 1.5, listOf(ReadTip("Valami: Igen", null)), 0, 9)), 2000, 1.5, emptyList(), 1, true)
        val r = ScanReport.build("1.0.5", "Piac", listOf(OcrLine("Tét összesen 2000", 1, 2, 3, 4, 0.02f)), s, emptyList())
        assertTrue(r.contains("Valami: Igen => nem értette") && r.contains("1,2,3,4,20|Tét összesen 0000"))
        assertFalse(r.contains("2000"))
    }
}
