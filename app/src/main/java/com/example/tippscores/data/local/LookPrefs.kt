package com.example.tippscores.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Az új külső elemei egyenként kapcsolhatók; mind alapból bekapcsolt, az Idővonal nézet kivételével. */
object LookPrefs {
    private const val PREFS = "tippscores_look"
    const val FOR_YOU = "for_you"
    const val BUBBLE = "bubble"
    const val GOAL_FX = "goal_fx"
    const val SWIPE = "swipe"
    const val TIMELINE = "timeline"

    var forYou by mutableStateOf(true)
        private set
    var bubble by mutableStateOf(true)
        private set
    var goalFx by mutableStateOf(true)
        private set
    var swipe by mutableStateOf(true)
        private set
    /** A Szelvény fülön a nyitott szelvények helyett a nap idővonala. */
    var timeline by mutableStateOf(false)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            forYou = p.getBoolean(FOR_YOU, true)
            bubble = p.getBoolean(BUBBLE, true)
            goalFx = p.getBoolean(GOAL_FX, true)
            swipe = p.getBoolean(SWIPE, true)
            timeline = p.getBoolean(TIMELINE, false)
        } catch (e: Exception) {
            AppLog.warn("LookPrefs", e)
        }
    }

    fun set(context: Context, key: String, value: Boolean) {
        when (key) {
            FOR_YOU -> forYou = value
            BUBBLE -> bubble = value
            GOAL_FX -> goalFx = value
            SWIPE -> swipe = value
            TIMELINE -> timeline = value
        }
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, value).apply()
        } catch (e: Exception) {
            AppLog.warn("LookPrefs", e)
        }
    }
}
