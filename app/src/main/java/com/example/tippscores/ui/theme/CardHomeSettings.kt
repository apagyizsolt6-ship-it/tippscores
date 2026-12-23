package com.example.tippscores.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

/** A kártyás főképernyő színkészlete: fejléc, sáv, kiemelés, halvány árnyalat, oldalháttér, kijelölés. */
class CardPalette(
    val name: String,
    val dark: Color,
    val mid: Color,
    val accent: Color,
    val tint: Color,
    val page: Color,
    val selected: Color,
    val onSelected: Color,
    /** A lista / kártyák háttere (világosban fehér). */
    val card: Color = Color.White,
    /** Fő- és másodlagos szöveg a kártyákon. */
    val text: Color = Color(0xFF222222),
    val sub: Color = Color(0xFF667085)
)

/**
 * A főképernyő stílusa (Klasszikus / Kártyás) és a kártyás nézet színe.
 * Saját SharedPreferences-fájlt használ, Compose-állapot: a váltás azonnal látszik.
 */
object CardHomeSettings {

    const val STYLE_CLASSIC = 0
    const val STYLE_CARD = 1

    /** Új: saját Ma és Meccsek oldal, ferde fülek, éjzöld fejléc. */
    const val STYLE_NEW = 2

    /** Színes: kerek, színes csempék, időrendi meccslista, Több menü. */
    const val STYLE_COLOR = 3
    const val CUSTOM_INDEX = 12
    const val AUTO_INDEX = 13

    const val SPORT_OFF = 0
    const val SPORT_PITCH = 1
    const val SPORT_SCOREBOARD = 2

    /** Stúdió: tévés kinézet, az Élő és a Következő fül tetején futó élő meccsel. */
    const val SPORT_STUDIO = 3

    private const val PREFS = "tippscores_card_home"

    private fun c(hex: Long) = Color(hex)

    /** A 12 fix szín; a 13. („Egyedi”) a színkörből számolódik. */
    val PALETTES: List<CardPalette> = listOf(
        CardPalette("Kék", c(0xFF12306B), c(0xFF2F5FBF), c(0xFF1D4FB8), c(0xFFE8EEFB), c(0xFFF1F4FB), c(0xFF1D4FB8), Color.White),
        CardPalette("Zöld", c(0xFF1F3D2B), c(0xFF3F6B3A), c(0xFF2E6B34), c(0xFFEAF2E6), c(0xFFF3F6F1), c(0xFF2E6B34), Color.White),
        CardPalette("Sárga", c(0xFF2B2A14), c(0xFF7A6B00), c(0xFF6B5E00), c(0xFFFBF5CF), c(0xFFFBF8E6), c(0xFFF2C200), c(0xFF2B2A14)),
        CardPalette("Arany", c(0xFF30240F), c(0xFF8C6A1E), c(0xFF7A5410), c(0xFFF6EEDB), c(0xFFF8F3E6), c(0xFFC9A13B), c(0xFF30240F)),
        CardPalette("Ezüst", c(0xFF2A323A), c(0xFF5E6A76), c(0xFF4B5662), c(0xFFECEFF2), c(0xFFF3F5F7), c(0xFF9AA5B1), c(0xFF1E252B)),
        CardPalette("Bronz", c(0xFF3A2416), c(0xFF8A5A38), c(0xFF8A4B24), c(0xFFF5EAE2), c(0xFFF9F2EC), c(0xFFB07A4F), Color.White),
        CardPalette("Lila", c(0xFF2E1A5E), c(0xFF5B2FB5), c(0xFF6D3FC0), c(0xFFECE6F8), c(0xFFF4F1FA), c(0xFF6D3FC0), Color.White),
        CardPalette("Bordó", c(0xFF4A1220), c(0xFF8A1F35), c(0xFFA3243B), c(0xFFF7E4E8), c(0xFFFAF1F3), c(0xFFA3243B), Color.White),
        CardPalette("Narancs", c(0xFF4A2410), c(0xFFC25F10), c(0xFFE8741A), c(0xFFFCEBDD), c(0xFFFDF5EE), c(0xFFE8741A), Color.White),
        CardPalette("Türkiz", c(0xFF0B3B40), c(0xFF0B7C86), c(0xFF0E9AA7), c(0xFFDDF3F5), c(0xFFF0F9FA), c(0xFF0E9AA7), Color.White),
        CardPalette("Rózsaszín", c(0xFF4A1631), c(0xFFB0346F), c(0xFFD6458A), c(0xFFFBE4EF), c(0xFFFDF1F7), c(0xFFD6458A), Color.White),
        CardPalette("Grafit", c(0xFF1B1E23), c(0xFF3A3F47), c(0xFF2B2F36), c(0xFFE6E8EB), c(0xFFF3F4F5), c(0xFF2B2F36), Color.White)
    )

    var style by mutableIntStateOf(STYLE_CARD)
        private set

    /** Sportos téma: 0 = ki, 1 = Pálya, 2 = Eredményjelző, 3 = Stúdió (világos / sötét az app témája szerint). */
    var sport by mutableIntStateOf(SPORT_OFF)
        private set

    val sportOn: Boolean get() = style == STYLE_CARD && sport != SPORT_OFF

    val studioOn: Boolean get() = style == STYLE_CARD && sport == SPORT_STUDIO

    var colorIndex by mutableIntStateOf(0)
        private set

    /** Az „Egyedi” szín árnyalata fokban (0–360). */
    var customHue by mutableFloatStateOf(262f)
        private set

    /** Az „Egyedi” szín telítettsége (0–1): 0 = szürke, 1 = élénk. */
    var customSat by mutableFloatStateOf(0.70f)
        private set

    /** Az „Egyedi” szín világossága (0,2–0,95): kicsi = sötét, nagy = világos. */
    var customVal by mutableFloatStateOf(0.62f)
        private set

    /** Az Élő és a Befejezett fülön csak a saját (szelvényen lévő / kedvenc) meccsek látszanak. */
    var mineOnly by mutableStateOf(true)
        private set

    /** A kedvenc csapat logójából számolt árnyalat (az „Auto” színhez). */
    var autoHue by mutableFloatStateOf(220f)
        private set

    /** Üveghatású kinézet (áttetsző kártyák színátmenetes háttéren) – csak kártyás stílusban. */
    var glass by mutableStateOf(false)
        private set

    val glassOn: Boolean get() = style == STYLE_CARD && glass

    /** Az áttetszőség (0 = áttetsző, 1 = kevésbé átlátszó kártya). */
    var glassAlpha by mutableFloatStateOf(0.5f)
        private set

    /** A felső csillanás és a szegély erőssége (0–1). */
    var glassGlint by mutableFloatStateOf(0.5f)
        private set

    /** Lebegő, lekerekített alsó sáv üveghatásnál. */
    var glassFloat by mutableStateOf(true)
        private set

    /** Háttér: 0 = a választott szín, 1–4 előbeállítás, 5 = saját kép. */
    var glassBg by mutableIntStateOf(0)
        private set

    /** Kompakt meccssorok a kártyás listában (kisebb térközök, alacsonyabb szorzócsempék). */
    var compact by mutableStateOf(false)
        private set

    /** Csapatlogók a kártyás listában. */
    var showLogos by mutableStateOf(true)
        private set

    /** A listában mutatott szorzópiac sorszáma (0 = 1X2, lásd a CardHomeScreen piaclistáját). */
    var listMarket by mutableIntStateOf(0)
        private set

    private var autoTeam: String = ""

    private var loaded = false

    /** Sötét téma van-e érvényben (a TippScoresTheme állítja); Compose-állapot. */
    var dark by mutableStateOf(false)
        private set

    fun updateDark(value: Boolean) {
        if (dark != value) dark = value
    }

    private var cacheKey = Long.MIN_VALUE
    private var cachePal: CardPalette? = null
    private var cacheSolid: CardPalette? = null

    val isCard: Boolean get() = style != STYLE_CLASSIC

    /** Az új stílus a kártyás oldalaira épül, de a színei kötöttek: a sportos téma, a színválasztó és az üveghatás rá nem hat. */
    val isNew: Boolean get() = style == STYLE_NEW

    /** A színes kinézet. */
    val isColor: Boolean get() = style == STYLE_COLOR

    /** A színes kinézet saját háttere és kártyái a többi oldalon is (kikapcsolható a ✎ Elrendezésben). */
    val colorPages: Boolean get() = isColor && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CS_THEME)

    /** Az aktuális színkészlet (a sötét téma szerint); a számolt változat gyorsítótárban van. */
    val palette: CardPalette get() = paletteFor(dark)

    fun paletteFor(isDark: Boolean): CardPalette {
        if (colorPages) return if (isDark) COLOR_DARK else COLOR_LIGHT
        if (isNew) return if (isDark) STUDIO_DARK else STUDIO_LIGHT
        val key = (if (colorIndex in PALETTES.indices) colorIndex
        else if (colorIndex == AUTO_INDEX) 2000 + autoHue.toInt()
        else 10_000_000 + customHue.toInt() * 10201 + Math.round(customSat * 100) * 101 + Math.round(customVal * 100)).toLong() * 4L + (if (isDark) 1 else 0) + (if (glassOn) 2 else 0) + (if (sportOn) sport else 0) * 100_000_000_000L
        val keyFull = key * 101L + Math.round(glassAlpha * 100)
        val hit = cachePal
        if (hit != null && keyFull == cacheKey) return hit
        val solid = if (sportOn) sportPalette(isDark) else baseFor().let { if (isDark) darkOf(it) else it }
        val out = if (glassOn) glassOf(solid, isDark) else solid
        cacheKey = keyFull
        cachePal = out
        cacheSolid = solid
        return out
    }

    /** A tömör (nem áttetsző) színkészlet: az üveghatás háttere és a felugró ablakok ebből dolgoznak. */
    fun backdropPalette(isDark: Boolean): CardPalette {
        if (isNew) return paletteFor(isDark)
        paletteFor(isDark)
        return cacheSolid ?: paletteFor(isDark)
    }

    /** Tömör kártyaszín (felugró ablakokhoz, ahol az áttetszőség olvashatatlan lenne). */
    fun solidCard(): Color = backdropPalette(dark).card

    /** Üveghatás: áttetsző kártya / sáv / fejléc, átlátszó oldalháttér (a színátmenetet a Scaffold rajzolja). */
    private fun glassOf(p: CardPalette, isDark: Boolean): CardPalette {
        // 0,5-nél: világos kb. 62%, sötét 9% fehér
        val cardA = if (isDark) 0.18f * glassAlpha else 0.35f + 0.53f * glassAlpha
        return CardPalette(
            name = p.name,
            dark = p.dark.copy(alpha = 0.80f),
            mid = p.mid,
            accent = p.accent,
            tint = Color.White.copy(alpha = if (isDark) 0.02f + cardA * 0.9f else cardA * 0.8f),
            page = Color.Transparent,
            selected = p.selected,
            onSelected = p.onSelected,
            card = Color.White.copy(alpha = cardA),
            text = p.text,
            sub = p.sub
        )
    }

    private val PITCH_LIGHT = CardPalette("Pálya", c(0xFF0B3D1E), c(0xFF15803D), c(0xFFB45309), c(0xFFE3F1E7), c(0xFFEEF7F0), c(0xFF0B3D1E), Color.White, Color.White, c(0xFF0B3D1E), c(0xFF4B7A5B))
    private val PITCH_DARK = CardPalette("Pálya", c(0xFF062915), c(0xFF146B34), c(0xFFFFD60A), c(0xFF145C30), c(0xFF0B3D1E), c(0xFFFFD60A), c(0xFF0B3D1E), c(0xFF0F4A25), Color.White, c(0xFF9FD3AE))
    private val SCORE_LIGHT = CardPalette("Eredményjelző", c(0xFF0A0A0F), c(0xFF24242F), c(0xFF3F6212), c(0xFFF0F0F2), c(0xFFF4F4F5), c(0xFFD4FF00), c(0xFF0A0A0F), Color.White, c(0xFF0A0A0F), c(0xFF71717A))
    private val SCORE_DARK = CardPalette("Eredményjelző", c(0xFF111118), c(0xFF24242F), c(0xFFD4FF00), c(0xFF24242F), c(0xFF0A0A0F), c(0xFFD4FF00), c(0xFF0A0A0F), c(0xFF17171F), c(0xFFF4F4F5), c(0xFF8B8B99))

    // A színes kinézet készlete: lila fejléc, világosszürke-lila oldal, fehér kártyák (sötétben éjkék)
    private val COLOR_LIGHT = CardPalette("Színes", c(0xFF5B3DF5), c(0xFF8B7BFF), c(0xFFFF5C8A), c(0xFFECEEF7), c(0xFFF4F5FB), c(0xFF5B3DF5), Color.White, Color.White, c(0xFF141B34), c(0xFF5F6782))
    private val COLOR_DARK = CardPalette("Színes", c(0xFF2B2470), c(0xFF5B3DF5), c(0xFFFF7AA2), c(0xFF252950), c(0xFF10122B), c(0xFF8B7BFF), c(0xFF10122B), c(0xFF1A1D3D), c(0xFFF1F2FA), c(0xFF9AA0C3))
    private val STUDIO_LIGHT = CardPalette("Stúdió", c(0xFF0B2119), c(0xFF1B5A40), c(0xFF8A4B00), c(0xFFE4EDE8), c(0xFFEDF3F0), c(0xFFFFB020), c(0xFF0B1A14), Color.White, c(0xFF0B1A14), c(0xFF4A6157))
    private val STUDIO_DARK = CardPalette("Stúdió", c(0xFF0B2119), c(0xFF1B5A40), c(0xFFFFB020), c(0xFF1B3F31), c(0xFF06140F), c(0xFFFFB020), c(0xFF0B1A14), c(0xFF0F2A20), Color.White, c(0xFFB4C7BC))

    private fun sportPalette(isDark: Boolean): CardPalette = when {
        sport == SPORT_STUDIO -> if (isDark) STUDIO_DARK else STUDIO_LIGHT
        sport == SPORT_PITCH && isDark -> PITCH_DARK
        sport == SPORT_PITCH -> PITCH_LIGHT
        isDark -> SCORE_DARK
        else -> SCORE_LIGHT
    }

    /**
     * A sportos téma „töltő” kiemelőszíne (gombok, aktív jelölők): fehér szöveggel is olvasható.
     * A színkészlet neonos kiemelője csak kitöltésre jó, szövegnek nem.
     */
    fun sportAccent(): Color = when {
        sport == SPORT_STUDIO -> Color(0xFF14703A)
        sport == SPORT_PITCH && dark -> Color(0xFF1F9D4D)
        sport == SPORT_PITCH -> Color(0xFF0B3D1E)
        dark -> Color(0xFF65A30D)
        else -> Color(0xFF0A0A0F)
    }

    private fun baseFor(): CardPalette {
        if (colorIndex in PALETTES.indices) return PALETTES[colorIndex]
        val h = (if (colorIndex == AUTO_INDEX) autoHue else customHue).coerceIn(0f, 360f)
        val custom = colorIndex != AUTO_INDEX
        val s = if (custom) customSat.coerceIn(0f, 1f) else 0.70f
        val v = if (custom) customVal.coerceIn(0.2f, 0.95f) else 0.62f
        val k = s / 0.70f      // az alap (0,70) telítettséghez viszonyított arány: a halvány árnyalatok ezzel követik
        val acc = Color.hsv(h, s, v)
        return CardPalette(
            if (custom) "Egyedi" else "Auto",
            Color.hsv(h, (s + 0.05f).coerceAtMost(1f), v * 0.48f),
            Color.hsv(h, (s - 0.05f).coerceAtLeast(0f), (v + 0.03f).coerceAtMost(1f)),
            acc,
            Color.hsv(h, (0.08f * k).coerceIn(0f, 0.3f), 0.97f),
            Color.hsv(h, (0.04f * k).coerceIn(0f, 0.2f), 0.98f),
            acc,
            if (acc.luminance() > 0.5f) Color(0xFF1B1B1B) else Color.White   // világos színen sötét szöveg
        )
    }

    /** A világos színkészlet sötét párja: ugyanaz az árnyalat, sötét háttérrel és világos szöveggel. */
    private fun darkOf(p: CardPalette): CardPalette {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(p.accent.toArgb(), hsv)
        val h = hsv[0]
        val s = hsv[1].coerceIn(0f, 1f)
        val brightSelected = p.onSelected != Color.White   // sárga / arany / ezüst: a kijelölés már világos, sötét szöveggel
        return CardPalette(
            name = p.name,
            dark = Color.hsv(h, (s * 0.8f).coerceAtMost(0.6f), 0.17f),
            mid = Color.hsv(h, (s * 0.8f).coerceAtMost(0.6f), 0.34f),
            accent = Color.hsv(h, (s * 0.65f).coerceAtMost(0.6f), 0.92f),
            tint = Color.hsv(h, (s * 0.5f).coerceAtMost(0.4f), 0.21f),
            page = Color.hsv(h, (s * 0.5f).coerceAtMost(0.35f), 0.09f),
            selected = if (brightSelected) p.selected else Color.hsv(h, (s * 0.85f).coerceAtMost(0.75f), 0.66f),
            onSelected = if (brightSelected) p.onSelected else Color.White,
            card = Color.hsv(h, (s * 0.45f).coerceAtMost(0.3f), 0.14f),
            text = Color(0xFFE7ECF5),
            sub = Color(0xFF9AA7BE)
        )
    }

    /** Egyszer elég betölteni; többszöri hívás ártalmatlan. */
    fun ensureLoaded(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        style = p.getInt("style", STYLE_CARD)
        // Egyszer, a színes kinézet megjelenésekor átváltunk rá (a Beállításokban visszaváltható)
        if (!p.getBoolean("color_once", false)) {
            style = STYLE_COLOR
            p.edit().putInt("style", STYLE_COLOR).putBoolean("color_once", true).apply()
        }
        sport = p.getInt("sport", SPORT_OFF)
        colorIndex = p.getInt("color", 0)
        customHue = p.getFloat("hue", 262f)
        customSat = p.getFloat("sat", 0.70f)
        customVal = p.getFloat("val", 0.62f)
        glass = p.getBoolean("glass", false)
        glassAlpha = p.getFloat("glassAlpha", 0.5f)
        glassGlint = p.getFloat("glassGlint", 0.5f)
        glassFloat = p.getBoolean("glassFloat", true)
        glassBg = p.getInt("glassBg", 0)
        if (glassBg == GLASS_BG_IMAGE) GlassImage.loadAsync(context)
        mineOnly = p.getBoolean("mine", true)
        autoHue = p.getFloat("autoHue", 220f)
        autoTeam = p.getString("autoTeam", "") ?: ""
        showLogos = p.getBoolean("logos", true)
        compact = p.getBoolean("compact", false)
        listMarket = p.getInt("listMarket", 0)
        loaded = true
    }

    private fun save(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(block).apply()
    }

    fun updateStyle(context: Context, value: Int) {
        style = value
        save(context) { putInt("style", value) }
    }

    fun updateSport(context: Context, value: Int) {
        sport = value
        save(context) { putInt("sport", value) }
    }

    fun updateColor(context: Context, value: Int) {
        colorIndex = value
        save(context) { putInt("color", value) }
    }

    fun updateMineOnly(context: Context, value: Boolean) {
        mineOnly = value
        save(context) { putBoolean("mine", value) }
    }

    fun updateListMarket(context: Context, value: Int) {
        listMarket = value
        save(context) { putInt("listMarket", value) }
    }

    fun updateGlassAlpha(context: Context, value: Float) {
        glassAlpha = value
        save(context) { putFloat("glassAlpha", value) }
    }

    fun updateGlassGlint(context: Context, value: Float) {
        glassGlint = value
        save(context) { putFloat("glassGlint", value) }
    }

    fun updateGlassFloat(context: Context, value: Boolean) {
        glassFloat = value
        save(context) { putBoolean("glassFloat", value) }
    }

    fun updateGlassBg(context: Context, value: Int) {
        glassBg = value
        save(context) { putInt("glassBg", value) }
    }

    fun updateGlass(context: Context, value: Boolean) {
        glass = value
        save(context) { putBoolean("glass", value) }
    }

    fun updateCompact(context: Context, value: Boolean) {
        compact = value
        save(context) { putBoolean("compact", value) }
    }

    fun updateLogos(context: Context, value: Boolean) {
        showLogos = value
        save(context) { putBoolean("logos", value) }
    }

    /** Az utoljára számolt kedvenc csapat neve (nem kell újra számolni ugyanahhoz). */
    fun autoTeamName(): String = autoTeam

    fun updateAutoHue(context: Context, hue: Float, team: String) {
        autoHue = hue
        autoTeam = team
        save(context) { putFloat("autoHue", hue); putString("autoTeam", team) }
    }

    fun updateCustomSat(context: Context, value: Float) {
        customSat = value
        colorIndex = CUSTOM_INDEX
        save(context) { putFloat("sat", value); putInt("color", CUSTOM_INDEX) }
    }

    fun updateCustomVal(context: Context, value: Float) {
        customVal = value
        colorIndex = CUSTOM_INDEX
        save(context) { putFloat("val", value); putInt("color", CUSTOM_INDEX) }
    }

    fun updateCustomHue(context: Context, value: Float) {
        customHue = value
        colorIndex = CUSTOM_INDEX
        save(context) { putFloat("hue", value); putInt("color", CUSTOM_INDEX) }
    }
}
