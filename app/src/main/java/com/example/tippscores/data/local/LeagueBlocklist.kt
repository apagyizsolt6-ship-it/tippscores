package com.example.tippscores.data.local

import android.content.Context

/**
 * Tartósan kizárt bajnokságok a háttérkeresésből (értékes tippek keresése, tabella-előtöltés,
 * élő értékkereső). A meccslistát és a meccsoldalakat nem érinti: ott továbbra is látszanak.
 */
object LeagueBlocklist {

    private const val PREFS = "tippscores_league_blocklist"
    private const val KEY = "ids"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ids(context: Context?): Set<String> {
        if (context == null) return emptySet()
        return try {
            prefs(context).getStringSet(KEY, emptySet()).orEmpty().toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun isBlocked(context: Context?, leagueId: String?): Boolean =
        !leagueId.isNullOrBlank() && leagueId in ids(context)

    fun block(context: Context, newIds: Collection<String>) {
        val all = ids(context) + newIds.filter { it.isNotBlank() }
        prefs(context).edit().putStringSet(KEY, all).apply()
    }

    fun unblock(context: Context, id: String) {
        prefs(context).edit().putStringSet(KEY, ids(context) - id).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
    }
}
