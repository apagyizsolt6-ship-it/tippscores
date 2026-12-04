package com.example.tippscores

import com.example.tippscores.data.model.LiveOdds
import com.example.tippscores.data.model.LiveOddsLine
import com.example.tippscores.data.model.LiveOddsMarket
import com.example.tippscores.data.model.LiveOddsMatch
import com.example.tippscores.domain.LiveOddsBoard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveOddsBoardTest {

    private fun line(name: String, odd: Double, handicap: String? = null, suspended: Boolean = false) =
        LiveOddsLine(id = name, name = name, odd = odd, suspended = suspended, handicap = handicap)

    private fun odds(vararg markets: LiveOddsMarket, minute: String = "67") =
        LiveOdds(minute = minute, score = "1:1", markets = markets.toList())

    private fun market(name: String, vararg lines: LiveOddsLine, suspended: Boolean = false) =
        LiveOddsMarket(id = name, name = name, suspended = suspended, lines = lines.toList())

    private fun match(id: String, o: LiveOdds) = LiveOddsMatch(id, "A", "B", "1", "Liga", o)

    @Test
    fun resultMarketReadsThreeSlots() {
        val o = odds(market("Fulltime Result", line("Home", 2.1), line("Draw", 3.2), line("Away", 3.6)))
        val r = LiveOddsBoard.result(o)!!
        assertEquals(2.1, r.first!!, 1e-9)
        assertEquals(3.2, r.second!!, 1e-9)
        assertEquals(3.6, r.third!!, 1e-9)
    }

    @Test
    fun resultIgnoresHandicapAndHalfMarkets() {
        val o = odds(
            market("3-Way Handicap", line("Home", 2.0), line("Draw", 3.0), line("Away", 3.0)),
            market("1st Half Fulltime Result", line("Home", 2.0), line("Draw", 3.0), line("Away", 3.0))
        )
        assertNull(LiveOddsBoard.result(o))
    }

    @Test
    fun suspendedLineGivesNull() {
        val o = odds(market("Fulltime Result", line("Home", 2.1, suspended = true), line("Draw", 3.2), line("Away", 3.6)))
        val r = LiveOddsBoard.result(o)!!
        assertNull(r.first)
        assertNotNull(r.second)
    }

    @Test
    fun totalFindsLine25() {
        val o = odds(
            market(
                "Goals Over/Under",
                line("Over", 1.5, "1.5"), line("Under", 2.5, "1.5"),
                line("Over", 2.1, "2.5"), line("Under", 1.7, "2.5")
            )
        )
        val t = LiveOddsBoard.total(o)!!
        assertEquals(2.1, t.first!!, 1e-9)
        assertEquals(1.7, t.second!!, 1e-9)
        assertNull(LiveOddsBoard.total(o, 3.5))
    }

    @Test
    fun bttsReadsYesNo() {
        val o = odds(market("Both Teams To Score", line("Yes", 1.8), line("No", 2.0)))
        val b = LiveOddsBoard.btts(o)!!
        assertEquals(1.8, b.first!!, 1e-9)
        assertEquals(2.0, b.second!!, 1e-9)
    }

    @Test
    fun movesAreStickyUntilNextChange() {
        val first = mapOf("m|r0" to 2.0)
        val rise = LiveOddsBoard.updateMoves(first, mapOf("m|r0" to 2.2), emptyMap())
        assertEquals(1, rise["m|r0"])
        val same = LiveOddsBoard.updateMoves(mapOf("m|r0" to 2.2), mapOf("m|r0" to 2.2), rise)
        assertEquals(1, same["m|r0"])
        val fall = LiveOddsBoard.updateMoves(mapOf("m|r0" to 2.2), mapOf("m|r0" to 2.0), same)
        assertEquals(-1, fall["m|r0"])
    }

    @Test
    fun bigMoveNeedsFivePercent() {
        assertTrue(LiveOddsBoard.bigMove(2.0, 2.2))
        assertFalse(LiveOddsBoard.bigMove(2.0, 2.05))
        assertFalse(LiveOddsBoard.bigMove(null, 2.0))
    }

    @Test
    fun sortPutsMineFirstThenLaterMinute() {
        val a = match("a", odds(minute = "10"))
        val b = match("b", odds(minute = "80"))
        val c = match("c", odds(minute = "30"))
        val sorted = LiveOddsBoard.sort(listOf(a, b, c), setOf("c"))
        assertEquals(listOf("c", "b", "a"), sorted.map { it.mainId })
    }

    @Test
    fun snapshotCollectsAllMarkets() {
        val o = odds(
            market("Fulltime Result", line("Home", 2.1), line("Draw", 3.2), line("Away", 3.6)),
            market("Both Teams To Score", line("Yes", 1.8), line("No", 2.0))
        )
        val s = LiveOddsBoard.snapshot(match("x", o))
        assertEquals(5, s.size)
        assertEquals(1.8, s["x|y"]!!, 1e-9)
    }
}
