package com.example.tippscores.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.tippscores.ui.theme.ThemeSettings

/**
 * Közös prémium stíluselemek: egységes felső sáv, élő-sor kiemelés, hősz-kártya színátmenetek.
 * Szándékosan csak rajzolás (drawBehind / Brush): nincs árnyék, animáció vagy extra réteg, így a
 * hosszú listák görgetése nem lassul.
 */

/** A felső sávok közös háttere: mély kék–zöldeskék átlós színátmenet, alul akcentusszínű vékony vonallal. */
fun Modifier.premiumTopBar(): Modifier = drawBehind {
    drawRect(
        Brush.linearGradient(
            colors = listOf(Color(0xFF0A1330), Color(0xFF0B2B4E), Color(0xFF0B4F6C)),
            start = Offset.Zero,
            end = Offset(size.width, size.height * 1.4f)
        )
    )
    val line = 1.5.dp.toPx()
    val accent = ThemeSettings.accent
    drawRect(
        Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.4f), Color.Transparent)),
        topLeft = Offset(0f, size.height - line),
        size = Size(size.width, line)
    )
}

/** Élő meccssor: vékony piros sáv bal oldalon és halvány piros fény balról. Nem élő soron nem rajzol semmit. */
fun Modifier.liveRowAccent(isLive: Boolean): Modifier =
    if (!isLive) this else drawBehind {
        drawRect(
            Brush.horizontalGradient(listOf(Color(0x26DC2626), Color.Transparent), endX = size.width * 0.55f)
        )
        drawRect(Color(0xFFDC2626), size = Size(3.dp.toPx(), size.height))
    }

/** A meccsoldal hősz-kártyájának háttere: élőnél sötét vörös, egyébként mély kék színátmenet. */
fun heroBrush(isLive: Boolean): Brush =
    if (isLive) {
        Brush.linearGradient(listOf(Color(0xFF3A0F16), Color(0xFF1A0B14)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF0F1D3D), Color(0xFF0B3A52)))
    }

/** Világosabb árnyalat (a fehér felé): sötét hátteren is jól olvasható akcentusszín. */
fun Color.onDark(f: Float = 0.38f): Color =
    Color(red + (1f - red) * f, green + (1f - green) * f, blue + (1f - blue) * f, alpha)
