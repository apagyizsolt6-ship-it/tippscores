package com.example.tippscores

import com.example.tippscores.domain.SlipPreset
import com.example.tippscores.domain.SlipPresets
import com.example.tippscores.domain.ValueTip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipPresetsTest {

    private fun tip(id: String, odd: Double, model: Double, market: Double, conf: Int = 70) = ValueTip(
        matchId = id, leagueName = "L", homeTeam = "H$id", awayTeam = "A$id", kickoff = "20:00",
        market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai",
        modelProb = model, marketProb = market, odd = odd, bookmaker = null, confidence = conf
    )

    @Test
    fun safe_picksHighestChance_onePerMatch() {
        val tips = listOf(
            tip("1", 1.6, 0.70, 0.60),
            tip("1", 1.9, 0.60, 0.50),
            tip("2", 1.5, 0.75, 0.65),
            tip("3", 1.7, 0.66, 0.58),
            tip("4", 2.4, 0.50, 0.40)
        )
        val picked = SlipPresets.build(SlipPreset.SAFE, tips)
        assertEquals(3, picked.size)
        assertEquals(listOf("2", "1", "3"), picked.map { it.matchId })
    }

    @Test
    fun tooFewTips_returnsEmpty() {
        assertTrue(SlipPresets.build(SlipPreset.BOMB, listOf(tip("1", 2.0, 0.6, 0.5))).isEmpty())
    }

    @Test
    fun lowConfidence_isExcluded() {
        val tips = listOf(tip("1", 2.0, 0.6, 0.5, conf = 30), tip("2", 2.0, 0.6, 0.5, conf = 30))
        assertTrue(SlipPresets.build(SlipPreset.BALANCED, tips).isEmpty())
    }
}
