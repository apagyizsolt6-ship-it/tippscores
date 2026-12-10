package com.example.tippscores.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A Meccsoldal prémium elemei: pulzáló „ÉLŐ” pont, gól-pop a pontszámon és a fejléc rövid felvillanása.
 * Minden mozgás rajzolási fázisban fut (graphicsLayer), így a felület nem épül újra képkockánként.
 */

/** Pulzáló pont az élő meccs jelzésére. */
@Composable
fun LivePulseDot(color: Color = Color.White, size: Dp = 8.dp) {
    val t = rememberInfiniteTransition(label = "livePulse")
    val a = t.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Reverse),
        label = "livePulseAlpha"
    )
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                alpha = a.value
                val s = 0.8f + 0.2f * a.value
                scaleX = s
                scaleY = s
            }
            .background(color, CircleShape)
    )
}

/** Az érték változásakor (az első megjelenést nem számítva) 1.45 → 1 rugós „pop” méretezés. */
@Composable
fun rememberChangePop(key: Any?): State<Float> {
    val anim = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(key) {
        if (first[0]) {
            first[0] = false
        } else {
            anim.snapTo(1.45f)
            anim.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium))
        }
    }
    return anim.asState()
}

/** Az érték változásakor 1 → 0 elhaló felvillanás (az első megjelenéskor nincs). */
@Composable
fun rememberChangeFlash(key: Any?, durationMs: Int = 1400): State<Float> {
    val anim = remember { Animatable(0f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(key) {
        if (first[0]) {
            first[0] = false
        } else {
            anim.snapTo(1f)
            anim.animateTo(0f, tween(durationMs))
        }
    }
    return anim.asState()
}

/** Méretezés a megadott állapot szerint, rajzolási fázisban. */
fun Modifier.popScale(scale: State<Float>): Modifier = graphicsLayer {
    scaleX = scale.value
    scaleY = scale.value
}
