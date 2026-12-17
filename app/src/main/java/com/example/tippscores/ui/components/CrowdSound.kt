package com.example.tippscores.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.domain.CrowdClips
import com.example.tippscores.domain.CrowdSynth
import com.example.tippscores.notifications.AppForeground
import kotlin.concurrent.thread

/** A stadionhang ki-be kapcsolója; alapból néma, a választás megmarad. */
object CrowdSoundSetting {
    private const val PREFS = "tippscores_pitch_style"
    private const val KEY = "sound"

    var on by mutableStateOf(false)
        private set

    fun load(context: Context) {
        on = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
    }

    fun toggle(context: Context) {
        on = !on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}

/** A [CrowdSynth] lejátszása saját szálon, amíg a kép látszik. A médiahangerőt használja, más zenét nem állít le. */
internal class CrowdPlayer(context: Context) {
    private val app = context.applicationContext

    /** A felvételek kibontása a lejátszó szálon történik; addig csend van. */
    @Volatile
    var synth: CrowdSynth? = null
        private set

    // Minden indítás új jelet kap: a korábbi szál ebből látja, hogy már nem rá van szükség
    @Volatile
    private var turn: Any? = null

    fun start() {
        if (turn != null) return
        val mine = Any()
        turn = mine
        thread(name = "stadionhang", isDaemon = true) {
            var track: AudioTrack? = null
            try {
                val synth = synth ?: CrowdSynth(clips(app)).also { synth = it }
                val least = AudioTrack.getMinBufferSize(
                    CrowdSynth.RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT
                )
                val made = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder().setSampleRate(CrowdSynth.RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
                    )
                    .setBufferSizeInBytes(maxOf(least, 8 * BLOCK))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                track = made
                val block = ShortArray(2 * BLOCK)
                made.play()
                var quiet = false
                while (turn === mine) {
                    if (AppForeground.inForeground) {
                        if (quiet) {
                            quiet = false
                            made.play()
                        }
                        synth.fill(block)
                        // A write megvárja, amíg van hely: ez adja a lejátszás ütemét
                        if (made.write(block, 0, block.size) < 0) break
                    } else {
                        // Háttérben néma
                        if (!quiet) {
                            quiet = true
                            made.pause()
                            made.flush()
                        }
                        Thread.sleep(250)
                    }
                }
            } catch (e: Exception) {
                AppLog.warn("CrowdPlayer", e)
            } finally {
                if (turn === mine) turn = null
                try {
                    track?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun stop() {
        turn = null
    }

    private companion object {
        const val BLOCK = 1024

        @Volatile
        private var made: CrowdClips? = null

        /** Az összes meccs ugyanazt az egyszer kibontott hangkészletet használja. */
        @Synchronized
        fun clips(app: Context): CrowdClips =
            made ?: app.assets.open("stadion.bin").use { CrowdClips.read(it.readBytes()) }.also { made = it }
    }
}
