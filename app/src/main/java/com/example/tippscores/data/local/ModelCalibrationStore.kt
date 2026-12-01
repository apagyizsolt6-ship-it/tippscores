package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.domain.Calibration
import com.example.tippscores.domain.MatchPredictor

/** A hangolt modell-korrekció tárolása; az app indulásakor beállítja a predictorba. */
object ModelCalibrationStore {

    private const val PREFS = "tippscores_model_calibration"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Beolvassa a mentett korrekciót és átadja a modellnek. */
    fun apply(context: Context) {
        MatchPredictor.calibration = load(context)
    }

    fun load(context: Context): Calibration {
        val p = prefs(context)
        if (!p.getBoolean("active", false)) return Calibration()
        return Calibration(
            homeAdj = p.getFloat("home_adj", 1f).toDouble(),
            goalScale = p.getFloat("goal_scale", 1f).toDouble(),
            drawBoost = p.getFloat("draw_boost", 1f).toDouble()
        )
    }

    fun save(context: Context, calibration: Calibration) {
        prefs(context).edit()
            .putBoolean("active", true)
            .putFloat("home_adj", calibration.homeAdj.toFloat())
            .putFloat("goal_scale", calibration.goalScale.toFloat())
            .putFloat("draw_boost", calibration.drawBoost.toFloat())
            .apply()
        MatchPredictor.calibration = calibration
    }

    fun reset(context: Context) {
        prefs(context).edit().clear().apply()
        MatchPredictor.calibration = Calibration()
    }
}
