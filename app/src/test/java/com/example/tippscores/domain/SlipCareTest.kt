package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipCopy
import com.example.tippscores.data.local.SlipLeg
import com.google.gson.Gson
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A szelvények lezárása több napról, a sérült lista megmentése és a vonalankénti mérleg. */
class SlipCareTest {
    private fun at(day: Int, hour: Int, min: Int = 0) = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, day, hour, min) }.timeInMillis
    private fun leg(outcome: String, odd: Double = 2.0, won: Boolean? = null, market: String = BetMarkets.PART_SINGLE) = SlipLeg("1", "Alma", "Barack", "", market, outcome, odd, 0.5, 0.5, won)
    private fun slip(id: String, at: Long, vararg l: SlipLeg) = Slip(id, at, 1000, l.toList())

    @Test fun melyikNapotKerje() {
        val now = at(21, 10)
        fun due(vararg l: CloseDays.Leg, last: (String) -> Long = { 0L }) = CloseDays.due(l.toList(), now, last)
        // A tegnapi meccs másnap is lezárul
        assertEquals(listOf(-1), due(CloseDays.Leg(at(20, 17, 30), at(20, 15))))
        // Ami még megy vagy holnap lesz, azért nem kérdez
        assertEquals(emptyList<Int>(), due(CloseDays.Leg(at(21, 9), at(20, 15)), CloseDays.Leg(at(22, 18), at(20, 15))))
        // Ismeretlen kezdésnél a feladás napjától, legfeljebb egy hétig
        assertEquals(listOf(0, -1, -2), due(CloseDays.Leg(null, at(19, 12))))
        assertEquals(8, due(CloseDays.Leg(null, at(1, 12))).size)
        // Éjfél utáni meccs az előző napon is lehet
        assertEquals(listOf(-1, -2), due(CloseDays.Leg(at(20, 1), at(19, 12))))
        // Egy hétnél régebbi napot nem kér
        assertEquals(emptyList<Int>(), due(CloseDays.Leg(at(10, 18), at(10, 12))))
        // Nemrég már megkérdezte
        assertEquals("20261220", CloseDays.dateOf(now, -1))
        assertEquals(emptyList<Int>(), due(CloseDays.Leg(at(20, 17), at(20, 15))) { if (it == "20261220") now - 20 * 60_000L else 0L })
    }

    @Test fun serultListaMegmentese() {
        val a = slip("a", 3, leg("Hazai"))
        val b = slip("b", 2, leg("Vendég"))
        val g = Gson()
        // Az egyik szelvény elromlott: a másik megmarad, a hiányzó a másolatból jön vissza
        val damaged = "[" + g.toJson(a) + ",{\"id\":\"b\",\"createdAt\":\"rossz\",\"legs\":7}]"
        assertEquals(listOf("a"), SlipCopy.each(damaged).map { it.id })
        assertEquals(listOf("a", "b"), SlipCopy.merge(SlipCopy.each(damaged), SlipCopy.each(g.toJson(listOf(b)))).map { it.id })
        assertTrue(SlipCopy.each("[{\"id\":\"a\"").isEmpty())
        assertTrue(SlipCopy.each(null).isEmpty())
    }

    @Test fun vonalankent() {
        val slips = listOf(
            slip("1", 1, leg("Szabálytalanság: Több mint 21,5", 1.6, true), leg("Les: Több mint 3,5", 1.65, true), leg("Több mint 8,5", 1.55, true, BetMarkets.CORNER_MARKET)),
            slip("2", 2, leg("Szabálytalanság: Több mint 21,5", 1.6, false), leg("Szabálytalanság: Több mint 24,5", 2.0, false), leg("1. félidő: Les: Kevesebb mint 1,5", 1.5, true)),
            slip("3", 3, leg("Szabálytalanság: Több mint 21,5"))
        )
        val kinds = Balance.slices(slips, Balance.By.MARKET).map { it.label }
        assertTrue(kinds.toString(), kinds.containsAll(listOf("Szabálytalanság", "Lesek", "Szögletek")) && "Egyéb" !in kinds)
        val l = Balance.lines(slips, "Szabálytalanság")
        assertEquals(listOf("21,5 felett", "24,5 felett"), l.map { it.label })
        assertEquals(2 to 1, l[0].count to l[0].won)
        assertEquals(-20.0, l[0].per100, 0.001)
        assertEquals(setOf("3,5 felett", "1. félidő, 1,5 alatt"), Balance.lines(slips, "Lesek").map { it.label }.toSet())
    }

    /** Union Berlin–Hoffenheim: a bajnoksági statisztika későn frissült, a meccs lapja már 23 szabálytalanságot mutatott. */
    @Test fun nagyobbSzamDont() {
        fun rec(f: String?, off: String?, hc: Int? = null) = com.example.tippscores.domain.MatchStatRecord("1", "", "", "", "", homeCorners = hc, awayCorners = hc?.let { 1 },
            facts = MatchFacts(counts = listOfNotNull(f?.let { "Szabálytalanság" to it }, off?.let { "Les" to it }).toMap()))
        val league = rec("9-9", null, 3)
        val live = rec("12-11", "2-2")
        val m = RecordMax.of(league, live)!!
        assertEquals(mapOf("Szabálytalanság" to "12-11", "Les" to "2-2"), m.facts!!.counts)
        assertEquals(3, m.homeCorners)
        assertEquals(true, BetMarkets.evaluate(BetMarkets.PART_SINGLE, "Szabálytalanság: Több mint 21,5", 0, 3, m))
        assertEquals(false, BetMarkets.evaluate(BetMarkets.PART_SINGLE, "Szabálytalanság: Több mint 21,5", 0, 3, league))
        assertEquals(true, BetMarkets.evaluate(BetMarkets.PART_SINGLE, "Les: Több mint 3,5", 0, 3, m))
        assertEquals(league, RecordMax.of(league, null))
        assertEquals(live, RecordMax.of(null, live))
    }
}
