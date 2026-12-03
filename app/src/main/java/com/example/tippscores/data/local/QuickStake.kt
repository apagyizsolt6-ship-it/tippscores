package com.example.tippscores.data.local

import android.content.Context

/**
 * Az Áttekintőn előválasztott tét: a Szelvény fül a következő megnyitáskor átveszi
 * (egyszer), így a gyors szelvény a kiválasztott téttel nyílik meg.
 */
object QuickStake {

    private const val PREFS = "tippscores_quick_stake"
    private const val KEY_LAST = "last"
    private const val KEY_PENDING = "pending"

    val CHOICES = listOf(500, 1000, 2000, 5000)

    /** Az utoljára választott tét (alapérték 1000). */
    fun last(context: Context): Int =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_LAST, 1000)

    /** Beállítja a tétet, amit a Szelvény fül legközelebb átvesz. */
    fun setPending(context: Context, stake: Int) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_LAST, stake).putInt(KEY_PENDING, stake).apply()
    }

    /** Egyszer visszaadja a függő tétet (ha volt), és törli. */
    fun takePending(context: Context): Int? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val value = prefs.getInt(KEY_PENDING, 0)
        if (value <= 0) return null
        prefs.edit().remove(KEY_PENDING).apply()
        return value
    }
}
