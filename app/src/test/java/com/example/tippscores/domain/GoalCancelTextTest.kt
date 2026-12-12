package com.example.tippscores.domain

import com.example.tippscores.notifications.GoalChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalCancelTextTest {
    @Test
    fun detectsCancelledGoalTexts() {
        assertTrue(GoalChecker.isCancelText("Goal cancelled"))
        assertTrue(GoalChecker.isCancelText("VAR - goal disallowed"))
        assertTrue(GoalChecker.isCancelText("Goal overturned by VAR"))
        assertTrue(GoalChecker.isCancelText("No goal"))
    }

    @Test
    fun ordinaryEventsAreNotCancels() {
        assertFalse(GoalChecker.isCancelText("goal"))
        assertFalse(GoalChecker.isCancelText("VAR - goal check"))
        assertFalse(GoalChecker.isCancelText("VAR - penalty cancelled"))
        assertFalse(GoalChecker.isCancelText("yellowcard"))
        assertFalse(GoalChecker.isCancelText("subst"))
    }
}
