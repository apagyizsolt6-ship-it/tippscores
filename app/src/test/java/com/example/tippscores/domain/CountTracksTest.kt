package com.example.tippscores.domain

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nottingham–Everton a 70. percben: 9–8 szabálytalanság, 1–1 les (mind az 1. félidőben), 4–1 szöglet. */
class CountTracksTest {
    private fun facts(off: String) = FactsParser.parse(
        JsonParser.parseString("""{"team_stats":{"home":{"fouls":{"total":"9"},"$off":{"total":"1","total_h1":"1","total_h2":"0"},"corners":{"total":"4","total_h1":"3"}},
            "away":{"fouls":{"total":"8"},"$off":{"total":"1","total_h1":"1","total_h2":"0"},"corners":{"total":"1","total_h1":"1"}}}}""").asJsonObject
    )!!
    private val rec = MatchStatRecord(matchId = "1", homeId = "", homeName = "", awayId = "", awayName = "", homeCorners = 4, awayCorners = 1, facts = facts("offsides"))
    private val slip = "Les: Több mint 2,5 + Szabálytalanság: Több mint 21,5"

    private fun of(outcome: String, minute: Int = 70, r: MatchStatRecord? = rec) = CountTracks.of(BetMarkets.BUILDER, outcome, "Nottingham", "Everton", r, minute)

    @Test fun mezonevek() = listOf("offsides", "offside", "off_sides", "Offsides").forEach { assertEquals(it, "1-1", facts(it).counts!!["Les"]) }

    @Test fun elo() {
        val t = of(slip)
        assertEquals(listOf(2, 17), t.map { it.value })
        assertEquals("Még 1 kell. Ebben az ütemben meglesz, a végére kb. 3.", t[0].text)
        assertEquals("Még 5 kell. Ebben az ütemben meglesz, a végére kb. 22.", t[1].text)
        assertEquals(CountTrack.State.BEHIND, of("Szabálytalanság: Több mint 24,5")[0].state)
        assertEquals("Megvan.", of("Szabálytalanság: Több mint 16,5")[0].text)
        assertEquals("Átlépte a vonalat.", of("Les: Kevesebb mint 1,5")[0].text)
        assertEquals("Több már nem fér bele. Ebben az ütemben sok lesz, a végére kb. 3.", of("Les: Kevesebb mint 2,5")[0].text)
        assertEquals(listOf("Még 3 kell."), of("Szabálytalanság: Több mint 19,5", 10).map { it.text })
        assertEquals(CountTrack.State.UNKNOWN, of("Les: Több mint 2,5", 70, rec.copy(facts = null))[0].state)
        assertEquals(CountTrack.State.LOST, of("1. félidő: Les: Több mint 2,5")[0].state)
        assertEquals(1, CountTracks.of(BetMarkets.CORNER_MARKET, "Több mint 8,5", "A", "B", rec, 70).size)
        assertTrue(CountTracks.of("1X2", "Hazai", "A", "B", rec, 70).isEmpty())
    }

    @Test fun ertekeles() {
        assertTrue(BetMarkets.needsStats(BetMarkets.BUILDER, slip))
        assertTrue(BetMarkets.needsStats(BetMarkets.PART_SINGLE, "Les: Több mint 2,5"))
        assertFalse(BetMarkets.needsStats(BetMarkets.PART_SINGLE, "Kézi tipp: valami"))
        assertEquals(false, BetMarkets.evaluate(BetMarkets.BUILDER, slip, 2, 0, rec))
        val end = rec.copy(facts = MatchFacts(counts = mapOf("Les" to "2-1", "Szabálytalanság" to "12-10")))
        assertEquals(true, BetMarkets.evaluate(BetMarkets.BUILDER, slip, 2, 0, end))
        assertNull(BetMarkets.evaluate(BetMarkets.PART_SINGLE, "Les: Több mint 2,5", 2, 0, rec.copy(facts = null)))
        assertEquals(true, BetMarkets.partWins("1. félidő: Les: Több mint 1,5", 2, 0, rec))
        assertTrue(BetMarkets.anyImpossible("Les: Kevesebb mint 1,5", 2, 0, rec))
        assertFalse(BetMarkets.anyImpossible(slip, 2, 0, rec))
        assertTrue(BetMarkets.needText(slip, 2, 0, "Nottingham", "Everton", rec).contains("(jelenleg 17)"))
    }
}
