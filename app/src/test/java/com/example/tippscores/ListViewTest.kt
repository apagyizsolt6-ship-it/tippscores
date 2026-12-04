package com.example.tippscores

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.data.model.OddsOutcome
import com.example.tippscores.data.repository.ListOdds
import com.example.tippscores.data.repository.ListOddsParser
import com.example.tippscores.domain.LegTone
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.ListJump
import com.example.tippscores.domain.ListMarks
import com.example.tippscores.domain.ListStatus
import com.example.tippscores.domain.LiveOverview
import com.example.tippscores.domain.LiveSort
import com.example.tippscores.domain.RowMarks
import com.example.tippscores.domain.LegLive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ListViewTest {

    private fun match(
        id: String,
        status: String,
        live: Boolean = false,
        h: Int? = null,
        a: Int? = null,
        fav: Boolean = false
    ) = Match(
        id = id,
        leagueName = "Liga",
        leagueCountry = "Ország",
        homeTeam = "H$id",
        homeTeamLogo = "",
        awayTeam = "V$id",
        awayTeamLogo = "",
        homeScore = h,
        awayScore = a,
        status = status,
        isLive = live,
        tipPrediction = null,
        tipConfidence = null,
        isFavorite = fav
    )

    private fun at(hour: Int, minute: Int): Calendar =
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }

    private fun outcome(label: String, best: Double) = OddsOutcome(label = label, average = best, best = best)

    private fun slipOn(matchId: String, market: String, outcome: String) = Slip(
        id = "s$matchId",
        createdAt = 0L,
        stake = 1000,
        legs = listOf(
            SlipLeg(
                matchId = matchId, homeTeam = "H", awayTeam = "V", market = market,
                outcome = outcome, odd = 2.0, modelProb = 0.5, marketProb = 0.5
            )
        )
    )

    // ---- szorzók ----

    @Test
    fun oddsFromInfoUsesTheBestOfThe1X2Market() {
        val info = OddsInfo(
            markets = listOf(
                OddsMarket("Gólok száma", listOf(outcome("Több mint 2,5", 1.9))),
                OddsMarket(
                    "Mérkőzés kimenetele (1X2)",
                    listOf(outcome("Hazai", 2.1), outcome("Döntetlen", 3.4), outcome("Vendég", 3.2))
                )
            )
        )
        val odds = ListOddsParser.fromOddsInfo(info)
        assertNotNull(odds)
        assertEquals(2.1, odds!!.home, 1e-9)
        assertEquals(3.4, odds.draw, 1e-9)
        assertEquals(3.2, odds.away, 1e-9)
    }

    @Test
    fun oddsAreNullWhenIncomplete() {
        assertNull(ListOddsParser.fromOddsInfo(null))
        val partial = OddsInfo(
            markets = listOf(OddsMarket("Mérkőzés kimenetele (1X2)", listOf(outcome("Hazai", 2.0), outcome("Vendég", 3.0))))
        )
        assertNull(ListOddsParser.fromOddsInfo(partial))
    }

    @Test
    fun oddsFromHistorySnapshot() {
        val snap = mapOf(
            "Mérkőzés kimenetele (1X2)|Hazai" to 1.8,
            "Mérkőzés kimenetele (1X2)|Döntetlen" to 3.6,
            "Mérkőzés kimenetele (1X2)|Vendég" to 4.5,
            "Gólok|Több mint 2,5" to 1.7
        )
        val odds = ListOddsParser.fromHistory(snap)
        assertNotNull(odds)
        assertEquals(0, odds!!.favourite)
        assertNull(ListOddsParser.fromHistory(snap - "Mérkőzés kimenetele (1X2)|Vendég"))
    }

    @Test
    fun favouriteAndFairProbabilities() {
        val odds = ListOdds(3.0, 3.4, 2.0)
        assertEquals(2, odds.favourite)
        val p = odds.fairProbabilities()
        assertEquals(1.0, p.first + p.second + p.third, 1e-9)
        assertTrue(p.third > p.first)
    }

    // ---- jelvények ----

    @Test
    fun marksOnlyForMarkedMatches() {
        val matches = listOf(match("1", "20:00"), match("2", "21:00"), match("3", "22:00"))
        val marks = ListMarks.compute(
            matches,
            listOf(slipOn("1", "Mérkőzés kimenetele (1X2)", "Hazai")),
            setOf("2"),
            setOf("2")
        )
        assertEquals(setOf("1", "2"), marks.keys)
        assertTrue(marks["1"]!!.onSlip)
        assertFalse(marks["1"]!!.valueTip)
        assertTrue(marks["2"]!!.valueTip && marks["2"]!!.pinned)
    }

    @Test
    fun liveLegToneFollowsScore() {
        val live = match("1", "30'", live = true, h = 1, a = 0)
        val winning = ListMarks.compute(listOf(live), listOf(slipOn("1", "Mérkőzés kimenetele (1X2)", "Hazai")), emptySet(), emptySet())
        assertEquals(LegTone.GOOD, winning["1"]!!.legTone)
        val losing = ListMarks.compute(listOf(live), listOf(slipOn("1", "Mérkőzés kimenetele (1X2)", "Vendég")), emptySet(), emptySet())
        assertEquals(LegTone.BAD, losing["1"]!!.legTone)
        assertEquals(LegTone.NONE, RowMarks().legTone)
        assertEquals(LegTone.MIXED, RowMarks(legStates = listOf(LegLive.WINNING, LegLive.LOSING)).legTone)
    }

    // ---- szűrők ----

    @Test
    fun statusFilters() {
        val now = at(18, 0)
        val live = match("1", "40'", live = true, h = 0, a = 0)
        val soon = match("2", "19:00")
        val later = match("3", "23:00")
        val done = match("4", "FT", h = 2, a = 1)
        val mine = match("5", "22:00", fav = true)
        val all = listOf(live, soon, later, done, mine)
        val marks = emptyMap<String, RowMarks>()

        assertEquals(listOf("1"), ListFilter.apply(all, ListStatus.LIVE, marks, now, true).map { it.id })
        assertEquals(listOf("2"), ListFilter.apply(all, ListStatus.SOON, marks, now, true).map { it.id })
        assertEquals(listOf("4"), ListFilter.apply(all, ListStatus.DONE, marks, now, true).map { it.id })
        assertEquals(listOf("5"), ListFilter.apply(all, ListStatus.MINE, marks, now, true).map { it.id })
        assertEquals(5, ListFilter.apply(all, ListStatus.ALL, marks, now, true).size)

        val counts = ListFilter.counts(all, marks, now, true)
        assertEquals(5, counts[ListStatus.ALL])
        assertEquals(1, counts[ListStatus.SOON])
    }

    @Test
    fun minutesToStartOnlyTodayAndUpcoming() {
        val now = at(18, 0)
        assertEquals(30, ListFilter.minutesToStart(match("1", "18:30"), now, true))
        assertNull(ListFilter.minutesToStart(match("1", "18:30"), now, false))
        assertNull(ListFilter.minutesToStart(match("2", "FT"), now, true))
        assertNull(ListFilter.minutesToStart(match("3", "30'", live = true), now, true))
    }

    @Test
    fun finishedAndUpcomingKnowRawStatuses() {
        assertTrue(ListFilter.isFinished(match("1", "AET")))
        assertTrue(ListFilter.isFinished(match("1", "Vége")))
        assertFalse(ListFilter.isUpcoming(match("2", "POSTP.")))
        assertTrue(ListFilter.isUpcoming(match("3", "20:00")))
    }

    // ---- Élő fül ----

    @Test
    fun liveSummaryCountsLiveAndGoals() {
        val list = listOf(
            match("1", "30'", live = true, h = 1, a = 1),
            match("2", "70'", live = true, h = 2, a = 0),
            match("3", "FT", h = 3, a = 0),
            match("4", "20:00")
        )
        val s = LiveOverview.summary(list)
        assertEquals(2, s.live)
        assertEquals(7, s.goals)
    }

    @Test
    fun liveMinuteAndSorting() {
        assertEquals(45, LiveOverview.minute(match("1", "HT", live = true)))
        assertEquals(72, LiveOverview.minute(match("1", "72'", live = true)))
        val a = match("a", "20'", live = true, h = 0, a = 0)
        val b = match("b", "80'", live = true, h = 3, a = 1)
        val c = match("c", "50'", live = true, h = 1, a = 0)
        val list = listOf(a, b, c)
        assertEquals(listOf("b", "c", "a"), LiveOverview.sort(list, LiveSort.MINUTE, emptyMap()).map { it.id })
        assertEquals(listOf("b", "c", "a"), LiveOverview.sort(list, LiveSort.GOALS, emptyMap()).map { it.id })
        assertEquals(listOf("a", "b", "c"), LiveOverview.sort(list, LiveSort.LEAGUE, emptyMap()).map { it.id })
        val marks = mapOf("a" to RowMarks(onSlip = true))
        assertEquals("a", LiveOverview.sort(list, LiveSort.MINE, marks).first().id)
    }

    // ---- ugrás ----

    @Test
    fun jumpTargetPrefersLiveThenSoonest() {
        val now = at(18, 0)
        val later = match("1", "22:00")
        val soon = match("2", "18:45")
        val live = match("3", "55'", live = true)
        assertEquals("3", ListJump.target(listOf(later, soon, live), now, true)!!.id)
        assertEquals("2", ListJump.target(listOf(later, soon), now, true)!!.id)
        assertNull(ListJump.target(listOf(match("4", "FT")), now, true))
    }
}
