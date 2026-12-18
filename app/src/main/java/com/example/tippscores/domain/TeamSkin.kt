package com.example.tippscores.domain

import com.example.tippscores.data.model.PitchFrame

/** Az „Élő csapatszínek” színei és hangulata: mennyire uralja a hátteret a két csapat. */
object TeamSkin {
    private fun ch(c: Int, s: Int) = (c shr s) and 255

    fun mix(a: Int, b: Int, k: Float): Int {
        val q = k.coerceIn(0f, 1f)
        fun one(s: Int) = Math.round(ch(a, s) + (ch(b, s) - ch(a, s)) * q)
        return (0xFF shl 24) or (one(16) shl 16) or (one(8) shl 8) or one(0)
    }

    private fun linear(v: Int): Double {
        val x = v / 255.0
        return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4)
    }

    fun luminance(c: Int) = 0.2126 * linear(ch(c, 16)) + 0.7152 * linear(ch(c, 8)) + 0.0722 * linear(ch(c, 0))

    fun contrast(a: Int, b: Int): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    /** A fejléc színe: a csapaté, de annyira sötétítve, hogy a fehér felirat olvasható maradjon. */
    fun header(team: Int): Int {
        var k = 0.12f
        while (k < 0.9f && contrast(mix(team, BLACK, k), WHITE) < 5.5) k += 0.06f
        return mix(team, BLACK, k)
    }

    /** [side]: -1 = a vendég, 1 = a hazai támad; [power]: 0–1, mennyire izzik az az oldal. */
    class Mood(val side: Int, val power: Float) {
        companion object {
            val CALM = Mood(0, 0f)
        }
    }

    fun mood(frame: PitchFrame?, heatLevel: Int): Mood {
        if (frame == null || PitchHeat.paused(frame)) return Mood.CALM
        val side = when (frame.homeSide) { true -> 1; false -> -1; null -> 0 }
        if (side == 0) return Mood.CALM
        return Mood(side, (0.12f + PitchHeat.danger(frame) * 0.75f + heatLevel * 0.03f).coerceIn(0f, 1f))
    }

    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
}
