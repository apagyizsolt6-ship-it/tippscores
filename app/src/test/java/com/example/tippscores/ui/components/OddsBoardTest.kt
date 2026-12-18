package com.example.tippscores.ui.components

import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.data.model.OddsOutcome
import com.example.tippscores.data.repository.TippmixBook
import com.example.tippscores.data.repository.TippmixOdds
import com.example.tippscores.data.repository.TmOtherRow
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.CorrectScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OddsBoardTest {

    private val pro = TippmixBook(
        x12 = listOf(2.08, 3.35, 3.25), btts = listOf(1.70, 2.12),
        totals = mapOf("0.5" to listOf(1.05, 9.0), "2.5" to listOf(1.87, 1.90), "3.5" to listOf(3.1, 1.34), "2.25" to listOf(1.7, 2.1)),
        other = mapOf(
            "Double Chance" to listOf(TmOtherRow(null, mapOf("1x" to 1.28, "12" to 1.27, "x2" to 1.65))),
            "Totals HT" to listOf(TmOtherRow("0.5", mapOf("over" to 1.4, "under" to 2.7)), TmOtherRow("1.5", mapOf("over" to 2.9, "under" to 1.38))),
            "European Handicap" to listOf(TmOtherRow("-1", mapOf("home" to 4.2, "draw" to 3.9, "away" to 1.6))),
            "Corners Totals" to listOf(TmOtherRow("9.5", mapOf("over" to 1.9, "under" to 1.8))),
            "Result & Both Teams To Score" to listOf(TmOtherRow(null, mapOf("home/yes" to 4.5, "home/no" to 3.4)))
        )
    )
    private val tippmix = TippmixBook(x12 = listOf(1.89, 3.40, 3.25), totals = mapOf("2.5" to listOf(1.83, 1.95)))

    private fun outcome(label: String, odd: Double) = OddsOutcome(label = label, average = odd, best = odd)
    private val feed = OddsInfo(
        markets = listOf(
            OddsMarket("Mérkőzés kimenetele (1X2)", listOf(outcome("Hazai", 2.1), outcome("Döntetlen", 3.4), outcome("Vendég", 3.3))),
            OddsMarket("Gólok száma (2,5)", listOf(outcome("Több mint 2,5", 1.9), outcome("Kevesebb mint 2,5", 1.95)))
        ),
        extraMarkets = listOf(
            OddsMarket(BetMarkets.CORRECT_MARKET, listOf(outcome("Pontos eredmény: 1:0", 8.5), outcome("Pontos eredmény: 6:0", 90.0)), partMarket = true),
            OddsMarket("Szögletek száma 9,5", listOf(outcome("Szöglet: Több mint 9,5", 1.85), outcome("Szöglet: Kevesebb mint 9,5", 1.85)), partMarket = true)
        )
    )

    @Test
    fun tippmixFillsTheTabsAndBooksSwitch() {
        val b = OddsBoard.of(TippmixOdds("ok", tippmix, pro), feed)
        assertEquals(listOf(Book.PRO, Book.TIPPMIX, Book.BEST), b.books)
        assertEquals(listOf(2.08, 3.35, 3.25), b.result.map { it.odd(Book.PRO) })
        assertEquals(listOf(2.08, 3.40, 3.25), b.result.map { it.odd(Book.BEST) })
        assertEquals(listOf("0,5", "2,5", "3,5"), b.goals.filter { it.over!!.odd(Book.PRO) != null }.map { it.line })
        // A hiányzó vonalak is ott vannak, beírásra várva
        assertEquals(listOf("0,5", "1,5", "2,5", "3,5", "4,5", "5,5"), b.goals.map { it.line })
        assertEquals(1.95, b.goals[2].under!!.odd(Book.TIPPMIX)!!, 1e-9)
        assertEquals("2,5", OddsBoard.tightest(b.goals, Book.PRO))
        assertEquals(listOf("1X", "12", "X2"), b.double.map { it.label })
        assertEquals(listOf("0,5", "1,5"), b.half.single().pairs.map { it.line })
        assertTrue(b.handicap.any { s -> s.title.contains("Európai") } && b.handicap.any { s -> s.title.contains("Ázsiai") })
        assertTrue(b.more.any { it.title.startsWith("Eredmény + mindkét") })
        // A pontos végeredmény a StatPaltól jön, mert a Tippmix nem adja
        assertTrue(b.scoreSource(Book.PRO)!!.statpal)
        assertEquals(8.5, b.score(Book.PRO, 1 to 0).odd(Book.PRO)!!, 1e-9)
        assertNull(b.score(Book.PRO, 2 to 2).odd(Book.PRO))
    }

    @Test
    fun missingLineIsBorrowedAndReadyComboGivesTheRealPrice() {
        val b = OddsBoard.of(TippmixOdds("ok", tippmix, pro), null)
        val line = b.goals.first { it.line == "3,5" }
        assertEquals(3.1, line.over!!.odd(Book.TIPPMIX)!!, 1e-9)
        assertEquals(Book.PRO, line.over!!.borrowed(Book.TIPPMIX))
        assertNull(line.over!!.borrowed(Book.PRO))
        assertNull(line.over!!.borrowed(Book.BEST))
        assertNotNull(OddsBoard.chances(line, Book.TIPPMIX))
        // Hazai győzelem és G/G: kész piac, a részek sorrendje nem számít
        val parts = listOf(b.both[0].part!!, b.result[0].part!!)
        assertEquals(4.5, b.ready(parts, Book.PRO)!!.odd(Book.PRO)!!, 1e-9)
        assertEquals(Book.PRO, b.ready(parts, Book.TIPPMIX)!!.borrowed(Book.TIPPMIX))
        assertNull(b.ready(parts + b.goals[0].over!!.part!!, Book.PRO))
        assertNull(b.ready(parts.take(1), Book.PRO))
    }

    @Test
    fun onlyWholeMatchPartsGoIntoTheBuilder() {
        val b = OddsBoard.of(TippmixOdds("ok", tippmix, pro), null)
        assertTrue((b.result + b.both + b.double).all { it.part != null })
        assertTrue(b.half.flatMap { it.cells }.all { it.part == null })
        assertTrue(b.handicap.first { it.title.contains("Ázsiai") }.cells.all { it.part == null })
        val home = b.result[0].part!!
        val gg = b.both[0].part!!
        val under = b.goals[2].under!!.part!!
        assertTrue(BetMarkets.feasible(listOf(home, gg)))
        assertTrue("hazai győzelem és G/G mellett nincs kevesebb, mint 2,5", !BetMarkets.feasible(listOf(home, gg, under)))
        assertNull(b.scoreSource(Book.PRO))
        CorrectScore.SCORES.forEach { assertNotNull(b.score(Book.PRO, it).part) }
    }

    @Test
    fun statpalStandsInAndModelAddsCornerLines() {
        val b = OddsBoard.of(TippmixOdds("notfound"), feed)
        assertEquals(listOf(Book.STATPAL), b.books)
        assertEquals(3.4, b.result[1].odd(Book.STATPAL)!!, 1e-9)
        assertEquals(listOf("2,5"), b.goals.filter { it.over!!.odd(Book.STATPAL) != null }.map { it.line })
        val model = BetMarkets.modelMarkets(1.5, 1.2, BetMarkets.Counts.DEFAULT).filter { it.title.startsWith("Szögletek száma") }
        val merged = OddsBoard.withModel(b.counts, model)
        val line = merged.flatMap { it.pairs }.single { it.line == "9,5" }
        assertEquals(1.85, line.over!!.odd(Book.STATPAL)!!, 1e-9)
        assertTrue(line.over!!.model!! in 0.05..0.95)
        assertTrue(merged.single().pairs.size >= 3)
        assertTrue(OddsBoard.of(null, null).empty)
        assertEquals(1.0, OddsBoard.chances(listOf(2.0, 3.0, 4.0))!!.sum(), 1e-9)
        assertNull(OddsBoard.chances(listOf(2.0, null)))
    }

    @Test
    fun matchWithoutOddsHasTheSameMarketsToTypeInto() {
        val b = OddsBoard.of(null, null)
        assertTrue(b.empty && b.books.isEmpty())
        assertEquals(listOf("Hazai", "Döntetlen", "Vendég"), b.result.map { it.outcome })
        assertEquals(6, b.goals.size)
        assertTrue(b.half.isNotEmpty() && b.handicap.isNotEmpty() && b.counts.isNotEmpty() && b.more.isNotEmpty())
        assertTrue(b.all().all { it.odd(Book.PRO) == null })
        assertEquals(b.all().size, b.all().map { it.key }.distinct().size)
        // Minden beírható piacot ki tud értékelni a szelvény
        val rec = com.example.tippscores.domain.MatchStatRecord("1", "a", "A", "b", "B", 5, 4, 2, 2, 0, 0, htHome = 1, htAway = 0)
        b.all().filter { BetMarkets.isExtra(it.market!!) }.forEach { c ->
            val ok = if (c.market == BetMarkets.ASIAN) BetMarkets.asianHalves(c.outcome!!, 2, 1, rec) != null
            else BetMarkets.evaluate(c.market!!, c.outcome!!, 2, 1, rec) != null
            assertTrue(c.key, ok)
        }
    }

    @Test
    fun goalRangesAreAlwaysThere() {
        assertEquals(listOf("0–1", "2–3", "4–5", "6+"), OddsBoard.of(null, null).ranges.map { it.label })
        val book = TippmixBook(x12 = listOf(2.0, 3.0, 4.0), other = mapOf("Goals Range" to listOf(TmOtherRow(null, mapOf("0-1" to 3.4, "2-3" to 2.0, "4-6" to 3.1, "6+" to 12.0)))))
        val b = OddsBoard.of(TippmixOdds("ok", null, book), null)
        assertEquals(listOf(3.4, 2.0, null, 12.0), b.ranges.map { it.odd(Book.PRO) })
        assertEquals(listOf("Gólszám: 4-6 gól"), b.more.flatMap { it.cells }.map { it.outcome })
        assertEquals(listOf(true, false, false, false), BetMarkets.RANGES.map { BetMarkets.partWins(it, 1, 0) })
        assertEquals(listOf(false, false, false, true), BetMarkets.RANGES.map { BetMarkets.partWins(it, 4, 3) })
        assertTrue(BetMarkets.anyImpossible(BetMarkets.RANGES[1], 3, 1))
    }

    @Test
    fun onlyTheMissingMainMarketIsFilledWhenThereAreOdds() {
        val b = OddsBoard.of(TippmixOdds("ok", tippmix, null), null)
        assertTrue(!b.empty)
        assertEquals(listOf("2,5"), b.goals.filter { it.over!!.odd(Book.TIPPMIX) != null }.map { it.line })
        assertEquals(listOf(null, null), b.both.map { it.odd(Book.TIPPMIX) })
        assertTrue(b.half.isEmpty() && b.handicap.isEmpty())
    }
}
