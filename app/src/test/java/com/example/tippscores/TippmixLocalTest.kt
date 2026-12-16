package com.example.tippscores

import com.example.tippscores.data.repository.TippmixLocal
import com.example.tippscores.data.repository.TmEvent
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TippmixLocalTest {

    private fun ev(id: String, home: String, away: String, ts: Double? = null) = TmEvent(
        id, home, away, null, ts, TippmixLocal.normName(home), TippmixLocal.normName(away), "L"
    )

    @Test
    fun normName_removesAccentsAndStopWords() {
        assertEquals("manchester united", TippmixLocal.normName("Manchester Utd FC"))
        assertEquals("atletico madrid", TippmixLocal.normName("Atlético de Madrid"))
        assertEquals("saint etienne", TippmixLocal.normName("St. Étienne"))
    }

    @Test
    fun ratio_matchesDifflibeBasics() {
        assertEquals(1.0, TippmixLocal.ratio("abc", "abc"), 1e-9)
        assertEquals(0.0, TippmixLocal.ratio("abc", "xyz"), 1e-9)
        // difflib: ratio("abcd", "bcde") = 2*3/8
        assertEquals(0.75, TippmixLocal.ratio("abcd", "bcde"), 1e-9)
    }

    @Test
    fun num_parsesCommaAndRejectsOne() {
        assertEquals(1.85, TippmixLocal.num(JsonParser().parse("\"1,85\""))!!, 1e-9)
        assertEquals(2.1, TippmixLocal.num(JsonParser().parse("2.1"))!!, 1e-9)
        assertNull(TippmixLocal.num(JsonParser().parse("1.0")))
        assertNull(TippmixLocal.num(JsonParser().parse("null")))
    }

    @Test
    fun matchEvent_exactAndFuzzyAndSwapped() {
        val list = listOf(
            ev("1", "Manchester United", "Liverpool"),
            ev("2", "FC Barcelona", "Real Madrid"),
            ev("3", "Salisbury", "Dorking Wanderers")
        )
        val pair = list.associateBy { it.nh to it.na }
        assertEquals("1", TippmixLocal.matchEvent(list, pair, "Manchester Utd", "Liverpool FC", null, null, 0)?.id)
        assertEquals("2", TippmixLocal.matchEvent(list, pair, "Barcelona", "Real Madrid", null, null, 0)?.id)
        assertEquals("2", TippmixLocal.matchEvent(list, pair, "Real Madrid", "Barcelona", null, null, 0)?.id)
        assertNull(TippmixLocal.matchEvent(list, pair, "Ajax", "PSV", null, null, 0))
    }

    @Test
    fun matchEvent_respectsTimeWindow() {
        val e = ev("9", "Roma", "Lazio", ts = 1_000_000.0)
        val pair = mapOf((e.nh to e.na) to e)
        assertNotNull(TippmixLocal.matchEvent(listOf(e), pair, "Roma", "Lazio", 1_000_000.0 + 3600, null, 0))
        // az egyező pár túl távoli kezdésnél a hasonlósági ágra esik, de az is kiszűri az időablak
        assertNull(TippmixLocal.matchEvent(listOf(e), pair, "Roma", "Lazio", 1_000_000.0 + 40 * 3600, null, 0))
    }

    @Test
    fun normalizeBook_mainMarkets() {
        val json = """
        [
          {"name":"ML","odds":[{"home":"2.10","draw":"3.30","away":"3.50"}]},
          {"name":"Totals","odds":[{"hdp":2.5,"over":1.9,"under":1.9},{"hdp":3.5,"over":2.8,"under":1.4}]},
          {"name":"Both Teams To Score","odds":[{"yes":1.7,"no":2.1}]},
          {"name":"Draw No Bet","odds":[{"home":1.5,"away":2.6}]},
          {"name":"Asian Handicap","odds":[{"hdp":-0.5,"home":1.9,"away":1.9}]}
        ]
        """.trimIndent()
        val b = TippmixLocal.normalizeBook(JsonParser().parse(json))
        assertEquals(listOf(2.1, 3.3, 3.5), b.x12)
        assertEquals(listOf(1.5, 2.6), b.dnb)
        assertEquals(listOf(1.7, 2.1), b.btts)
        assertEquals(listOf(1.9, 1.9), b.totals["2.5"])
        assertEquals(listOf(2.8, 1.4), b.totals["3.5"])
        assertTrue(b.names.contains("Asian Handicap"))
        assertEquals("-0.5", b.other["Asian Handicap"]?.firstOrNull()?.line)
    }

    @Test
    fun normalizeBook_comboMarket() {
        val json = """
        [{"name":"Both Teams To Score & Total Goals","odds":[{"hdp":2.5,"yes/over":2.6,"yes/under":4.5,"no/over":5.5,"no/under":2.4}]}]
        """.trimIndent()
        val b = TippmixLocal.normalizeBook(JsonParser().parse(json))
        assertEquals(2.6, b.combos["2.5"]?.get("yes/over")!!, 1e-9)
        assertEquals(2.4, b.combos["2.5"]?.get("no/under")!!, 1e-9)
    }

    @Test
    fun normalizeEventOdds_mapsBookKeys() {
        val json = """
        {"id":5,"bookmakers":{"Tippmix":[{"name":"ML","odds":[{"home":2.0,"draw":3.0,"away":4.0}]}],
                              "TippmixPRO":[{"name":"ML","odds":[{"home":2.1,"draw":3.1,"away":4.1}]}]}}
        """.trimIndent()
        val m = TippmixLocal.normalizeEventOdds(JsonParser().parse(json).asJsonObject)
        assertEquals(listOf(2.0, 3.0, 4.0), m["tippmix"]?.x12)
        assertEquals(listOf(2.1, 3.1, 4.1), m["pro"]?.x12)
    }

    @Test
    fun oddsTtl_scalesWithDistance() {
        val now = 1_000_000.0
        assertEquals(2 * 3600.0, TippmixLocal.oddsTtlSeconds(now + 3600, now), 0.0)
        assertEquals(12 * 3600.0, TippmixLocal.oddsTtlSeconds(now + 30 * 3600, now), 0.0)
        assertEquals(4 * 3600.0, TippmixLocal.oddsTtlSeconds(null, now), 0.0)
    }

    @Test
    fun parseDate_iso() {
        assertEquals(1_700_000_000.0, TippmixLocal.parseDate("2023-11-14T22:13:20Z")!!, 0.0)
        assertEquals(1_700_000_000.0, TippmixLocal.parseDate("2023-11-14T23:13:20+01:00")!!, 0.0)
        assertNull(TippmixLocal.parseDate(null))
    }
}
