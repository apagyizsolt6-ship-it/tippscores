package com.example.tippscores.ui.components

import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Gól-villanás a meccssoron: aranyzöld fény fut végig a soron és elhalványul.
 * Az érték olvasása csak a rajzolási fázisban történik (nincs recomposition), és 0 értéknél semmit sem rajzol,
 * így a lista görgetése nem lassul.
 */
fun Modifier.goalFlashGlow(flash: State<Float>): Modifier = drawBehind {
    val a = flash.value
    if (a > 0.01f) {
        drawRect(
            Brush.horizontalGradient(
                listOf(Color(0xFFFACC15).copy(alpha = 0.38f * a), Color(0xFF22C55E).copy(alpha = 0.16f * a), Color.Transparent)
            ),
            size = Size(size.width, size.height)
        )
        drawRect(Color(0xFFFACC15).copy(alpha = a), size = Size(4.dp.toPx(), size.height))
    }
}
