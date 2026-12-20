package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** TippSegéd szelvény, ahol két meccs kétszer szerepel: egyszer fogadáskészítővel, egyszer külön lesszámmal. */
class SameMatchTest {
    private fun l(t: String, x: Int, y: Int) = OcrLine(t, x, y, x + t.length * 13, y + 28)
    private fun slip(dy: Int = 0): ReadSlip {
        val out = ArrayList<OcrLine>()
        var y = 100 + dy
        fun row(a: String, b: String? = null, c: String? = null) {
            out += l(a, 90, y); b?.let { out += l(it, 248, y) }; c?.let { out += l(it, 930, y) }
            y += 46
        }
        row("2026.12.20 20:45"); row("Atalanta – Napoli", c = "2,88"); row("60796", "Gólszám 2,5"); row("002", "Több, mint 2,5"); row("60791", "Mindkét csapat szerez gólt"); row("001", "Igen")
        row("60832", "Szögletszám 8,5"); row("002", "Több, mint 8,5"); row("23611", "Büntetőlap-szám 2,5"); row("002", "Több, mint 2,5")
        row("2026.12.20 21:00"); row("Deportivo A Coruna – Real Madrid", c = "2,90"); row("54761", "Gólszám 2,5"); row("002", "Több, mint 2,5"); row("54799", "Szögletszám 8,5"); row("002", "Több, mint 8,5")
        row("24866", "Büntetőlap-szám 3,5"); row("002", "Több, mint 3,5")
        row("2026.12.20 20:45"); row("Atalanta – Napoli"); row("39236", "Lesszám 3,5"); row("002", "Több, mint 3,5", "1,85")
        row("2026.12.20 21:00"); row("Deportivo A Coruna – Real Madrid"); row("39284", "Lesszám 2,5"); row("002", "Több, mint 2,5", "1,50")
        y += 60
        out += l("Alaptét", 90, y); out += l("5 000 Ft", 877, y)
        return SlipReader.read(out)
    }

    private val odds = listOf(2.88, 2.90, 1.85, 1.50)

    @Test fun negyKulonTetel() {
        val s = slip()
        assertEquals(listOf("Atalanta", "Deportivo A Coruna", "Atalanta", "Deportivo A Coruna"), s.legs.map { it.home })
        assertEquals(odds, s.legs.map { it.odd })
        assertEquals(listOf(4, 3, 1, 1), s.legs.map { it.tips.size })
        assertEquals("Les: Több mint 3,5", s.legs[2].tips.single().part)
        fun keys(x: ReadSlip) = x.legs.map { it.home to it.tips.mapNotNull { t -> t.part } }
        assertFalse(SlipRepair.repeated(keys(s)))
        // Ugyanaz a tipp ugyanarra a meccsre viszont hiba
        assertTrue(SlipRepair.repeated(keys(s.copy(legs = s.legs + s.legs[2]))))
        assertTrue(SlipRepair.repeated(listOf("1" to listOf("Igen", "Hazai"), "1" to listOf("Igen"))))
    }

    @Test fun masodikOlvasasNemKeveriOssze() {
        val s = slip()
        // A harmadik tétel szorzóját csak a másik leolvasás látta: nem az első tételét kapja
        val bad = s.copy(legs = s.legs.mapIndexed { i, x -> if (i == 2) x.copy(odd = null) else x })
        assertEquals(odds, SlipRepair.better(bad, s).legs.map { it.odd })
        assertEquals(odds, SlipRepair.better(s, bad).legs.map { it.odd })
        // Két egymást átfedő képből is négy tétel marad
        val top = s.copy(legs = s.legs.take(3), stake = null)
        val low = s.copy(legs = s.legs.drop(1))
        assertEquals(listOf(listOf(0, 1)), SlipRepair.groups(listOf(top, low)))
        assertEquals(odds, SlipRepair.join(listOf(top, low), listOf(0, 500)).legs.map { it.odd })
    }

    @Test fun eloKamera() {
        val live = LiveScan()
        repeat(20) { live.add(slip(it)) }
        assertEquals(4, live.found)
        assertEquals(odds, live.slip()!!.legs.map { it.odd })
        assertEquals(listOf(4, 3, 1, 1), live.slip()!!.legs.map { it.tips.size })
    }
}
