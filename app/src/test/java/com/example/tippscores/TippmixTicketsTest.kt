package com.example.tippscores

import com.example.tippscores.data.repository.TippmixBook
import com.example.tippscores.data.repository.TmOtherRow
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.ui.components.TM_CAT_COMBO
import com.example.tippscores.ui.components.TM_CAT_GOALS
import com.example.tippscores.ui.components.TM_CAT_HALF
import com.example.tippscores.ui.components.TM_CAT_HCP
import com.example.tippscores.ui.components.TM_CAT_OTHER
import com.example.tippscores.ui.components.TM_CAT_RESULT
import com.example.tippscores.ui.components.buildTippmixTickets
import com.example.tippscores.ui.components.tmHalfLine
import com.example.tippscores.ui.components.tmSigned
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TippmixTicketsTest {

    private fun row(line: String?, vararg p: Pair<String, Double>) = TmOtherRow(line, mapOf(*p))

    private val tm = TippmixBook(
        x12 = listOf(1.29, 4.65, 7.25),
        btts = listOf(2.0, 1.82),
        totals = mapOf("1.5" to listOf(1.3, 3.2), "2.5" to listOf(1.76, 2.23), "2.25" to listOf(1.6, 2.4)),
        combos = mapOf("2.5" to mapOf("yes/over" to 2.05, "no/under" to 2.35)),
        other = mapOf(
            "Spread" to listOf(row("-0.5", "home" to 2.36, "away" to 1.46), row("0.25", "home" to 1.51, "away" to 2.23)),
            "European Handicap" to listOf(row("-2", "home" to 11.5, "draw" to 6.5, "away" to 1.13)),
            "ML HT" to listOf(row(null, "home" to 3.05, "draw" to 2.0, "away" to 3.3)),
            "Result & Totals" to listOf(
                row("2.5", "home/over" to 2.6, "home/under" to 3.1, "draw/under" to 6.5),
                row("1.5", "home/over" to 1.9)
            ),
            "Result & Totals HT" to listOf(row("1.5", "away/over" to 8.5, "draw/under" to 2.43)),
            "Result & Both Teams To Score" to listOf(row(null, "home/yes" to 4.95, "away/no" to 4.3)),
            "Both Teams To Score & Totals" to listOf(row("2.5", "no/over" to 10.0)),
            "Both Teams To Score HT" to listOf(row(null, "yes" to 4.2, "no" to 1.15)),
            "Mystery Market" to listOf(row(null, "home/zzz" to 3.0))
        )
    )
    private val pro = TippmixBook(
        x12 = listOf(1.38, 4.95, 7.75),
        totals = mapOf("2.5" to listOf(1.80, 2.20)),
        dnb = listOf(1.1, 6.0)
    )

    private val all = buildTippmixTickets(tm, pro)

    @Test
    fun halfLinesAndSigns() {
        assertEquals("2,5", tmHalfLine("2.5"))
        assertNull(tmHalfLine("3"))
        assertEquals("-0,25", tmSigned(-0.25))
        assertEquals("+1", tmSigned(1.0))
        assertEquals("0", tmSigned(0.0))
        assertEquals("2,75", tmSigned(2.75, false))
        assertNull(tmSigned(0.1))
    }

    @Test
    fun mainTicketsHaveBothBooks() {
        val x12 = all.first { it.title == "1X2" }
        assertEquals(TM_CAT_RESULT, x12.category)
        assertEquals(1.29, x12.rows[0].tippmix!!, 1e-9)
        assertEquals(1.38, x12.rows[0].pro!!, 1e-9)
    }

    @Test
    fun goalLinesAndAsianTotals() {
        val goals = all.filter { it.title.startsWith("Gólszám ") }.map { it.title }
        assertEquals(listOf("Gólszám 1,5", "Gólszám 2,5"), goals)
        val asian = all.first { it.title.startsWith("Ázsiai gólszám") }
        assertEquals(BetMarkets.ASIAN, asian.rows[0].market)
        assertEquals("Több mint 2,25", asian.rows[0].outcome)
        assertEquals(1.6, asian.rows[0].tippmix!!, 1e-9)
    }

    @Test
    fun dnbIsAsianZeroLine() {
        val dnb = all.first { it.title.startsWith("Döntetlennél") }
        assertEquals("Hazai 0", dnb.rows[0].outcome)
        assertEquals(BetMarkets.ASIAN, dnb.rows[0].market)
        assertEquals(1.1, dnb.rows[0].pro!!, 1e-9)
    }

    @Test
    fun spreadIsMappedForBothTeams() {
        val s = all.first { it.title == "Ázsiai hendikep" }
        assertEquals(TM_CAT_HCP, s.category)
        // a -0,5 vonal: a hazai -0,5, a vendég +0,5
        val home = s.rows.first { it.outcome == "Hazai -0,5" }
        val away = s.rows.first { it.outcome == "Vendég +0,5" }
        assertEquals(2.36, home.tippmix!!, 1e-9)
        assertEquals(1.46, away.tippmix!!, 1e-9)
        assertEquals(BetMarkets.ASIAN, home.market)
        assertNotNull(s.rows.firstOrNull { it.outcome == "Hazai +0,25" })
        assertNotNull(s.rows.firstOrNull { it.outcome == "Vendég -0,25" })
    }

    @Test
    fun europeanHandicapAndHalfTime() {
        val e = all.first { it.title == "Európai hendikep" }
        assertEquals("Európai hendikep -2: Hazai", e.rows.first { it.outcome!!.endsWith("Hazai") }.outcome)
        assertEquals(BetMarkets.PART_SINGLE, e.rows[0].market)
        val ml = all.first { it.title == "1. félidő · 1X2" }
        assertEquals(TM_CAT_HALF, ml.category)
        assertEquals("1. félidő: Hazai", ml.rows[0].outcome)
        assertEquals(3.05, ml.rows[0].tippmix!!, 1e-9)
        val gg = all.first { it.title == "1. félidő · Mindkét csapat szerez gólt" }
        assertEquals("1. félidő: Igen", gg.rows[0].outcome)
    }

    @Test
    fun resultAndTotalsSplitPerLine() {
        val l15 = all.first { it.title == "Eredmény + gólszám 1,5" }
        val l25 = all.first { it.title == "Eredmény + gólszám 2,5" }
        assertEquals(TM_CAT_COMBO, l25.category)
        assertEquals(1, l15.rows.size)
        assertEquals("Hazai + Több mint 1,5", l15.rows[0].outcome)
        assertEquals(BetMarkets.BUILDER, l25.rows[0].market)
        assertEquals("Hazai + Több mint 2,5", l25.rows[0].outcome)
        assertEquals("Hazai és több, mint 2,5", l25.rows[0].label)
        val ht = all.first { it.title == "1. félidő · Eredmény + gólszám 1,5" }
        assertEquals("1. félidő: Vendég + 1. félidő: Több mint 1,5", ht.rows.first { it.tippmix == 8.5 }.outcome)
        val rb = all.first { it.title == "Eredmény + mindkét csapat szerez gólt" }
        assertEquals("Hazai + Igen", rb.rows.first { it.tippmix == 4.95 }.outcome)
    }

    @Test
    fun duplicateBttsTotalsFromOtherIsSkippedAndUnknownIsViewOnly() {
        assertEquals(1, all.count { it.title == "Mindkét csapat szerez gólt + gólszám 2,5" })
        val mystery = all.first { it.title == "Mystery Market" }
        assertEquals(TM_CAT_OTHER, mystery.category)
        assertTrue(mystery.rows.all { it.market == null })
    }

    @Test
    fun noBooksNoTickets() {
        assertTrue(buildTippmixTickets(null, null).isEmpty())
    }

    @Test
    fun goalAndComboCategories() {
        assertEquals(TM_CAT_GOALS, all.first { it.title == "Gólszám 1,5" }.category)
    }

    @Test
    fun secondHalfMarketsAreMappedAndSettleable() {
        val book = TippmixBook(
            other = mapOf(
                "Result & Both Teams To Score 2H" to listOf(row(null, "home/yes" to 6.0, "away/no" to 5.0)),
                "Result & Totals 2H" to listOf(row("1.5", "home/over" to 4.0, "draw/under" to 3.0))
            )
        )
        val tickets = buildTippmixTickets(book, null)
        val btts = tickets.first { it.title == "2. félidő · Eredmény + mindkét csapat szerez gólt" }
        assertEquals(TM_CAT_HALF, btts.category)
        assertEquals(BetMarkets.BUILDER, btts.rows.first { it.outcome == "2. félidő: Hazai + 2. félidő: Igen" }.market)
        val tot = tickets.first { it.title == "2. félidő · Eredmény + gólszám 1,5" }
        assertNotNull(tot.rows.firstOrNull { it.outcome == "2. félidő: Hazai + 2. félidő: Több mint 1,5" })
        assertNotNull(tot.rows.firstOrNull { it.outcome == "2. félidő: Döntetlen + 2. félidő: Kevesebb mint 1,5" })
    }
}
