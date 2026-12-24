package com.example.tippscores.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** A meccs-szimulátor beállítása: hányszor játssza le a meccset (alapból 50 000). */
object SimSettings {
    private const val PREFS = "tippscores_sim"
    private const val KEY_RUNS = "runs"
    const val DEFAULT_RUNS = 50_000

    var runs by mutableIntStateOf(DEFAULT_RUNS)
        private set

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        runs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_RUNS, DEFAULT_RUNS)
            .takeIf { it in com.example.tippscores.domain.MatchSim.RUN_OPTIONS } ?: DEFAULT_RUNS
    }

    fun setRuns(context: Context, value: Int) {
        runs = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_RUNS, value).apply()
    }
}
