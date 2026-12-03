package com.example.tippscores.data

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.util.ExportManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportManagerTest {

    @Test
    fun csvCellQuotesSpecialCharacters() {
        assertEquals("abc", ExportManager.csvCell("abc"))
        assertEquals("\"a;b\"", ExportManager.csvCell("a;b"))
        assertEquals("\"a\"\"b\"", ExportManager.csvCell("a\"b"))
    }

    @Test
    fun slipsCsvHasHeaderAndOneRowPerSlip() {
        val leg = SlipLeg(
            matchId = "1", homeTeam = "H", awayTeam = "A",
            market = "Mérkőzés kimenetele (1X2)", outcome = "Hazai",
            odd = 2.0, modelProb = 0.5, marketProb = 0.5, won = true
        )
        val csv = ExportManager.slipsCsv(listOf(Slip("s1", 1_000L, 1000, listOf(leg))))
        val lines = csv.trimEnd().split("\n")
        assertEquals(2, lines.size)
        assertTrue(lines[1].contains("Nyert"))
        assertTrue(lines[1].contains("1000,00") || lines[1].contains("1000"))
    }
}
