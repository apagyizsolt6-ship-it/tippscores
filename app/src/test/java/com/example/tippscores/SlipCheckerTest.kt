package com.example.tippscores

import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.FormMatch
import com.example.tippscores.domain.RestDays
import com.example.tippscores.domain.SlipChecker
import com.example.tippscores.domain.WhatIfFilter
import com.example.tippscores.domain.WhatIfSimulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipCheckerTest {

    private fun leg(id: String, home: String, away: String, outcome: String = "Hazai", league: String = "L") =
        SlipLeg(
            matchId = id, homeTeam = home, awayTeam = away, leagueName = league,
            market = "Mérkőzés kimenetele (1X2)", outcome = outcome, odd = 2.0,
            modelProb = 0.5, marketProb = 0.5
        )

    @Test
    fun independentLegsHaveNoWarnings() {
        val check = SlipChecker.check(listOf(leg("1", "A", "B", league = "X"), leg("2", "C", "D", "Vendég", "Y")))
        assertTrue(!check.hasWarnings)
        assertEquals(check.independentChance, check.cautiousChance, 1e-9)
    }

    @Test
    fun sameTeamLowersCautiousChance() {
        val check = SlipChecker.check(listOf(leg("1", "A", "B"), leg("2", "C", "A", "Vendég")))
        assertTrue(check.hasWarnings)
        assertTrue(check.cautiousChance < check.independentChance)
    }

    @Test
    fun sameMatchIsWarned() {
        val check = SlipChecker.check(listOf(leg("1", "A", "B"), leg("1", "A", "B", "Döntetlen")))
        assertTrue(check.warnings.any { it.contains("Ugyanaz a meccs") })
    }

    private fun logged(odd: Double, prob: Double, conf: Int, won: Boolean) = LoggedValueTip(
        key = "k$odd$prob$conf$won", matchId = "m", league = "L", homeTeam = "H", awayTeam = "A",
        market = "1X2", outcome = "Hazai", odd = odd, prob = prob, createdAt = 1L,
        finalHome = if (won) 1 else 0, finalAway = 0, conf = conf
    )

    @Test
    fun whatIfFiltersByConfidence() {
        val tips = listOf(logged(2.0, 0.6, 80, true), logged(2.0, 0.6, 40, false))
        val all = WhatIfSimulator.simulate(tips, WhatIfFilter())
        val strong = WhatIfSimulator.simulate(tips, WhatIfFilter(minConfidence = 60))
        assertEquals(2, all.count)
        assertEquals(1, strong.count)
        assertEquals(1, strong.excluded)
    }

    @Test
    fun restDaysFactorAndParsing() {
        assertEquals(1.0, RestDays.factor(5), 1e-9)
        assertTrue(RestDays.factor(2) < 1.0)
        assertNull(RestDays.parseDate("abc"))
        val now = RestDays.parseDate("10.12.2025")!! + 3600_000L
        val form = listOf(FormMatch("07.12.2025", "X", true, 1, 0), FormMatch("01.12.2025", "Y", true, 1, 0))
        assertEquals(3, RestDays.daysSinceLast(form, now))
    }
}
