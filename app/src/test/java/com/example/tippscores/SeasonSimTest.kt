package com.example.tippscores

import com.example.tippscores.domain.SeasonSim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonSimTest {

    @Test
    fun alwaysWinning_growsDeterministically() {
        val r = SeasonSim.simulate(10_000.0, 1_000.0, 2.0, 1.0, 10, runs = 200)
        assertEquals(20_000.0, r.p50, 0.001)
        assertEquals(0.0, r.lossChance, 0.0)
        assertEquals(0.0, r.ruinChance, 0.0)
        assertEquals(11, r.p50Path.size)
        assertEquals(10_000.0, r.p50Path[0], 0.001)
    }

    @Test
    fun neverWinning_losesStakeEachTime() {
        val r = SeasonSim.simulate(10_000.0, 1_000.0, 2.0, 0.0, 5, runs = 200)
        assertEquals(5_000.0, r.p50, 0.001)
        assertEquals(1.0, r.lossChance, 0.0)
    }

    @Test
    fun badOdds_loseOnAverage_andSpreadIsOrdered() {
        // 40% * 2.0 = 0.8 várható megtérülés: veszteséges
        val r = SeasonSim.simulate(100_000.0, 2_000.0, 2.0, 0.40, 100, runs = 1000)
        assertTrue(r.p10 <= r.p50 && r.p50 <= r.p90)
        assertTrue(r.p50 < 100_000.0)
        assertTrue(r.lossChance > 0.5)
    }

    @Test
    fun ruin_whenBankrollTooSmall() {
        val r = SeasonSim.simulate(1_500.0, 1_000.0, 2.0, 0.0, 3, runs = 100)
        assertEquals(1.0, r.ruinChance, 0.0)
    }
}
