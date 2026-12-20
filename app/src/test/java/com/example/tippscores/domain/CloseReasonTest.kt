package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloseReasonTest {
    private fun rec(fouls: String = "12-11", off: String = "2-0", id: String = "1") = MatchStatRecord(
        id, "h$id", "H$id", "a$id", "A$id", homeCorners = 5, awayCorners = 4, homeYellow = 2, awayYellow = 1, homeRed = 0, awayRed = 1,
        facts = MatchFacts(counts = mapOf("Szabálytalanság" to fouls, "Les" to off))
    )

    private fun why(m: String, o: String, r: MatchStatRecord? = rec()) = CloseReason.of(m, o, "Arsenal", "Chelsea", 2, 1, r)

    @Test fun miertZarult() {
        val one = BetMarkets.PART_SINGLE
        assertEquals("23 szabálytalanság volt, ez több mint 21,5", why(one, "Szabálytalanság: Több mint 21,5"))
        assertEquals("2 les volt, legalább 4 kellett volna", why(one, "Les: Több mint 3,5"))
        assertEquals("2 les volt, legfeljebb 1 lehetett volna", why(one, "Les: Kevesebb mint 1,5"))
        assertEquals("9 szöglet volt, ez több mint 8,5", why(BetMarkets.CORNER_MARKET, "Több mint 8,5"))
        assertEquals("5 lappont volt, legalább 6 kellett volna", why(BetMarkets.CARD_MARKET, "Több mint 5,5"))
        assertEquals("3 gól volt, legalább 5 kellett volna", why(one, "Több mint 4,5"))
        assertEquals("✓ Arsenal nyer\n✗ Les: Több mint 3,5 (2 lett)", why(BetMarkets.BUILDER, "Hazai + Les: Több mint 3,5")!!.replace("Hazai nyer", "Arsenal nyer").replace("✓ Arsenal\n", "✓ Arsenal nyer\n"))
        assertNull(why(one, "Les: Több mint 3,5", null))
        assertNull(why("Mérkőzés kimenetele (1X2)", "Hazai"))
    }

    @Test fun veglegesSzam() {
        val f = FinalCounts()
        val min = 60_000L
        // Rögtön a lefújás után még nem végleges
        assertNull(f.offer(rec("10-10"), 0, null))
        assertTrue(f.waiting("1"))
        assertNull(f.offer(rec("10-10"), 2 * min, null))
        // Változott a szám: elölről kezdődik a megerősítés
        assertNull(f.offer(rec("12-11"), 6 * min, null))
        assertNotNull(f.offer(rec("12-11"), 12 * min, null))
        assertFalse(f.waiting("1"))
        // Régi meccsnél nincs mire várni
        assertNotNull(f.offer(rec(), 200 * min, 0))
    }

    @Test fun realisEsely() {
        // Négy csapat, mindenki mindenkivel; az „A” sokat szabálytalankodik
        val teams = listOf("Alfa", "Beta", "Gamma", "Delta")
        val games = (0 until 3).flatMap { k ->
            teams.flatMap { x -> teams.filter { it != x }.map { y -> Triple("$k$x$y", x, y) } }
        }.map { (id, x, y) -> MatchStatRecord(id, x, x, y, y, facts = MatchFacts(counts = mapOf("Szabálytalanság" to (if (x == "Alfa") "16" else "10") + "-" + (if (y == "Alfa") "16" else "10")))) }
        val index = TeamStatIndex(LeagueStatRecords("1", games, 0))
        val e = index.expect(MoreMarkets.Kind.FOUL, "Alfa", "Beta", null, null)!!
        assertTrue("${e.home} ${e.away}", e.home > 13 && e.away in 8.5..11.5)
        assertNull(index.expect(MoreMarkets.Kind.OFFSIDE, "Alfa", "Beta", null, null))
        val r = LineCheck.of("Szabálytalanság: Több mint 21,5", index, "Gamma", "Beta", null, null, 1.63)!!
        assertTrue(r.text, r.sample > 0 && r.chance < 0.5 && r.risky)
        assertTrue(r.text, r.text.contains("a szorzó 61%-ot sugall."))
        val g = LineCheck.of("Les: Több mint 3,5", null, "Gamma", "Beta", null, null, null)!!
        assertEquals(0, g.sample)
        assertTrue(g.text, g.text.startsWith("Általában kb. 3,6 les szokott lenni") && g.text.endsWith("nincs elég adat."))
        assertNotNull(LineCheck.of("Szöglet: Több mint 8,5", null, "Gamma", "Beta", null, null, 1.55))
        assertNull(LineCheck.of("Hazai", null, "Gamma", "Beta", null, null, 1.55))
    }
}
