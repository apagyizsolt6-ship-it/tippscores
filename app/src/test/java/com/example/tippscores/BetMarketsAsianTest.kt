package com.example.tippscores

import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.MatchStatRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BetMarketsAsianTest {

    private fun halves(o: String, h: Int, a: Int, rec: MatchStatRecord? = null) = BetMarkets.asianHalves(o, h, a, rec)

    @Test
    fun wholeAndHalfLines() {
        assertEquals(listOf(1), halves("Hazai -0,5", 1, 0))
        assertEquals(listOf(-1), halves("Hazai -0,5", 0, 0))
        assertEquals(listOf(1), halves("Vendég +0,5", 0, 0))
        assertEquals(listOf(0), halves("Hazai -1", 2, 1))        // push
        assertEquals(listOf(1), halves("Hazai -1", 3, 1))
        assertEquals(listOf(0), halves("Hazai 0", 1, 1))         // döntetlennél pénzvisszaadás
        assertEquals(listOf(1), halves("Vendég 0", 0, 1))
    }

    @Test
    fun quarterLinesSplitTheStake() {
        assertEquals(listOf(0, 1), halves("Hazai +0,25", 0, 0))     // döntetlennél fél nyer
        assertEquals(listOf(-1, 0), halves("Hazai -0,25", 0, 0))    // döntetlennél fél veszít
        assertEquals(listOf(1, 1), halves("Hazai -0,25", 1, 0))
        assertEquals(listOf(0, 1), halves("Hazai -0,75", 1, 0))     // egygólos győzelemnél fél nyer
        assertEquals(listOf(-1, 0), halves("Hazai -1,25", 1, 0))
    }

    @Test
    fun asianTotals() {
        assertEquals(listOf(0), halves("Több mint 3", 2, 1))
        assertEquals(listOf(1, 0), halves("Több mint 2,75", 3, 0))
        assertEquals(listOf(1, 1), halves("Több mint 2,25", 3, 0))
        assertEquals(listOf(-1, -1), halves("Kevesebb mint 2,25", 3, 0))
        assertNull(halves("valami", 1, 1))
    }

    @Test
    fun halfTimeAsianNeedsRecord() {
        assertNull(halves("1. félidő: Hazai -0,5", 2, 0))
        val rec = MatchStatRecord(matchId = "1", homeId = "", homeName = "", awayId = "", awayName = "", htHome = 1, htAway = 0)
        assertEquals(listOf(1), halves("1. félidő: Hazai -0,5", 2, 0, rec))
        assertEquals(listOf(-1), halves("1. félidő: Vendég -0,5", 2, 0, rec))
    }

    @Test
    fun europeanHandicap() {
        assertEquals(true, BetMarkets.partWins("Európai hendikep -2: Hazai", 3, 0))
        assertEquals(true, BetMarkets.partWins("Európai hendikep -2: Döntetlen", 2, 0))
        assertEquals(true, BetMarkets.partWins("Európai hendikep -2: Vendég", 1, 0))
        assertEquals(false, BetMarkets.partWins("Európai hendikep -2: Hazai", 2, 0))
        assertEquals(true, BetMarkets.partWins("Európai hendikep +1: Hazai", 1, 1))
    }

    @Test
    fun halfTimeSinglesAndBuilders() {
        val rec = MatchStatRecord(matchId = "1", homeId = "", homeName = "", awayId = "", awayName = "", htHome = 0, htAway = 1)
        assertEquals(true, BetMarkets.partWins("1. félidő: Vendég", 2, 1, rec))
        assertEquals(true, BetMarkets.evaluate(BetMarkets.BUILDER, "1. félidő: Vendég + 1. félidő: Kevesebb mint 1,5", 2, 1, rec))
        assertEquals(false, BetMarkets.evaluate(BetMarkets.BUILDER, "1. félidő: Vendég + 1. félidő: Több mint 1,5", 2, 1, rec))
        assertNull(BetMarkets.evaluate(BetMarkets.BUILDER, "1. félidő: Vendég + 1. félidő: Több mint 1,5", 2, 1, null))
        assertTrue(BetMarkets.needsRecord(BetMarkets.BUILDER, "1. félidő: Vendég + 1. félidő: Több mint 1,5"))
        assertTrue(BetMarkets.needsRecord(BetMarkets.ASIAN, "1. félidő: Hazai -0,5"))
        assertFalse(BetMarkets.needsRecord(BetMarkets.ASIAN, "Hazai -0,5"))
    }

    @Test
    fun secondHalfBuilders() {
        val rec = MatchStatRecord(matchId = "1", homeId = "", homeName = "", awayId = "", awayName = "", htHome = 0, htAway = 1)
        // 2. félidő: 2-0 (végeredmény 2-1, félidő 0-1)
        assertEquals(true, BetMarkets.evaluate(BetMarkets.BUILDER, "2. félidő: Hazai + 2. félidő: Több mint 1,5", 2, 1, rec))
        assertEquals(false, BetMarkets.evaluate(BetMarkets.BUILDER, "2. félidő: Hazai + 2. félidő: Igen", 2, 1, rec))
        assertEquals(true, BetMarkets.evaluate(BetMarkets.BUILDER, "2. félidő: Hazai + 2. félidő: Nem", 2, 1, rec))
        assertNull(BetMarkets.evaluate(BetMarkets.BUILDER, "2. félidő: Hazai + 2. félidő: Nem", 2, 1, null))
        assertTrue(BetMarkets.needsRecord(BetMarkets.BUILDER, "2. félidő: Hazai + 2. félidő: Nem"))
    }

    private fun leg(outcome: String, odd: Double) = SlipLeg(
        matchId = "m", homeTeam = "A", awayTeam = "B", market = BetMarkets.ASIAN, outcome = outcome,
        odd = odd, modelProb = 0.5, marketProb = 0.5
    )

    @Test
    fun settlingAsianLegs() {
        val win = SlipStore.settledLeg(leg("Hazai -0,5", 2.0), 1, 0, null)!!
        assertEquals(true, win.won); assertEquals(2.0, win.odd, 1e-9)
        val loss = SlipStore.settledLeg(leg("Hazai -0,5", 2.0), 0, 0, null)!!
        assertEquals(false, loss.won)
        val push = SlipStore.settledLeg(leg("Hazai -1", 2.0), 2, 1, null)!!
        assertEquals(true, push.voided); assertEquals(1.0, push.odd, 1e-9); assertEquals(2.0, push.originalOdd!!, 1e-9)
        val halfWin = SlipStore.settledLeg(leg("Hazai +0,25", 2.0), 0, 0, null)!!
        assertEquals(true, halfWin.won); assertEquals(1.5, halfWin.odd, 1e-9)    // (2,0 + 1,0) / 2
        val halfLoss = SlipStore.settledLeg(leg("Hazai -0,25", 2.0), 0, 0, null)!!
        assertEquals(true, halfLoss.won); assertEquals(0.5, halfLoss.odd, 1e-9)
        assertNull(SlipStore.settledLeg(leg("Hazai -0,5", 2.0).copy(outcome = "ismeretlen"), 1, 0, null))
        assertNotNull(SlipStore.settledLeg(leg("Hazai -0,5", 2.0).copy(market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai"), 1, 0, null))
    }
}
