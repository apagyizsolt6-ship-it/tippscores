package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BetJournalTest {

    private fun leg(won: Boolean, odd: Double = 2.0, market: String = "Mérkőzés kimenetele (1X2)") = SlipLeg(
        matchId = "m", homeTeam = "A", awayTeam = "B", market = market, outcome = "Hazai",
        odd = odd, modelProb = 0.5, marketProb = 0.5, won = won
    )

    private fun slip(id: String, won: Boolean, stake: Int = 1000, bookmaker: String? = null, at: Long = 1_000_000_000_000L) =
        Slip(id = id, createdAt = at, stake = stake, legs = listOf(leg(won)), bookmaker = bookmaker)

    @Test
    fun totalsAndRoi() {
        val a = BetJournalAnalyzer.build(listOf(slip("1", true), slip("2", false)), null, null)
        assertEquals(2, a.total.count)
        assertEquals(1, a.total.wins)
        assertEquals(2000.0, a.total.staked, 0.001)
        assertEquals(2000.0, a.total.returned, 0.001)
        assertEquals(0.0, a.total.profit, 0.001)
    }

    @Test
    fun bookmakerFilter() {
        val slips = listOf(slip("1", true, bookmaker = "Tippmix"), slip("2", false, bookmaker = "Bet365"))
        val a = BetJournalAnalyzer.build(slips, null, "Tippmix")
        assertEquals(1, a.total.count)
        assertTrue(a.bookmakers.contains("Bet365"))
    }

    @Test
    fun periodFilterExcludesOld() {
        val now = 2_000_000_000_000L
        val old = slip("1", true, at = now - 100 * 86_400_000L)
        val recent = slip("2", true, at = now - 2 * 86_400_000L)
        val a = BetJournalAnalyzer.build(listOf(old, recent), 30, null, now)
        assertEquals(1, a.total.count)
    }

    @Test
    fun legSectionsPresent() {
        val a = BetJournalAnalyzer.build(listOf(slip("1", true)), null, null)
        assertTrue(a.sections.any { it.perLeg })
    }
}
