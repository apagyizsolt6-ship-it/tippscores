package com.example.tippscores.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** Háttér-előbeállítások az üveghatáshoz: neve + (világos: 3 színátmenet-szín, 2 folt). */
class GlassPreset(val name: String, val grad: List<Color>, val blobs: List<Color>)

val GLASS_PRESETS: List<GlassPreset> = listOf(
    GlassPreset("Szín", emptyList(), emptyList()),   // a választott színből
    GlassPreset("Aurora", listOf(Color(0xFFB8F2E6), Color(0xFFAED9E0), Color(0xFF9AA8F5)), listOf(Color(0xFF7CF7C4), Color(0xFFB06BFF))),
    GlassPreset("Naplemente", listOf(Color(0xFFFFD6A5), Color(0xFFFFADAD), Color(0xFFCDB4DB)), listOf(Color(0xFFFF9F68), Color(0xFFFF6B9A))),
    GlassPreset("Éjszaka", listOf(Color(0xFF8EA7E9), Color(0xFF6C7FD8), Color(0xFF4B5BB8)), listOf(Color(0xFF4CC9F0), Color(0xFF9B5DE5))),
    GlassPreset("Óceán", listOf(Color(0xFFCAF0F8), Color(0xFF90E0EF), Color(0xFF48CAE4)), listOf(Color(0xFF0096C7), Color(0xFF00B4D8)))
)

const val GLASS_BG_IMAGE = 5

private fun Color.dim(f: Float) = Color(red * f, green * f, blue * f, alpha)

/**
 * Az üveghatású nézet háttere: színátmenet + két lágy folt (a választott színből vagy előbeállításból),
 * vagy a saját kép elsötétítve / kivilágosítva. Csak a rajzolási fázisban olvassa az állapotot,
 * így nincs újrakomponálás görgetés közben.
 */
fun Modifier.glassBackdrop(dark: Boolean): Modifier = drawBehind {
    val bg = CardHomeSettings.glassBg
    val img = GlassImage.bitmap
    val w = size.width
    val h = size.height
    if (bg == GLASS_BG_IMAGE && img != null) {
        val scale = maxOf(w / img.width, h / img.height)
        val srcW = (w / scale).toInt().coerceIn(1, img.width)
        val srcH = (h / scale).toInt().coerceIn(1, img.height)
        drawImage(
            img,
            srcOffset = IntOffset((img.width - srcW) / 2, (img.height - srcH) / 2),
            srcSize = IntSize(srcW, srcH),
            dstSize = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
        )
        drawRect(if (dark) Color.Black.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.28f))
        return@drawBehind
    }
    val preset = GLASS_PRESETS.getOrNull(bg)?.takeIf { it.grad.size == 3 && it.blobs.size == 2 }
    val p = CardHomeSettings.backdropPalette(dark)
    val base: Brush
    val blobA: Color
    val blobB: Color
    if (preset != null) {
        val f = if (dark) 0.34f else 1f
        base = Brush.verticalGradient(preset.grad.map { it.dim(f) })
        blobA = preset.blobs[0].dim(if (dark) 0.8f else 1f)
        blobB = preset.blobs[1].dim(if (dark) 0.8f else 1f)
    } else {
        base = if (dark) {
            Brush.verticalGradient(listOf(p.mid, p.page, p.dark))
        } else {
            Brush.verticalGradient(listOf(p.mid, p.accent.copy(alpha = 0.55f).compositeOver(p.tint), p.tint))
        }
        blobA = p.accent
        blobB = p.mid
    }
    drawRect(base)
    drawRect(
        Brush.radialGradient(
            listOf(blobA.copy(alpha = if (dark) 0.34f else 0.45f), Color.Transparent),
            center = Offset(w * 0.85f, h * 0.18f),
            radius = w * 0.9f
        )
    )
    drawRect(
        Brush.radialGradient(
            listOf(blobB.copy(alpha = 0.40f), Color.Transparent),
            center = Offset(w * 0.10f, h * 0.78f),
            radius = w * 0.8f
        )
    )
}

/** Lágy, világos csillanás az áttetsző felület tetején (az erősségét a „Csillanás” csúszka adja). */
fun Modifier.glassGlint(corner: androidx.compose.ui.unit.Dp = 16.dp): Modifier = drawBehind {
    if (!CardHomeSettings.glassOn) return@drawBehind
    val g = CardHomeSettings.glassGlint
    if (g <= 0.01f) return@drawBehind
    drawRoundRect(
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = (if (CardHomeSettings.dark) 0.16f else 0.42f) * g), Color.Transparent),
            startY = 0f,
            endY = minOf(260.dp.toPx(), size.height)
        ),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx())
    )
}
