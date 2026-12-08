package com.example.tippscores.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Egy másik képernyőről (pl. a meccs részletei) kért fülváltás a főképernyőn.
 * A Meccslista egyszer felhasználja, majd törli a kérést.
 */
object TabRequest {
    /** A kért fül kulcsa (pl. MainSection.SLIP), vagy null. */
    var pending: String? by mutableStateOf(null)
}
