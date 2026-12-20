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

    private fun recWithCorners(h: Int, a: Int) = LiveCounts.fromStatistics(
        listOf(MatchStatistic("Szögletek", "$h", "$a"), MatchStatistic("Sárga lapok", "1", "1")), "m2"
    )!!

    @Test
    fun liveProbabilityUsesCounts() {
        // Már átlépett „több mint” vonal: biztos
        assertEquals(1.0, BetMarkets.liveProbability("Szöglet: Több mint 6,5", 0, 0, 0.5, 0.5, rec(), 60)!!, 1e-9)
        // Már átlépett „kevesebb mint” vonal: lehetetlen
        assertEquals(0.0, BetMarkets.liveProbability("Lap: Kevesebb mint 4,5", 0, 0, 0.5, 0.5, rec(), 60)!!, 1e-9)
        // Ugyanaz az állás később: kevesebb idő maradt, kisebb az esély
        val early = BetMarkets.liveProbability("Szöglet: Több mint 9,5", 0, 0, 0.8, 0.6, recWithCorners(4, 3), 40)!!
        val late = BetMarkets.liveProbability("Szöglet: Több mint 9,5", 0, 0, 0.1, 0.1, recWithCorners(4, 3), 80)!!
        assert(early > late) { "early=$early late=$late" }
        // Nincs élő adat: nincs becslés
        assertNull(BetMarkets.liveProbability("Szöglet: Több mint 9,5", 0, 0, 0.8, 0.6, null, 40))
    }

    @Test
    fun projectionByPace() {
        // 7 szöglet a 45. percben → ~14 a végére; 5 büntetőpont → ~10
        val t = LiveCounts.projection(rec(), 45)!!
        assert(t.contains("~14 szöglet")) { t }
        assert(t.contains("~10 lappont")) { t }
        assertNull(LiveCounts.projection(rec(), 10))
        assertNull(LiveCounts.projection(null, 60))
    }

    private fun leg(market: String, outcome: String) = com.example.tippscores.data.local.SlipLeg(
        matchId = "m", homeTeam = "A", awayTeam = "B", market = market, outcome = outcome,
        odd = 2.0, modelProb = 0.5, marketProb = 0.5, won = true
    )

    @Test
    fun marketCategories() {
        assertEquals("1X2", MarketBalance.categoryOf(leg("Mérkőzés kimenetele (1X2)", "Hazai")))
        assertEquals("Szöglet", MarketBalance.categoryOf(leg(BetMarkets.CORNER_MARKET, "Több mint 8,5")))
        assertEquals("Lap", MarketBalance.categoryOf(leg(BetMarkets.CARD_MARKET, "Több mint 3,5")))
        assertEquals(
            "Szöglet + lap",
            MarketBalance.categoryOf(leg(BetMarkets.BUILDER, "Szöglet: Több mint 8,5" + BetMarkets.PART_SEP + "Lap: Több mint 3,5"))
        )
        assertEquals("Fogadáskészítő (gól)", MarketBalance.categoryOf(leg(BetMarkets.BUILDER, "Hazai" + BetMarkets.PART_SEP + "Igen")))
    }

    @org.junit.Test
    fun aMeccsLapjanakSzamaiASzelvenyenIsMegvannak() {
        fun row(label: String, h: String, a: String) = com.example.tippscores.data.model.MatchStatistic(label, h, a)
        val f = LiveCounts.withCounts(null, listOf(row("Lesek", "0", "1"), row("Szabálytalanságok", "2", "–")))
        org.junit.Assert.assertEquals(mapOf("Les" to "0-1", "Szabálytalanság" to "2-0"), f!!.counts)
        // Az élő pálya adata nem számít teljes lekérésnek
        val rec = MatchStatRecord("teszt-1", "", "", "", "")
        LiveCountsCache.put("teszt-1", rec)
        org.junit.Assert.assertNull(LiveCountsCache.fullAgeMs("teszt-1"))
        LiveCountsCache.put("teszt-1", rec, whole = true)
        org.junit.Assert.assertNotNull(LiveCountsCache.fullAgeMs("teszt-1"))
    }
}
