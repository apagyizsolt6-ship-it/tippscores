package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipReaderTest {
    /** Két valódi szelvénykép felismert szövege, a felismerő betűhibáival együtt. */
    private fun file(name: String) = javaClass.classLoader!!.getResource(name)!!.readText().lines().filter { it.contains('|') }.map { l ->
        val (x, y, r, b) = l.substringBefore('|').split(",").map { it.toInt() }
        OcrLine(l.substringAfter('|'), x, y, r, b)
    }

    private fun lines(vararg s: String) = s.mapIndexed { i, t -> OcrLine(t, 0, i * 30, 400, i * 30 + 20) }
    private fun part(m: String, o: String) = SlipReader.tip(m, o, "Brentford", "Newcastle").part

    @Test
    fun papirszelveny() {
        val s = SlipReader.read(file("szelveny_tippseged.txt"))
        assertEquals(listOf("Brentford - Newcastle", "Sevilla - R. Santander", "Augsburg - Paderborn", "Elversberg - Hamburg"), s.legs.map { it.home + " - " + it.away })
        assertEquals(listOf(3.10, 2.35, 3.54, 3.39), s.legs.map { it.odd })
        assertEquals(listOf(810, 840, 930, 930), s.legs.map { it.minute })
        assertTrue(s.legs.all { it.day == "2026-12-19" })
        assertEquals(listOf("Igen", "Több mint 2,5", "Szöglet: Több mint 8,5", "Lap: Több mint 3,5"), s.legs[0].tips.map { it.part })
        assertEquals(listOf("Igen", "Több mint 2,5", "Lap: Több mint 4,5"), s.legs[1].tips.map { it.part })
        assertEquals("Szöglet: Több mint 9,5", s.legs[3].tips[2].part)
        assertEquals(15, s.legs.sumOf { it.tips.size })
        assertEquals(1000, s.stake)
        assertEquals(87.42, s.odd!!, 0.001)
        assertEquals(1, s.bets)
        assertFalse(s.pro)
        assertTrue(SlipReader.oddsAgree(s.legs.mapNotNull { it.odd }, s.odd!!))
        assertFalse(SlipReader.oddsAgree(listOf(3.10, 2.85, 3.54, 3.39), 87.42))
    }

    @Test
    fun tippmixPro() {
        val s = SlipReader.read(file("szelveny_pro.txt"))
        assertTrue(s.pro)
        assertEquals(listOf("Ujpest - FTC", "Nyiregyhaza - Vasas", "DVSC - Paks"), s.legs.map { it.home + " - " + it.away })
        assertEquals(listOf("Hazai", "Vendég", "Vendég"), s.legs.map { it.tips.single().part })
        assertEquals(listOf(5.50, 2.80, 3.75), s.legs.map { it.odd })
        assertEquals(57.74, s.odd!!, 0.001)
        assertTrue(SlipReader.oddsAgree(s.legs.mapNotNull { it.odd }, s.odd!!))
        assertNull(s.stake)
    }

    @Test
    fun tippmixProTisztan() {
        val s = SlipReader.read(lines(
            "SZELVÉNY 3 NAPLÓ", "Egyes Kötés Kombináció", "Több mint 2,5 1,85 ✓", "× Gólszám 2,5 - Rendes játékidő", "Újpest - FTC", "Korai kifizetés", "Döntetlen 3,40",
            "1X2 - Rendes játékidő", "DVSC - Paks", "X 3,10", "1X2 - Rendes játékidő", "MTK - Vasas", "Tét összesen 1000", "(3 Fogadás)", "Odds összesen 19,50", "FOGADOK 3 000"
        ))
        assertEquals(listOf("Több mint 2,5", "Döntetlen", "Döntetlen"), s.legs.map { it.tips.single().part })
        assertEquals(3000, s.stake)
        assertEquals(3, s.bets)
        assertEquals(listOf(listOf(1), listOf(2)), SlipReader.sizesFor(3, 3))
    }

    @Test
    fun tippmixProFogadaskeszito() {
        val s = SlipReader.read(file("szelveny_pro_keszito.txt"))
        val l = s.legs.single()
        assertEquals("Ujpest" to "FTC", l.home to l.away)
        assertEquals(3.12, l.odd!!, 0.001)
        assertEquals(listOf("Több mint 2,5", "Igen", "Szöglet: Több mint 9,5"), l.tips.map { it.part })
        // Két mix és egy sima tipp egy szelvényen, a szöveghez tapadt pipával és ×-szel
        val v = SlipReader.read(lines(
            "Fogadáskészítő 3,12", "Újpest - FTC", "✓ • Több, mint 2,5 ×", "Gólszám 2,5 - Rendes játékidő", "4 Igen X", "Mindkét csapat szerez gólt - Rendes játékidő", "Vasas 2,80 ✓",
            "1X2 - Rendes játékidő", "Nyíregyháza - Vasas", "Korai kifizetés", "Fogadáskészítő 4,50", "DVSC - Paks", "☑ Paks ×", "1X2 - Rendes játékidő", "Több, mint 4,5", "Büntetőlap-szám 4,5 -", "Rendes játékidő",
            "Isak", "Gólszerző - Rendes játékidő", "Tét összesen 1000", "(1 Fogadás)", "Odds összesen 39,31", "FOGADOK 1000", "MAX. NYEREMÉNY 39 312"
        ))
        assertEquals(listOf(listOf("Több mint 2,5", "Igen"), listOf("Vendég"), listOf("Vendég", "Lap: Több mint 4,5", "Gólszerző: Isak")), v.legs.map { x -> x.tips.map { it.part } })
        assertEquals(listOf("Újpest", "Nyíregyháza", "DVSC"), v.legs.map { it.home })
        assertEquals(1000, v.stake)
    }

    @Test
    fun ferdenFotozottPapir() {
        // A sorok a fotón látott helyükön: fent jobbra lefelé, lent jobbra felfelé dőlnek
        val s = SlipReader.read(javaClass.classLoader!!.getResource("szelveny_papir_foto.txt")!!.readText().lines().filter { it.contains('|') }.map { l ->
            val (x, y, r, b, t) = l.substringBefore('|').split(" ").map { it.toInt() }
            OcrLine(l.substringAfter('|'), x, minOf(y, b) - t / 2, r, maxOf(y, b) + t / 2, (b - y) / (r - x).toFloat(), t)
        })
        assertEquals(listOf("Lyon - Rennes", "AZ Alkmaar - Twente", "Inter - Parma", "Espanyol - Real Madrid"), s.legs.map { it.home + " - " + it.away })
        assertEquals(listOf(1.73, 1.38, 1.34, 1.54), s.legs.map { it.odd })
        assertEquals(listOf(listOf("Igen", "Több mint 2,5"), listOf("Igen"), listOf("Hazai", "Több mint 1,5"), listOf("Igen")), s.legs.map { l -> l.tips.map { it.part } })
        assertEquals(listOf(1245, 1005, 1245, 1260), s.legs.map { it.minute })
        assertTrue(s.legs.all { it.day == "2026-05-03" })
        assertEquals(2000, s.stake)
        assertEquals(1, s.bets)
        assertEquals(4.93, s.odd!!, 0.001)
        assertEquals("2026-05-03" to 753, s.sent)
        assertTrue(SlipReader.oddsAgree(s.legs.mapNotNull { it.odd }, s.odd!!))
    }

    @Test
    fun tobbKotojel() {
        val s = SlipReader.read(lines("2026.05.03. 20:45", "Saint-Etienne-Paris SG", "23139 Gólszám", "2,5", "002 Több, mint 2,5 1,90", "Alaptét 1.000,- Ft"))
        val l = s.legs.single()
        assertEquals("Több mint 2,5", l.tips.single().part)
        assertEquals(1.90, l.odd!!, 0.001)
        val f = SlipReader.find(l, listOf(SlipReader.Candidate("jo", listOf("Saint-Étienne"), listOf("Paris Saint Germain"), 1245), SlipReader.Candidate("rossz", listOf("Etienne"), listOf("Nice"), 1245)))
        assertEquals("jo", f.item)
    }

    @Test
    fun piacok() {
        assertEquals("Nem", part("Mindkét csapat szerez gólt", "Nem"))
        assertEquals("Vendég", part("1X2 - Rendes játékidő", "Newcastle"))
        assertEquals("1. félidő: Kevesebb mint 1,5", part("1. félidő - Gólszám 1,5", "Kevesebb, mint 1,5"))
        assertEquals("Hazai gól: Több mint 1,5", part("Hazai csapat - Gólszám 1,5", "Több, mint 1,5"))
        assertEquals(BetMarkets.DC_AWAY, part("Kétesélyes", "Döntetlen vagy Newcastle"))
        assertEquals(BetMarkets.DC_HOME, part("Kétesély", "1X"))
        assertEquals("Pontos eredmény: 2:1", part("Pontos végeredmény", "2-1"))
        assertEquals("Félidő/végeredmény: Hazai/Döntetlen", part("Félidő/végeredmény", "H/D"))
        assertEquals("Gólszám: 2-3 gól", part("Gólszám", "2-3 gól"))
        // Amit nem tud biztosan: eltérő vonal a piacban és a kimenetelben, hendikep, ismeretlen piac
        assertNull(part("Szögletszám 8,5", "Több, mint 9,5"))
        assertNull(part("Hendikep 0:1", "Hazai"))
        assertNull(part("1. félidő - Szögletszám 4,5", "Több, mint 4,5"))
        assertNull(part("Első gólszerző", "Isak"))
        assertNull(part("Mindkét csapat szerez gólt és gólszám 2,5", "Igen"))
        fun all(m: String, o: String) = SlipReader.tips(m, o, "Brentford", "Newcastle").map { it.part }
        assertEquals(listOf("Vendég", "Kevesebb mint 3,5"), all("1X2 + Gólszám 3,5", "Vendég és kevesebb"))
        assertEquals(listOf<String?>(null), all("1. félidő 1X2 + Gólszám 1,5", "Hazai és több"))
        assertEquals(listOf<String?>("Hazai", "Gólszerző: Isak"), all("1X2 + Gólszerző", "Hazai és Isak"))
        assertEquals(BetMarkets.BUILDER to "Igen + Több mint 2,5", SlipReader.marketOf(listOf("Igen", "Több mint 2,5")))
        assertEquals(BetMarkets.CORNER_MARKET to "Több mint 8,5", SlipReader.marketOf(listOf("Szöglet: Több mint 8,5")))
        assertEquals("Gólok (2,5)" to "Több mint 2,5", SlipReader.marketOf(listOf("Több mint 2,5")))
    }

    @Test
    fun meccsKeresese() {
        fun c(h: String, a: String, min: Int?) = SlipReader.Candidate("$h-$a", listOf(h), listOf(a), min)
        val list = listOf(
            c("Sevilla", "Racing Santander", 840), c("Sevilla B", "Cádiz B", 840), c("Ferencváros II", "Újpest II", null), c("Újpest", "Ferencvárosi TC", null), c("Debreceni VSC", "Paksi FC", null),
            c("Manchester City", "Arsenal", 900), c("Manchester United", "Chelsea", 900), c("Real Sociedad", "Getafe", 900), c("Real Madrid", "Alavés", 900)
        )
        fun f(h: String, a: String, min: Int?) = SlipReader.find(ReadLeg(h, a, null, min, null, emptyList(), 0, 0), list)
        assertEquals("Sevilla-Racing Santander" to true, f("Sevilla", "R. Santander", 840).let { it.item to it.sure })
        assertEquals("Újpest-Ferencvárosi TC" to true, f("Ujpest", "FTC", null).let { it.item to it.sure })
        assertEquals("Debreceni VSC-Paksi FC" to true, f("DVSC", "Paks", null).let { it.item to it.sure })
        assertEquals("Manchester United-Chelsea" to true, f("Manchester Utd.", "Chelsea", 900).let { it.item to it.sure })
        // Más időpontban, vagy ha csak az egyik csapat stimmel: rákérdez
        assertFalse(f("Sevilla", "Racing Santander", 1200).sure)
        assertFalse(f("Real Madrid", "Getafe", 900).sure)
        assertNull(f("Boca Juniors", "River Plate", 900).item)
    }

    /** Kötéstiltásnál a fogadáskészítő fejlécén nincs szorzó, és a gombon sincs összeg. */
    @Test
    fun tippmixProSzorzoNelkul() {
        val s = SlipReader.read(file("szelveny_pro_kotestiltas.txt"))
        assertTrue(s.pro)
        assertEquals(listOf("Arsenal" to "Manchester Utd.", "Nottingham" to "Everton"), s.legs.map { it.home to it.away })
        assertEquals(listOf(listOf("Szabálytalanság: Több mint 22,5"), listOf("Les: Több mint 2,5", "Szabálytalanság: Több mint 21,5")), s.legs.map { l -> l.tips.map { it.part } })
        assertEquals(listOf(1.54, 3.68), s.legs.map { it.odd })
        assertEquals(5.66, s.odd!!, 0.001)
        assertNull(s.stake)
        assertEquals(1, s.bets)
    }

    @Test
    fun tippmixProSikeresFogadas() {
        // A „Sikeres fogadás” képernyő: a tét a „Tét összesen” sorban van, FOGADOK összeg nélkül
        val s = SlipReader.read(lines(
            "SZELVÉNY NAPLÓ 5", "FOGADÁS SZIMULÁCIÓ", "Egyes Kötés Kombináció", "Sikeres fogadás", "Egyes", "Döntetlen 1-1 5,75",
            "Pontos eredmény - Rendes játékidő", "O Elvas CAD - Atletico Malveira", "Tét összesen 100 Ft", "Max. nyeremény 575 Ft",
            "ESEMÉNYEK MEGTARTÁSA", "ESEMÉNYEK TÖRLÉSE", "FOGADOK"
        ))
        assertEquals(1, s.legs.size)
        assertEquals(5.75, s.legs.single().odd!!, 0.001)
        assertEquals(100, s.stake)
    }

    @Test
    fun tippmixProSikeresFogadasMix() {
        val s = SlipReader.read(lines(
            "SZELVÉNY NAPLÓ 4", "FOGADÁS SZIMULÁCIÓ", "Egyes Kötés Kombináció", "Sikeres fogadás", "Egyes", "Igen és Több, mint 3,5 4,10",
            "Mindkét csapat szerez gólt + Gólszám - Rendes játékidő", "O Elvas CAD - Atletico Malveira", "Tét összesen 200 Ft", "Max. nyeremény 820 Ft",
            "ESEMÉNYEK MEGTARTÁSA", "ESEMÉNYEK TÖRLÉSE", "FOGADOK"
        ))
        assertEquals(listOf("Igen", "Több mint 3,5"), s.legs.single().tips.map { it.part })
        assertEquals(200, s.stake)
        val b = SlipReader.read(lines(
            "SZELVÉNY NAPLÓ 5", "FOGADÁS SZIMULÁCIÓ", "Egyes Kötés Kombináció", "Sikeres fogadás", "Egyes", "Döntetlen 1-1 5,75",
            "Pontos eredmény - Rendes játékidő", "O Elvas CAD - Atletico Malveira", "Tét összesen 100 Ft", "Max. nyeremény 575 Ft",
            "ESEMÉNYEK MEGTARTÁSA", "ESEMÉNYEK TÖRLÉSE", "FOGADOK"
        ))
        // Ugyanaz a meccs, más piac, más tét: két külön szelvény
        assertEquals(listOf(listOf(0), listOf(1)), SlipRepair.groups(listOf(s, b)))
        // Élő kamerán az első szelvény után a másodikra váltva a tét a másodiké marad
        val live = LiveScan()
        repeat(3) { live.add(s) }
        repeat(10) { live.add(b.copy(stake = null)) }
        repeat(2) { live.add(b) }
        val r = live.slip()!!
        assertEquals(listOf(5.75), r.legs.map { it.odd })
        assertEquals(100, r.stake)
    }
}
