package com.example.tippscores.data

import com.example.tippscores.data.localization.TeamNames
import org.junit.Assert.assertEquals
import org.junit.Test

class TeamNamesTest {

    @Test
    fun hungarianClubs() {
        assertEquals("Ferencváros", TeamNames.display("Ferencvaros"))
        assertEquals("Zalaegerszeg", TeamNames.display("Zalaegerszegi"))
        assertEquals("Zalaegerszeg", TeamNames.display("Zalaegerszegi TE"))
        assertEquals("Újpest", TeamNames.display("Ujpest FC"))
        assertEquals("Debrecen", TeamNames.display("Debreceni VSC"))
        assertEquals("Diósgyőr", TeamNames.display("Diosgyori VTK"))
        assertEquals("Puskás Akadémia", TeamNames.display("Puskas Akademia FC"))
    }

    @Test
    fun youthSuffixIsKept() {
        assertEquals("Ferencváros II", TeamNames.display("Ferencvaros II"))
        assertEquals("Sparta Prága U19", TeamNames.display("Sparta Prague U19"))
    }

    @Test
    fun internationalNames() {
        assertEquals("Bayern München", TeamNames.display("Bayern Munich"))
        assertEquals("Atlético Madrid", TeamNames.display("Atletico Madrid"))
        assertEquals("Beşiktaş", TeamNames.display("Besiktas"))
        assertEquals("Dinamo Zágráb", TeamNames.display("Dinamo Zagreb"))
    }

    @Test
    fun unknownAndAlreadyCorrectNamesAreUntouched() {
        assertEquals("Manchester City", TeamNames.display("Manchester City"))
        assertEquals("Ferencváros", TeamNames.display("Ferencváros"))
        assertEquals("", TeamNames.display(""))
    }

    @Test
    fun fixReplacesNamesInsideText() {
        assertEquals("Ferencváros nyer", TeamNames.fix("Ferencvaros nyer"))
        assertEquals("Zalaegerszeg – Debrecen", TeamNames.fix("Zalaegerszegi TE – Debreceni VSC"))
        assertEquals("1X2 hazai győzelem", TeamNames.fix("1X2 hazai győzelem"))
        assertEquals("gyorsan jön", TeamNames.fix("gyorsan jön"))
    }
}
