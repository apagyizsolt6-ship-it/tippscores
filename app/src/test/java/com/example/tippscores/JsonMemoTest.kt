package com.example.tippscores

import com.example.tippscores.data.local.JsonMemo
import com.example.tippscores.data.local.CrashLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonMemoTest {

    @Test
    fun parsesOnlyOnceForUnchangedRawText() {
        var calls = 0
        val raw = "[1,2,3]"
        val a = JsonMemo.get("test:once", raw) { calls++; listOf(1, 2, 3) }
        val b = JsonMemo.get("test:once", String(raw.toCharArray())) { calls++; listOf(9) }
        assertEquals(1, calls)
        assertSame(a, b)
    }

    @Test
    fun parsesAgainWhenRawTextChanges() {
        var calls = 0
        JsonMemo.get("test:change", "a") { calls++; "A" }
        val second = JsonMemo.get("test:change", "b") { calls++; "B" }
        assertEquals(2, calls)
        assertEquals("B", second)
    }

    @Test
    fun crashLogFormatContainsExceptionAndIsLimited() {
        val error = IllegalStateException("teszt hiba", RuntimeException("ok"))
        val text = CrashLog.format(error)
        assertTrue(text.contains("IllegalStateException"))
        assertTrue(text.contains("teszt hiba"))
        assertTrue(text.length <= 7000)
    }
}
