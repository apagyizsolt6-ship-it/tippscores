package com.example.tippscores

import com.example.tippscores.data.local.SlipCardStyle
import com.example.tippscores.ui.components.SlipSkins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipCardStyleTest {

    @Test
    fun originalStyles_keepTheirIndexes() {
        // a mentett választás az indexet tárolja: az első négy stílus helye nem változhat
        assertEquals(listOf("Klasszikus", "Chip", "Jegy", "Színes fejléc"), SlipCardStyle.NAMES.take(4))
    }

    @Test
    fun newStyles_followTheOriginalOnes() {
        assertEquals(10, SlipCardStyle.NAMES.size)
        assertEquals(listOf("Nyugta", "Lottó", "Prémium", "LED", "Minimal", "Idővonal"), SlipCardStyle.NAMES.drop(4))
    }

    @Test
    fun skinBoundary_isTheFirstNewStyle() {
        assertEquals(4, SlipSkins.FIRST)
        assertFalse(SlipSkins.isSkin(3))
        assertTrue(SlipSkins.isSkin(4))
        assertTrue(SlipSkins.isSkin(SlipCardStyle.NAMES.size - 1))
    }
}
