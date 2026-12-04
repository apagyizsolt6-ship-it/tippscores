package com.example.tippscores.data.local

import android.content.Context

/** A Meccslista megjelenítési beállításai: szorzók a soron és a kompakt nézet. */
object ListViewPrefs {
    const val PREFS = "tippscores_list_view"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 1 / X / 2 szorzók a meccssorok jobb oldalán (alapból be). */
    fun showOdds(context: Context): Boolean = prefs(context).getBoolean("odds", true)
    fun setShowOdds(context: Context, v: Boolean) = prefs(context).edit().putBoolean("odds", v).apply()

    /** Sűrített sorok: kisebb magasság, forma-pöttyök nélkül. */
    fun compact(context: Context): Boolean = prefs(context).getBoolean("compact", false)
    fun setCompact(context: Context, v: Boolean) = prefs(context).edit().putBoolean("compact", v).apply()
}
