package com.example.tippscores.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Valódi meccseken felvett hangok, kivágva (assets/stadion.bin): két ismételhető háttér és néhány rövid reakció.
 * Források (Freesound): paulw2k 196284 és 196461 (CC BY 4.0), blaukreuz 189823 (CC0).
 * A fájl IMA ADPCM tömörítésű, sztereó, [CrowdSynth.RATE] mintával.
 */
class CrowdClips(
    val calm: Clip, val tense: Clip, val goal: Clip, val misses: List<Clip>, val whistle: Clip
) {
    class Clip(val left: ShortArray, val right: ShortArray) {
        val size get() = left.size
    }

    companion object {
        private const val COUNT = 7
        private val STEPS = intArrayOf(
            7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130,
            143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282,
            1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630,
            9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
        )
        private val MOVE = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8)

        /** A hangfájl kibontása; hibás fájlnál kivétel. */
        fun read(bytes: ByteArray): CrowdClips {
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.size > 8 && String(bytes, 0, 4, Charsets.US_ASCII) == "TSH1") { "ismeretlen hangfájl" }
            data.position(4)
            require(data.int == COUNT) { "hiányos hangfájl" }
            val clips = List(COUNT) {
                val n = data.int
                require(n > 0 && n <= data.remaining()) { "csonka hangfájl" }
                Clip(unpack(data, n), unpack(data, n))
            }
            return CrowdClips(clips[0], clips[1], clips[2], clips.subList(3, 6), clips[6])
        }

        private fun unpack(data: ByteBuffer, n: Int): ShortArray {
            val out = ShortArray(n)
            var value = 0
            var index = 0
            var pair = 0
            for (i in 0 until n) {
                val code = if (i % 2 == 0) { pair = data.get().toInt() and 255; pair and 15 } else pair shr 4
                val step = STEPS[index]
                var d = step shr 3
                if (code and 4 != 0) d += step
                if (code and 2 != 0) d += step shr 1
                if (code and 1 != 0) d += step shr 2
                value = (if (code and 8 != 0) value - d else value + d).coerceIn(-32768, 32767)
                index = (index + MOVE[code and 7]).coerceIn(0, 88)
                out[i] = value.toShort()
            }
            return out
        }
    }
}

/** A felvételek keverése a meccs hangulata szerint, sztereóban. A [fill] függvényt egyszerre csak egy szál hívhatja. */
class CrowdSynth(private val clips: CrowdClips, seed: Int = 5) {

    /** 0–1: mennyire felfokozott a hangulat (helyzet, forróság). */
    @Volatile
    var mood = 0.2f

    @Volatile
    private var goalAsked = false

    @Volatile
    private var missAsked = false

    @Volatile
    private var whistleAsked = 0

    @Volatile
    private var kickAsked = false

    /** Egyszer lejátszott felvétel. */
    private class Shot(val clip: CrowdClips.Clip, var at: Int, val gain: Float)

    private val shots = ArrayList<Shot>()
    private val random = java.util.Random(seed.toLong())
    private var clock = random.nextInt(clips.calm.size).toLong()
    private var calm = 0f
    private var tense = 0f
    private var sinceGoal = 1000f
    private var lastMiss = -1
    private var sinceMiss = 1000f
    private var kickAge = 1f

    fun goal() { goalAsked = true }
    fun miss() { missAsked = true }
    fun kick() { kickAsked = true }

    /** [seconds]: rövid sípszó szabálytalansághoz, 1 fölött hármas sípszó a félidő végéhez. */
    fun whistle(seconds: Float) { whistleAsked = if (seconds > 1f) 3 else 1 }

    /** Sztereó minták egymás után (bal, jobb); [out] mérete páros. */
    fun fill(out: ShortArray) {
        val frames = out.size / 2
        val block = frames / RATE.toFloat()
        val m = mood.coerceIn(0f, 1f)
        if (goalAsked) {
            goalAsked = false
            missAsked = false
            shots.clear()
            shots += Shot(clips.goal, 0, 0.82f)
            sinceGoal = 0f
        }
        if (missAsked) {
            missAsked = false
            // Gól után és egymást érő lövéseknél nem szól rá újabb csalódott moraj
            if (sinceGoal > 14f && sinceMiss > 5f) {
                var i = random.nextInt(clips.misses.size)
                if (i == lastMiss) i = (i + 1) % clips.misses.size
                lastMiss = i
                sinceMiss = 0f
                shots += Shot(clips.misses[i], 0, 0.85f)
            }
        }
        if (whistleAsked > 0) {
            // Negatív hely: ennyi minta múlva indul
            for (i in 0 until whistleAsked) shots += Shot(clips.whistle, -i * (RATE * 0.55f).toInt(), 0.9f)
            whistleAsked = 0
        }
        if (kickAsked) { kickAsked = false; kickAge = 0f }

        // Gólnál csak az ünneplés szól; utána egy ideig még forró a hangulat
        val party = sinceGoal < 9f
        val heat = max(GoalScene.smooth((m - 0.2f) / 0.5f), if (sinceGoal < 24f) 0.7f else 0f)
        val duck = if (party) 0f else if (sinceMiss < 2.5f) 0.35f else 1f
        val calmTo = duck * (1f - 0.75f * heat) * (if (m < 0.06f) 0.7f else 1f)
        val tenseTo = duck * heat
        fun ease(now: Float, to: Float, up: Float, down: Float) = now + (to - now) * min(1f, block / (if (to > now) up else down))
        val calm1 = ease(calm, calmTo, if (party) 1f else 1.2f, if (party) 0.12f else 0.7f)
        val tense1 = ease(tense, tenseTo, if (sinceGoal < 24f) 3f else 0.6f, if (party) 0.12f else 1.6f)
        sinceGoal += block
        sinceMiss += block

        for (i in 0 until frames) {
            val t = i / frames.toFloat()
            val a = calm + (calm1 - calm) * t
            val b = tense + (tense1 - tense) * t
            val c = (clock % clips.calm.size).toInt()
            val d = (clock % clips.tense.size).toInt()
            var left = a * clips.calm.left[c] + b * clips.tense.left[d]
            var right = a * clips.calm.right[c] + b * clips.tense.right[d]
            for (k in shots.indices) {
                val s = shots[k]
                if (s.at in 0 until s.clip.size) {
                    left += s.gain * s.clip.left[s.at]
                    right += s.gain * s.clip.right[s.at]
                }
                s.at++
            }
            if (kickAge < 0.12f) {
                // Tompa puffanás
                val thud = 6500f * exp(-kickAge * 34f) *
                    sin((2 * PI * (90 * kickAge + 80 * (1 - exp(-kickAge * 40.0)) / 40)).toFloat()) +
                    2200f * exp(-kickAge * 190f) * sin(2 * PI.toFloat() * 900f * kickAge)
                left += thud
                right += thud
                kickAge += 1f / RATE
            }
            out[2 * i] = soft(left)
            out[2 * i + 1] = soft(right)
            clock++
        }
        calm = calm1
        tense = tense1
        shots.removeAll { it.at >= it.clip.size }
    }

    /** Lágy levágás, hogy a gólordítás se recsegjen. */
    private fun soft(v: Float): Short {
        val x = v * GAIN / 32768f
        val y = abs(x)
        val z = if (y <= KNEE) y else KNEE + (1 - KNEE) * (1 - exp(-(y - KNEE) / (1 - KNEE)))
        return ((if (x < 0) -z else z) * 32000f).toInt().toShort()
    }

    companion object {
        const val RATE = 22_050
        private const val GAIN = 1.25f
        private const val KNEE = 0.6f
    }
}
