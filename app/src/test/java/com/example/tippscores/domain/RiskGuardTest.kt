package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskGuardTest {

    private fun leg(id: String, league: String = "L", won: Boolean? = null) = SlipLeg(
        matchId = id, homeTeam = "H$id", awayTeam = "A$id", leagueName = league,
        market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai",
        odd = 2.0, modelProb = 0.55, marketProb = 0.5, won = won
    )

    private fun slip(id: String, at: Long, stake: Int, won: Boolean?) =
        Slip(id, at, stake, listOf(leg(id, won = won)))

    @Test
    fun bigStakeIsWarned() {
        val warnings = RiskGuard.checkDraft(listOf(leg("1")), stake = 10_000, bankroll = 100_000.0, allSlips = emptyList())
        assertTrue(warnings.any { it.severity == 2 })
    }

    @Test
    fun smallStakeIsFine() {
        val warnings = RiskGuard.checkDraft(listOf(leg("1")), stake = 1_000, bankroll = 100_000.0, allSlips = emptyList())
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun threeLegsInSameLeagueGetInfo() {
        val legs = listOf(leg("1"), leg("2"), leg("3"))
        val warnings = RiskGuard.checkDraft(legs, stake = 0, bankroll = 0.0, allSlips = emptyList())
        assertTrue(warnings.any { it.text.contains("ugyanabból a bajnokságból") })
    }

    @Test
    fun losingStreakCountsFromNewest() {
        val slips = listOf(
            slip("a", 1, 100, true),
            slip("b", 2, 100, false),
            slip("c", 3, 100, false),
            slip("d", 4, 100, false)
        )
        assertEquals(3, RiskGuard.losingStreak(slips))
    }

    @Test
    fun openStakeShareInSnapshot() {
        val now = 1_000_000L
        val slips = listOf(slip("a", now - 10, 30_000, null))
        val snap = RiskGuard.snapshot(slips, initialBankroll = 100_000, now = now)
        assertEquals(1, snap.openCount)
        assertEquals(0.30, snap.exposureShare!!, 1e-9)
        assertTrue(snap.warnings.any { it.severity == 2 })
    }
}
