package com.example.tippscores

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.domain.KickoffTime
import com.example.tippscores.domain.LegNow
import com.example.tippscores.domain.SlipMood
import com.example.tippscores.domain.SlipNow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SlipNowTest {

    private fun leg(id: String, odd: Double, won: Boolean? = null) = SlipLeg(
        matchId = id,
        homeTeam = "H$id",
        awayTeam = "A$id",
        market = "Mérkőzés kimenetele (1X2)",
        outcome = "Hazai",
        odd = odd,
        modelProb = 0.5,
        marketProb = 0.5,
        won = won
    )

    private fun combo(stake: Int = 1000) =
        Slip("s1", 0L, stake, listOf(leg("1", 2.0), leg("2", 2.0), leg("3", 2.0)))

    @Test
    fun combo_goodState_isSafe_andCurrentCountsOnlyWinning() {
        val r = SlipNow.evaluate(combo(), listOf(LegNow.WON, LegNow.WINNING, LegNow.PENDING))
        assertEquals(SlipMood.SAFE, r.mood)
        assertEquals(0.0, r.current, 0.001)      // a nem kezdődött láb még nem nyert
        assertEquals(8000.0, r.best, 0.001)       // minden bejön: 1000 * 2*2*2
        assertTrue(r.started)
    }

    @Test
    fun combo_allWinning_currentEqualsFullPayout() {
        val r = SlipNow.evaluate(combo(), listOf(LegNow.WON, LegNow.WINNING, LegNow.WINNING))
        assertEquals(8000.0, r.current, 0.001)
        assertEquals(SlipMood.SAFE, r.mood)
    }

    @Test
    fun combo_losingLeg_isDanger_butBestStillPossible() {
        val r = SlipNow.evaluate(combo(), listOf(LegNow.WON, LegNow.LOSING, LegNow.PENDING))
        assertEquals(SlipMood.DANGER, r.mood)
        assertEquals(0.0, r.current, 0.001)
        assertEquals(8000.0, r.best, 0.001)
    }

    @Test
    fun combo_definitiveLoss_bestIsZero() {
        val r = SlipNow.evaluate(combo(), listOf(LegNow.LOST, LegNow.WINNING, LegNow.PENDING))
        assertEquals(0.0, r.best, 0.001)
    }

    @Test
    fun noStartedLegs_waiting() {
        val r = SlipNow.evaluate(combo(), listOf(LegNow.PENDING, LegNow.PENDING, LegNow.PENDING))
        assertEquals(SlipMood.WAITING, r.mood)
        assertEquals(false, r.started)
    }

    @Test
    fun trixie_oneLegLost_twoWon_returnsPairPayout() {
        // Trixie: 3 kettes + 1 hármas = 4 fogadás, egység 100 Ft (tét 400 Ft)
        val trixie = Slip(
            id = "t1",
            createdAt = 0L,
            stake = 400,
            legs = listOf(leg("1", 2.0), leg("2", 2.0), leg("3", 2.0)),
            system = "Trixie",
            systemSizes = listOf(2, 3)
        )
        val r = SlipNow.evaluate(trixie, listOf(LegNow.WON, LegNow.WON, LegNow.LOST))
        assertEquals(400.0, r.current, 0.001)     // csak az 1–2 páros nyer: 100 * 2 * 2
        assertEquals(SlipMood.SAFE, r.mood)       // a visszakapott összeg eléri a tétet
    }

    @Test
    fun kickoff_minutesUntil() {
        val now = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 19)
            set(Calendar.MINUTE, 50)
        }
        assertEquals(70, KickoffTime.minutesUntil("21:00", now))
        assertEquals(0, KickoffTime.minutesUntil("19:30", now))        // már kezdődnie kellett
        assertEquals(5 * 60 + 10, KickoffTime.minutesUntil("01:00", now)) // másnap éjjel
        assertNull(KickoffTime.minutesUntil("Vége", now))
    }

    @Test
    fun kickoff_formatAndLiveMinute() {
        assertEquals("most kezdődik", KickoffTime.format(0))
        assertEquals("45 perc múlva", KickoffTime.format(45))
        assertEquals("2 óra múlva", KickoffTime.format(120))
        assertEquals("2 óra 10 perc múlva", KickoffTime.format(130))
        assertEquals(65, KickoffTime.liveMinute("65'"))
        assertNull(KickoffTime.liveMinute("HT"))
    }
}
