package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fibonacci-jelölt, kezdőcsapat, játékvezető, élő esély és kiszállás. */
class LiveExtrasTest {

    @Test fun fibonacciJeloltek() {
        val cfg = FibConfig(label = "1GG35", mode = 1, market = "gg35")
        assertEquals(listOf("Igen", "Több mint 3,5"), FibCandidates.parts(cfg))
        assertNull(FibCandidates.parts(FibConfig(label = "x")))
        val inputs = listOf(
            FibCandidates.Input("1", "A", "B", "L", "20:45", 1.58, 1.21, 20, 5.2),
            FibCandidates.Input("2", "C", "D", "L", "21:00", 1.7, 1.4, 20, null),
            FibCandidates.Input("3", "E", "F", "L", "20:30", 0.9, 0.8, 20, 5.4)
        )
        val c = FibCandidates.find(cfg, 4000, 6000.0, inputs)
        assertEquals(3, c.size)
        val a = c.first { it.matchId == "1" }
        // Az együttes esély nagyobb, mint a részek szorzata
        assertTrue(a.prob > a.parts[0].second * a.parts[1].second)
        assertEquals(4000 * 4.2 - 6000, a.net!!, 1e-9)
        // Az értékes szorzós elöl, a szorzó nélküli az értéktelen előtt nincs: az értéktelen szorzós a végén
        assertTrue(c.first().value!! > 0 || c.first().odd == null)
        assertEquals("3", c.last().matchId)
        assertTrue(FibCandidates.find(FibConfig(label = "x"), 1000, 0.0, inputs).isEmpty())
    }

    @Test fun kezdocsapat() {
        val squad = listOf(
            LineupImpact.Player("9", "Ademola Lookman", 11, 6, 18),
            LineupImpact.Player("10", "Mateo Retegui", 9, 2, 17),
            LineupImpact.Player("4", "Isak Hien", 1, 0, 18),
            LineupImpact.Player("99", "Ifjú Csere", 3, 0, 3)
        ) + List(10) { LineupImpact.Player("p$it", "Játékos $it", 2, 1, 15) }
        val starters = listOf<Pair<String?, String>>("10" to "Mateo Retegui", "4" to "Isak Hien") + List(9) { "p$it" to "Játékos $it" }
        val side = LineupImpact.missing(squad, starters, 1.58)
        assertEquals(listOf("Ademola Lookman"), side.missing.map { it.name })
        assertTrue(side.shift < -0.05)
        val r = LineupImpact.apply(side, LineupImpact.Side(emptyList()), 1.58, 1.21)
        assertTrue(r.afterHome < r.beforeHome)
        val ch = LineupImpact.change("Gól 2,5 felett", listOf("Több mint 2,5"), r)!!
        assertTrue(ch.after < ch.before)
        assertNull(LineupImpact.change("Szöglet", listOf("Szöglet: Több mint 8,5"), r))
        // Kevesebb mint 11 kezdő: nincs döntés
        assertTrue(LineupImpact.missing(squad, starters.take(5), 1.58).missing.isEmpty())
    }

    @Test fun jatekvezeto() {
        fun rec(i: Int, ref: String, fouls: Int, cards: Int) = MatchStatRecord("m$i", "h", "H", "a", "A",
            homeYellow = cards / 2, awayYellow = cards - cards / 2, homeRed = 0, awayRed = 0,
            facts = MatchFacts(counts = mapOf("Szabálytalanság" to "${fouls / 2}-${fouls - fouls / 2}")), referee = ref)
        val recs = List(12) { rec(it, "Felix Zwayer", 26, 5) } + List(60) { rec(100 + it, "Más Bíró $it", 22, 4) }
        val s = RefereeFactor.of("felix zwayer", recs)!!
        assertEquals(12, s.games)
        assertTrue(s.foulFactor > 1.05)
        assertTrue(s.strict)
        val e = RefereeFactor.adjust(CountExpectation(13.0, 12.0, 10), MoreMarkets.Kind.FOUL, s)
        assertTrue(e.total > 25.0)
        assertEquals(10.0, RefereeFactor.adjust(CountExpectation(5.0, 5.0, 10), MoreMarkets.Kind.CORNER, s).total, 1e-9)
        assertNull(RefereeFactor.of("Senki", recs))
        // Kevés meccs: nincs hatás
        assertEquals(1.0, RefereeFactor.of("Más Bíró 1", recs)!!.foulFactor, 1e-9)
        RefereeCache.put("x1", "Felix Zwayer")
        assertEquals("Felix Zwayer", RefereeCache.get("x1"))
    }

    @Test fun eloEselyEsKiszallas() {
        // 2–1 a 78. percben: a „2,5 felett” már bejött, a „3,5 felett”-hez még egy gól kell
        assertEquals(1.0, LiveChance.goals(listOf("Több mint 2,5"), 2, 1, 78, 1.58, 1.21)!!, 1e-9)
        val one = LiveChance.goals(listOf("Több mint 3,5"), 2, 1, 78, 1.58, 1.21)!!
        assertTrue(one in 0.2..0.45)
        val early = LiveChance.goals(listOf("Több mint 3,5"), 2, 1, 50, 1.58, 1.21)!!
        assertTrue(early > one)
        assertNull(LiveChance.goals(listOf("Szöglet: Több mint 8,5"), 0, 0, 10, 1.0, 1.0))

        // Szabálytalanság: 60. perc, 16 eddig, 21,5 a vonal
        val p = LiveChance.pace(16, 60, 24.9, 21.5, 1.25)
        assertTrue(p.prob > 0.75)
        assertEquals(6, p.missing)
        assertEquals(1.0, LiveChance.pace(23, 70, 24.9, 21.5, 1.25).prob, 1e-9)
        // A jelzés a meccs előtti szokásos vonalra szól (itt 23,5), ha a tempó szerint már legalább 80%
        val sig = LiveChance.signal(19, 60, CountExpectation(13.1, 11.8, 20), MoreMarkets.Kind.FOUL, 1.25)
        assertNotNull(sig)
        assertEquals(23.5, sig!!.line, 1e-9)
        assertTrue(sig.prob >= LiveChance.MIN_PROB)
        assertNull(LiveChance.signal(6, 60, CountExpectation(13.1, 11.8, 20), MoreMarkets.Kind.FOUL, 1.25))
        assertNull(LiveChance.signal(16, 20, CountExpectation(13.1, 11.8, 20), MoreMarkets.Kind.FOUL, 1.25))

        // Kiszállás: két bejött láb és egy élő gólos láb
        val legs = listOf(
            LiveChance.Leg(true, null), LiveChance.Leg(true, null),
            LiveChance.Leg(null, listOf("Több mint 3,5"), home = 2, away = 1, minute = 78, lambdaHome = 1.58, lambdaAway = 1.21)
        )
        val v = LiveChance.slip(2000.0, 6.12, legs)
        assertEquals(12240.0, v.payout, 1e-9)
        assertEquals(v.payout * one, v.fair, 1e-6)
        assertEquals(CashOutVerdict.TAKE, LiveChance.advise(v.fair * 1.25, v)!!.verdict)
        assertEquals(CashOutVerdict.HOLD, LiveChance.advise(v.fair * 0.75, v)!!.verdict)
        assertEquals(0.0, LiveChance.slip(2000.0, 6.12, legs + LiveChance.Leg(false, null)).fair, 1e-9)
        // Darabszámos láb az élő tempóból
        val cnt = LiveChance.leg(LiveChance.Leg(null, null, countLine = 21.5, countNow = 16, countPre = 24.9, dispersion = 1.25, minute = 60))
        assertEquals(p.prob, cnt, 1e-9)
    }

    @Test fun labReszek() {
        assertEquals(listOf("Igen", "Több mint 3,5"), LegParts.fullTime(BetMarkets.BUILDER, "Igen + Több mint 3,5"))
        assertEquals(listOf("Hazai"), LegParts.fullTime("Mérkőzés kimenetele (1X2)", "Hazai"))
        assertEquals(listOf("Több mint 2,5"), LegParts.fullTime("Gólszám 2,5", "Több mint 2,5"))
        assertNull(LegParts.fullTime(BetMarkets.CORNER_MARKET, "Több mint 9,5"))
        assertNull(LegParts.fullTime(BetMarkets.BUILDER, "Igen + Szöglet: Több mint 8,5"))
        assertEquals("Szabálytalanság: Több mint 21,5", LegParts.count(BetMarkets.PART_SINGLE, "Szabálytalanság: Több mint 21,5"))
        assertNotNull(LegParts.count(BetMarkets.CORNER_MARKET, "Több mint 9,5"))
        assertNull(LegParts.count("Mérkőzés kimenetele (1X2)", "Hazai"))
    }
}
