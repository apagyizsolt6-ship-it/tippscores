package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipRepairTest {
    private val over = listOf(ReadTip("Gólszám: Több, mint 2,5", "Több mint 2,5"))
    private fun leg(h: String, a: String, odd: Double?, top: Int = 0, tips: List<ReadTip> = over) = ReadLeg(h, a, null, null, odd, tips, top, top + 50)
    private fun slip(vararg l: ReadLeg, odd: Double? = null, stake: Int? = null) = ReadSlip(l.toList(), stake, odd, emptyList(), 1, true)

    @Test fun felreolvasottSzam() {
        assertEquals(OddFix(1, 2.85, 2.35), SlipRepair.fixes(listOf(1.72, 2.85, 1.90), 7.68).first())
        assertTrue(SlipRepair.fixes(listOf(1.72, 2.35, 1.90), 7.68).isEmpty())
        // Az eredő szorzó is lehet félreolvasva
        assertTrue(OddFix(-1, 7.88, 7.68) in SlipRepair.fixes(listOf(1.72, 2.35, 1.90), 7.88))
        // Amit egy számjegy nem magyaráz meg, arra nem talál ki semmit
        assertTrue(SlipRepair.fixes(listOf(1.72, 2.35, 1.90), 20.0).isEmpty())
        val s = slip(leg("A csapat", "B csapat", 1.72), leg("C klub", "D klub", 2.85), leg("E egylet", "F egylet", 1.90), odd = 7.68)
        assertEquals(2.35, SlipRepair.apply(s, OddFix(1, 2.85, 2.35)).legs[1].odd!!, 0.0)
    }

    @Test fun ketOlvasat() {
        val a = slip(leg("Sevilla", "Racing Santander", 2.85), leg("Roma", "Fiorentina", 1.90), odd = 4.47, stake = 500)
        val b = slip(leg("Sevilla", "Racing Santander", 2.35), leg("Roma", "Fiorentina", null, tips = emptyList()), odd = 4.47)
        val x = SlipRepair.better(a, b)
        assertEquals(listOf(2.35, 1.90), x.legs.map { it.odd })
        assertEquals(500, x.stake)
        assertFalse(SlipRepair.perfect(a))
        assertTrue(SlipRepair.perfect(x))
    }

    @Test fun tobbKep() {
        val cut = leg("Roma", "Fiorentina", null, 900, emptyList())
        val p1 = slip(leg("Sevilla", "Racing Santander", 2.0, 100), leg("Ajax", "Twente", 1.5, 500), cut)
        val p2 = slip(leg("Roma", "Fiorentina", 2.0, 100), leg("Lens", "Lille", 3.0, 500), odd = 18.0, stake = 700)
        val other = slip(leg("Újpest", "Paks", 2.0), odd = 2.0, stake = 100)
        assertEquals(listOf(listOf(0, 1), listOf(2)), SlipRepair.groups(listOf(p1, p2, other)))
        val j = SlipRepair.join(listOf(p1, p2), listOf(0, 1000))
        assertEquals(listOf("Sevilla", "Ajax", "Roma", "Lens"), j.legs.map { it.home })
        assertEquals(listOf(100, 500, 1100, 1500), j.legs.map { it.top })
        assertEquals(listOf(2.0, 1.5, 2.0, 3.0), j.legs.map { it.odd })
        assertEquals(700 to 18.0, j.stake to j.odd)
        // Két teljes, különböző szelvény nem olvad össze
        assertEquals(2, SlipRepair.groups(listOf(other, slip(leg("Lens", "Lille", 3.0), odd = 3.0, stake = 100))).size)
    }

    @Test fun eloKamera() {
        val live = LiveScan()
        fun frame(second: Double?, name: String = "Roma") = slip(leg("Sevilla", "Racing Santander", 2.0, 10), leg(name, "Fiorentina", second, 90), odd = 3.8, stake = 500)
        assertTrue(live.add(slip(leg("Sevilla", "Racing Santander", 2.0))))
        assertFalse(live.ready)
        live.add(frame(1.98))
        live.add(frame(1.90))
        live.add(slip(leg("Xqwrt", "Zzkpl", 5.0), leg("Sevilla", "Racing Santander", 2.0)))
        assertFalse(live.ready)
        live.add(frame(1.90))
        live.add(frame(null))
        assertTrue(live.ready)
        val s = live.slip()!!
        assertEquals(listOf("Sevilla", "Roma"), s.legs.map { it.home })
        assertEquals(listOf(2.0, 1.9), s.legs.map { it.odd })
        assertEquals(90, s.legs[1].top)
        assertEquals(500, s.stake)
        assertFalse(LiveScan().add(slip()))
    }

    /** Erős árnyék: a papír egyik fele sötétebb, mint a másikon a betű. Tisztítás után a betű mindenhol sötét, a papír világos. */
    @Test fun arnyek() {
        val w = 240
        val h = 120
        fun ink(x: Int, y: Int) = y % 24 in 8..12 && x % 6 < 3
        val g = IntArray(w * h) { i -> val x = i % w; val light = 70 + 170 * x / w; if (ink(x, i / w)) light * 45 / 100 else light }
        val out = PixelFix.flatten(g, w, h)
        val paper = out.indices.filter { !ink(it % w, it / w) }.map { out[it] }
        val text = out.indices.filter { ink(it % w, it / w) }.map { out[it] }
        assertTrue("papír ${paper.minOrNull()}", paper.minOrNull()!! > 170)
        assertTrue("betű ${text.maxOrNull()}", text.maxOrNull()!! < 110)
        val lines = listOf(OcrLine("x", 0, 0, 300, 20, 0.05f), OcrLine("x", 0, 0, 400, 20, 0.06f), OcrLine("x", 0, 0, 10, 20, 0.9f), OcrLine("x", 0, 0, 100, 20, -0.3f))
        assertEquals(0.05f, PixelFix.tilt(lines), 0.011f)
    }
}
