package com.example.tippscores.domain

import com.example.tippscores.data.repository.StandingsParser
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StandingGroupsTest {
    private fun row(pos: Int, name: String, pts: Int, extra: String = "") =
        """{"position":"$pos","id":"$name","team_id":"$name","team_name":"$name","overall":{"gp":"15","w":"1"},"points":"$pts"$extra}"""

    private fun parse(s: String) = StandingsParser.parse(JsonParser.parseString(s).asJsonObject)

    private fun check(s: String) {
        val rows = parse(s)
        assertEquals(listOf("1. csoport", "2. csoport"), StandingGroups.names(rows))
        assertEquals(listOf("Boiro", "Pontevedra B", "Silva"), StandingGroups.only(rows, "1. csoport").map { it.team })
        assertEquals(listOf(1, 2, 3), StandingGroups.only(rows, "2. csoport").map { it.position })
    }

    private val g1 = listOf(row(1, "Boiro", 33), row(2, "Pontevedra B", 26), row(3, "Silva", 24)).joinToString(",")
    private val g2 = listOf(row(1, "Covadonga", 34), row(2, "Gijon B", 33), row(3, "Lealtad", 28)).joinToString(",")

    @Test
    fun csoportonkentKulonTabella() {
        // Külön listák névvel, névtelenül, egy listában újrainduló helyezéssel, és a sor saját mezőjével
        check("""{"standings":{"name":"Tercera","tournament":[{"group":"Group 1","team":[$g1]},{"group":"Group 2","team":[$g2]}]}}""")
        check("""{"standings":{"name":"Tercera","tournament":[{"team":[$g1]},{"team":[$g2]}]}}""")
        check("""{"standings":{"team":[$g1,$g2]}}""")
        val x = listOf(row(1, "Boiro", 33, ",\"group\":\"1\""), row(1, "Covadonga", 34, ",\"group\":\"2\""), row(2, "Pontevedra B", 26, ",\"group\":\"1\""),
            row(2, "Gijon B", 33, ",\"group\":\"2\""), row(3, "Silva", 24, ",\"group\":\"1\""), row(3, "Lealtad", 28, ",\"group\":\"2\"")).joinToString(",")
        check("""{"team":[$x]}""")
    }

    @Test
    fun egyTabellaValtozatlan() {
        val rows = parse("""{"standings":{"tournament":{"name":"NB I","team":[$g1]}}}""")
        assertTrue(StandingGroups.names(rows).isEmpty())
        assertEquals(3, rows.size)
        // Ugyanaz a három csapat második szakaszként nem lesz külön tabella
        assertEquals(3, parse("""{"t":[{"name":"Apertura","team":[$g1]},{"name":"Clausura","team":[$g1]}]}""").size)
        assertEquals(listOf("East", "West"), StandingGroups.names(parse("""{"t":[{"name":"East","team":[$g1]},{"name":"West","team":[$g2]}]}""")))
    }

    @Test
    fun aMeccsCsoportja() {
        val rows = parse("""{"team":[$g1,$g2]}""")
        val league = "Tercera Rfef - 1 csoport"
        assertEquals("1. csoport", StandingGroups.ofLeague(rows, league))
        assertEquals("Tercera Rfef", StandingGroups.baseName(league))
        assertEquals("Tercera Rfef", StandingGroups.baseName("Tercera Rfef – 1 csoport"))
        assertEquals("World Cup", StandingGroups.baseName("World Cup - Group A"))
        assertEquals(6, StandingGroups.forModel(rows, "Tercera", "Silva", "Silva", "Lealtad", "Lealtad").size)
        assertEquals("Premier League", StandingGroups.baseName("Premier League"))
        assertEquals(3, StandingGroups.shared(rows, league, "Silva", "Silva", "Boiro", "Boiro")!!.size)
        assertTrue(StandingGroups.shared(rows, "Tercera", "Silva", "Silva", "Lealtad", "Lealtad")!!.isEmpty())
        assertEquals("2. csoport", StandingGroups.ofTeam(rows, league, "Lealtad", "Lealtad"))
        assertNull(StandingsParser.groupLabel("Premier League"))
        assertEquals("A csoport", StandingsParser.groupLabel("World Cup - Group A"))
    }
}
