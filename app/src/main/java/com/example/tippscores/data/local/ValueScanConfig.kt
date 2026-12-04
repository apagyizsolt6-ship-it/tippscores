package com.example.tippscores.data.local

import android.content.Context

/**
 * Az értékes tipp keresés beállításai: legfeljebb hány bajnokságot vizsgáljon (20/40/60),
 * és – ha kézzel választasz – pontosan mely bajnokságokat. Üres választás = automatikus.
 */
class ValueScanConfig(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Alapértelmezetten az összes bajnokság ([ALL_LEAGUES]); új kulcs, hogy a régi 40-es korlát ne maradjon meg. */
    var maxLeagues: Int
        get() = prefs.getInt("max_leagues_all", ALL_LEAGUES).coerceIn(5, ALL_LEAGUES)
        set(value) = prefs.edit().putInt("max_leagues_all", value).apply()

    var selectedLeagueIds: Set<String>
        get() = prefs.getStringSet("selected", emptySet()).orEmpty().toSet()
        set(value) = prefs.edit().putStringSet("selected", value.toSet()).apply()

    companion object {
        const val PREFS = "tippscores_scan_config"

        /** Ennél az értéknél vagy többnél nincs bajnokság-korlát: minden bajnokságot vizsgál. */
        const val ALL_LEAGUES = 1000
    }
}
