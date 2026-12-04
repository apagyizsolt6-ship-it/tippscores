package com.example.tippscores.data.local

import android.content.Context

/**
 * Azok a bajnokságok, amelyeknek MINDEN meccséről értesítést kérsz (gól, kezdés, félidő, vége, piros lap),
 * függetlenül attól, hogy kedvenc-e a meccs vagy a csapat. Bajnokság-azonosító szerint tárolva.
 */
class LeagueAlertStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(): Set<String> = prefs.getStringSet(KEY, emptySet()).orEmpty().toSet()

    fun isOn(leagueId: String?): Boolean = !leagueId.isNullOrBlank() && all().contains(leagueId)

    /** Visszaadja az új állapotot (true = most már kér értesítést). */
    fun toggle(leagueId: String): Boolean {
        val current = all().toMutableSet()
        val on = if (current.contains(leagueId)) {
            current.remove(leagueId)
            false
        } else {
            current.add(leagueId)
            true
        }
        prefs.edit().putStringSet(KEY, current).apply()
        return on
    }

    companion object {
        const val PREFS = "tippscores_league_alerts"
        private const val KEY = "league_ids"
    }
}
