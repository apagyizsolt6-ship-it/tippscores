package com.example.tippscores.domain

import com.example.tippscores.data.model.Match

/** Az indító animáció időrendje (ezredmásodperc) és a mai napról szóló két sora. */
object SplashPlan {
    const val KICK = 3300f
    const val GOAL = 5000f
    const val CLASH = 7700f
    const val LANDS = 9450f
    const val TODAY = 11100f
    const val OPEN = 13700f
    const val OPEN_MS = 1150f
    const val SKIP_MS = 450f

    class Today(val count: Int, val note: String)

    /** Üres listánál (még tölt, vagy nincs meccs) nincs mit mondani. [onSlips]: a nyitott szelvényeken szereplő meccsek. */
    fun today(matches: List<Match>, onSlips: Set<String>): Today? {
        if (matches.isEmpty()) return null
        val live = matches.count { it.isLive }
        val mine = matches.count { it.id in onSlips }
        val note = when {
            live > 0 && mine > 0 -> "$live most is megy, $mine a szelvényeden"
            live > 0 -> "$live most is megy"
            mine > 0 -> "$mine a szelvényeden van"
            else -> ""
        }
        return Today(matches.size, note)
    }
}
