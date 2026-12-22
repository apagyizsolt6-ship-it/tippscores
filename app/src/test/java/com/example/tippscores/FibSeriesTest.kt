package com.example.tippscores

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.domain.FibConfig
import com.example.tippscores.domain.FibSeries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FibSeriesTest {

    private fun leg(won: Boolean?, voided: Boolean = false, odd: Double = 3.0) = SlipLeg(
        matchId = "m", homeTeam = "H", awayTeam = "A",
        market = "Fogadáskészítő", outcome = "Igen + Több mint 3,5",
        odd = odd, modelProb = 0.3, marketProb = 0.3, won = won, voided = voided
    )

    private fun slip(t: Long, stake: Int, won: Boolean?, tag: String = "1GG35", voided: Boolean = false) =
        Slip("s$t", t, stake, listOf(leg(won, voided)), tags = listOf(tag))

    private val cfg = FibConfig(label = "1GG35", unit = 1000)

    @Test
    fun levels_skipSecondOne() {
        val expected = listOf(1L, 2L, 3L, 5L, 8L, 13L, 21L, 34L)
        expected.forEachIndexed { i, e -> assertEquals(e, FibSeries.units(i + 1)) }
        assertEquals(987L, FibSeries.units(15))
    }

    @Test
    fun winResetsLevel_lossRaises() {
        val s = listOf(
            slip(1, 1000, false), slip(2, 2000, false), slip(3, 3000, true), slip(4, 1000, false)
        )
        val st = FibSeries.replay(s, cfg)
        assertEquals(2, st.level)
        assertEquals(1000.0, st.cumLoss, 0.001)
        assertEquals(1, st.wins)
    }

    @Test
    fun voidKeepsLevel_openIsPending() {
        val s = listOf(slip(1, 1000, false), slip(2, 2000, true, voided = true), slip(3, 2000, null))
        val st = FibSeries.replay(s, cfg)
        assertEquals(2, st.level)
        assertNotNull(st.pending)
    }

    @Test
    fun otherTagIgnored() {
        val st = FibSeries.replay(listOf(slip(1, 1000, false, tag = "2GG35")), cfg)
        assertEquals(1, st.level)
        assertNull(st.pending)
    }

    @Test
    fun recoveryFromLevel16() {
        val losses = (1..15).map { slip(it.toLong(), FibSeries.baseStake(it, 1000).toInt(), false) }
        val st = FibSeries.replay(losses, cfg)
        assertEquals(16, st.level)
        val adv = FibSeries.advice(st, cfg, 3.0)
        assertTrue(adv.recovery)
        assertTrue(adv.stake * 2.0 >= st.cumLoss)
        assertTrue(adv.netIfWin!! >= 0.0)
    }

    @Test
    fun levelTable_netGrowsWithLevel() {
        val st = FibSeries.replay(listOf(slip(1, 1000, false)), cfg)
        val rows = FibSeries.levelTable(st, cfg, 3.0, 3)
        assertEquals(2, rows[0].level)
        assertEquals(2000L, rows[0].stake)
        assertEquals(3000L, rows[1].stake)
        assertEquals(2000.0 * 2.0 - 1000.0, rows[0].netIfWin, 0.001)
    }

    @Test
    fun rounds_finishedAndOpen() {
        val s = listOf(slip(1, 1000, false), slip(2, 2000, true), slip(3, 1000, false))
        val rep = FibSeries.report(s, cfg)
        assertEquals(2, rep.rounds.size)
        assertTrue(rep.rounds[0].finished)
        assertEquals(2, rep.rounds[0].levels)
        assertTrue(!rep.rounds[1].finished)
        assertEquals(3, rep.points.size)
    }

    @Test
    fun marketFilter_ignoresOtherMarkets() {
        val other = Slip("x", 5L, 1000, listOf(leg(false).copy(outcome = "Hazai")), tags = listOf("1GG35"))
        val c = cfg.copy(market = "gg35")
        assertEquals(1, FibSeries.replay(listOf(other), c).level)
        assertEquals(2, FibSeries.replay(listOf(slip(6, 1000, false)), c).level)
    }

    @Test
    fun risk_sumsOpenStakes() {
        val r = FibSeries.risk(listOf(slip(1, 3000, null)), listOf(cfg))
        assertEquals(3000.0, r.openStake, 0.001)
        assertEquals(1, r.openCount)
    }

    @Test
    fun presetTables_values() {
        val c55 = cfg.copy(mode = 1)
        val c75 = cfg.copy(mode = 2)
        assertEquals(listOf(1000L, 2000L, 3000L, 4000L, 6000L, 9000L, 13000L, 19000L, 28000L, 41000L), FibSeries.table(c55))
        assertEquals(listOf(1000L, 2000L, 3000L, 4000L, 5000L, 6000L, 8000L, 11000L, 15000L, 20000L), FibSeries.table(c75))
        assertEquals(5.5, FibSeries.targetOdd(c55), 1e-9)
        assertEquals(7.5, FibSeries.targetOdd(c75), 1e-9)
        assertEquals(126000L, FibSeries.table(c55)!!.sum())
        assertEquals(75000L, FibSeries.table(c75)!!.sum())
    }

    @Test
    fun tableMode_scalesWithUnit() {
        assertEquals(2000L, FibSeries.stakeAt(cfg.copy(mode = 2, unit = 2000), 1))
        assertEquals(8000L, FibSeries.stakeAt(cfg.copy(mode = 2, unit = 1000), 7))
    }

    @Test
    fun tableMode_continuesAfterLastLevelLoss() {
        // Egyéni tábla célszorzó nélkül: a tábla után nem indul újra, az utolsó tét ismétlődik
        val c = cfg.copy(mode = 3, custom = listOf(1000L, 2000L, 3000L))
        val s = listOf(slip(1, 1000, false), slip(2, 2000, false), slip(3, 3000, false))
        val st = FibSeries.replay(s, c)
        assertEquals(4, st.level)
        assertEquals(6000.0, st.cumLoss, 0.001)
        assertEquals(3, st.losses)
        assertEquals(4, FibSeries.nextLevel(c, 3))
        // Szorzó nélkül (ha a szelvényeken sincs) az utolsó tét ismétlődik
        assertEquals(3000L, FibSeries.beyond(c, 6000.0, null))
        // Ismert szorzóval a visszahozó tét: (6000 + 1000) / (3,0 − 1) = 3500
        val adv = FibSeries.advice(st, c, 3.0)
        assertEquals(3500, adv.stake)
        assertEquals(1000.0, adv.netIfWin!!, 0.001)
        // Célszorzós táblánál magától is számol
        val t = c.copy(targetOdd = 3.0)
        assertEquals(3500L, FibSeries.stakeAt(t, 4))
        assertEquals(listOf(1000L, 2000L, 3000L, 3500L, 5250L), FibSeries.extended(t, 5))
    }

    @Test
    fun presetTable_extraLevels() {
        val c = cfg.copy(mode = 1, extra = listOf(60000L, 90000L))
        val tb = FibSeries.table(c)!!
        assertEquals(12, tb.size)
        assertEquals(90000L, FibSeries.stakeAt(c, 12))
        // A 10. szint elvesztése után a 11. (hozzáadott) szint jön, nem az 1.
        val s = (1..10).map { slip(it.toLong(), tb[it - 1].toInt(), false) }
        val st = FibSeries.replay(s, c)
        assertEquals(11, st.level)
        assertEquals(60000, FibSeries.advice(st, c, null).stake)
        // A javasolt következő szint: (126 000 + 1 000) / 4,5 = 28 230, de legalább az utolsó tét (41 000)
        assertEquals(41000L, FibSeries.suggestNext(FibSeries.table(cfg.copy(mode = 1))!!, 5.5))
        assertEquals(7000L, FibSeries.suggestNext(listOf(1000L, 2000L, 3000L), 2.0))
        assertEquals(3000L, FibSeries.suggestNext(listOf(1000L, 2000L, 3000L), 0.0))
        assertEquals(90000L, FibSeries.suggestNext(tb, 5.5))
        // A 13. szint (a hozzáadottakon túl) a célszorzóból számolt
        val st13 = FibSeries.replay(s + slip(11, 60000, false) + slip(12, 90000, false), c)
        assertEquals(13, st13.level)
        assertTrue(FibSeries.advice(st13, c, null).stake >= 90000)
    }

    @Test
    fun tableMode_winResetsAndAdviceUsesTable() {
        val c = cfg.copy(mode = 1)
        val s = listOf(slip(1, 1000, false), slip(2, 2000, false), slip(3, 3000, false))
        val st = FibSeries.replay(s, c)
        assertEquals(4, st.level)
        assertEquals(6000.0, st.cumLoss, 0.001)
        assertEquals(4000, FibSeries.advice(st, c, null).stake)
        val won = FibSeries.replay(s + slip(4, 4000, true), c)
        assertEquals(1, won.level)
    }

    @Test
    fun customMode_withoutTableFallsBackToClassic() {
        val c = cfg.copy(mode = 3, custom = null)
        assertNull(FibSeries.table(c))
        assertEquals(5000L, FibSeries.stakeAt(c, 4))
    }
}
