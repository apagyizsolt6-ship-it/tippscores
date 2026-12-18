package com.example.tippscores.data.local

import android.content.Context

/** A Szorzók oldalon kézzel beírt szorzók meccsenként; négy nap után törlődnek. */
class ManualOddsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tippscores_manual_odds", Context.MODE_PRIVATE)

    /** kimenetel-kulcs → szorzó */
    fun of(matchId: String): Map<String, Double> {
        val start = "$matchId|"
        return prefs.all.mapNotNull { (k, v) ->
            if (!k.startsWith(start)) null
            else (v as? String)?.substringBefore(";")?.toDoubleOrNull()?.let { k.removePrefix(start) to it }
        }.toMap()
    }

    fun put(matchId: String, key: String, odd: Double?) {
        val edit = prefs.edit()
        val limit = System.currentTimeMillis() - 4L * 24 * 3600 * 1000
        prefs.all.forEach { (k, v) -> if (((v as? String)?.substringAfter(";")?.toLongOrNull() ?: 0L) < limit) edit.remove(k) }
        if (odd == null) edit.remove("$matchId|$key") else edit.putString("$matchId|$key", "$odd;${System.currentTimeMillis()}")
        edit.apply()
    }
}
