package com.example.tippscores

import com.example.tippscores.data.local.SlipStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipCalledOffTest {

    @Test
    fun recognisesPostponedAndCancelledStatuses() {
        assertTrue(SlipStore.isCalledOff("Elhalasztva"))
        assertTrue(SlipStore.isCalledOff("POSTP"))
        assertTrue(SlipStore.isCalledOff(" postponed "))
        assertTrue(SlipStore.isCalledOff("Törölve"))
        assertTrue(SlipStore.isCalledOff("Cancelled"))
    }

    @Test
    fun otherStatusesAreNotCalledOff() {
        assertFalse(SlipStore.isCalledOff(null))
        assertFalse(SlipStore.isCalledOff("20:45"))
        assertFalse(SlipStore.isCalledOff("Vége"))
        assertFalse(SlipStore.isCalledOff("FT"))
        assertFalse(SlipStore.isCalledOff("Félbeszakadt"))
    }
}
