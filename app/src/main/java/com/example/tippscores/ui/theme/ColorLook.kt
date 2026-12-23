package com.example.tippscores.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.tippscores.data.model.Match
import com.example.tippscores.ui.components.TeamTints

/**
 * A színes kinézet színei: világos és sötét alap, a lila kiemelés, a bajnokságok saját színe és a csapatok mezszíne.
 * Minden színes képernyő innen veszi a színeit, így egységes marad.
 */
object ColorLook {

    class Tone(
        val bg: Color, val box: Color, val line: Color, val ink: Color, val soft: Color,
        val accent: Color, val onAccent: Color, val good: Color, val bad: Color, val chip: Color, val nav: Color, val warn: Color, val warnInk: Color
    )

    val LIGHT = Tone(
        bg = Color(0xFFF4F5FB), box = Color.White, line = Color(0xFFE3E6F0), ink = Color(0xFF141B34), soft = Color(0xFF5F6782),
        accent = Color(0xFF5B3DF5), onAccent = Color.White, good = Color(0xFF12B76A), bad = Color(0xFFFF3B5C), chip = Color(0xFFECEEF7),
        nav = Color.White, warn = Color(0xFFFFB020), warnInk = Color(0xFF9A6400)
    )
    val DARK = Tone(
        bg = Color(0xFF10122B), box = Color(0xFF1A1D3D), line = Color(0xFF2A2E55), ink = Color(0xFFF1F2FA), soft = Color(0xFF9AA0C3),
        accent = Color(0xFF8B7BFF), onAccent = Color(0xFF10122B), good = Color(0xFF3DDC97), bad = Color(0xFFFF5C7A), chip = Color(0xFF252950),
        nav = Color(0xFF0C0E22), warn = Color(0xFFFFC247), warnInk = Color(0xFFFFC247)
    )

    /** A fejléc átmenete (lila → bíbor → rózsaszín). */
    val HEAD = listOf(Color(0xFF5B3DF5), Color(0xFFB23CF0), Color(0xFFFF5C8A))

    fun tone(dark: Boolean): Tone = if (dark) DARK else LIGHT

    private val KNOWN = mapOf(
        "serie a" to 0xFF1A73E8, "premier league" to 0xFF7B2CBF, "bundesliga" to 0xFFE63946, "la liga" to 0xFFFF7A00, "laliga" to 0xFFFF7A00,
        "nb i" to 0xFF2A9D8F, "otp bank liga" to 0xFF2A9D8F, "eredivisie" to 0xFFF25C9A, "ligue 1" to 0xFF1D3557, "uefa champions league" to 0xFF0B3D91,
        "champions league" to 0xFF0B3D91, "europa league" to 0xFFF77F00, "conference league" to 0xFF06A77D, "championship" to 0xFF6A4C93,
        "primeira liga" to 0xFF00916E, "süper lig" to 0xFFD62828, "super lig" to 0xFFD62828
    )
    private val SPARE = listOf(0xFF1A73E8, 0xFF7B2CBF, 0xFFE63946, 0xFFFF7A00, 0xFF2A9D8F, 0xFFF25C9A, 0xFF06A77D, 0xFF6A4C93, 0xFF00916E, 0xFFD62828, 0xFF3A86FF, 0xFFB5179E)

    /** A bajnokság saját színe (az ismerteké rögzített, a többié a névből számolt, mindig ugyanaz). */
    fun league(name: String): Color {
        val n = name.lowercase().trim()
        KNOWN[n]?.let { return Color(it) }
        KNOWN.entries.firstOrNull { n.startsWith(it.key) }?.let { return Color(it.value) }
        return Color(SPARE[(n.hashCode() and 0x7FFFFFFF) % SPARE.size])
    }

    /** A csapat mezszíne: a címeréből tanult árnyalat, ha még nincs, a névből számolt szín. */
    fun team(id: String?, name: String): Color {
        val hue = TeamTints.known(id) ?: ((name.hashCode() and 0x7FFFFFFF) % 360).toFloat()
        return Color.hsv(hue, 0.72f, 0.78f)
    }

    fun home(m: Match): Color = team(m.homeTeamId, m.homeTeam)
    fun away(m: Match): Color = team(m.awayTeamId, m.awayTeam)
}
