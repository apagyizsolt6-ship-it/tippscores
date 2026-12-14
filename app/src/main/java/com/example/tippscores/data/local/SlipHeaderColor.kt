package com.example.tippscores.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * A szelvénykártyák fejlécének színe (minden stílusnál).
 * Globális mód: Alap (a stílus saját színe), Auto (a szelvény állapota), előre megadott szín vagy egyedi (árnyalat,
 * telítettség, világosság). A szelvényen külön megadott szín (Slip.headerColor) ezt felülírja.
 */
object SlipHeaderColor {
    private const val PREFS = "tippscores_slip_header_color"

    const val MODE_STYLE = 0
    const val MODE_AUTO = 1
    const val MODE_CUSTOM = 2
    /** Az előre megadott színek módjai: MODE_PRESET0 + a lista indexe. */
    const val MODE_PRESET0 = 10

    /** A szelvényen tárolt jelző: "Auto" (az állapot színe). Valódi szín alfája 0xFF, ezért nem ütközik. */
    const val SLIP_AUTO = 1

    val PRESETS: List<Pair<String, Int>> = listOf(
        "Kék" to 0xFF1D4ED8.toInt(),
        "Zöld" to 0xFF15803D.toInt(),
        "Lila" to 0xFF6D28D9.toInt(),
        "Narancs" to 0xFFC2410C.toInt(),
        "Bordó" to 0xFF9F1239.toInt(),
        "Grafit" to 0xFF0F172A.toInt()
    )

    /** A szelvényenkénti színválasztó kínálata. */
    val SLIP_COLORS: List<Pair<String, Int>> = PRESETS + listOf(
        "Piros" to 0xFFC62828.toInt(),
        "Türkiz" to 0xFF0F766E.toInt(),
        "Rózsaszín" to 0xFFBE185D.toInt(),
        "Arany" to 0xFFB45309.toInt()
    )

    var mode: Int by mutableStateOf(MODE_STYLE)
        private set
    var hue: Float by mutableStateOf(210f)
        private set
    var sat: Float by mutableStateOf(0.65f)
        private set
    var lig: Float by mutableStateOf(0.34f)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            mode = p.getInt("mode", MODE_STYLE)
            hue = p.getFloat("hue", 210f).coerceIn(0f, 360f)
            sat = p.getFloat("sat", 0.65f).coerceIn(0.1f, 1f)
            lig = p.getFloat("lig", 0.34f).coerceIn(0.18f, 0.55f)
        } catch (_: Exception) {
        }
    }

    fun setMode(context: Context, value: Int) {
        mode = value
        commit(context)
    }

    /** Csúsztatás közben: csak a memóriában frissül. */
    fun preview(h: Float, s: Float, l: Float) {
        hue = h.coerceIn(0f, 360f)
        sat = s.coerceIn(0.1f, 1f)
        lig = l.coerceIn(0.18f, 0.55f)
    }

    fun commit(context: Context) {
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("mode", mode).putFloat("hue", hue).putFloat("sat", sat).putFloat("lig", lig).apply()
        } catch (_: Exception) {
        }
    }

    fun hsl(h: Float, s: Float, l: Float): Color {
        val a = s * minOf(l, 1f - l)
        fun f(n: Int): Float {
            val k = (n + h / 30f) % 12f
            return l - a * maxOf(-1f, minOf(minOf(k - 3f, 9f - k), 1f))
        }
        return Color(f(0).coerceIn(0f, 1f), f(8).coerceIn(0f, 1f), f(4).coerceIn(0f, 1f))
    }

    fun custom(): Color = hsl(hue, sat, lig)

    /** Szín -> [árnyalat, telítettség, világosság] a csúszkák tartományába vágva. */
    fun toHsl(c: Color): FloatArray {
        val r = c.red
        val g = c.green
        val b = c.blue
        val mx = maxOf(r, maxOf(g, b))
        val mn = minOf(r, minOf(g, b))
        val l = (mx + mn) / 2f
        val d = mx - mn
        if (d < 1e-6f) return floatArrayOf(0f, 0.1f, l.coerceIn(0.18f, 0.55f))
        val s = d / (1f - Math.abs(2f * l - 1f))
        val h = when (mx) {
            r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
            g -> ((b - r) / d + 2f) * 60f
            else -> ((r - g) / d + 4f) * 60f
        }
        return floatArrayOf(h.coerceIn(0f, 360f), s.coerceIn(0.1f, 1f), l.coerceIn(0.18f, 0.55f))
    }

    /** A fejléc színe; null = a stílus saját színe. [mood] a szelvény állapotának színe. */
    fun resolve(slipColor: Int?, mood: Color): Color? {
        val base: Color? = when {
            slipColor == SLIP_AUTO -> mood
            slipColor != null -> Color(slipColor)
            mode == MODE_AUTO -> mood
            mode == MODE_CUSTOM -> custom()
            mode >= MODE_PRESET0 -> PRESETS.getOrNull(mode - MODE_PRESET0)?.let { Color(it.second) }
            else -> null
        }
        return base?.let { safe(it) }
    }

    /** A fehér fejlécszöveg olvasható marad: a túl világos színt sötétíti. */
    fun safe(c: Color): Color {
        val l = c.luminance()
        if (l <= 0.28f) return c
        val t = ((l - 0.28f) / l).coerceIn(0f, 0.65f)
        return Color(c.red * (1f - t), c.green * (1f - t), c.blue * (1f - t), c.alpha)
    }
}
