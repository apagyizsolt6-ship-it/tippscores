package com.example.tippscores.domain

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PastMatchesTest {
    private fun m(id: String, h: String, a: String, status: String, rest: String) =
        """{"main_id":"$id","status":"$status","date":"03.05.2026","time":"18:45","home":{"id":"1","name":"$h","goals":"3"},"away":{"id":"2","name":"$a","goals":"2"}$rest}"""

    @Test
    fun regiEredmenyek() {
        val json = """{"matches":{"tournament":{"league":"Ligue 1","week":[{"match":[${m("a", "Lyon", "Rennes", "FT", ""","ht":{"home_goals":1,"away_goals":0},"ft":{"home_goals":3,"away_goals":2}""")},
            ${m("b", "Nice", "Lens", "Postp.", "")}]},{"match":${m("c", "Lille", "Metz", "AET", ""","ft":{"home_goals":"2","away_goals":"2"}""")}},{"match":${m("d", "Brest", "Nantes", "AET", "")}}]}}}"""
        val r = PastParser.parse(JsonParser.parseString(json).asJsonObject, "5")
        // Az elhalasztott, és a 90 perces eredmény nélküli hosszabbításos meccs kimarad
        assertEquals(listOf("a", "c"), r.map { it.id })
        assertEquals(listOf(3, 2, 1, 0), r[0].let { listOf(it.homeGoals, it.awayGoals, it.htHome, it.htAway) })
        assertEquals(2 to 2, r[1].homeGoals to r[1].awayGoals)
        assertEquals(1_777_833_900_000L, r[0].at)
    }

    @Test
    fun szezon() {
        val names = listOf("2026/2027", "2025/2026", "2024/2025")
        assertEquals(listOf("2025/2026"), PastParser.seasonsFor(names, "2026-05-03"))
        assertEquals("2026/2027", PastParser.seasonsFor(names, "2026-07-25").first())
        assertEquals(listOf("2026"), PastParser.seasonsFor(listOf("2026", "2025"), "2026-05-03"))
        assertTrue(PastParser.seasonsFor(names, "2019-05-03").isEmpty())
    }

    @Test
    fun bajnoksag() {
        val t = mapOf("mls" to listOf("Inter Miami", "Austin"), "olasz" to listOf("Inter", "Parma Calcio", "Milan"), "bl" to listOf("Inter", "Real Madrid"))
        assertEquals("olasz", PastParser.leaguesFor("Inter", "Parma", t).first())
        assertTrue(PastParser.hasBoth("Inter", "Parma", t))
        assertFalse(PastParser.hasBoth("Lyon", "Rennes", t))
        assertTrue(PastParser.leaguesFor("Lyon", "Rennes", t).isEmpty())
    }
}
