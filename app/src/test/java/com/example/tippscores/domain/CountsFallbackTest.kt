package com.example.tippscores.domain

import org.junit.Assert.assertTrue
import org.junit.Test

class CountsFallbackTest {
    @Test
    fun defaultCountsGiveCornerAndCardMarkets() {
        val markets = BetMarkets.modelMarkets(1.4, 1.1, BetMarkets.Counts.DEFAULT)
        assertTrue(markets.any { it.title.startsWith("Szögletek száma") })
        assertTrue(markets.any { it.title.startsWith("Büntetőlapok") })
        markets.filter { it.title.startsWith("Szögletek száma") }.forEach { m ->
            m.options.forEach { o -> assertTrue(o.probability in 0.0..1.0) }
            assertTrue(m.options.any { it.probability > 0.0 })
        }
    }

    @Test
    fun defaultCountsAreMarkedAsFallback() {
        assertTrue(BetMarkets.Counts.DEFAULT.fallback)
    }
}
