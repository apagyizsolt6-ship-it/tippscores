package com.example.tippscores

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.domain.LiveScore
import com.example.tippscores.domain.SlipComparer
import com.example.tippscores.domain.SlipLiveSummary
import com.example.tippscores.domain.SystemBets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemBetsTest {

    private fun leg(id: String, odd: Double, prob: Double = 0.5, won: Boolean? = null, outcome: String = "Hazai") = SlipLeg(
        matchId = id, homeTeam = "H$id", awayTeam = "A$id", market = "Mérkőzés kimenetele (1X2)",
        outcome = outcome, odd = odd, modelProb = prob, marketProb = prob, won = won
    )

    private fun named(name: String) = SystemBets.NAMED.first { it.name == name }

    @Test
    fun betCountsMatchTheClassicSystems() {
        assertEquals(4, named("Trixie").betCount)
        assertEquals(7, named("Patent").betCount)
        assertEquals(11, named("Yankee").betCount)
        assertEquals(15, named("Lucky 15").betCount)
        assertEquals(26, named("Canadian (Super Yankee)").betCount)
        assertEquals(31, named("Lucky 31").betCount)
        assertEquals(57, named("Heinz").betCount)
        assertEquals(63, named("Lucky 63").betCount)
        assertEquals(120, named("Super Heinz").betCount)
        assertEquals(247, named("Goliath").betCount)
    }

    @Test
    fun availableTypesDependOnLegCount() {
        assertTrue(SystemBets.available(2).isEmpty())
        val three = SystemBets.available(3).map { it.name }
        assertTrue("Trixie" in three && "Patent" in three && "Rendszer 2/3" in three)
        assertTrue(SystemBets.available(9).isEmpty())
    }

    @Test
    fun trixieMaxReturnIsAllCombinations() {
        val legs = listOf(leg("1", 2.0), leg("2", 3.0), leg("3", 4.0))
        val calc = SystemBets.calc(legs, listOf(2, 3), 40.0)
        // egy fogadás tétje 10; kettesek: 6 + 8 + 12 = 26, hármas: 24
        assertEquals(4, calc.bets)
        assertEquals(10.0, calc.unitStake, 1e-9)
        assertEquals(500.0, calc.maxReturn, 1e-6)
    }

    @Test
    fun trixieNeedsTwoWinnersToPay() {
        val legs = listOf(leg("1", 2.0), leg("2", 2.0), leg("3", 2.0))
        val calc = SystemBets.calc(legs, listOf(2, 3), 40.0)
        assertEquals(0.0, calc.worstReturnByWins[0], 1e-9)
        assertEquals(0.0, calc.worstReturnByWins[1], 1e-9)
        assertEquals(40.0, calc.worstReturnByWins[2], 1e-9) // egy kettes: 10 * 4
        assertEquals(2, calc.breakEvenWins)
    }

    @Test
    fun patentPaysWithOneWinner() {
        val legs = listOf(leg("1", 2.0), leg("2", 2.0), leg("3", 2.0))
        val calc = SystemBets.calc(legs, listOf(1, 2, 3), 70.0)
        assertTrue(calc.worstReturnByWins[1] > 0.0)
    }

    @Test
    fun systemSlipSettlesAfterAllLegsAreDecided() {
        val open = Slip(
            id = "s1", createdAt = 1L, stake = 40,
            legs = listOf(leg("1", 2.0, won = true), leg("2", 2.0, won = true), leg("3", 2.0)),
            system = "Trixie", systemSizes = listOf(2, 3)
        )
        assertEquals(SlipStatus.OPEN, open.status)

        val done = open.copy(legs = open.legs.map { if (it.won == null) it.copy(won = false) else it })
        assertEquals(SlipStatus.WON, done.status)
        assertEquals(40.0, done.payout, 1e-9)
    }

    @Test
    fun partialReturnIsStillALossWithCorrectProfit() {
        val slip = Slip(
            id = "s2", createdAt = 1L, stake = 40,
            legs = listOf(leg("1", 1.5, won = true), leg("2", 1.5, won = true), leg("3", 1.5, won = false)),
            system = "Trixie", systemSizes = listOf(2, 3)
        )
        // csak a 1+2 kettes nyer: 10 * 2.25 = 22.5 < 40
        assertEquals(SlipStatus.LOST, slip.status)
        assertEquals(22.5, slip.payout, 1e-9)
        assertEquals(-17.5, slip.profit!!, 1e-9)
    }

    @Test
    fun plainSlipsKeepTheirBehaviour() {
        val slip = Slip("p", 1L, 100, listOf(leg("1", 2.0, won = true), leg("2", 1.5, won = true)))
        assertEquals(SlipStatus.WON, slip.status)
        assertEquals(300.0, slip.payout, 1e-9)
        assertEquals(1, slip.betCount)
    }

    @Test
    fun comparerFindsSharedAndOppositeTips() {
        val a = Slip("a", 1L, 100, listOf(leg("1", 2.0), leg("2", 2.0)))
        val b = Slip("b", 1L, 100, listOf(leg("1", 2.0), leg("2", 3.0, outcome = "Vendég")))
        val result = SlipComparer.compare(a, b)
        assertEquals(1, result.sameTip.size)
        assertEquals(1, result.oppositeTip.size)
        assertTrue(result.verdict.isNotEmpty())
    }

    @Test
    fun liveSummaryCountsLegStates() {
        val slip = Slip(
            "x", 1L, 100,
            listOf(
                leg("1", 2.0, won = true),
                leg("2", 2.0),
                leg("3", 2.0)
            )
        )
        val scores = mapOf("2" to LiveScore(1, 0, finished = false, status = "63", live = true))
        val view = SlipLiveSummary.build(slip, scores)
        assertTrue(view.headline.contains("1 bejött"))
        assertTrue(view.headline.contains("1 nyerésre áll"))
        assertTrue(view.headline.contains("1 vár"))
        assertTrue(view.anyLive)
        assertEquals(3, view.lines.size)
        assertNotNull(view.title)
    }
}
