package com.example.tippscores.data.local

import android.content.Context

/**
 * Az értékes tipp keresés beállításai: legfeljebb hány bajnokságot vizsgáljon (20/40/60),
 * és – ha kézzel választasz – pontosan mely bajnokságokat. Üres választás = automatikus.
 */
class ValueScanConfig(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var maxLeagues: Int
        get() = prefs.getInt("max_leagues", 40).coerceIn(5, 100)
        set(value) = prefs.edit().putInt("max_leagues", value).apply()

    var selectedLeagueIds: Set<String>
        get() = prefs.getStringSet("selected", emptySet()).orEmpty().toSet()
        set(value) = prefs.edit().putStringSet("selected", value.toSet()).apply()

    companion object {
        const val PREFS = "tippscores_scan_config"
    }
}
