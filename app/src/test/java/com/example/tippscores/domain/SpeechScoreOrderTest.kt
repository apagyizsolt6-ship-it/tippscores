package com.example.tippscores.domain

import com.example.tippscores.notifications.SpeechCommentator
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechScoreOrderTest {
    @Test
    fun teamsComeBeforeScore() {
        assertEquals(
            "Barcelona Manchester City 2-0",
            SpeechCommentator.scoreForSpeech("Barcelona 2 - 0 Manchester City")
        )
    }

    @Test
    fun otherLinesStay() {
        assertEquals(
            "Barcelona Manchester City 2-0\n⚽ Yamal 75'",
            SpeechCommentator.scoreForSpeech("Barcelona 2 - 0 Manchester City\n⚽ Yamal 75'")
        )
    }

    @Test
    fun goalSpeechFormat() {
        assertEquals(
            "Gól! 56. perc. Újpest Ferencváros 2-1",
            SpeechCommentator.goalSpeech(56, "Újpest", "Ferencváros", 2, 1)
        )
        assertEquals("Gól! Újpest Ferencváros 2-1", SpeechCommentator.goalSpeech(null, "Újpest", "Ferencváros", 2, 1))
    }

    @Test
    fun minuteFromStatus() {
        assertEquals(72, SpeechCommentator.minuteOf("72'"))
        assertEquals(45, SpeechCommentator.minuteOf("45+2'"))
        assertEquals(null, SpeechCommentator.minuteOf("LIVE"))
    }
}
