package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.PitchEvent
import com.example.tippscores.data.model.PitchEventKind
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioShowTest {

    private fun match(id: String, h: Int?, a: Int?, status: String, live: Boolean) = Match(
        id = id, leagueName = "L", leagueCountry = "", homeTeam = "Alma $id", homeTeamLogo = "", awayTeam = "Barack $id",
        awayTeamLogo = "", homeScore = h, awayScore = a, status = status, isLive = live, tipPrediction = null, tipConfidence = null
    )

    private fun leg(id: String, market: String, outcome: String, won: Boolean? = null) =
        SlipLeg(id, "Alma $id", "Barack $id", market = market, outcome = outcome, odd = 2.0, modelProb = 0.5, marketProb = 0.5, won = won)

    private fun stage(slip: Slip, vararg m: Match) =
        SlipStage.of(slip, m.associateBy { it.id }, slip.legs.map { 0.6 }, slip.legs.map { null }) { null }

    @Test
    fun blastCoversTheScreenThenLetsGo() {
        val last = GoalBlastPlan.BANDS - 1
        val (tail, head) = GoalBlastPlan.band(last, GoalBlastPlan.TURN)
        assertTrue(tail <= -0.3f && head >= 1.3f)
        for (i in 0..last) {
            val (a, b) = GoalBlastPlan.band(i, 0f)
            assertTrue(b - a < 1e-3f)
            val (c, d) = GoalBlastPlan.band(i, GoalBlastPlan.LENGTH_S)
            assertTrue(d - c < 0.02f)
        }
        assertEquals(0f, GoalBlastPlan.turn(GoalBlastPlan.TURN), 1e-4f)
        assertEquals(1f, GoalBlastPlan.turn(GoalBlastPlan.LEAVE), 1e-3f)
    }

    @Test
    fun slipCountsWhatIsLeft() {
        val slip = Slip(
            "s", 0L, 1000, listOf(
                leg("1", "Mindkét csapat szerez gólt", "Igen"), leg("2", "Mérkőzés kimenetele (1X2)", "Hazai"),
                leg("3", "Mérkőzés kimenetele (1X2)", "Vendég")
            )
        )
        val one = match("1", 1, 1, "67'", true)
        val s = stage(slip, one, match("2", 0, 0, "23'", true), match("3", null, null, "20:45", false))
        assertEquals("Még 2 kell", s.title)
        assertEquals(listOf(SlipStage.State.WON, SlipStage.State.LIVE, SlipStage.State.WAITING), s.legs.map { it.state })
        assertEquals("20:45", s.legs[2].clock)
        assertTrue(s.legs[1].note!!.contains("60%"))
        val late = stage(slip, one, match("2", 2, 0, "FT", false), match("3", 0, 0, "5'", true))
        assertEquals("Már csak 1 kell", late.title)
        val bad = stage(slip, one, match("2", 0, 1, "FT", false), match("3", 0, 0, "5'", true))
        assertTrue(bad.lost)
        assertEquals("Ez most nem jött be", bad.title)
        val all = stage(slip.copy(legs = slip.legs.map { it.copy(won = true) }))
        assertTrue(all.won)
        assertEquals("Mind bejött!", all.title)
    }

    /** A 2026. 12. 20-i szelvény a 23. percben: a meccs lapján 2 les és 2 szabálytalanság volt, a szelvényen „nincs élő adat”. */
    @Test
    fun foulsAndOffsidesFollowTheMatchPage() {
        fun rec(fouls: String, off: String) = MatchStatRecord(
            matchId = "1", homeId = "", homeName = "", awayId = "", awayName = "", homeCorners = 2, awayCorners = 1, homeYellow = 0, awayYellow = 1, homeRed = 0, awayRed = 0,
            facts = MatchFacts(counts = mapOf("Szabálytalanság" to fouls, "Les" to off))
        )
        // Az élő pálya csak szögletet és lapot ad: a többi szám nem veszhet el
        val pitch = rec("9-9", "9-9").copy(facts = null, homeCorners = 3)
        val merged = LivePitch.merge(pitch, rec("2-0", "1-1"))!!
        assertEquals(3, merged.homeCorners)
        assertEquals("1-1", merged.facts!!.counts!!["Les"])

        val off = leg("1", BetMarkets.PART_SINGLE, "Les: Több mint 3,5")
        val foul = leg("2", BetMarkets.PART_SINGLE, "Szabálytalanság: Több mint 21,5")
        val slip = Slip("s", 0L, 1000, listOf(off, foul))
        val ms = listOf(match("1", 1, 0, "24'", true), match("2", 0, 2, "23'", true))
        val chances = listOf(off to 24, foul to 23).map { (l, min) -> BetMarkets.liveProbability(l.outcome, 1, 0, 1.0, 1.0, merged, min) }
        val s = SlipStage.of(slip, ms.associateBy { it.id }, chances, listOf(null, null)) { merged }
        assertEquals("2, még 2 kell", s.legs[0].tracks.single().status)
        assertEquals("Les több mint 3,5", s.legs[0].tracks.single().label)
        assertEquals("2, még 20 kell", s.legs[1].tracks.single().status)
        assertTrue(s.legs[1].note!!, s.legs[1].note!!.startsWith("Ebben az ütemben a végére kb. 8, esély "))
        assertTrue("les ${chances[0]}", chances[0]!! in 0.6..0.95)
        assertTrue("szabálytalanság ${chances[1]}", chances[1]!! in 0.0..0.2)
        val won = SlipStage.of(slip, ms.associateBy { it.id }, chances, listOf(null, null)) { rec("2-0", "3-1") }
        assertEquals(SlipStage.State.WON, won.legs[0].state)
        assertEquals("Már csak 1 kell", won.title)
        // Szünetben is kiírja az ütemet
        val rest = SlipStage.of(slip, listOf(match("1", 1, 0, "SZÜNET", true), match("2", 0, 2, "SZÜNET", true)).associateBy { it.id }, chances, listOf(null, null)) { merged }
        assertTrue(rest.legs[0].note!!, rest.legs[0].note!!.startsWith("Ebben az ütemben a végére kb. 4, esély "))
        // Adat nélkül kimondja, hogy az esély régi
        assertTrue(SlipStage.of(slip, ms.associateBy { it.id }, chances, listOf(null, null)) { null }.legs[0].note!!.startsWith("Feladáskor az esély"))
    }

    private fun finalFrame() = PitchFrame(
        clock = "90:00", homeGoals = 2, awayGoals = 1, phase = PitchPhase.PAUSE, homeSide = null, title = "Vége",
        homeColor = 1, awayColor = 2, finished = true, events = listOf(
            PitchEvent("14'", 14, PitchEventKind.GOAL, true, "Gól"), PitchEvent("49'", 49, PitchEventKind.GOAL, false, "Gól"),
            PitchEvent("88'", 88, PitchEventKind.GOAL, true, "Gól")
        )
    )

    @Test
    fun finaleNamesScorersOnlyWhenTheyAddUp() {
        val m = match("1", 2, 1, "FT", false)
        val events = listOf(
            MatchEvent("14", "Alma 1", "John Smith", type = "Gól"), MatchEvent("49", "Barack 1", "Virgil van Dijk", type = "Gól"),
            MatchEvent("88", "Alma 1", "J. Smith", type = "Tizenegyes gól")
        )
        val slip = Slip("s", 0L, 1000, listOf(leg("1", "Mindkét csapat szerez gólt", "Igen"), leg("9", "Mérkőzés kimenetele (1X2)", "Hazai")))
        val f = MatchFinale.of(finalFrame(), m, events, listOf(slip))
        assertEquals("Smith 14., 88.", f.homeScorers)
        assertEquals("van Dijk 49.", f.awayScorers)
        assertEquals(true, f.winner)
        assertEquals(1 to 1, f.tips)
        val part = MatchFinale.of(finalFrame(), m, events.dropLast(1), emptyList())
        assertEquals("14., 88.", part.homeScorers)
        assertNull(part.tips)
    }

    @Test
    fun teamColorsAreDistinct() {
        val (a, b) = StudioColors.pair(220f, 225f)
        assertNotEquals(a, b)
        assertTrue((b shr 16 and 255) > 150)
        assertEquals(StudioColors.UNKNOWN_AWAY, StudioColors.pair(10f, null).second)
        assertEquals(0xFFFF0000.toInt(), StudioColors.rgb(0f, 1f, 1f))
        assertEquals(0xFF0000FF.toInt(), StudioColors.rgb(240f, 1f, 1f))
    }
}
