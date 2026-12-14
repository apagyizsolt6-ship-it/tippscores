package com.example.tippscores

import com.example.tippscores.data.repository.TippmixBook
import com.example.tippscores.data.repository.TmOtherRow
import com.example.tippscores.ui.components.TM_CAT_COMBO
import com.example.tippscores.ui.components.TM_CAT_GOALS
import com.example.tippscores.ui.components.TM_CAT_OTHER
import com.example.tippscores.ui.components.TM_CAT_RESULT
import com.example.tippscores.ui.components.buildTippmixTickets
import com.example.tippscores.ui.components.tmHalfLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TippmixTicketsTest {

    private val tm = TippmixBook(
        x12 = listOf(1.29, 4.65, 7.25),
        btts = listOf(2.0, 1.82),
        totals = mapOf("1.5" to listOf(1.3, 3.2), "2.5" to listOf(1.76, 2.23), "3" to listOf(2.0, 1.8)),
        combos = mapOf("2.5" to mapOf("yes/over" to 2.05, "no/under" to 2.35)),
        other = mapOf("Correct Score" to listOf(TmOtherRow(null, mapOf("1:0" to 7.0, "2:0" to 6.0))))
    )
    private val pro = TippmixBook(
        x12 = listOf(1.38, 4.95, 7.75),
        totals = mapOf("2.5" to listOf(1.80, 2.20)),
        dnb = listOf(1.1, 6.0)
    )

    @Test
    fun halfLines() {
        assertEquals("2,5", tmHalfLine("2.5"))
        assertEquals("0,5", tmHalfLine("0.5"))
        assertNull(tmHalfLine("3"))
        assertNull(tmHalfLine("abc"))
    }

    @Test
    fun mainTicketsHaveBothBooks() {
        val t = buildTippmixTickets(tm, pro)
        val x12 = t.first { it.title.startsWith("1X2") }
        assertEquals(TM_CAT_RESULT, x12.category)
        assertEquals(1.29, x12.rows[0].tippmix!!, 1e-9)
        assertEquals(1.38, x12.rows[0].pro!!, 1e-9)
        assertNotNull(x12.rows[0].market)
    }

    @Test
    fun linesAreSortedAndOnlyHalfLines() {
        val goals = buildTippmixTickets(tm, pro).filter { it.title.startsWith("Gólszám") }
        assertEquals(listOf("Gólszám 1,5", "Gólszám 2,5"), goals.map { it.title })
        val l25 = goals[1]
        assertEquals(TM_CAT_GOALS, l25.category)
        assertEquals("Gólok száma (2,5)", l25.rows[0].market)
        assertEquals("Több mint 2,5", l25.rows[0].outcome)
        assertEquals(1.76, l25.rows[0].tippmix!!, 1e-9)
        assertEquals(2.20, l25.rows[1].pro!!, 1e-9)
    }

    @Test
    fun comboTicketUsesBuilderMarket() {
        val c = buildTippmixTickets(tm, pro).first { it.category == TM_CAT_COMBO }
        assertEquals("Fogadáskészítő", c.rows[0].market)
        assertEquals("Igen + Több mint 2,5", c.rows[0].outcome)
        assertEquals(2.05, c.rows[0].tippmix!!, 1e-9)
        assertNull(c.rows[0].pro)
    }

    @Test
    fun otherAndDnbAreViewOnly() {
        val t = buildTippmixTickets(tm, pro)
        val dnb = t.first { it.title.startsWith("Döntetlennél") }
        assertTrue(dnb.rows.all { it.market == null })
        val other = t.first { it.category == TM_CAT_OTHER }
        assertEquals("Correct Score", other.title)
        assertTrue(other.rows.all { it.market == null })
        assertEquals(7.0, other.rows[0].tippmix!!, 1e-9)
    }

    @Test
    fun noBooksNoTickets() {
        assertTrue(buildTippmixTickets(null, null).isEmpty())
    }
}
