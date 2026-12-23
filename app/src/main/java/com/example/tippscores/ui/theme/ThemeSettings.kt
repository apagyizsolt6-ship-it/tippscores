package com.example.tippscores.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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

    /** Választható akcentszínek (a kedvenc csapatod színéhez). */
    val ACCENTS: List<Pair<String, Color>> = listOf(
        "Kék" to Color(0xFF2563EB),
        "Piros" to Color(0xFFDC2626),
        "Zöld" to Color(0xFF16A34A),
        "Narancs" to Color(0xFFEA580C),
        "Lila" to Color(0xFF7C3AED),
        "Türkiz" to Color(0xFF0D9488),
        "Bordó" to Color(0xFF9F1239),
        "Arany" to Color(0xFFB45309)
    )

    /** Választható élő-keretszínek (a zöld a góllövés jelzése, ezért nincs a listában). */
    val LIVE_COLORS: List<Pair<String, Color>> = listOf(
        "Piros" to Color(0xFFDC2626),
        "Kék" to Color(0xFF2563EB),
        "Narancs" to Color(0xFFEA580C),
        "Sárga" to Color(0xFFCA8A04),
        "Türkiz" to Color(0xFF0D9488),
        "Lila" to Color(0xFF7C3AED),
        "Rózsaszín" to Color(0xFFDB2777)
    )

    /** Meccssor-keret és liga-fejléc színei: az élő színek + zöld (itt a zöld nem ütközik a gól jelzésével). */
    val FRAME_COLORS: List<Pair<String, Color>> =
        LIVE_COLORS + listOf("Zöld" to Color(0xFF16A34A))

    var frameColorIndex by mutableIntStateOf(-1)
        private set

    var headerColorIndex by mutableIntStateOf(-1)
        private set

    /** A nem élő meccssorok keretszíne, vagy null (alap). */
    val frameColor: Color? get() = FRAME_COLORS.getOrNull(frameColorIndex)?.second

    /** A liga-fejlécek színe, vagy null (alap). */
    val headerColor: Color? get() = FRAME_COLORS.getOrNull(headerColorIndex)?.second

    var liveColorIndex by mutableIntStateOf(0)
        private set

    /** Az élő meccssor keretének színe; Compose-állapot, a váltás azonnal látszik. */
    val liveColor: Color get() = LIVE_COLORS.getOrElse(liveColorIndex) { LIVE_COLORS[0] }.second

    /** Az élő keret/fejléc kiemelésének színe, vagy null („Alap”: az élő meccs nem kap külön keretet). */
    val liveFrameColor: Color? get() = LIVE_COLORS.getOrNull(liveColorIndex)?.second

    var accentIndex by mutableIntStateOf(0)
        private set

    /** A színezhető fülek: kulcs + felirat. */
    val TAB_COLOR_TABS: List<Pair<String, String>> = listOf(
        "ALL" to "Meccslista",
        "FAVORITES" to "Kedvencek",
        "LIVE" to "Élő",
        "SLIP" to "Szelvény",
        "FIB" to "Fibonacci",
        "TIPS" to "Tippek",
        "DASH" to "Áttekintő",
        "STATS" to "Statisztika",
        "DETAIL" to "Meccsrészletek"
    )

    private val tabColorMap = mutableStateMapOf<String, Int>()

    /** Az épp látható fül kulcsa (a MatchListScreen állítja). */
    var activeTabKey by mutableStateOf("ALL")

    var tabAccentFollow by mutableStateOf(true)
        private set

    var tabTintLevel by mutableIntStateOf(1)
        private set

    /** Egy fül színének sorszáma (-1 = alap). */
    fun tabColorIndex(key: String): Int = tabColorMap[key] ?: -1

    /** Egy fül színe, vagy null (alap). */
    fun tabColor(key: String): Color? = FRAME_COLORS.getOrNull(tabColorIndex(key))?.second

    /** Az aktív fül színe, vagy null. */
    val activeTabColor: Color? get() = tabColor(activeTabKey)

    /** A háttér-árnyalat átlátszósága az erősség és a világos/sötét mód szerint. */
    fun tintAlpha(isDark: Boolean): Float {
        val base = when (tabTintLevel) { 0 -> 0.06f; 2 -> 0.20f; else -> 0.12f }
        return if (isDark) base * 1.3f else base
    }

    /** Egy adott fül háttere (az aktív fültől függetlenül). */
    fun tabBackgroundFor(key: String, base: Color, isDark: Boolean): Color {
        val t = tabColor(key) ?: return base
        return t.copy(alpha = tintAlpha(isDark)).compositeOver(base)
    }

    /** Az aktív fül háttere: az alapszín + a fül színének halvány árnyalata. */
    fun tabBackground(base: Color, isDark: Boolean): Color {
        val t = activeTabColor ?: return base
        return t.copy(alpha = tintAlpha(isDark)).compositeOver(base)
    }

    /** Az aktuális akcentszín; Compose-állapot, a váltás azonnal látszik. */
    val accent: Color get() {
        if (tabAccentFollow) {
            val t = activeTabColor
            if (t != null) return t
        }
        if (CardHomeSettings.colorPages && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CS_ACCENT)) {
            return ColorLook.tone(CardHomeSettings.dark).accent
        }
        if (CardHomeSettings.sportOn) return CardHomeSettings.sportAccent()
        return ACCENTS.getOrElse(accentIndex) { ACCENTS[0] }.second
    }

    fun updateTabColor(key: String, value: Int) {
        tabColorMap[key] = value
        prefs?.tabColors = tabColorMap.entries.joinToString(",") { "${it.key}=${it.value}" }
    }

    fun updateTabAccentFollow(value: Boolean) {
        tabAccentFollow = value
        prefs?.tabAccentFollow = value
    }

    fun updateTabTintLevel(value: Int) {
        tabTintLevel = value
        prefs?.tabTintLevel = value
    }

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
        accentIndex = p.accentIndex
        liveColorIndex = p.liveColorIndex
        frameColorIndex = p.frameColorIndex
        headerColorIndex = p.headerColorIndex
        tabAccentFollow = p.tabAccentFollow
        tabTintLevel = p.tabTintLevel
        tabColorMap.clear()
        p.tabColors.split(",").forEach { pair ->
            val kv = pair.split("=")
            val v = kv.getOrNull(1)?.toIntOrNull()
            if (kv.size == 2 && v != null) tabColorMap[kv[0]] = v
        }
    }

    fun updateMode(value: Int) {
        mode = value
        prefs?.themeMode = value
    }

    fun updateAccent(value: Int) {
        accentIndex = value
        prefs?.accentIndex = value
    }

    fun updateFrameColor(value: Int) {
        frameColorIndex = value
        prefs?.frameColorIndex = value
    }

    fun updateHeaderColor(value: Int) {
        headerColorIndex = value
        prefs?.headerColorIndex = value
    }

    fun updateLiveColor(value: Int) {
        liveColorIndex = value
        prefs?.liveColorIndex = value
    }

    fun updateFontScale(value: Float) {
        fontScale = value
        prefs?.fontScale = value
    }
}
