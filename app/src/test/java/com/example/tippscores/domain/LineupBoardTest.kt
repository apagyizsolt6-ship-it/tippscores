package com.example.tippscores.domain

import com.example.tippscores.data.model.LeaguePlayerStat
import com.example.tippscores.data.model.LineupPlayer
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.MatchLineup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LineupBoardTest {
    private fun team(k: String, formation: String?, bench: Int = 3) = MatchLineup(
        formation = formation, startingPlayers = (1..11).map { LineupPlayer(id = "$k$it", number = "$it", name = "A. $k$it", position = if (it == 1) "G" else "") },
        substitutePlayers = (12 until 12 + bench).map { LineupPlayer(id = "$k$it", number = "$it", name = "A. $k$it") }
    )

    private fun stat(p: LineupPlayer) = p.number!!.toInt().let { n ->
        LeaguePlayerStat(playerId = p.id, name = p.name, minutes = 900, goals = if (n == 11) 8 else 1, rating = if (p.id!!.startsWith("H")) 7.4 else 6.8, duelsTotal = 100, duelsWon = if (p.id!!.startsWith("H")) 60 else 45, keyPasses = n, tackles = n)
    }

    private fun names(r: List<LineupPlayer>) = r.map { it.number }

    @Test
    fun felallasSorai() {
        val s = LineupBoard.shape(team("H", "4-2-3-1"))
        assertTrue(s.sure)
        assertEquals(listOf(1, 4, 2, 3, 1), s.rows.map { it.size })
        // Rossz vagy hiányzó felállás: van mit rajzolni, de nem vonunk le belőle következtetést
        assertFalse(LineupBoard.shape(team("H", "4-4-3")).sure)
        assertEquals(11, LineupBoard.shape(team("H", null)).rows.sumOf { it.size })
        assertTrue(LineupBoard.shape(MatchLineup()).rows.isEmpty())
    }

    @Test
    fun cserekEsJelzesek() {
        val ev = listOf(
            MatchEvent("58", "Home", "A. H10", "A. H12", "Csere"), MatchEvent("70", "Home", "A. H12", "A. H13", "Csere"), MatchEvent("23", "Home", "A. H11", null, "Gól"),
            MatchEvent("40", "Home", "A. H11", null, "Sárga lap"), MatchEvent("80", "Home", "A. H2", null, "Piros lap"), MatchEvent("10", "Away", "A. H3", null, "Gól"),
            MatchEvent("75", "Home", "A. H14", "A. H4", "Csere")
        )
        val s = LineupBoard.side(team("H", "4-4-2"), ev, "H csapat", true)
        assertEquals(listOf("13", "11"), names(s.now.rows.last()))
        assertEquals(listOf("2", "3", "14", "5"), names(s.now.rows[1]))
        assertEquals(listOf("10", "11"), names(s.shape.rows.last()))
        assertEquals(3, s.subs)
        val tag = { n: String -> s.tags.entries.firstOrNull { it.key.number == n }?.value.orEmpty().map { it.text } }
        assertEquals(listOf("23' gól", "lap"), tag("11"))
        assertEquals(listOf("58' be", "70' ki"), tag("12"))
        assertEquals(listOf("piros"), tag("2"))
        assertTrue(tag("3").isEmpty())
        assertEquals(listOf("2"), s.off.map { it.number })
    }

    @Test
    fun parharcok() {
        val h = LineupBoard.shape(team("H", "4-2-3-1"))
        val a = LineupBoard.shape(team("V", "4-3-3"))
        val d = LineupBoard.duels(h, a, ::stat).associateBy { it.zone }
        // A bal szélső (8) a jobb hátvéddel (5), a jobb szélső (10) a bal hátvéddel (2) találkozik
        assertEquals("H8" to "V5", d[LineupBoard.Zone.LEFT]!!.let { it.a.id to it.b.id })
        assertEquals("H10" to "V2", d[LineupBoard.Zone.RIGHT]!!.let { it.a.id to it.b.id })
        assertEquals("H11", d[LineupBoard.Zone.BOX]!!.a.id)
        assertTrue(d[LineupBoard.Zone.BOX]!!.b.id in setOf("V3", "V4"))
        assertEquals("H9", d[LineupBoard.Zone.MIDDLE]!!.a.id)
        assertEquals(1, d[LineupBoard.Zone.LEFT]!!.edge)
        assertEquals(-1, LineupBoard.duels(a, h, ::stat).first().edge)
        assertTrue(LineupBoard.duels(h, a) { null }.isEmpty())
        assertTrue(LineupBoard.duels(h, LineupBoard.shape(team("V", null)), ::stat).isEmpty())
    }

    @Test
    fun eroviszony() {
        val h = LineupBoard.shape(team("H", "4-2-3-1"))
        val a = LineupBoard.shape(team("V", "4-4-2"))
        val p = LineupBoard.parts(h, a, ::stat)
        assertEquals(listOf("Kapus", "Védelem", "Középpálya", "Támadósor"), p.map { it.label })
        assertEquals("7,4" to "6,8", p[0].a to p[0].b)
        assertTrue(LineupBoard.parts(h, a) { null }.isEmpty())
        val squad = listOf(LeaguePlayerStat(name = "A. Nagy", goals = 6, minutes = 900, position = "F"), LeaguePlayerStat(name = "B. Kis", goals = 6, minutes = 1000))
        val m = LineupBoard.missing(false, listOf(MatchIntro.Absent("C. Senki", "Senki", false), MatchIntro.Absent("A. Nagy", "Nagy", true, 6)), squad, emptyList())
        assertEquals(listOf("Nagy", "Senki"), m.map { it.name })
        assertEquals("a gólok 50%-a", m[0].weight)
        assertEquals("támadó, nem játszhat", m[0].note)
        val t = LineupBoard.summary("Hazai", "Vendég", p, m)
        assertTrue(t, t.contains("Hazai javára (7,4 – 6,8)") && t.contains("Vendég: hiányzik Nagy, aki a csapat góljainak 50%-át"))
        assertEquals("11", LineupBoard.scorers(h, a, ::stat).first().player.number)
        assertEquals("0,80", LineupBoard.scorers(h, a, ::stat).first().text)
    }

    @Test
    fun szezonJelzes() {
        assertEquals(LineupBoard.Tag("7,3", LineupBoard.TagKind.GOLD), LineupBoard.ratingTag(LeaguePlayerStat(name = "x", rating = 7.26)))
        assertEquals("50%", LineupBoard.timeTag(LeaguePlayerStat(name = "x", minutes = 450), 900)?.text)
        assertEquals(null, LineupBoard.goalTag(LeaguePlayerStat(name = "x")))
        assertEquals("", LineupBoard.about(null, emptyList(), null))
    }
}
