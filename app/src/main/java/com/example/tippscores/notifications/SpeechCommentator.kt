package com.example.tippscores.notifications

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Hangos kommentár: a gólokat és a lapokat a telefon beépített hangmotorja olvassa fel
 * (magyarul, ha a telefonon telepítve van a magyar hang).
 */
object SpeechCommentator {

    private val main = Handler(Looper.getMainLooper())
    private val pending = ConcurrentLinkedQueue<String>()

    private var tts: TextToSpeech? = null

    @Volatile
    private var ready = false

    @Volatile
    private var counter = 0

    /** Felolvassa a szöveget (az emojik és jelek nélkül, a pontszámot természetesen mondva). */
    fun speak(context: Context, text: String) {
        val clean = sanitize(text)
        if (clean.isBlank()) return

        val appContext = context.applicationContext

        main.post {
            ensureEngine(appContext)
            if (ready) {
                tts?.speak(clean, TextToSpeech.QUEUE_ADD, null, "tippscores-${counter++}")
            } else {
                pending.add(clean)
            }
        }
    }

    /** Közös döntés: kell-e felolvasni (a beállítások szerint). */
    fun speakIfEnabled(context: Context, text: String, background: Boolean) {
        val prefs = com.example.tippscores.data.local.ApiPreferences(context.applicationContext)
        if (!prefs.voiceCommentary) return
        if (background && !prefs.voiceInBackground) return
        speak(context, text)
    }

    fun shutdown() {
        main.post {
            tts?.shutdown()
            tts = null
            ready = false
        }
    }

    // ------------------------------------------------------------

    private fun ensureEngine(context: Context) {
        if (tts != null) return

        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                configure()
                ready = true
                while (true) {
                    val next = pending.poll() ?: break
                    tts?.speak(next, TextToSpeech.QUEUE_ADD, null, "tippscores-${counter++}")
                }
            } else {
                tts?.shutdown()
                tts = null
                pending.clear()
            }
        }
    }

    private fun configure() {
        val engine = tts ?: return

        val hungarian = Locale("hu", "HU")
        val result = engine.setLanguage(hungarian)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.getDefault())
        }

        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
    }

    /**
     * Az állás-sorokat felolvasáshoz átrendezi: "Barcelona 2 - 0 Manchester City" ->
     * "Barcelona Manchester City 2-0" (előbb a csapatok, utána az eredmény).
     */
    fun scoreForSpeech(text: String): String =
        text.replace(Regex("(?m)^(.+?)\\s+(\\d+)\\s*[-–]\\s*(\\d+)\\s+(.+?)\\s*$"), "$1 $4 $2-$3")

    /**
     * Gól felolvasása: "Gól! 56. perc. Újpest Ferencváros 2-1" (a perc és a gólszerző elhagyható).
     */
    fun goalSpeech(minute: Int?, home: String, away: String, homeScore: Int, awayScore: Int, scorer: String? = null): String =
        buildString {
            append("Gól!")
            if (minute != null) append(" $minute. perc.")
            append(" $home $away $homeScore-$awayScore")
            if (!scorer.isNullOrBlank()) append(". $scorer")
        }

    /** A feed állapotából ("72'", "45+2'") a perc, ha számmal kezdődik. */
    fun minuteOf(status: String): Int? =
        Regex("^(\\d{1,3})(?:\\+\\d+)?\\s*['’]?$").find(status.trim())?.groupValues?.get(1)?.toIntOrNull()

    /**
     * "⚽ GÓL! Kyoto\nKyoto 3 - 1 Cerezo Osaka\n⚽ Tanaka 75'" ->
     * "GÓL! Kyoto. Kyoto 3, 1 Cerezo Osaka. Tanaka 75. perc"
     */
    internal fun sanitize(text: String): String {
        var t = text

        // Emojik és egyéb jelek törlése (a betűk, számok és a szokásos írásjelek maradnak)
        t = t.replace(Regex("[^\\p{L}\\p{N}\\s.,:;!?'’+\\-–]"), " ")

        // 3 - 1  ->  "3, 1" (különben a hang "három mínusz egy"-et mondana)
        t = t.replace(Regex("(\\d+)\\s*[-–:]\\s*(\\d+)"), "$1, $2")

        // 75'  ->  "75. perc"
        t = t.replace(Regex("(\\d+)\\s*['’]"), "$1. perc")

        // Sortörések -> mondathatár
        t = t.replace(Regex("\\s*\\n\\s*"), ". ")

        return t.replace(Regex("\\s+"), " ").trim()
    }
}
