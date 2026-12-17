package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FeedGuardTest {

    @Before
    fun clear() = MatchIds.reset()

    private val a = MatchIds.Row("1", "Ngada", "Persekabpas")
    private val b = MatchIds.Row("1", "Persinab", "Persipani")
    private fun id(r: MatchIds.Row) = MatchIds.idFor(r.id, r.home, r.away)

    @Test
    fun sharedIdIsSplitAndStaysStable() {
        assertEquals(1, MatchIds.learn(listOf(a, b, a)) { b }.size)
        assertEquals("1", id(b))
        val other = id(a)
        assertTrue(other.startsWith("1~"))
        assertEquals("1", MatchIds.feedId(other))
        // más sorrend, majd csak az egyik marad: nem cserélődnek, és nincs új napló
        assertTrue(MatchIds.learn(listOf(b, a)).isEmpty())
        assertTrue(MatchIds.learn(listOf(a)).isEmpty())
        assertEquals(other, id(a))
        assertEquals("1", id(b))
    }

    @Test
    fun ordinaryIdsAreUntouched() {
        assertTrue(MatchIds.learn(listOf(a, a, MatchIds.Row("2", "X", "Y"))).isEmpty())
        assertEquals("1", id(a))
        assertEquals("1", MatchIds.idFor("1", "Ngada FC", "Persekabpas"))
    }

    @Test
    fun unknownScoreIsNotAGoal() {
        assertEquals(null to null, ScoreGuard.parse("-1--1"))
        assertEquals(2 to 1, ScoreGuard.parse("2-1"))
        assertEquals(null to null, ScoreGuard.parse(null))
    }

    @Test
    fun severalLostGoalsAreAGlitch() {
        assertTrue(ScoreGuard.isGlitch(1, 5, 0, 0))
        assertTrue(ScoreGuard.isGlitch(1, 1, 0, 0))
        assertFalse(ScoreGuard.isGlitch(1, 0, 0, 0))
        assertFalse(ScoreGuard.isGlitch(null, 1, 0, 0))
        assertEquals(null, LivePitch.news(6, 0, 3, 3))
    }
}
