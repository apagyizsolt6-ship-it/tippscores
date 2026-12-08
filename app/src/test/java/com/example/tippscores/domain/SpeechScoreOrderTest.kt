package com.example.tippscores.domain

import com.example.tippscores.notifications.SpeechCommentator
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechScoreOrderTest {
    @Test
    fun teamsComeBeforeScore() {
        assertEquals(
            "Barcelona - Manchester City 2-0",
            SpeechCommentator.scoreForSpeech("Barcelona 2 - 0 Manchester City")
        )
    }

    @Test
    fun otherLinesStay() {
        assertEquals(
            "Barcelona - Manchester City 2-0\n⚽ Yamal 75'",
            SpeechCommentator.scoreForSpeech("Barcelona 2 - 0 Manchester City\n⚽ Yamal 75'")
        )
    }
}
