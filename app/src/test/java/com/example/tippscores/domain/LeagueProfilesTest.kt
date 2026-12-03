package com.example.tippscores.domain

import com.example.tippscores.data.local.CalibrationEntry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeagueProfilesTest {

    @Test
    fun highScoringLeagueGetsGoalFactorAboveOne() {
        val entries = (1..40).map { i ->
            CalibrationEntry(
                matchId = "m$i",
                createdAt = i.toLong(),
                leagueId = "L1",
                rawH = 1.3, rawA = 1.1,
                finalHome = 3, finalAway = 2
            )
        }
        val profiles = LeagueProfiles.build(entries, Calibration())
        val factors = profiles.lookup("L1")
        assertNotNull(factors)
        assertTrue(factors!!.goal > 1.0)
    }

    @Test
    fun smallSampleGivesNoProfile() {
        val entries = (1..3).map { i ->
            CalibrationEntry(
                matchId = "m$i", createdAt = i.toLong(), leagueId = "L2",
                rawH = 1.3, rawA = 1.1, finalHome = 1, finalAway = 1
            )
        }
        assertTrue(LeagueProfiles.build(entries, Calibration()).lookup("L2") == null)
    }
}
