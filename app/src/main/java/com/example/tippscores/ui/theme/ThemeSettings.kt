package com.example.tippscores.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.example.tippscores.data.local.ApiPreferences

/**
 * A téma (rendszer / világos / sötét) és a betűméret kapcsolói.
 * Compose-állapot, ezért a beállítás módosítása azonnal látszik az egész appban.
 */
object ThemeSettings {

    const val MODE_SYSTEM = 0
    const val MODE_LIGHT = 1
    const val MODE_DARK = 2

    /** A választható betűméretek: felirat + szorzó. */
    val FONT_SCALES: List<Pair<String, Float>> = listOf(
        "Kicsi" to 0.88f,
        "Normál" to 1.0f,
        "Nagy" to 1.15f,
        "Extra nagy" to 1.3f
    )

    var mode by mutableIntStateOf(MODE_SYSTEM)
        private set

    var fontScale by mutableFloatStateOf(1.0f)
        private set

    private var prefs: ApiPreferences? = null

    /** Egyszer, az Activity indulásakor kell meghívni. */
    fun init(context: Context) {
        val p = ApiPreferences(context.applicationContext)
        prefs = p
        mode = p.themeMode
        fontScale = p.fontScale
    }

    fun updateMode(value: Int) {
        mode = value
        prefs?.themeMode = value
    }

    fun updateFontScale(value: Float) {
        fontScale = value
        prefs?.fontScale = value
    }
}
