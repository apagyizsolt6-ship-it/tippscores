package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Az okosabb tippmotor részei: csapaterő, darabszám, fogadáskészítő-árazás, piaci jel, labor, profil, tét, napi ajánlat. */
class TipEngineTest {

    private fun season(): List<TeamRatings.Game> {
        val teams = listOf("A", "B", "C", "D", "E", "F")
        // Az A sokat lő, az F sokat kap; a lövések az A-nál még több gólt „érdemelnének”
        val out = ArrayList<TeamRatings.Game>()
        var age = 200.0
        repeat(3) {
            for (h in teams) for (a in teams) if (h != a) {
                val hg = (if (h == "A") 3 else 1) + (if (a == "F") 1 else 0)
                val ag = (if (a == "A") 2 else 1) + (if (h == "F") 1 else 0) - (if (h == "B") 1 else 0)
                val hs = hg * 3 + (if (h == "A") 3 else 0)
                out += TeamRatings.Game(h, a, hg, ag.coerceAtLeast(0), age, hs, ag.coerceAtLeast(0) * 3)
                age -= 2.0
            }
        }
        return out
    }

    @Test fun csapatero() {
        val t = TeamRatings.fit(season())!!
        val a = t.of("A")!!; val f = t.of("F")!!; val c = t.of("C")!!
        assertTrue(a.att > c.att * 1.5)
        assertTrue(f.def > c.def * 1.2)
        assertNotNull(a.shotAttack)
        assertTrue(a.deservedPerGame!! > a.goalsPerGame)
        val e = t.expect("A", "F")!!
        val back = t.expect("F", "A")!!
        assertTrue(e.home > back.home * 2)
        // Kevés meccs: nincs becslés
        assertNull(TeamRatings.fit(season().take(10)))
        val (x, y) = TeamRatings.nudge(1.2, 1.2, e)
        assertTrue(x > 1.0 && y < 1.2)
    }

    @Test fun statisztikabol() {
        val now = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { set(2026, 11, 22, 12, 0, 0) }.timeInMillis
        val recs = season().mapIndexed { i, g ->
            val goals = List(g.hg) { GoalFact(true, 10 + it) } + List(g.ag) { GoalFact(false, 20 + it) }
            MatchStatRecord("m$i", "id" + g.home, "Team " + g.home, "id" + g.away, "Team " + g.away, playedOn = "202612" + (1 + i % 20).toString().padStart(2, '0'),
                facts = MatchFacts(goals = goals, counts = mapOf("Kaput eltaláló lövés" to "${g.hs}-${g.aSh}")))
        }
        val t = TeamRatings.fromRecords(recs, now)!!
        // Név alapján is megtalálja, ha a meccslista más azonosítót használ
        val e = t.expect("x1", "Team A", null, "Team F")!!
        assertTrue(e.home > e.away)
        assertNotNull(t.conversion)
        assertNull(t.expect(null, "Ismeretlen FC", null, "Team F"))
    }

    @Test fun darabszam() {
        val e = CountExpectation(13.1, 11.8, 20)
        val l = CountEngine.line(MoreMarkets.Kind.FOUL, e, 21.5, true, 1.25)
        assertEquals(CountModel.over(24.9, 21.5, 1.25), l.prob, 1e-6)
        assertTrue(l.prob in 0.6..0.85)
        assertEquals(1.0 / l.prob, l.fair, 1e-9)
        assertTrue(l.curve.any { it.first == 21 })
        val under = CountEngine.line(MoreMarkets.Kind.FOUL, e, 21.5, false, 1.25)
        assertEquals(1.0, l.prob + under.prob, 1e-6)
        // Szórás: kevés adatnál az alapérték, sok adatnál a mért felé
        assertEquals(1.25, CountEngine.dispersion(MoreMarkets.Kind.FOUL, listOf(20, 22)), 1e-9)
        val wide = List(200) { if (it % 2 == 0) 14 else 30 }
        assertTrue(CountEngine.dispersion(MoreMarkets.Kind.FOUL, wide) > 2.0)
        assertEquals(listOf(20.5, 21.5, 22.5, 23.5), CountEngine.lines(22.4))
    }

    @Test fun fogadaskeszito() {
        val m = BuilderPricer.matrix(1.6, 1.2)
        assertEquals(1.0, m.sumOf { it.sum() }, 1e-9)
        val p = BuilderPricer.price(listOf("Több mint 2,5", "Igen"), m) { null }
        // Együtt mozognak: a valódi esély nagyobb a szorzatnál
        assertTrue(p.joint > p.independent * 1.15)
        assertFalse(p.clash)
        val c = BuilderPricer.price(listOf("Kevesebb mint 1,5", "Igen"), m) { null }
        assertTrue(c.clash)
        assertTrue(c.joint < 0.0001)
        // Darabszámos rész: a megadott esélyével szoroz, ismeretlennél jelez
        val withCorner = BuilderPricer.price(listOf("Több mint 2,5", "Szöglet: Több mint 8,5"), m) { if (it.startsWith("Szöglet")) 0.6 else null }
        assertEquals(p.parts.first { it.first == "Több mint 2,5" }.second * 0.6, withCorner.joint, 1e-9)
        val unknown = BuilderPricer.price(listOf("Több mint 2,5", "Les: Több mint 3,5"), m) { null }
        assertEquals(listOf("Les: Több mint 3,5"), unknown.unknown)
        assertTrue(p.value(1.0 / p.joint * 1.1) > 0.09)
    }

    @Test fun piaciJel() {
        val down = MarketSignal.move(2.10, 1.78, 0.5)
        assertEquals(MarketSignal.Kind.FOR, down.kind)
        assertTrue(down.probNudge in 0.01..0.06)
        val up = MarketSignal.move(3.20, 3.60, 0.3)
        assertEquals(MarketSignal.Kind.AGAINST, up.kind)
        assertTrue(up.probNudge < 0)
        assertEquals(MarketSignal.Kind.NONE, MarketSignal.move(2.0, 1.97, 0.5).kind)
        assertEquals(-0.14, MarketSignal.lineupShift(40, 11, 6, 1.58), 0.02)
    }

    @Test fun labor() {
        val rows = List(60) { i -> ModelLab.Row("Gól 2,5", if (i % 2 == 0) "Serie A" else "NB I", if (i % 3 == 0) 0.7 else 0.4, 0.55, i % 3 == 0) } +
            List(40) { i -> ModelLab.Row("Szöglet", "Serie A", 0.8, 0.5, i % 2 == 0) }
        val g = ModelLab.byGroup(rows)
        assertTrue(g.first { it.name == "Gól 2,5" }.beats)
        assertFalse(g.first { it.name == "Szöglet" }.beats)
        assertEquals(0.0, ModelLab.trust(g, "Szöglet"), 1e-9)
        assertTrue(ModelLab.trust(g, "Gól 2,5") >= 0.5)
        assertEquals(0.5, ModelLab.trust(g, "Les"), 1e-9)
        assertEquals(2, ModelLab.byLeague(rows, "Gól 2,5").size)
        val cal = ModelLab.calibration(rows)
        assertTrue(cal.all { it.n > 0 })
        assertTrue(ModelLab.drift(cal) > 0.0)
    }

    @Test fun profilEsTet() {
        assertEquals("Szabálytalanság", PlayerEdge.group(BetMarkets.PART_SINGLE, "Szabálytalanság: Több mint 21,5"))
        assertEquals("Les", PlayerEdge.group(BetMarkets.PART_SINGLE, "Les: Több mint 3,5"))
        assertEquals("Végeredmény", PlayerEdge.group("Mérkőzés kimenetele (1X2)", "Hazai"))
        val legs = List(20) { PlayerEdge.Leg("Szabálytalanság", 1.7, it % 4 != 0) } + List(20) { PlayerEdge.Leg("Pontos eredmény", 6.0, it == 0) }
        val lines = PlayerEdge.byGroup(legs)
        assertTrue(lines.first { it.name == "Szabálytalanság" }.strong)
        assertTrue(lines.first { it.name == "Pontos eredmény" }.weak)
        assertEquals(1.25, PlayerEdge.boost(lines, "Szabálytalanság"), 1e-9)
        assertEquals(0.75, PlayerEdge.boost(lines, "Pontos eredmény"), 1e-9)

        val s = SmartStake.advise(0.64, 1.63, 50_000.0, 20, 0.8)
        assertTrue(s.kelly in 0.05..0.08)
        assertTrue(s.stake in 100..1500)
        assertEquals(0, s.stake % 100)
        assertEquals(0, SmartStake.advise(0.5, 1.8, 50_000.0, 20, 1.0).stake)
        assertTrue(SmartStake.advise(0.64, 1.63, 50_000.0, 20, 0.8, sameMatch = 1).stake <= s.stake)
        assertTrue(SmartStake.advise(0.9, 3.0, 50_000.0, 100, 1.0).share <= SmartStake.MAX_SHARE + 1e-9)
    }

    @Test fun napiAjanlat() {
        fun pick(id: String, p: Double, odd: Double?, g: String = "Gólszám") =
            DailyPicks.Pick(id, "H$id", "V$id", "L", "20:00", "m", "o$id", "tipp", p, odd, DailyPicks.Source.VALUE, g, 20)
        val cands = listOf(pick("1", 0.64, 1.63, "Szabálytalanság"), pick("2", 0.45, 2.35), pick("3", 0.5, 1.9), pick("4", 0.41, null, "Les"), pick("5", 0.7, null, "Szöglet"),
            pick("6", 0.6, 1.9, "Szöglet"))
        val edge = listOf(PlayerEdge.Line("Szabálytalanság", 41, 0.18))
        val day = DailyPicks.rank(cands, { if (it == "Szöglet") 0.0 else 0.8 }, edge, 50_000.0, 41)
        // A 3-as értéke negatív, a 6-ost a labor tiltja
        assertEquals(setOf("1", "2"), day.picks.map { it.pick.matchId }.toSet())
        assertTrue(day.picks.all { it.stake != null })
        // Szorzó nélküli: a les 41%-on túl kevés, a szöglet tiltott piac
        assertTrue(day.ask.isEmpty())
        assertEquals(39, day.skipped)
        val combo = DailyPicks.combo(day.picks)!!
        assertEquals(1.63 * 2.35, combo.odd, 1e-9)
        assertTrue(combo.value > 0)
    }
}
