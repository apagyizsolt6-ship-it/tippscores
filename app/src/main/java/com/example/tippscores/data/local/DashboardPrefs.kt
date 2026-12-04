package com.example.tippscores.data.local

import android.content.Context

/** Az Áttekintő egy kártyájának beállítása. */
data class DashCardPref(val id: String, val enabled: Boolean)

/** Az Áttekintő kártyáinak sorrendje és láthatósága (megmarad az app újraindítása után). */
class DashboardPrefs(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("tippscores_dashboard", Context.MODE_PRIVATE)

    /** A mentett beállítás; az új (még nem mentett) kártyák a végén, bekapcsolva jelennek meg. */
    fun load(): List<DashCardPref> {
        val saved = prefs.getString(KEY, null).orEmpty()
            .split(",")
            .mapNotNull { part ->
                val bits = part.split(":")
                val id = bits.getOrNull(0)?.trim().orEmpty()
                if (id in DEFAULT_ORDER) DashCardPref(id, bits.getOrNull(1) != "0") else null
            }
            .distinctBy { it.id }
        val missing = DEFAULT_ORDER.filter { id -> saved.none { it.id == id } }
            .map { DashCardPref(it, true) }
        return saved + missing
    }

    fun save(list: List<DashCardPref>) {
        prefs.edit()
            .putString(KEY, list.joinToString(",") { it.id + ":" + if (it.enabled) "1" else "0" })
            .apply()
    }

    fun reset() {
        prefs.edit().remove(KEY).apply()
    }

    companion object {
        private const val KEY = "cards"

        const val COUNTS = "counts"
        const val BANKROLL = "bankroll"
        const val MONTHLY_GOAL = "monthly_goal"
        const val OPEN_SLIPS = "open_slips"
        const val LIVE = "live"
        const val UPCOMING = "upcoming"
        const val VALUE_TIPS = "value_tips"
        const val OWN_TIPS = "own_tips"
        const val SHORTCUTS = "shortcuts"

        val DEFAULT_ORDER = listOf(
            COUNTS, BANKROLL, MONTHLY_GOAL, OPEN_SLIPS, LIVE, UPCOMING, VALUE_TIPS, OWN_TIPS, SHORTCUTS
        )

        fun title(id: String): String = when (id) {
            COUNTS -> "📊 Számok egy pillantásra"
            BANKROLL -> "💰 Keret és eredmény"
            MONTHLY_GOAL -> "🎯 Havi cél"
            OPEN_SLIPS -> "🎟 Nyitott szelvények"
            LIVE -> "🔴 Élő meccsek"
            UPCOMING -> "★ Következő kedvenc meccsek"
            VALUE_TIPS -> "💎 A nap legjobb értékes tippjei"
            OWN_TIPS -> "🎯 Saját tippjáték"
            SHORTCUTS -> "⚡ Gyors elérés"
            else -> id
        }
    }
}
