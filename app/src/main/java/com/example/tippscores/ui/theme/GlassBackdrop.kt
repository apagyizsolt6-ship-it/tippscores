package com.example.tippscores.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Az üveghatású nézet háttere: a választott színből függőleges színátmenet + két lágy, színes folt.
 * Csak a rajzolási fázisban olvassa a színeket, így nincs újrakomponálás görgetés közben.
 */
fun Modifier.glassBackdrop(dark: Boolean): Modifier = drawBehind {
    val p = CardHomeSettings.backdropPalette(dark)
    val base = if (dark) {
        Brush.verticalGradient(listOf(p.mid, p.page, p.dark))
    } else {
        Brush.verticalGradient(
            listOf(p.mid, p.accent.copy(alpha = 0.55f).compositeOver(p.tint), p.tint)
        )
    }
    drawRect(base)
    val w = size.width
    val h = size.height
    drawRect(
        Brush.radialGradient(
            listOf(p.accent.copy(alpha = if (dark) 0.30f else 0.45f), Color.Transparent),
            center = Offset(w * 0.85f, h * 0.18f),
            radius = w * 0.9f
        )
    )
    drawRect(
        Brush.radialGradient(
            listOf(p.mid.copy(alpha = if (dark) 0.40f else 0.40f), Color.Transparent),
            center = Offset(w * 0.10f, h * 0.78f),
            radius = w * 0.8f
        )
    )
}
