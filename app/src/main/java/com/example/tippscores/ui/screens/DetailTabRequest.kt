package com.example.tippscores.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * A meccs részleteinek megnyitásakor kért fül (pl. a meccslista szorzóira koppintva a Szorzók fül).
 * A meccs-részletek képernyő felhasználja, majd törli.
 */
object DetailTabRequest {
    /** A "Szorzók" fül sorszáma a meccs részletei fülsorában. */
    const val ODDS = 6

    /** Az élő "Pálya" fül (csak futó meccsnél látszik, a sor elején). */
    const val PITCH = 10

    /** Felvezető: a meccs előtti tudnivalók egy oldalon (kártyás stílus). */
    const val INTRO = 11

    /** Meccs: események és számok egy oldalon (kártyás stílus). */
    const val NOW = 12

    /** Meccs-szimulátor: a modell sokszor lejátssza a meccset. */
    const val SIM = 13

    var pending: Int? by mutableStateOf(null)
}
