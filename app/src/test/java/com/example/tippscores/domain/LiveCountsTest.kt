package com.example.tippscores.domain

import com.example.tippscores.data.model.MatchStatistic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LiveCountsTest {

    private fun rec(): MatchStatRecord {
        val stats = listOf(
            MatchStatistic("Szögletek", "4", "3"),
            MatchStatistic("Sárga lapok", "1", "2"),
            MatchStatistic("Piros lapok", "0", "1")
        )
        return LiveCounts.fromStatistics(stats, "m1")!!
    }

    @Test
    fun parsesCornersAndCards() {
        val r = rec()
        assertEquals(7, r.corners)
        // sárga 1, sárga 2 + piros (2 pont) = 3 → összesen 1 + 4 = 5 büntetőpont
        assertEquals(5, r.cards)
    }

    @Test
    fun noDataGivesNull() {
        assertNull(LiveCounts.fromStatistics(listOf(MatchStatistic("Lövések", "5", "3")), "m"))
    }

    @Test
    fun needTextShowsCurrentCounts() {
        val t = BetMarkets.needText("Szöglet: Több mint 6,5", 1, 0, "A", "B", rec())
        assertEquals("✓ Szöglet: Több mint 6,5 (jelenleg 7)", t)
        val q = BetMarkets.needText("Szöglet: Több mint 9,5", 1, 0, "A", "B", rec())
        assertEquals("… Szöglet: Több mint 9,5 (jelenleg 7)", q)
        val u = BetMarkets.needText("Lap: Kevesebb mint 4,5", 1, 0, "A", "B", rec())
        assertEquals("✗ Lap: Kevesebb mint 4,5 (jelenleg 5)", u)
        assertNotNull(BetMarkets.needText("Szöglet: Több mint 6,5", 1, 0, "A", "B", null))
    }

    @Test
    fun underLineExceededLosesLeg() {
        val st = SlipLive.state(BetMarkets.BUILDER, "Lap: Kevesebb mint 4,5", 1, 0, false, rec())
        assertEquals(LegLive.LOST, st)
    }
}
