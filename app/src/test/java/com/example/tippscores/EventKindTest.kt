package com.example.tippscores

import com.example.tippscores.notifications.EventKind
import com.example.tippscores.notifications.NotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class EventKindTest {
    @Test
    fun goalTitleIsGoal() {
        assertEquals(EventKind.GOAL, NotificationHelper.kindFromTitle("⚽ Gól! Hazai"))
    }

    @Test
    fun redCardTitleIsRed() {
        assertEquals(EventKind.RED, NotificationHelper.kindFromTitle("🟥 Piros lap! Vendég"))
    }

    @Test
    fun otherTitlesAreInfo() {
        assertEquals(EventKind.INFO, NotificationHelper.kindFromTitle("🏁 Vége a meccsnek"))
    }
}
