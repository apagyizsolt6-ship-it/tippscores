package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import com.example.tippscores.data.model.PitchStat
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveInsightTest {

    private val rec = MatchStatRecord(
        matchId = "x", homeId = "", homeName = "", awayId = "", awayName = "", homeCorners = 5, awayCorners = 3,
        homeYellow = 1, awayYellow = 2, homeRed = 0, awayRed = 0
    )
    private val frame = PitchFrame(
        clock = "67:15", homeGoals = 2, awayGoals = 1, phase = PitchPhase.DANGER, homeSide = true, title = "Veszélyes támadás",
        homeColor = 0, awayColor = 0, minute = 67, record = rec, homeShare = 0.58f,
        stats = listOf(PitchStat("Szöglet", 5, 3), PitchStat("Lövés", 9, 6), PitchStat("Veszélyes", 41, 29))
    )

    @Test
    fun chancesFollowTheScoreAndTheClock() {
        val c = LiveInsight.chances(frame)!!
        assertEquals(1f, c.home + c.draw + c.away, 1e-3f)
        assertTrue("$c", c.home in 0.75f..0.87f && c.away < 0.06f)
        assertTrue(LiveInsight.chances(frame.copy(minute = 88))!!.home > c.home)
        // kiállítás a hazainál: romlik az esélye
        assertTrue(LiveInsight.chances(frame.copy(record = rec.copy(homeRed = 1)))!!.home < c.home)
        assertNull(LiveInsight.chances(frame.copy(finished = true)))
        assertNull(LiveInsight.chances(frame.copy(minute = 105)))
        assertEquals(100, LiveInsight.percents(c).sum())
    }

    @Test
    fun nextTenMinutes() {
        val n = LiveInsight.next(frame, rec)
        assertEquals(listOf("gól", "szöglet", "lap"), n.map { it.label })
        assertTrue("$n", n[0].chance in 0.2f..0.32f && n[1].chance in 0.55f..0.75f && n[2].chance in 0.25f..0.45f)
        assertTrue(n[0].home!! > n[0].away!!)
        assertEquals(1, LiveInsight.next(frame, null).size)
        assertTrue(LiveInsight.next(frame.copy(minute = 92), rec)[0].chance < 0.06f)
    }

    @Test
    fun liveOddsCorrectTheModel() {
        // Döntetlen állás, de a piac szerint a vendég toronymagas esélyes
        val f = frame.copy(homeGoals = 2, awayGoals = 2, minute = 54, homeShare = 0.255f)
        val alone = LiveInsight.chances(f)!!
        val mixed = LiveInsight.chances(f.copy(market = listOf(0.08f, 0.23f, 0.69f)))!!
        assertTrue("$alone $mixed", mixed.away > alone.away + 0.1f && mixed.draw < alone.draw)
        assertEquals(1f, mixed.home + mixed.draw + mixed.away, 1e-3f)
        val goal = LiveInsight.next(f.copy(market = listOf(0.08f, 0.23f, 0.69f)), null)[0]
        assertEquals(goal.chance, goal.home!! + goal.away!!, 1e-4f)
        assertTrue(goal.away!! > goal.home!! * 2)
    }

    @Test
    fun paceText() {
        fun t(p: String) = LivePitch.part(p, 2, 1, rec, "A", "B")
        assertEquals(
            "Elég, ha 11 percenként jön egy, eddig 8 percenként jött egy.", LiveInsight.pace(t("Szöglet: Több mint 9,5"), 67)
        )
        assertEquals(
            "Még 2 belefér 23 perc alatt, eddig 8 percenként jött egy.", LiveInsight.pace(t("Szöglet: Kevesebb mint 10,5"), 67)
        )
        assertNull(LiveInsight.pace(t("Szöglet: Több mint 5,5"), 67))
        assertNull(LiveInsight.pace(t("Hazai"), 67))
    }

    @Test
    fun comments() {
        val heat = PitchHeat.Heat(4, 2f, 10, 9, 2)
        assertEquals("Az utolsó 10 percben 9 veszélyes támadásuk volt.", LiveInsight.comment(frame, heat, "A", "B"))
        assertEquals("Eddig 41 veszélyes támadásuk volt.", LiveInsight.comment(frame, null, "A", "B"))
        assertEquals("Eddig 9 lövésük volt.", LiveInsight.comment(frame.copy(phase = PitchPhase.SHOT), null, "A", "B"))
        assertEquals(
            "Egy góllal egyenlíthetnének.",
            LiveInsight.comment(frame.copy(phase = PitchPhase.THROW_IN, homeSide = false), null, "A", "B")
        )
        assertNull(LiveInsight.comment(frame.copy(homeSide = null), null, "A", "B"))
    }

    @Test
    fun ballMapCountsEachUpdateOnce() {
        var m = BallMap()
        for (i in 1..20) {
            val f = frame.copy(ballX = 0.9f, ballY = 0.1f, updatedTs = i.toLong())
            m = m.add(f).add(f)
        }
        for (i in 21..25) m = m.add(frame.copy(ballX = 0.1f, ballY = 0.5f, updatedTs = i.toLong()))
        m = m.add(frame.copy(updatedTs = 99)) // nincs labdahely
        assertEquals(25, m.count)
        assertEquals(0.8f, m.thirds()[2], 1e-3f)
        assertEquals(1f, m.heat().maxOrNull()!!, 1e-4f)
        assertTrue(m.headline("Persib", "Johor").startsWith("Persib nyom"))
        assertEquals(
            "Az idő 80%-ában Johor, 20%-ában Persib kapuja előtt járt a labda. Persib főleg a bal szélen támad.",
            m.detail("Persib", "Johor")
        )
        assertTrue(BallMap().detail("A", "B").startsWith("Eddig 0"))
    }

    private fun leg(outcome: String, won: Boolean? = null, voided: Boolean = false) = SlipLeg(
        matchId = "m", homeTeam = "A", awayTeam = "B", market = BetMarkets.CORNER_MARKET, outcome = outcome,
        odd = 2.0, modelProb = 0.5, marketProb = 0.5, won = won, voided = voided
    )

    @Test
    fun selfCheckCountsWinnersAndLosersFromTheSlip() {
        val open = Slip(id = "s", createdAt = 0L, stake = 100, legs = listOf(leg("Több mint 9,5"), leg("Több mint 14,5")))
        val keys = SignalCheck.signals(listOf(open), "m", 2, 1, rec, 67)
        assertEquals(1, keys.size) // a 14,5 nem áll jó úton
        val log = keys.associateWith { SignalCheck.PENDING }
        assertEquals(0 to 0, SignalCheck.score(SignalCheck.settle(log, listOf(open))))
        val lost = open.copy(legs = listOf(leg("Több mint 9,5", won = false), leg("Több mint 14,5", won = false)))
        assertEquals(0 to 1, SignalCheck.score(SignalCheck.settle(log, listOf(lost))))
        val won = open.copy(legs = listOf(leg("Több mint 9,5", won = true)))
        assertEquals(1 to 1, SignalCheck.score(SignalCheck.settle(log, listOf(won))))
        assertTrue(SignalCheck.settle(log, emptyList()).isEmpty())
    }

    @Test
    fun marketChancesComeFromTheFulltimeResult() {
        val root = JsonParser.parseString(
            javaClass.classLoader!!.getResource("live_pitch_sample.json")!!.readText()
        ).asJsonObject
        val row = LivePitch.candidates(root).first()
        assertNull(LivePitch.parse(root, row, "x")!!.market)
        row.add(
            "odds",
            JsonParser.parseString(
                """[{"market_name":"1x2 (1st Half)","suspended":"0","lines":[]},
                {"market_name":"Fulltime Result","suspended":"0","lines":[
                {"name":"Home","odd":"1.25","suspended":"0"},{"name":"Draw","odd":"5.5","suspended":"0"},
                {"name":"Away","odd":"13","suspended":"0"}]}]"""
            )
        )
        val m = LivePitch.parse(root, row, "x")!!.market
        assertNotNull(m)
        assertEquals(1f, m!!.sum(), 1e-3f)
        assertTrue(m[0] in 0.74f..0.8f)
    }
}
