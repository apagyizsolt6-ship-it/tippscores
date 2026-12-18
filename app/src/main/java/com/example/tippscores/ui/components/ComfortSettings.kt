package com.example.tippscores.ui.components

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.domain.LiveComfort

private const val PREFS = "tippscores_live_comfort"

/** Akkukímélő az élő nézethez: 30 kép másodpercenként, ritkább lekérdezés, a nyitó nem indul magától. */
object BatterySaver {
    private const val KEY = "saver"
    private const val CHECK_MS = 30_000L

    var mode by mutableStateOf(LiveComfort.Saver.AUTO)
        private set

    /** Most takarékoskodik-e. */
    var active by mutableStateOf(false)
        private set
    private var checked = 0L

    fun load(context: Context) {
        val saved = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        mode = LiveComfort.Saver.values().firstOrNull { it.name == saved } ?: LiveComfort.Saver.AUTO
        refresh(context, force = true)
    }

    fun choose(context: Context, value: LiveComfort.Saver) {
        mode = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, value.name).apply()
        refresh(context, force = true)
    }

    /** A töltöttséget legfeljebb fél percenként nézi meg. */
    fun refresh(context: Context, force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (force || now - checked >= CHECK_MS) {
            checked = now
            active = try {
                val app = context.applicationContext
                val power = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val battery = app.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                LiveComfort.saving(
                    mode, power?.isPowerSaveMode == true,
                    battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0, battery?.isCharging == true
                )
            } catch (e: Exception) {
                AppLog.warn("BatterySaver", e)
                mode == LiveComfort.Saver.ON
            }
        }
    }
}

/** Rezgés, ha a nézett meccsen gól esik. */
object GoalBuzz {
    private const val KEY = "buzz"

    var on by mutableStateOf(true)
        private set
    private val repeats = LiveComfort.Once()

    fun load(context: Context) {
        on = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
    }

    fun choose(context: Context, value: Boolean) {
        on = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
        // Bekapcsoláskor rögtön érezni, milyen lesz
        if (value) buzz(context, LiveComfort.GOAL)
    }

    /** [key]: a meccs és az állás; ugyanarra a gólra két nyitott nézet sem rezeg kétszer. */
    fun goal(context: Context, key: String) {
        if (on && repeats.first(key)) buzz(context, LiveComfort.GOAL)
    }

    fun cancelled(context: Context, key: String) {
        if (on && repeats.first("vissza:$key")) buzz(context, LiveComfort.CANCELLED)
    }

    private fun buzz(context: Context, pattern: LongArray) {
        try {
            val app = context.applicationContext
            val motor = if (Build.VERSION.SDK_INT >= 31) {
                (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (motor != null && motor.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) motor.vibrate(VibrationEffect.createWaveform(pattern, -1))
                else {
                    @Suppress("DEPRECATION")
                    motor.vibrate(pattern, -1)
                }
            }
        } catch (e: Exception) {
            AppLog.warn("GoalBuzz", e)
        }
    }
}

/** A beállítások az élő nézet alján. */
@Composable
internal fun ComfortSettings(context: Context, ink: Color, soft: Color, box: Color) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Text("Rezgés gólnál", color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Choices(listOf(true to "Be", false to "Ki"), GoalBuzz.on, ink, box) { GoalBuzz.choose(context, it) }
        Text(
            "Gólrobbanás a képernyőn", modifier = Modifier.padding(top = 12.dp),
            color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold
        )
        Choices(listOf(true to "Be", false to "Ki"), GoalBlast.on, ink, box) { GoalBlast.choose(context, it) }
        Text(
            "Akkukímélő", modifier = Modifier.padding(top = 12.dp),
            color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold
        )
        Choices(
            listOf(LiveComfort.Saver.OFF to "Ki", LiveComfort.Saver.AUTO to "Automatikus", LiveComfort.Saver.ON to "Be"),
            BatterySaver.mode, ink, box
        ) { BatterySaver.choose(context, it) }
        Text(
            (if (BatterySaver.active) "Most takarékoskodik. " else "") + when (BatterySaver.mode) {
                LiveComfort.Saver.AUTO ->
                    "Magától bekapcsol ${LiveComfort.LOW}% töltöttség alatt, vagy ha a telefon energiatakarékos módban van."
                LiveComfort.Saver.ON -> "Kevesebb képkocka, 10 mp-enkénti frissítés, és a meccsnyitó nem indul magától."
                LiveComfort.Saver.OFF -> "Mindig a legsimább mozgás, 5 mp-enkénti frissítéssel."
            },
            modifier = Modifier.padding(top = 6.dp), color = soft, fontSize = 12.sp
        )
    }
}

@Composable
private fun <T> Choices(items: List<Pair<T, String>>, chosen: T, ink: Color, box: Color, onChoose: (T) -> Unit) {
    Row(modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(box)) {
        items.forEach { (value, name) ->
            val on = value == chosen
            Text(
                name,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (on) Color(0xFF14703A) else Color.Transparent)
                    .clickable { onChoose(value) }.padding(vertical = 12.dp),
                color = if (on) Color.White else ink, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, maxLines = 1
            )
        }
    }
}
