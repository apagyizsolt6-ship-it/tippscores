package com.example.tippscores.domain

import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rendező, Esti műsor, Esti összefoglaló, családi bajnokság, Meccsalbum, csapatszínek. */
class MatchdayTest {

    private fun match(id: String, status: String, live: Boolean = false, h: Int? = null, a: Int? = null, fav: Boolean = false, preset: Int = -1) =
        Match(
            id = id, leagueName = "L", leagueCountry = "", presetOrder = preset, homeTeam = "Alma $id", homeTeamLogo = "",
            awayTeam = "Barack $id", awayTeamLogo = "", homeScore = h, awayScore = a, status = status, isLive = live,
            tipPrediction = null, tipConfidence = null, isFavorite = fav
        )

    private fun frame(phase: PitchPhase, h: Int = 0, a: Int = 0, minute: Int = 30, done: Boolean = false, side: Boolean? = true) = PitchFrame(
        clock = "$minute:00", homeGoals = h, awayGoals = a, phase = phase, homeSide = side, title = "x",
        homeColor = 0xFF1F5BFF.toInt(), awayColor = 0xFFE0263C.toInt(), finished = done, minute = minute, ticking = !done
    )

    private fun feed(id: String, f: PitchFrame?) = Director.Feed(id, f)

    // ------------------------------------------------------------ Rendező

    @Test
    fun directorGoesWhereItHappens() {
        val d = Director()
        val calm = frame(PitchPhase.POSSESSION)
        assertEquals("b", d.step(0, listOf(feed("a", calm), feed("b", frame(PitchPhase.ATTACK))))!!.id)
        val now = listOf(feed("a", frame(PitchPhase.DANGER)), feed("b", calm))
        assertNull("túl korán nem ugrál", d.step(5_000, now))
        val cut = d.step(13_000, now)!!
        assertEquals("a", cut.id)
        assertEquals("Veszélyes támadás!", cut.reason)
        assertNull(d.step(26_000, now))
    }

    @Test
    fun directorCutsToGoalsAtOnceAndQueuesTheSecond() {
        val d = Director()
        val calm = frame(PitchPhase.POSSESSION)
        d.step(0, listOf(feed("a", calm), feed("b", calm), feed("c", calm)))
        val first = d.current!!
        val (x, y) = listOf("a", "b", "c").filter { it != first }
        fun feeds(gx: Int, gy: Int) = listOf(feed(first, calm), feed(x, frame(PitchPhase.GOAL, gx)), feed(y, frame(PitchPhase.POSSESSION, 0, gy)))
        // A nyitó kapcsolás tartási ideje után
        assertNull(d.step(12_500, listOf(feed(first, calm), feed(x, calm), feed(y, calm))))
        val goal = d.step(13_000, feeds(1, 0))!!
        assertTrue(goal.goal && goal.id == x)
        assertNull("a gólnál ott marad", d.step(18_000, feeds(1, 1)))
        val second = d.step(13_000 + Director.GOAL_HOLD_MS, feeds(1, 1))!!
        assertEquals(y, second.id)
        assertTrue(second.goal && second.reason.startsWith("Közben"))
        assertNull(d.step(80_000, feeds(1, 1))?.takeIf { it.goal })
    }

    @Test
    fun directorLeavesPauseForgetsCancelledGoalAndKeepsLock() {
        val d = Director()
        val calm = frame(PitchPhase.POSSESSION)
        d.step(0, listOf(feed("a", calm)))
        val next = d.step(13_000, listOf(feed("a", frame(PitchPhase.PAUSE, done = true)), feed("b", calm)))!!
        assertEquals("b", next.id)
        assertTrue(next.reason.contains("vége"))
        // Zárolva csak a saját gól számít
        assertNull(d.step(40_000, listOf(feed("a", frame(PitchPhase.GOAL, 1)), feed("b", calm)), locked = true))
        assertEquals("b", d.step(41_000, listOf(feed("b", frame(PitchPhase.GOAL, 1))), locked = true)!!.id)
        // Visszavont gólra nem kapcsol
        val e = Director()
        e.step(0, listOf(feed("a", calm), feed("b", calm)))
        val other = if (e.current == "a") "b" else "a"
        e.step(1_000, listOf(feed(e.current!!, calm), feed(other, frame(PitchPhase.POSSESSION, 1))))
        e.step(2_000, listOf(feed(e.current!!, calm), feed(other, frame(PitchPhase.POSSESSION, 0))))
        assertNull(e.step(14_000, listOf(feed(e.current!!, calm), feed(other, calm))))
        assertNull(Director().step(0, emptyList()))
    }

    // ------------------------------------------------------------ Esti műsor

    @Test
    fun eveningSlotsSuggestionAndOverlap() {
        val list = listOf(
            match("1", "18:00", fav = true), match("2", "20:45", preset = 0), match("3", "21:00", preset = 1), match("4", "23:00", preset = 2),
            match("5", "19:00"), match("6", "FT", h = 1, a = 0), match("7", "60'", live = true, h = 0, a = 0), match("8", "09:00", preset = 1)
        )
        val slots = EveningPlan.slots(list, 17 * 60 + 30, setOf("5"))
        assertEquals(listOf("7", "1", "5", "2", "3", "4"), slots.map { it.match.id })
        assertEquals(17 * 60 + 30 - 77, slots[0].start)
        val best = EveningPlan.suggest(slots)
        // A 21:00-s szinte végig ütközik a 20:45-össel, ezért kimarad
        assertEquals(listOf("1", "5", "2", "4"), best.map { it.match.id })
        assertEquals(2 to 19 * 60, EveningPlan.peak(best))
        assertTrue(EveningPlan.summary(best).startsWith("4 meccs, 18:00 és 0:55 között. 19:00-kor 2 megy egyszerre"))
        assertTrue(EveningPlan.overlaps(slots[1], slots[2]))
        assertEquals("23:55", EveningPlan.clock(-5))
    }

    // ------------------------------------------------------------ Esti összefoglaló

    private fun ev(minute: String, team: String, type: String = "Gól", who: String = "Kis Pál") = MatchEvent(minute, team, who, null, type)

    @Test
    fun reelOrdersGoalsAndFindsTheComeback() {
        val m = match("1", "FT", h = 3, a = 2)
        val goals = EveningReel.goals(
            m, listOf(
                ev("90+3", "Alma 1"), ev("12'", "Barack 1"), ev("20", "Barack 1", "Tizenegyes gól"), ev("55", "Alma 1"),
                ev("70", "Alma 1", "Öngól"), ev("71", "Alma 1", "Sárga lap")
            )
        )
        assertEquals(listOf("0:1", "0:2", "1:2", "2:2", "3:2"), goals.map { "${it.homeGoals}:${it.awayGoals}" })
        assertTrue(goals[1].penalty && goals[3].own)
        assertTrue("hiányos listából nincs gól", EveningReel.goals(m, listOf(ev("12", "Barack 1"))).isEmpty())
        val g = EveningReel.Game(m, "Alma", "Barack", 3, 2, goals, true)
        val dull = EveningReel.Game(match("2", "FT", h = 0, a = 0), "X", "Y", 0, 0, emptyList(), false)
        val parts = EveningReel.build(listOf(g, dull))
        assertEquals(3, parts.count { it is EveningReel.Part.Goal })
        val fact = parts.filterIsInstance<EveningReel.Part.Fact>().single()
        assertEquals("Alma hátrányból fordított", fact.text)
        assertTrue(parts.first() is EveningReel.Part.Opening && parts.last() is EveningReel.Part.Closing)
        assertTrue(parts.sumOf { it.seconds.toDouble() } < 120)
        assertTrue(EveningReel.build(emptyList()).isEmpty())
        assertTrue(EveningReel.speech(parts.first { it is EveningReel.Part.Goal }).contains("percben"))
    }

    // ------------------------------------------------------------ Családi bajnokság

    private val start = 1_800_000_000_000L
    private val games = listOf(
        CupGame("g1", "2026-12-18", "Újpest", "Győr", start, 2, 1),
        CupGame("g2", "2026-12-18", "Ajax", "PSV", start + 3_600_000),
        CupGame("g3", "2026-11-18", "Roma", "Lazio", start - 5_000_000_000L, 0, 0)
    )

    @Test
    fun cupPointsTableAndLateTips() {
        fun p(h: Int, a: Int) = FamilyCup.points(CupTip("x", "g1", h, a, 0), games[0])
        assertEquals(listOf(5, 3, 2, 0, 0), listOf(p(2, 1), p(1, 0), p(3, 0), p(1, 1), p(0, 2)))
        assertNull(FamilyCup.points(CupTip("x", "g2", 1, 1, 0), games[1]))
        var d = CupData(games)
        d = FamilyCup.tip(d, CupTip("Anna", "g1", 2, 1, start - 1000))
        d = FamilyCup.tip(d, CupTip("Béla", "g1", 1, 1, start - 1000))
        d = FamilyCup.tip(d, CupTip("Béla", "g1", 2, 1, start + 1000))
        assertEquals(1, d.tips.first { it.player == "Béla" }.home)
        d = FamilyCup.tip(d, CupTip("Béla", "g3", 0, 0, start - 6_000_000_000L))
        assertEquals(listOf("Anna", "Béla"), FamilyCup.table(d, "2026-12").map { it.player })
        assertEquals(listOf("2026-11" to listOf("Béla")), FamilyCup.trophies(d, "2026-12"))
    }

    @Test
    fun cupCodeTravelsInsideAMessageAndMergesBothWays() {
        val a = CupData(games.map { it.copy(homeGoals = null, awayGoals = null) }, listOf(CupTip("Anna", "g1", 2, 1, start - 5000), CupTip("Béla", "g1", 0, 0, start - 9000)))
        val b = CupData(games.take(2), listOf(CupTip("Béla", "g1", 1, 1, start - 2000), CupTip("Béla", "g2", 3, 0, start - 1000)))
        val code = FamilyCup.encode(b, start)
        val got = FamilyCup.decode("Szia! Itt a tippem:\n$code\nPuszi")!!
        assertEquals(b, got)
        val ab = FamilyCup.merge(a, got)
        assertEquals(ab, FamilyCup.merge(got, a))
        assertEquals(ab, FamilyCup.merge(ab, a))
        assertEquals(2, ab.games.first { it.id == "g1" }.homeGoals)
        assertEquals(1, ab.tips.first { it.player == "Béla" && it.game == "g1" }.home)
        assertNull(FamilyCup.decode(code.dropLast(12)))
        assertNull(FamilyCup.decode("semmi"))
        assertNull(FamilyCup.decode("TIPPKUPA-abc"))
        // Egy hónapnyi játék kódja is elfér egy üzenetben
        val many = (0 until 80).map { CupGame("99887$it", "2026-12-1${it % 8}", "Budapest Honvéd $it", "Debreceni VSC $it", start - it * 3_600_000L) }
        val tips = many.flatMap { g -> listOf("Anna", "Béla").map { CupTip(it, g.id, it.length % 3, 1, g.kickoff - 60_000) } }
        assertTrue(FamilyCup.encode(CupData(many, tips), start).length < 4000)
    }

    // ------------------------------------------------------------ Album és csapatszínek

    private fun card(key: String, sec: Int, h: Int, a: Int, goals: String = "", home: String = "Alma") = AlbumCard(
        key, home, "Barack $key", null, null, "", "", "Liga $key", "", 0L, h, a, goals, 1, 2, sec, true
    )

    @Test
    fun albumTiersSeasonAndBadges() {
        assertNull(AlbumCard.Tier.of(599))
        assertEquals(AlbumCard.Tier.BRONZE, AlbumCard.Tier.of(600))
        assertEquals(AlbumCard.Tier.GOLD, AlbumCard.Tier.of(4000))
        assertEquals(2026, MatchAlbum.season(2026, 12))
        assertEquals(2026, MatchAlbum.season(2027, 5))
        assertEquals("2026/27", MatchAlbum.seasonName(2026))
        val cards = listOf(card("1", 700, 4, 2, "14h,90a"), card("2", 1900, 0, 0))
        assertEquals(listOf(14 to true, 90 to false), cards[0].goalList)
        assertTrue(cards[1].goalList.isEmpty())
        val s = MatchAlbum.summary(cards)
        assertEquals(6, s.goals)
        assertEquals("Alma (2 meccs)", s.favorite)
        assertEquals(listOf("Gólzápor", "Türelmes néző", "Utolsó perc"), MatchAlbum.badges(cards).filter { it.done }.map { it.name })
        assertFalse(MatchAlbum.badges(emptyList()).any { it.done })
    }

    @Test
    fun skinKeepsHeaderReadable() {
        for (hue in 0 until 360 step 15) {
            val c = TeamSkin.header(StudioColors.rgb(hue.toFloat(), 0.8f, 0.95f))
            assertTrue(TeamSkin.contrast(c, 0xFFFFFFFF.toInt()) >= 4.5)
        }
        assertTrue(TeamSkin.contrast(TeamSkin.header(0xFFFFFFFF.toInt()), 0xFFFFFFFF.toInt()) >= 4.5)
        assertEquals(0, TeamSkin.mood(null, 3).side)
        assertEquals(0, TeamSkin.mood(frame(PitchPhase.DANGER, done = true), 3).side)
        val hot = TeamSkin.mood(frame(PitchPhase.SHOT, side = false), 4)
        assertEquals(-1, hot.side)
        assertTrue(hot.power > TeamSkin.mood(frame(PitchPhase.ATTACK, side = false), 4).power)
        assertNotNull(TeamSkin.Mood.CALM)
    }

    // ------------------------------------------------------------ Pontos végeredmény

    @Test
    fun correctScoreShowsOnlyTheWantedResults() {
        val wanted = ("1-0;0-1;2-0;0-2;3-0;0-3;0-4;4-0;5-0;0-5;1-2;1-3;2-1;3-1;3-2;2-3;4-1;1-4;2-4;4-2;3-4;4-3;5-1;1-5;2-5;5-2;5-3;3-5;" +
            "0-0;1-1;2-2;3-3").split(";").map { CorrectScore.score(it)!! }.toSet()
        assertEquals(wanted, CorrectScore.SCORES)
        assertEquals(32, CorrectScore.GROUPS.sumOf { g -> g.rows.sumOf { it.scores.size } })
        CorrectScore.GROUPS.forEach { g ->
            g.rows.forEach { r -> r.scores.forEach { (h, a) -> assertEquals(r.home, if (h == a) null else h > a) } }
        }
        assertNull(CorrectScore.score("4-4"))
        assertNull(CorrectScore.score("other"))
        assertEquals(2 to 1, CorrectScore.ofPart("Pontos eredmény: 2:1"))
    }

    @Test
    fun correctScorePrefersTippmixAndFallsBackAsAWhole() {
        val tm = CorrectScore.pick(
            listOf(
                Triple("Correct Score", "1-0", 6.5), Triple("Correct Score", "2:1", 8.0), Triple("Correct Score", "6-0", 90.0),
                Triple("Correct Score HT", "0-0", 2.1), Triple("Totals", "1-1", 3.0)
            )
        )
        assertEquals(mapOf((1 to 0) to 6.5, (2 to 1) to 8.0), tm)
        val sp = mapOf((0 to 0) to 9.0)
        assertEquals(listOf("Tippmix"), CorrectScore.sources(emptyMap(), tm, sp).map { it.name })
        assertEquals(listOf("TippmixPRO", "Tippmix"), CorrectScore.sources(tm, tm, sp).map { it.name })
        assertTrue(CorrectScore.sources(emptyMap(), emptyMap(), sp).single().statpal)
        assertTrue(CorrectScore.sources(emptyMap(), emptyMap(), emptyMap()).isEmpty())
    }

    @Test
    fun timelineKeepsEveryChosenMatch() {
        val slots = EveningPlan.slots(listOf(match("1", "18:00", preset = 0), match("2", "19:00"), match("3", "20:00", preset = 1), match("4", "21:00")), 1000, emptySet())
        assertEquals(listOf("1", "3"), EveningPlan.onLine(slots, emptySet(), 10).map { it.match.id })
        assertEquals(listOf("2", "3", "4").size, EveningPlan.onLine(slots, setOf("2", "4"), 3).size)
        assertTrue(EveningPlan.onLine(slots, setOf("2", "4"), 1).map { it.match.id } == listOf("2", "4"))
    }

    @Test
    fun oneAnswerFeedsEveryLivePitch() {
        val one = com.google.gson.JsonParser().parse(java.io.File("src/test/resources/live_pitch_sample.json").readText()).asJsonObject
        val row = LivePitch.candidates(one).first()
        val info = row.getAsJsonObject("team_info")
        val home = info.getAsJsonObject("home").get("name").asString
        val away = info.getAsJsonObject("away").get("name").asString
        val root = com.google.gson.JsonObject()
        root.add("live_matches", com.google.gson.JsonArray().apply { add(row) })
        val real = match("x", "60'", live = true).copy(homeTeam = home, awayTeam = away)
        // Az azonosító nélküli idegen meccs nem kaphatja meg a lista egyetlen meccsét
        assertEquals(setOf("x"), LivePitch.parseAll(root, listOf(real, match("y", "10'", live = true))).keys)
    }
}
