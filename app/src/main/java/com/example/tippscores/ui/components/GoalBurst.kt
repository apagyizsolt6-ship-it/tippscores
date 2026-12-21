package com.example.tippscores.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.tippscores.data.local.LookPrefs
import kotlin.math.PI
import kotlin.math.sin

/** Számlálja, hányszor esett gól a meccsen, amióta a sor látszik; az első állás nem számít gólnak. */
@Composable
fun rememberGoalPulse(matchId: String, home: Int?, away: Int?): Int {
    var pulse by remember(matchId) { mutableIntStateOf(0) }
    var last by remember(matchId) { mutableStateOf<Int?>(null) }
    val total = if (home == null || away == null) null else home + away
    LaunchedEffect(matchId, total) {
        val before = last
        if (total != null && before != null && total > before) pulse++
        if (total != null) last = total
    }
    return pulse
}

/**
 * Gól a szelvényed meccsén: egy labda átrepül a soron, és a jobb szélen a hálóba vágódik. [good]: igaz, ha a gól a tippednek jó
 * (arany keret és rezgés), hamis, ha rossz (halvány, rezgés nélkül), null, ha nem számít.
 */
@Composable
fun GoalBurst(pulse: Int, good: Boolean?, modifier: Modifier) {
    if (pulse == 0 || !LookPrefs.goalFx) return
    val haptic = LocalHapticFeedback.current
    val t = remember { Animatable(1f) }
    LaunchedEffect(pulse) {
        t.snapTo(0f)
        t.animateTo(0.45f, tween(520, easing = LinearEasing))
        if (good == true) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        t.animateTo(1f, tween(900, easing = LinearEasing))
    }
    val p = t.value
    if (p >= 1f) return
    val ballAlpha = if (good == false) 0.45f else 1f
    val accent = when (good) { true -> Color(0xFFFFB020); false -> Color(0xFFE08A00); null -> Color(0xFFFFFFFF) }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val net = (h * 1.1f).coerceAtMost(w * 0.22f)
        val shake = if (p in 0.45f..0.8f) sin((p - 0.45f) * 40f) * 6f * (0.8f - p) / 0.35f else 0f
        // Háló
        val left = w - net + shake
        val netAlpha = if (p < 0.85f) 0.55f else 0.55f * (1f - (p - 0.85f) / 0.15f)
        val step = 10f
        var x = left
        while (x < w) {
            drawLine(Color.White.copy(alpha = netAlpha), Offset(x, 0f), Offset(x + h * 0.25f, h), strokeWidth = 1.5f)
            x += step
        }
        var y = 0f
        while (y < h) {
            drawLine(Color.White.copy(alpha = netAlpha), Offset(left, y), Offset(w, y), strokeWidth = 1.5f)
            y += step
        }
        drawLine(Color.White.copy(alpha = netAlpha + 0.3f), Offset(left, 0f), Offset(left, h), strokeWidth = 4f)
        // Labda és a nyoma
        val r = (h * 0.22f).coerceIn(8f, 18f)
        fun at(q: Float): Offset {
            val k = (q / 0.45f).coerceIn(0f, 1f)
            return Offset(r + (left + net * 0.35f - r) * k, h * 0.5f - sin(k * PI.toFloat()) * h * 0.28f)
        }
        val now = if (p < 0.45f) at(p) else at(0.45f) + Offset(shake, 0f)
        if (p < 0.45f) for (i in 1..4) drawCircle(Color.White.copy(alpha = ballAlpha * (0.35f - i * 0.07f)), r * (1f - i * 0.12f), at((p - i * 0.04f).coerceAtLeast(0f)))
        if (p < 0.9f) {
            drawCircle(Color.White.copy(alpha = ballAlpha), r, now)
            drawCircle(Color(0xFF0B1A14).copy(alpha = ballAlpha), r, now, style = Stroke(2f))
            drawCircle(Color(0xFF0B1A14).copy(alpha = ballAlpha), r * 0.35f, now)
        }
        // Keret a becsapódáskor
        if (p >= 0.45f && good != null) {
            val a = (1f - (p - 0.45f) / 0.55f).coerceIn(0f, 1f)
            drawRect(accent.copy(alpha = a), Offset.Zero, Size(w, h), style = Stroke(6f))
        }
    }
}
