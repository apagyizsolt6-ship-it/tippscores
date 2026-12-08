package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Gól esetén adott tapintható visszajelzés (rezgés). */
object GoalFeedback {

    /** Rövid-rövid-hosszú rezgés: "gól!" ritmus. */
    val PATTERN = longArrayOf(0, 140, 90, 140, 90, 420)

    fun vibrate(context: Context) {
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    manager?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(PATTERN, -1))
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    vibrator?.vibrate(VibrationEffect.createWaveform(PATTERN, -1))
                }
                else -> {
                    @Suppress("DEPRECATION")
                    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(PATTERN, -1)
                }
            }
        } catch (e: Exception) {
            AppLog.warn("GoalFeedback", e)
            // Nincs rezgőmotor / nincs jogosultság: csendben kihagyjuk.
        }
    }
}
