package com.example.tippscores.domain

import com.example.tippscores.data.local.PressureSample
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.PitchEventKind
import com.example.tippscores.data.model.PitchPhase
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Valódi StatPal odds/live pillanatkép (2026.12.17., 8 élő meccs) alapján. */
class LivePitchTest {

    private val root: JsonObject = JsonParser.parseString(
        javaClass.classLoader!!.getResource("live_pitch_sample.json")!!.readText()
    ).asJsonObject

    private fun frame(home: String, homeId: String? = null, r: JsonObject = root) =
        LivePitch.pick(LivePitch.candidates(r), homeId, null, home, "?")?.let { LivePitch.parse(r, it, "x") }

    @Test
    fun readsEveryLiveMatch() {
        val rows = LivePitch.candidates(root)
        assertEquals(8, rows.size)
        rows.forEach { assertNotNull(LivePitch.parse(root, it, "x")) }
    }

    @Test
    fun homeCornerPutsBallInTheAwayCorner() {
        val f = frame("Persibo Bojonegoro")!!
        assertEquals(PitchPhase.CORNER, f.phase)
        assertEquals("Szöglet", f.title)
        assertEquals(true, f.homeSide)
        assertEquals(0.99f, f.ballX!!, 1e-4f)
        assertEquals(0.94f, LivePitch.advance(f), 1e-4f)
        assertEquals("15:32", f.clock)
        assertEquals(1, f.record!!.corners)
    }

    @Test
    fun awayDangerousAttackReachesHomeHalf() {
        val f = frame("Kasem Bundit University")!!
        assertEquals(PitchPhase.DANGER, f.phase)
        assertEquals(false, f.homeSide)
        assertEquals(0.79f, LivePitch.advance(f), 1e-4f)
        assertEquals(2, f.record!!.cards)
    }

    @Test
    fun missingBallIsNull() {
        val f = frame("Persinab Nabire")!!
        assertNull(f.ballX)
        assertEquals("Támadás", f.title)
        assertEquals(0.64f, LivePitch.advance(f), 1e-4f)
    }

    @Test
    fun staleBallIsHidden() {
        val old = root.deepCopy()
        old.addProperty("updated_ts", root.get("updated_ts").asLong + 60_000L)
        assertNull(frame("Persibo Bojonegoro", r = old)!!.ballX)
    }

    @Test
    fun goalStateAndScore() {
        val f = frame("PSN Ngada")!!
        assertEquals(PitchPhase.GOAL, f.phase)
        assertEquals(0, f.homeGoals)
        assertEquals(2, f.awayGoals)
    }

    @Test
    fun sharedMainIdIsResolvedByTeam() {
        val same = LivePitch.candidates(root)
            .filter { it.getAsJsonObject("match_info").get("main_id").asString == "2026121790893" }
        assertEquals(2, same.size)
        val m = LivePitch.pick(same, "2377281", "2377278", "Persinab Nabire", "Persipani Paniai")!!
        assertEquals("Persinab Nabire vs Persipani Paniai", m.getAsJsonObject("match_info").get("name").asString)
        assertNull(LivePitch.pick(same.take(1), "1", "2", "Más", "Csapat"))
    }

    @Test
    fun zeroCornersLateInTheHalfMeansNoData() {
        val f = frame("Yala FC")!!
        assertNull(f.record!!.corners)
        assertEquals(1, f.record!!.cards)
        assertTrue(f.stats.none { it.label == "Szöglet" })
    }

    @Test
    fun kitColorsStayReadable() {
        // Zöld mez a fűvön nem látszana; két hasonló mez közül a vendégé változik
        val (green, _) = LivePitch.kitColors("#4BD43B", "#0A0A0A")
        assertNotEquals(0xFF4BD43B.toInt(), green)
        val (h, a) = LivePitch.kitColors("#C40010", "#D6003D")
        assertEquals(0xFFC40010.toInt(), h)
        assertNotEquals(0xFFD6003D.toInt(), a)
        // Fekete mez: nem sötétíti el a pályát
        assertEquals(0xFFDDE5EF.toInt(), LivePitch.kitColors("#C40010", "#0A0A0A").second)
        val (w, s) = LivePitch.kitColors(null, "")
        assertNotEquals(w, s)
    }

    @Test
    fun stateNames() {
        assertEquals("Közvetlen szabadrúgás", LivePitch.describe("Home Team Direct Free Kick").second)
        assertEquals("Közvetett szabadrúgás", LivePitch.describe("Home Team Indirect Free Kick").second)
        assertEquals(PitchPhase.GOAL_KICK, LivePitch.describe("Away Team Goal Kick").first)
        assertEquals("Labdabirtoklás", LivePitch.describe("Home Team In Possession").second)
        assertEquals("Hosszabbítás percei", LivePitch.describe("Injury Time").second)
        assertEquals("Something New", LivePitch.describe("Home Team Something New").second)
    }

    private fun rec(c: Int, y: Int, r: Int = 0) = MatchStatRecord(
        matchId = "m", homeId = "", homeName = "", awayId = "", awayName = "",
        homeCorners = c, awayCorners = 0, homeYellow = y, awayYellow = 0, homeRed = r, awayRed = 0
    )

    private fun track(part: String, h: Int, a: Int, r: MatchStatRecord? = null) =
        LivePitch.part(part, h, a, r, "Alfa", "Béta")

    @Test
    fun overAndUnderTracks() {
        assertEquals("8, még 2 kell", track("Szöglet: Több mint 9,5", 0, 0, rec(8, 0)).status)
        assertEquals(LivePitch.TrackState.WON, track("Szöglet: Több mint 9,5", 0, 0, rec(10, 0)).state)
        // Tippmix-szabály: sárga + piros = 3 pont
        assertEquals("3, még 2 kell", track("Lap: Több mint 4,5", 0, 0, rec(0, 1, 1)).status)
        assertEquals("Lappont több mint 4,5", track("Lap: Több mint 4,5", 0, 0, rec(0, 1)).label)
        assertEquals("3, még 1 belefér", track("Lap: Kevesebb mint 4,5", 0, 0, rec(0, 3)).status)
        assertEquals("4, több nem fér bele", track("Lap: Kevesebb mint 4,5", 0, 0, rec(0, 4)).status)
        assertEquals(LivePitch.TrackState.LOST, track("Lap: Kevesebb mint 4,5", 0, 0, rec(0, 5)).state)
        assertEquals(LivePitch.TrackState.UNKNOWN, track("Szöglet: Több mint 9,5", 0, 0, null).state)
    }

    @Test
    fun goalTracks() {
        assertEquals("3, még 1 kell", track("Több mint 3,5", 2, 1).status)
        assertEquals("1, még 1 kell", track("Igen", 1, 0).status)
        assertEquals(LivePitch.TrackState.WON, track("Igen", 1, 1).state)
        assertEquals(LivePitch.TrackState.LOST, track("Nem", 1, 1).state)
        assertEquals("most nyer", track("Hazai", 1, 0).status)
        assertEquals("2, még 1 kell", track("Vendég gól: Több mint 2,5", 0, 2).status)
    }

    @Test
    fun builderLegGivesOneRowPerPart() {
        val leg = SlipLeg(
            matchId = "m", homeTeam = "Alfa", awayTeam = "Béta", market = BetMarkets.BUILDER,
            outcome = "Igen + Több mint 3,5", odd = 3.0, modelProb = 0.3, marketProb = 0.3
        )
        val slip = Slip(id = "1", createdAt = 0L, stake = 1000, legs = listOf(leg))
        val rows = LivePitch.tracks(listOf(slip, slip.copy(id = "2")), "m", 1, 1, null)
        assertEquals(listOf("Mindkét csapat szerez gólt", "Gól több mint 3,5"), rows.map { it.label })
        assertTrue(LivePitch.tracks(listOf(slip), "masik", 1, 1, null).isEmpty())
    }

    @Test
    fun mergeNeverDecreases() {
        val m = LivePitch.merge(rec(4, 1), rec(6, 0))!!
        assertEquals(6, m.corners)
        assertEquals(1, m.cards)
    }

    @Test
    fun eventsAreOrderedWithRunningScore() {
        val goals = frame("Yala FC")!!.events.filter { it.kind == PitchEventKind.GOAL }
        assertEquals(
            listOf("Gól, 1 : 0", "Gól, 1 : 1", "Gól, 2 : 1", "Gól, 2 : 2", "Gól, 2 : 3"),
            goals.map { it.label }
        )
        val corners = frame("Pasuruan United")!!.events.filter { it.kind == PitchEventKind.CORNER }
        assertEquals(listOf("1. szöglet", "2. szöglet", "3. szöglet", "4. szöglet"), corners.map { it.label })
    }

    @Test
    fun clockIncludesTheAgeOfTheData() {
        // 15:32 + 10 mp: ennyivel korábbi a meccs időbélyege a válaszénál
        assertEquals("15:42", LivePitch.formatClock(frame("Persibo Bojonegoro")!!.clockSeconds!!))
        assertNull(LivePitch.clockToSeconds("46"))
    }

    @Test
    fun substitutionDoesNotPaintThePitch() {
        val f = frame("Persinab Nabire")!!
        assertTrue(LivePitch.paints(f))
        val (phase, title) = LivePitch.describe("Home Team Substitution")
        assertEquals(false, LivePitch.paints(f.copy(phase = phase, title = title)))
        val (p2, t2) = LivePitch.describe("Half Time")
        assertTrue(LivePitch.isSummary(f.copy(phase = p2, title = t2)))
    }

    @Test
    fun dangerousShare() {
        assertEquals(18f / 22f, frame("Persibo Bojonegoro")!!.homeShare!!, 1e-4f)
    }

    @Test
    fun momentumBars() {
        assertTrue(LivePitch.momentum(emptyList()).isEmpty())
        // 30. percben nyitották meg (átlag), utána a vendég támadott
        val bars = LivePitch.momentum(
            listOf(PressureSample(30, 10f, 5f), PressureSample(33, 10f, 8f), PressureSample(33, 10f, 9f), PressureSample(36, 11f, 9f))
        )
        assertEquals(12, bars.size)
        assertTrue(bars.take(10).all { it.average && it.value > 0f })
        assertEquals(-1f, bars[10].value, 1e-4f)
        assertEquals(false, bars[10].average)
        assertTrue(bars[11].value > 0f)
    }

    private val base = Match(
        id = "", leagueName = "", leagueCountry = "", homeTeam = "", homeTeamLogo = "", awayTeam = "",
        awayTeamLogo = "", homeScore = 0, awayScore = 0, status = "10'", isLive = true,
        tipPrediction = null, tipConfidence = null
    )

    private fun match(id: String, live: Boolean = true, fav: Boolean = false) = base.copy(
        id = id, homeTeam = "Alfa$id", awayTeam = "Beta$id", isLive = live, isFavorite = fav
    )

    private fun openSlip(id: String) = Slip(
        id = "s$id", createdAt = 0L, stake = 1000,
        legs = listOf(
            SlipLeg(
                matchId = id, homeTeam = "Alfa$id", awayTeam = "Beta$id", market = "Szöglet",
                outcome = "Több mint 9,5", odd = 2.0, modelProb = 0.5, marketProb = 0.5
            )
        )
    )

    @Test
    fun chooseOwnMatchesFirst() {
        val list = listOf(match("1"), match("2", fav = true), match("3"), match("4", live = false, fav = true))
        assertEquals(listOf("3", "2"), LivePitch.choose(list, listOf(openSlip("3")), all = false).map { it.id })
        assertEquals(listOf("3", "2", "1"), LivePitch.choose(list, listOf(openSlip("3")), all = true).map { it.id })
        assertTrue(LivePitch.choose(listOf(match("1")), emptyList(), all = false).isEmpty())
        assertEquals(listOf("2", "3", "1"), LivePitch.choose(listOf(match("1"), match("2"), match("3")), emptyList(), all = true, noData = setOf("1")).map { it.id })
        assertEquals(6, LivePitch.choose((1..9).map { match("$it") }, emptyList(), all = true).size)
    }

    @Test
    fun keepDoesNotReorder() {
        val a = match("1")
        val b = match("2")
        // az 1-es véget ért, de látható marad; a 3-as a végére kerül
        val all = listOf(match("3"), b, a.copy(isLive = false))
        assertEquals(listOf("1", "2", "3"), LivePitch.keep(listOf("1", "2"), listOf(match("3"), b), all))
    }

    @Test
    fun codesAndBrief() {
        assertEquals("THA", LivePitch.code("Thanh Hoa"))
        assertEquals("POR", LivePitch.code("FC Porto"))
        val rows = listOf(track("Igen", 1, 1), track("Szöglet: Több mint 9,5", 1, 1, rec(8, 0)))
        val b = LivePitch.brief(rows)!!
        assertEquals("Szöglet: 8, még 2 kell", b.label + ": " + b.status)
        assertEquals("G/G: Bejött", LivePitch.brief(rows.take(1))!!.let { it.label + ": " + it.status })
        assertNull(LivePitch.brief(emptyList()))
    }

    @Test
    fun unfinishedBarGrowsInsteadOfJumping() {
        // 1 perc alatt +1: nem szorzódik fel 3 percre
        val bars = LivePitch.momentum(listOf(PressureSample(3, 3f, 0f), PressureSample(4, 4f, 0f)))
        assertEquals(1f, bars[0].value, 1e-4f)
        assertEquals(1f / 3f, bars[1].value, 1e-4f)
    }

    @Test
    fun rhythmIsTheMedianGap() {
        assertNull(LivePitch.rhythmSeconds(listOf(0L, 5_000L)))
        assertEquals(5, LivePitch.rhythmSeconds(listOf(0L, 5_000L, 5_000L, 10_000L, 15_000L, 40_000L)))
    }
}
