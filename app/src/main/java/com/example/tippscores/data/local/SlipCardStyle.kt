package com.example.tippscores.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * A nyitott / lezárt szelvények kártyastílusa a Szelvény fülön.
 * 0 = Klasszikus (a régi jegy), 1 = Chip, 2 = Jegy, 3 = Színes fejléc,
 * 4 = Nyugta, 5 = Lottó, 6 = Prémium, 7 = LED, 8 = Minimal, 9 = Idővonal, 10 = Sportos, 11 = Csapatszínes (ui/components/SlipSkins.kt).
 * A sorrend nem változtatható: a mentett választás az indexet tárolja.
 */
object SlipCardStyle {
    private const val PREFS = "tippscores_slip_card_style"
    private const val KEY = "style"

    val NAMES = listOf("Klasszikus", "Chip", "Jegy", "Színes fejléc", "Nyugta", "Lottó", "Prémium", "LED", "Minimal", "Idővonal", "Sportos", "Csapatszínes", "Focikártya")

    var style: Int by mutableStateOf(0)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        try {
            style = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY, 0).coerceIn(0, NAMES.size - 1)
        } catch (_: Exception) {
        }
    }

    fun set(context: Context, value: Int) {
        style = value.coerceIn(0, NAMES.size - 1)
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY, style).apply()
        } catch (_: Exception) {
        }
    }
}
