package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.FormMatch
import com.example.tippscores.data.model.HeadToHeadMatch
import com.example.tippscores.data.model.LeaguePlayerStat
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchIntroTest {

    private fun h2h(d: String, h: String, a: String, x: Int, y: Int) = HeadToHeadMatch(d, h, a, "$x", "$y")

    /** A valódi lista, amelynél az app 0–1–1-et írt, mert a forrás „Bayern Munich” néven küldte a hazait. */
    private val list = listOf(
        h2h("14.02.2026", "Werder Bremen", "Bayern Munich", 0, 3), h2h("26.09.2025", "Bayern Munich", "Werder Bremen", 4, 0),
        h2h("07.02.2025", "Bayern Munich", "Werder Bremen", 3, 0), h2h("21.09.2024", "Werder Bremen", "Bayern Munich", 0, 5),
        h2h("21.01.2024", "Bayern Munich", "Werder Bremen", 0, 1), h2h("18.08.2023", "Werder Bremen", "Bayern Munich", 0, 4),
        h2h("06.05.2023", "Werder Bremen", "Bayern Munich", 1, 2), h2h("08.11.2022", "Bayern Munich", "Werder Bremen", 6, 1),
        h2h("13.03.2021", "Werder Bremen", "Bayern Munich", 1, 3), h2h("21.11.2020", "Bayern Munich", "Werder Bremen", 1, 1)
    )

    private fun f(a: Int, b: Int) = FormMatch("", "x", true, a, b)
    private val bayern = listOf(f(1, 3), f(3, 5), f(1, 0), f(6, 1), f(0, 0))
    private val werder = listOf(f(0, 3), f(1, 2), f(3, 3), f(4, 0), f(0, 1))

    @Test fun headToHeadSurvivesOtherSpelling() {
        listOf("FC Bayern München", "Bayern Munich", "Bayern").forEach { name ->
            val m = Meetings.of(list, name, "SV Werder Bremen")
            assertEquals(10, m.size)
            assertEquals(8, m.count { it.home > it.away })
            assertEquals(1, m.count { it.home == it.away })
            assertEquals(31, m.sumOf { it.home })
            assertEquals("26", m.first().year)
        }
        // Ha csak az egyik csapat ismerhető fel, a másik akkor is tudható
        assertEquals(8, Meetings.of(list, "FCB", "Werder").count { it.home > it.away })
        assertEquals(1, Meetings.of(list, "Werder Bremen", "FC Bayern München").count { it.home > it.away })
    }

    @Test fun sameCityTeamsStayApart() {
        val derby = h2h("01.01.2025", "Manchester City", "Manchester Utd", 2, 1)
        assertEquals(true, Meetings.sameSides(derby, "Manchester City", "Manchester United"))
        assertEquals(false, Meetings.sameSides(derby, "Manchester United", "Manchester City"))
        assertNull(Meetings.sameSides(h2h("", "Alfa", "Béta", 1, 0), "Gamma", "Delta"))
    }

    @Test fun sentencesComeFromTheNumbers() {
        val lines = listOf("H. Kane (Bayern Munich) – kiesik", "M. Neuer (Bayern Munich) – kérdéses", "K. Laimer (Bayern Munich)", "M. Olise (Bayern Munich) – kiesik", "J. Stage (Werder Bremen) – kiesik, sérülés")
        val players = listOf(LeaguePlayerStat(name = "H. Kane", teamName = "Bayern Munich", goals = 17), LeaguePlayerStat(name = "J. Stage", teamName = "Werder Bremen", goals = 3), LeaguePlayerStat(name = "P. Schick", teamName = "Bayer Leverkusen", goals = 19))
        val hp = MatchIntro.squad(players, "FC Bayern München", null)
        val ap = MatchIntro.squad(players, "Werder Bremen", null)
        assertEquals(listOf("H. Kane"), hp.map { it.name })
        val (h, a) = MatchIntro.absents(lines, "FC Bayern München", "Werder Bremen", listOf("Michael Olise returns to the Bundesliga squad, and Sven Ulreich starts."), hp, ap)
        assertEquals(listOf("Kane", "Olise", "Neuer", "Laimer").toSet(), h.map { it.name }.toSet())
        assertEquals("Kane", h.first().name)
        assertEquals(listOf("Kane"), h.filter { it.sure }.map { it.name })
        assertEquals(listOf("Stage"), a.map { it.name })
        val s = MatchIntro.sentences("Bayern München", "Werder Bremen", Meetings.of(list, "FC Bayern München", "Werder Bremen"), bayern, werder, h, a, hp, ap)
        assertEquals("Az utolsó 10 egymás elleni meccsből 8-szor a Bayern München nyert.", s[0])
        assertEquals("Mindkét csapat vereségekkel érkezik: a Bayern München 2, a Werder Bremen 2 meccset vesztett el zsinórban.", s[1])
        assertEquals("Nem játszhat a hazaiak legjobb góllövője, Kane (17 gól).", s[2])
        assertTrue(MatchIntro.sentences("A", "B", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()).isEmpty())
    }

    @Test fun newsMustReallySayHeIsBack() {
        assertTrue(MatchIntro.newsSaysBack("M. Olise", listOf("Michael Olise returns to the squad.")))
        assertFalse(MatchIntro.newsSaysBack("H. Kane", listOf("Harry Kane will not be back in time.")))
        assertFalse(MatchIntro.newsSaysBack("H. Kane", listOf("Michael Olise returns. Harry Kane is injured.")))
    }

    @Test fun hungarianForms() {
        assertEquals(listOf("1-szer", "2-szer", "3-szor", "4-szer", "5-ször", "6-szor", "7-szer", "8-szor", "9-szer", "10-szer"), (1..10).map { MatchIntro.times(it) })
        assertEquals("az Arsenal", MatchIntro.the("Arsenal"))
        assertEquals("az Újpest", MatchIntro.the("Újpest"))
        assertEquals("az 1. FC Köln", MatchIntro.the("1. FC Köln"))
        assertEquals("a Bayern München", MatchIntro.the("Bayern München"))
        val c = MatchIntro.compare(bayern, werder, Triple(4, 13, 18))
        assertEquals(listOf("4.", "2,2", "1,8", "3/5", "3/5"), c.map { it.home })
        assertEquals(listOf("13.", "1,6", "1,8", "4/5", "2/5"), c.map { it.away })
        assertTrue(c.all { it.a in 0f..1f && it.b in 0f..1f })
    }

    private fun leg(market: String, outcome: String, odd: Double, won: Boolean?, league: String = "Bundesliga") =
        SlipLeg("1", "A", "B", league, market, outcome, odd, 0.5, 0.5, won)

    @Test fun monthBalanceAndMarkets() {
        fun at(day: Int) = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, day, 12, 0) }.timeInMillis
        val win = Slip("a", at(3), 1000, listOf(leg("Mérkőzés kimenetele (1X2)", "Hazai", 2.0, true), leg("Gólok száma (2,5)", "Több mint 2,5", 1.5, true)))
        val lose = Slip("b", at(5), 500, listOf(leg("Szögletek száma", "Több mint 9,5", 1.9, false)))
        val open = Slip("c", at(5), 700, listOf(leg("Gólok száma (2,5)", "Több mint 2,5", 1.8, null)))
        val slips = listOf(win, lose, open)
        val days = Balance.days(slips, 2026, Calendar.DECEMBER, 6)
        assertEquals(listOf(0.0, 0.0, 2000.0, 2000.0, 1500.0, 1500.0), days.map { it.total })
        assertTrue(Balance.inMonth(slips, 2026, Calendar.NOVEMBER).isEmpty())
        assertEquals(3, Balance.legCount(slips))
        val m = Balance.slices(slips, Balance.By.MARKET)
        assertEquals(listOf("Ki nyer", "Gólszám", "Szögletek"), m.map { it.label })
        assertEquals(listOf(100.0, 50.0, -100.0), m.map { it.per100 })
        assertNull(Balance.verdict(m))
        assertEquals("A legtöbb pénzt a „Gólszám” hozza, és a „Lapok” viszi el.", Balance.verdict(listOf(Balance.Slice("Gólszám", 9, 6, 24.0), Balance.Slice("Lapok", 6, 1, -20.0), Balance.Slice("Ki nyer", 2, 2, 90.0))))
        assertEquals(listOf("1,50–1,99", "2,00–2,99"), Balance.slices(slips, Balance.By.ODDS).map { it.label })
    }

    @Test fun verdictCountsTheMoneyNotTheRate() {
        // A valódi december: az „Egyéb” aránya a legrosszabb, de a „Ki nyer” vitte a legtöbbet
        val m = listOf(Balance.Slice("Több tipp egyben", 53, 23, 59.0), Balance.Slice("Gólszám", 77, 33, -13.0), Balance.Slice("Ki nyer", 59, 19, -22.0), Balance.Slice("Egyéb", 9, 4, -30.0))
        assertEquals("A legtöbb pénzt a „Több tipp egyben” hozza, és a „Ki nyer” viszi el.", Balance.verdict(m))
        assertEquals("Gólszám", Balance.kind(leg(BetMarkets.PART_SINGLE, "Több mint 2,5", 1.9, true)))
        assertEquals("Egy csapat góljai", Balance.kind(leg(BetMarkets.PART_SINGLE, BetMarkets.HOME_SCORES, 1.3, true)))
        assertEquals("Végeredmény", Balance.kind(leg(BetMarkets.PART_SINGLE, "Pontos eredmény: 1:1", 6.0, true)))
    }

    @Test fun bigWinsAreNamed() {
        fun s(i: Int, odd: Double, won: Boolean) = Slip("$i", 0L, 1000, listOf(leg("Mérkőzés kimenetele (1X2)", "Hazai", odd, won)))
        val slips = (1..12).map { s(it, 2.0, false) } + s(20, 11.0, true) + s(21, 9.0, true)
        val l = Balance.lucky(slips)!!
        assertEquals(1, l.wins)
        assertEquals(-4000.0, l.without, 0.01)
        assertNull(Balance.lucky((1..12).map { s(it, 2.0, true) }))
    }

    @Test fun oldMeetingsDoNotMakeHeadlines() {
        val old = Meetings.of(listOf(h2h("01.01.2016", "A", "B", 2, 1), h2h("01.01.2015", "B", "A", 2, 1), h2h("01.01.2014", "A", "B", 0, 1)), "A", "B")
        assertTrue(MatchIntro.sentences("A", "B", old, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), 2026).isEmpty())
        assertEquals(1, MatchIntro.sentences("A", "B", old, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), 2017).size)
    }

    @Test fun sharedMatchesAndOneGoal() {
        fun l(id: String, won: Boolean? = null) = SlipLeg(id, "H$id", "A$id", "", "Gólok száma (2,5)", "Kevesebb mint 2,5", 1.8, 0.5, 0.5, won)
        val open = listOf(Slip("a", 0, 5000, listOf(l("1"), l("2"))), Slip("b", 0, 5000, listOf(l("1"), l("2"))), Slip("c", 0, 5000, listOf(l("1"), l("2", true))))
        val s = SlipWarn.shared(open)
        assertEquals(listOf(3, 2), s.map { it.slips })
        assertEquals(15000.0, s.first().stake, 0.01)
        assertTrue(SlipWarn.oneGoalAway("Gólok száma (2,5)", "Kevesebb mint 2,5", 2, 0))
        assertFalse(SlipWarn.oneGoalAway("Gólok száma (2,5)", "Kevesebb mint 2,5", 1, 0))
        assertFalse(SlipWarn.oneGoalAway("Mérkőzés kimenetele (1X2)", "Hazai", 1, 0))
    }

    @Test fun fibonacciBrakeStopsTheNextStep() {
        fun s(id: String, at: Long, stake: Int, won: Boolean?) = Slip(id, at, stake, listOf(leg("Gólok száma (2,5)", "Több mint 2,5", 2.0, won)), tags = listOf("A1"))
        val cfg = FibConfig(label = "A1", unit = 1000)
        val stakes = listOf(1000, 2000, 3000, 5000, 8000, 13000, 21000, 34000)
        val lost = stakes.mapIndexed { i, v -> s("$i", i.toLong(), v, false) }
        val run = FibBrake.runs(lost, listOf(cfg), FibBrake.DEFAULT).single()
        assertEquals(9, run.level)
        assertEquals(87000.0, run.inside, 0.01)
        assertEquals(55000L, run.next)
        assertTrue(run.stops)
        assertFalse(FibBrake.runs(lost, listOf(cfg), 0).single().stops)
        val waiting = FibBrake.runs(lost.dropLast(1) + s("x", 99, 34000, null), listOf(cfg), 50000).single()
        assertTrue(waiting.waiting && waiting.stops)
        assertEquals(87000.0, waiting.inside, 0.01)
        assertTrue(FibBrake.runs(emptyList(), listOf(cfg), 50000).isEmpty())
        assertFalse(FibBrake.over(50000, 50000))
    }
}
