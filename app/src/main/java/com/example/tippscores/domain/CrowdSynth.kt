package com.example.tippscores.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Stadionhang hangfájl nélkül: szűrt zajból moraj, erre épül a hangulat, a gólordítás, a csalódott "óóó", a síp és a
 * rúgás. Tiszta számítás, Android nélkül tesztelhető. Egyszerre csak egy szál hívhatja a [fill] függvényt.
 */
class CrowdSynth(private val rate: Int = RATE, seed: Int = 11) {

    /** 0–1: mennyire felfokozott a hangulat (helyzet, forróság). */
    @Volatile
    var mood = 0.2f

    @Volatile
    private var roar = 0f

    @Volatile
    private var sigh = 0f

    @Volatile
    private var whistle = 0f

    @Volatile
    private var kick = 0f

    private var state = seed or 1
    private var level = 0f
    private var time = 0.0

    // Sávszűrők: a tömeg hangja néhány beszédhang-tartomány keveréke
    private val low = FloatArray(BANDS.size)
    private val band = FloatArray(BANDS.size)
    private val sway = FloatArray(BANDS.size) { it * 1.7f }
    private var whistleAge = 0f
    private var whistleEnd = 0f
    private var kickAge = 1f
    private var sighAge = 9f

    fun goal() { roar = 1f }
    fun miss() { sigh = 1f }
    fun kick() { kick = 1f }

    /** [seconds]: rövid sípszó szabálytalansághoz, hosszú a félidő végéhez. */
    fun whistle(seconds: Float) { whistle = seconds }

    private fun noise(): Float {
        // xorshift: gyors, és nem hoz létre objektumot
        state = state xor (state shl 13)
        state = state xor (state ushr 17)
        state = state xor (state shl 5)
        return state / 2147483648f
    }

    fun fill(out: ShortArray, count: Int = out.size) {
        val dt = 1f / rate
        if (whistle > 0f) { whistleEnd = whistle; whistleAge = 0f; whistle = 0f }
        if (kick > 0f) { kickAge = 0f; kick = 0f }
        if (sigh > 0f) { sighAge = 0f; sigh = 0f }
        val block = count * dt
        // A moraj gyorsan erősödik, lassan csillapodik; a gólordítás kb. 10 mp alatt hal el
        val target = 0.16f + 0.5f * mood.coerceIn(0f, 1f) + 0.75f * roar
        level += (target - level) * min(1f, block / (if (target > level) 0.35f else 1.6f))
        roar *= exp(-block / 5f)
        if (roar < 0.02f) roar = 0f
        val bright = min(1f, level)
        val gain = FloatArray(BANDS.size)
        val tune = FloatArray(BANDS.size)
        for (b in BANDS.indices) {
            sway[b] += block * (0.5f + b * 0.23f)
            val wave = 0.72f + 0.28f * sin(sway[b]) * sin(sway[b] * 0.37f + b)
            // Izgatottabb tömeg: több magas hang
            gain[b] = wave * (if (b < 2) 1f - 0.35f * bright else 0.25f + 1.1f * bright * (1f - (b - 2) * 0.18f))
            val bend = if (sighAge < 1.6f) 1.25f - 0.4f * sighAge else 1f
            tune[b] = 2f * sin((PI * BANDS[b] * bend / rate).toFloat())
        }
        for (i in 0 until count) {
            val n = noise()
            var s = 0f
            for (b in BANDS.indices) {
                val high = n - low[b] - 0.35f * band[b]
                band[b] += tune[b] * high
                low[b] += tune[b] * band[b]
                s += band[b] * gain[b]
            }
            val groan = if (sighAge < 1.6f) 1f + 1.3f * sin(PI.toFloat() * sighAge / 1.6f) else 1f
            var v = s * 0.2f * level * groan
            if (whistleAge < whistleEnd) {
                // Síp: két közeli hang, a golyó pörgésétől remeg
                val edge = min(1f, min(whistleAge, whistleEnd - whistleAge) * 40f)
                val pea = 0.6f + 0.4f * sin((2 * PI * 38 * time).toFloat())
                v += edge * pea * 0.09f * (sin((2 * PI * 2150 * time).toFloat()) + sin((2 * PI * 2290 * time).toFloat()))
                whistleAge += dt
            }
            if (kickAge < 0.14f) {
                val fall = exp(-kickAge * 38f)
                v += fall * 0.3f * sin((2 * PI * (72 * kickAge + 55 * (1 - exp(-kickAge * 30.0)) / 30)).toFloat())
                v += exp(-kickAge * 160f) * n * 0.06f
                kickAge += dt
            }
            sighAge += dt
            time += dt
            if (time > 1000.0) time -= 1000.0
            // Lágy levágás, hogy a gólordítás se recsegjen
            val soft = v / (1f + abs(v))
            out[i] = (max(-1f, min(1f, soft * 1.5f)) * 32767f).toInt().toShort()
        }
    }

    companion object {
        const val RATE = 22_050
        private val BANDS = floatArrayOf(210f, 380f, 620f, 980f, 1500f, 2300f)
    }
}
