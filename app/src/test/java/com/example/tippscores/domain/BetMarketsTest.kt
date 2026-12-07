package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BetMarketsTest {

    @Test
    fun doubleChanceEvaluation() {
        val m = BetMarkets.DOUBLE_CHANCE
        assertEquals(true, SlipStore.evaluate(m, BetMarkets.DC_HOME, 1, 1))
        assertEquals(false, SlipStore.evaluate(m, BetMarkets.DC_HOME, 0, 1))
        assertEquals(true, SlipStore.evaluate(m, BetMarkets.DC_AWAY, 0, 0))
        assertEquals(false, SlipStore.evaluate(m, BetMarkets.DC_NO_DRAW, 2, 2))
        assertEquals(true, SlipStore.evaluate(m, BetMarkets.DC_NO_DRAW, 2, 0))
    }

    @Test
    fun goalLineEvaluation() {
        val m = BetMarkets.LINE_PREFIX + "1,5"
        assertEquals(true, SlipStore.evaluate(m, "Több mint 1,5", 1, 1))
        assertEquals(false, SlipStore.evaluate(m, "Több mint 1,5", 1, 0))
        assertEquals(true, SlipStore.evaluate(m, "Kevesebb mint 1,5", 0, 1))
        assertEquals(true, SlipStore.evaluate(BetMarkets.LINE_PREFIX + "3,5", "Több mint 3,5", 3, 1))
        assertEquals(true, SlipStore.evaluate(BetMarkets.LINE_PREFIX + "0,5", "Kevesebb mint 0,5", 0, 0))
        assertNull(SlipStore.evaluate(m, "Valami", 1, 1))
    }

    @Test
    fun builderEvaluation() {
        val m = BetMarkets.BUILDER
        val o = "Hazai + Több mint 1,5 + Igen"
        assertEquals(true, SlipStore.evaluate(m, o, 2, 1))
        assertEquals(false, SlipStore.evaluate(m, o, 2, 0))
        assertEquals(false, SlipStore.evaluate(m, o, 1, 2))
        assertNull(SlipStore.evaluate(m, "Hazai + Ismeretlen", 2, 1))
    }

    @Test
    fun feasibility() {
        assertFalse(BetMarkets.feasible(listOf("Hazai", "Vendég")))
        assertFalse(BetMarkets.feasible(listOf("Hazai", "Kevesebb mint 0,5")))
        assertTrue(BetMarkets.feasible(listOf("Hazai", "Több mint 2,5", "Igen")))
    }

    @Test
    fun jointProbabilityIsCorrelated() {
        val lh = 1.6
        val la = 1.1
        val home = BetMarkets.jointProbability(listOf("Hazai"), lh, la)
        val over = BetMarkets.jointProbability(listOf("Több mint 2,5"), lh, la)
        val both = BetMarkets.jointProbability(listOf("Hazai", "Több mint 2,5"), lh, la)
        assertTrue(both < minOf(home, over))
        assertEquals(1.0, BetMarkets.jointProbability(listOf("Hazai vagy döntetlen", "Vendég vagy döntetlen", "Hazai vagy vendég").take(0), lh, la), 1e-6)
    }

    @Test
    fun fitRecoversLambdas() {
        val g = BetMarkets.jointProbability(listOf("Hazai"), 1.8, 0.9)
        val d = BetMarkets.jointProbability(listOf("Döntetlen"), 1.8, 0.9)
        val a = BetMarkets.jointProbability(listOf("Vendég"), 1.8, 0.9)
        val o = BetMarkets.jointProbability(listOf("Több mint 2,5"), 1.8, 0.9)
        val (lh, la) = BetMarkets.fitLambdas(g, d, a, o)
        assertEquals(1.8, lh, 0.25)
        assertEquals(0.9, la, 0.25)
    }

    @Test
    fun estimatedOddRespectsMarginAndBounds() {
        assertEquals(1.84, BetMarkets.estimatedOdd(0.5), 0.001)
        assertEquals(1.01, BetMarkets.estimatedOdd(0.999), 0.001)
        assertEquals(1.01, BetMarkets.estimatedOdd(0.0), 0.001)
    }

    @Test
    fun legacyLineNameStillEvaluates() {
        assertEquals(true, SlipStore.evaluate("Gólvonal 1,5", "Több mint 1,5", 1, 1))
    }

    @Test
    fun newGoalParts() {
        val m = BetMarkets.BUILDER
        assertEquals(true, SlipStore.evaluate(m, "Hazai gól: Több mint 1,5 + Páratlan gólszám", 2, 1))
        assertEquals(false, SlipStore.evaluate(m, "Hazai gól: Több mint 1,5 + Páratlan gólszám", 2, 0))
        assertEquals(true, SlipStore.evaluate(m, "Vendég gól: Kevesebb mint 0,5 + Hazai 2+ góllal nyer", 2, 0))
        assertEquals(false, SlipStore.evaluate(m, "Hazai 2+ góllal nyer", 1, 0))
        assertEquals(true, SlipStore.evaluate(m, "Páros gólszám", 1, 1))
    }

    private fun rec(corners: Int, cards: Int) = MatchStatRecord(
        matchId = "m", homeId = "", homeName = "", awayId = "", awayName = "",
        homeCorners = corners, awayCorners = 0, homeYellow = cards, awayYellow = 0
    )

    @Test
    fun cornerAndCardParts() {
        val m = BetMarkets.BUILDER
        val o = "Hazai + Szöglet: Több mint 9,5 + Lap: Kevesebb mint 4,5"
        assertNull(SlipStore.evaluate(m, o, 2, 0))
        assertEquals(true, SlipStore.evaluateWithStats(m, o, 2, 0, rec(10, 4)))
        assertEquals(false, SlipStore.evaluateWithStats(m, o, 2, 0, rec(9, 4)))
        assertEquals(false, SlipStore.evaluateWithStats(m, o, 2, 0, rec(12, 5)))
        // egy gólalapú rész már elbukott: az adat hiányában is elbukott
        assertEquals(false, SlipStore.evaluate(m, o, 0, 1))
        assertTrue(BetMarkets.needsStats(m, o))
        assertFalse(BetMarkets.needsStats(m, "Hazai + Igen"))
    }

    @Test
    fun countFeasibilityAndProbability() {
        assertFalse(BetMarkets.feasible(listOf("Szöglet: Több mint 10,5", "Szöglet: Kevesebb mint 8,5")))
        assertTrue(BetMarkets.feasible(listOf("Szöglet: Több mint 8,5", "Szöglet: Kevesebb mint 11,5")))
        val counts = BetMarkets.Counts(CountExpectation(5.5, 4.5, 20), CountExpectation(2.0, 2.2, 20))
        val grid = BetMarkets.scoreGrid(1.5, 1.1)
        val pOver = BetMarkets.jointProbability(listOf("Szöglet: Több mint 9,5"), grid, counts)
        val pUnder = BetMarkets.jointProbability(listOf("Szöglet: Kevesebb mint 9,5"), grid, counts)
        assertEquals(1.0, pOver + pUnder, 1e-6)
        val range = BetMarkets.jointProbability(listOf("Szöglet: Több mint 7,5", "Szöglet: Kevesebb mint 11,5"), grid, counts)
        assertTrue(range > 0.3 && range < 1.0)
        // szöglet nélküli várható érték: nem árazható
        assertEquals(0.0, BetMarkets.jointProbability(listOf("Szöglet: Több mint 9,5"), grid, null), 1e-9)
    }

    @Test
    fun liveHelpers() {
        val o = "Hazai + Több mint 2,5 + Igen"
        assertFalse(BetMarkets.anyImpossible(o, 1, 0))
        assertTrue(BetMarkets.anyImpossible("Kevesebb mint 2,5", 2, 1))
        assertTrue(BetMarkets.anyImpossible("Nem", 1, 1))
        val text = BetMarkets.needText(o, 1, 0, "A", "B")
        assertTrue(text.contains("✓ A nyer"))
        assertTrue(text.contains("… Több mint 2,5"))
        val p = BetMarkets.liveProbability("Hazai", 1, 0, 0.4, 0.3)!!
        assertTrue(p > 0.75)
        assertNull(BetMarkets.liveProbability("Szöglet: Több mint 9,5", 1, 0, 0.4, 0.3))
    }

    @Test
    fun suggestionsAreFeasibleAndNotRedundant() {
        val opts = listOf(
            BetMarkets.SuggestOption("1X2", "Hazai"),
            BetMarkets.SuggestOption("DC", BetMarkets.DC_HOME),
            BetMarkets.SuggestOption("G25", "Több mint 2,5"),
            BetMarkets.SuggestOption("BTTS", "Igen"),
            BetMarkets.SuggestOption("G15", "Több mint 1,5")
        )
        val list = BetMarkets.suggestions(opts, 1.6, 1.2)
        assertTrue(list.isNotEmpty())
        list.forEach {
            assertTrue(BetMarkets.feasible(it.parts))
            assertTrue(it.probability in 0.25..0.55)
            // a Hazai és a Hazai vagy döntetlen együtt felesleges
            assertFalse(it.parts.contains("Hazai") && it.parts.contains(BetMarkets.DC_HOME))
        }
    }

    @Test
    fun modelMarketsListEverything() {
        val withCounts = BetMarkets.modelMarkets(1.5, 1.2, BetMarkets.Counts(CountExpectation(5.5, 4.5, 20), null))
        assertTrue(withCounts.any { it.title.startsWith("Szögletek száma") })
        assertFalse(withCounts.any { it.title.startsWith("Büntetőlapok") })
        val without = BetMarkets.modelMarkets(1.5, 1.2, null)
        assertFalse(without.any { it.title.startsWith("Szögletek száma") })
        assertTrue(without.any { it.title == "Páros / páratlan gólszám" })
    }

    @Test
    fun exactGoalsAndLimits() {
        val m = BetMarkets.BUILDER
        assertEquals(true, SlipStore.evaluate(m, "Pontos gólszám: 2 + Hazai", 2, 0))
        assertEquals(false, SlipStore.evaluate(m, "Pontos gólszám: 2 + Hazai", 3, 0))
        assertEquals(true, SlipStore.evaluate(m, "Pontos gólszám: 4+ + Igen", 3, 2))
        assertEquals("Pontos gólszám: 4+", BetMarkets.exactPart(6))
        assertEquals("Pontos gólszám", BetMarkets.kindOf("Pontos gólszám: 1"))
        assertEquals(2, BetMarkets.MIN_PARTS)
        assertEquals(10, BetMarkets.MAX_PARTS)
        assertEquals(4, BetMarkets.MAX_BUILDER_LEGS)
        // Pontos gólszám 0 és Több mint 0,5 kizárja egymást
        assertFalse(BetMarkets.feasible(listOf("Pontos gólszám: 0", "Több mint 0,5")))
    }

    @Test
    fun standaloneCountMarkets() {
        val rec = MatchStatRecord(
            matchId = "m", homeId = "", homeName = "", awayId = "", awayName = "",
            homeCorners = 11, awayCorners = 0, homeYellow = 3, awayYellow = 0
        )
        assertNull(SlipStore.evaluate(BetMarkets.CORNER_MARKET, "Több mint 9,5", 1, 0))
        assertEquals(true, SlipStore.evaluateWithStats(BetMarkets.CORNER_MARKET, "Több mint 9,5", 1, 0, rec))
        assertEquals(false, SlipStore.evaluateWithStats(BetMarkets.CORNER_MARKET, "Több mint 11,5", 1, 0, rec))
        assertEquals(true, SlipStore.evaluateWithStats(BetMarkets.CARD_MARKET, "Kevesebb mint 3,5", 1, 0, rec))
        assertTrue(BetMarkets.needsStats(BetMarkets.CARD_MARKET, "Több mint 3,5"))
        assertTrue(BetMarkets.isExtra(BetMarkets.CORNER_MARKET))
        val counts = BetMarkets.Counts(CountExpectation(5.5, 4.5, 20), null)
        val p = BetMarkets.partProbability("Szöglet: Több mint 9,5", counts)
        assertTrue(p > 0.3 && p < 0.8)
    }

    @Test
    fun bookingPointsFollowTippmixRule() {
        fun points(y: Int, r: Int) = MatchStatRecord(
            matchId = "m", homeId = "", homeName = "", awayId = "", awayName = "",
            homeCorners = 0, awayCorners = 0, homeYellow = y, awayYellow = 0, homeRed = r, awayRed = 0
        ).cards
        assertEquals(1, points(1, 0))
        assertEquals(2, points(0, 1))
        // sárga majd piros: 1 + 2 = 3 büntetőpont
        assertEquals(3, points(1, 1))
        assertEquals(5, points(3, 1))
        assertTrue(BetMarkets.isCardMarket("Lapok száma"))
        assertEquals(
            true,
            SlipStore.evaluateWithStats("Lapok száma", "Több mint 2,5", 0, 0, MatchStatRecord(
                matchId = "m", homeId = "", homeName = "", awayId = "", awayName = "",
                homeYellow = 1, awayYellow = 0, homeRed = 1, awayRed = 0
            ))
        )
    }

    @Test
    fun teamCornerPartsParseAndConflict() {
        val p = BetMarkets.teamCountPart("Hazai", BetMarkets.CORNER, true, 4.5)
        assertTrue(BetMarkets.isCountPart(p))
        assertEquals(BetMarkets.CORNER to 'H', BetMarkets.countKindUnit(p))
        val q = BetMarkets.teamCountPart("Hazai", BetMarkets.CORNER, false, 3.5)
        assertFalse(BetMarkets.feasible(listOf(p, q)))
    }

    @Test
    fun impossiblePartsNamesFailedPart() {
        val failed = BetMarkets.impossibleParts("Hazai + Igen", 0, 1, "A", "B")
        assertTrue(failed.isNotEmpty())
    }

    @Test
    fun correctScorePart() {
        val p = BetMarkets.scorePart(2, 1)
        assertEquals(true, BetMarkets.partWins(p, 2, 1))
        assertEquals(false, BetMarkets.partWins(p, 1, 2))
        assertFalse(BetMarkets.feasible(listOf(p, "Vendég")))
        assertTrue(BetMarkets.feasible(listOf(p, "Hazai", "Igen")))
        val j = BetMarkets.jointProbability(listOf(p), 1.5, 1.1)
        assertTrue(j > 0.05 && j < 0.2)
        assertTrue(BetMarkets.anyImpossible(p, 3, 0))
    }

    @Test
    fun standaloneCorrectScoreMarket() {
        assertEquals(true, BetMarkets.evaluate(BetMarkets.CORRECT_MARKET, "2:1", 2, 1))
        assertEquals(false, BetMarkets.evaluate(BetMarkets.CORRECT_MARKET, "2:1", 1, 1))
        assertTrue(BetMarkets.isExtra(BetMarkets.CORRECT_MARKET))
    }

    @Test
    fun feedPartMarkets() {
        assertEquals(true, BetMarkets.partWins(BetMarkets.AWAY_NO_SCORE, 2, 0))
        assertEquals(false, BetMarkets.partWins(BetMarkets.HOME_WTN, 2, 1))
        assertEquals(true, BetMarkets.partWins(BetMarkets.HOME_WTN, 2, 0))
        assertEquals(true, BetMarkets.partWins(BetMarkets.teamExactPart("Hazai", 4, true), 5, 0))
        assertEquals(false, BetMarkets.partWins(BetMarkets.teamExactPart("Vendég", 2, false), 0, 1))
        assertEquals(true, BetMarkets.partWins(BetMarkets.marginPart("Vendég", 1, false), 0, 1))
        assertEquals(false, BetMarkets.partWins(BetMarkets.marginPart("Hazai", 4, true), 3, 0))
        assertEquals(true, BetMarkets.partWins(BetMarkets.HOME_ODD, 3, 1))
        assertEquals(true, BetMarkets.evaluate(BetMarkets.PART_SINGLE, BetMarkets.HOME_SCORES, 1, 0))
        assertNull(BetMarkets.evaluate(BetMarkets.PART_SINGLE, "Szöglet: Több mint 9,5", 1, 0))
        assertTrue(BetMarkets.needsStats(BetMarkets.PART_SINGLE, "Hazai szöglet: Több mint 4,5"))
        assertTrue(BetMarkets.feasible(listOf(BetMarkets.HOME_WTN, "Hazai")))
        assertFalse(BetMarkets.feasible(listOf(BetMarkets.HOME_WTN, BetMarkets.AWAY_SCORES)))
    }

    @Test
    fun halfTimeParts() {
        val rec = MatchStatRecord(matchId = "1", homeId = "", homeName = "", awayId = "", awayName = "", htHome = 1, htAway = 0)
        // Végeredmény 1–2: az 1. félidőt a hazai nyerte, a 2. félidőt a vendég (0–2)
        assertEquals(true, BetMarkets.partWins(BetMarkets.halfPart(1, "Hazai"), 1, 2, rec))
        assertEquals(true, BetMarkets.partWins(BetMarkets.halfPart(2, "Vendég"), 1, 2, rec))
        assertEquals(true, BetMarkets.partWins(BetMarkets.halfPart(2, "Több mint 1,5"), 1, 2, rec))
        assertEquals(true, BetMarkets.partWins(BetMarkets.htftPart("Hazai", "Vendég"), 1, 2, rec))
        assertEquals(false, BetMarkets.partWins(BetMarkets.htftPart("Döntetlen", "Vendég"), 1, 2, rec))
        // Félidei állás nélkül nem értékelhető
        assertNull(BetMarkets.partWins(BetMarkets.halfPart(1, "Hazai"), 1, 2, null))
        assertEquals(true, BetMarkets.needsStats(BetMarkets.PART_SINGLE, BetMarkets.halfPart(1, "Hazai")))
        assertEquals(true, BetMarkets.evaluate(BetMarkets.PART_SINGLE, BetMarkets.halfPart(1, "Hazai"), 1, 2, rec))
    }
}
