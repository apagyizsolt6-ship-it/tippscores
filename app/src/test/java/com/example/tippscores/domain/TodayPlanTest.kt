package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayPlanTest {
    private val HOUR = 3_600_000L

    private fun match(id: String, status: String, live: Boolean = false, h: Int? = null, a: Int? = null, league: String = "L", preset: Int = -1) = Match(
        id = id, leagueName = league, leagueCountry = "C", presetOrder = preset, homeTeam = "A$id", homeTeamLogo = "", awayTeam = "B$id", awayTeamLogo = "",
        homeScore = h, awayScore = a, status = status, isLive = live, tipPrediction = null, tipConfidence = null, isFavorite = false
    )

    private fun leg(id: String, outcome: String, won: Boolean? = null) =
        SlipLeg(id, "A$id", "B$id", "L", "Mérkőzés kimenetele (1X2)", outcome, 2.0, 0.5, 0.5, won = won)

    @Test
    fun aMaOldalReszei() {
        val list = listOf(match("1", "63'", true, 1, 0), match("2", "20:30"), match("3", "18:00"), match("4", "FT", false, 2, 1), match("5", "19:00"), match("6", "20'", true, 0, 0))
        val d = TodayPlan.day(list, mine = { it.id == "2" || it.id == "6" }, featured = { false }, clock = TodayPlan.Clock(0L, 17 * HOUR) { null })
        assertEquals(listOf("6", "1"), d.live.map { it.id })
        assertEquals(listOf("2"), d.mine.map { it.id })
        assertEquals(listOf("3", "5"), d.next.map { it.id })
        assertEquals(3, d.nextTotal)
        assertEquals(listOf("4"), d.done.map { it.id })
    }

    @Test
    fun csakAHatralevoMeccsek() {
        val list = listOf(
            match("elo", "41'", true, 1, 0), match("vege", "Vége", false, 2, 1), match("elmarad", "Elhalasztva"), match("szunet", "SZÜNET", true, 0, 0),
            match("este", "20:30"), match("tegnapEjjel", "01:00"), match("maEjjel", "00:00"), match("most", "10:11"), match("reggel", "09:00"), match("del", "12:00")
        )
        val now = 10 * HOUR + 11 * 60_000L + 30_000L
        val exact = mapOf("tegnapEjjel" to 1 * HOUR, "maEjjel" to 24 * HOUR)
        assertEquals(listOf("most", "del", "este", "maEjjel"), TodayPlan.ahead(list, TodayPlan.Clock(0L, now) { exact[it] }).map { it.id })
        // Pontos dátum nélkül a kiírt idő dönt; holnapnál minden hátravan, tegnapnál semmi
        assertEquals(listOf("most", "del", "este"), TodayPlan.ahead(list, TodayPlan.Clock(0L, now) { null }).map { it.id })
        assertEquals(6, TodayPlan.ahead(list, TodayPlan.Clock(24 * HOUR, now) { null }).size)
        assertTrue(TodayPlan.ahead(list, TodayPlan.Clock(-24 * HOUR, now) { null }).isEmpty())
    }

    @Test
    fun idopont() {
        assertEquals(1110, TodayPlan.minuteOf(" 18:30 "))
        assertNull(TodayPlan.minuteOf("HT"))
        assertNull(TodayPlan.minuteOf("25:10"))
    }

    @Test
    fun szelvenyekAllasa() {
        val live = listOf(match("1", "63'", true, 1, 0), match("2", "20'", true, 0, 1), match("3", "20:00"))
        val slips = listOf(
            Slip("a", 0L, 1000, listOf(leg("1", "Hazai"), leg("3", "Hazai"))),
            Slip("b", 0L, 1000, listOf(leg("1", "Hazai"), leg("2", "Hazai"))),
            Slip("c", 0L, 1000, listOf(leg("3", "Hazai")))
        )
        val s = TodayPlan.slips(slips, live)!!
        assertEquals(3, s.open)
        assertEquals(1, s.winning)
        assertEquals(2, s.playing)
        assertEquals("1 most nyerésre áll", s.note)
        assertNull(TodayPlan.slips(emptyList(), live))
    }

    @Test
    fun ligakSorrendje() {
        val list = listOf(match("1", "20:00", league = "Z"), match("2", "19:00", league = "Elit", preset = 1), match("3", "18:00", league = "Elit", preset = 1), match("4", "18:00", league = "B"))
        val l = TodayPlan.leagues(list, { it.leagueName }, { if (it.presetOrder >= 0) it.presetOrder else 200 }, { it.id == "1" }, naturalOrder())
        assertEquals(listOf("Elit", "B", "Z"), l.map { it.name })
        assertEquals(listOf("3", "2"), l[0].matches.map { it.id })
        assertTrue(l[0].open && !l[1].open && l[2].open)
    }
}
