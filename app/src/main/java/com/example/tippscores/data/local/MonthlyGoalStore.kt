package com.example.tippscores.data.local

import android.content.Context

/** A havi célnyereség (Ft); 0 = nincs cél. */
object MonthlyGoalStore {
    const val PREFS = "tippscores_monthly_goal"
    private const val KEY = "goal"

    fun get(context: Context): Int =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 0)

    fun set(context: Context, goal: Int) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY, goal.coerceIn(0, 100_000_000)).apply()
    }
}
