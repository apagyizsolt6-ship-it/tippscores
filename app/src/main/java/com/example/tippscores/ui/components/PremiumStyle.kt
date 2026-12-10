package com.example.tippscores.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import java.util.Locale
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

/** Élő meccssor: vékony színes sáv bal oldalon és halvány fény balról (a szín a beállításokban választható). */
fun Modifier.liveRowAccent(isLive: Boolean, color: Color = ThemeSettings.liveColor): Modifier =
    if (!isLive) this else drawBehind {
        drawRect(
            Brush.horizontalGradient(listOf(color.copy(alpha = 0.15f), Color.Transparent), endX = size.width * 0.55f)
        )
        drawRect(color, size = Size(3.dp.toPx(), size.height))
    }

/** Nem élő meccssor: a választott színű bal sáv és halvány háttér (null = alap, nem rajzol semmit). */
fun Modifier.frameRowAccent(color: Color?): Modifier =
    if (color == null) this else drawBehind {
        drawRect(color.copy(alpha = 0.07f))
        drawRect(color, size = Size(3.dp.toPx(), size.height))
    }

/** A meccsoldal hősz-kártyájának háttere: élőnél sötét vörös, egyébként mély kék színátmenet. */
fun heroBrush(isLive: Boolean): Brush =
    if (isLive) {
        // Az élő szín (Beállítások) sötét árnyalata
        val base = ThemeSettings.liveColor
        fun mix(f: Float) = Color(base.red * f + 0.04f * (1f - f), base.green * f + 0.04f * (1f - f), base.blue * f + 0.06f * (1f - f))
        Brush.linearGradient(listOf(mix(0.26f), mix(0.10f)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF0F1D3D), Color(0xFF0B3A52)))
    }

/** Világosabb árnyalat (a fehér felé): sötét hátteren is jól olvasható akcentusszín. */
fun Color.onDark(f: Float = 0.38f): Color =
    Color(red + (1f - red) * f, green + (1f - green) * f, blue + (1f - blue) * f, alpha)

// ============================================================
// Mikroanimációk (rövid, olcsó; az értékeket csak rajzolási fázisban olvassák)
// ============================================================

/**
 * Kattintható elem nyomás-visszajelzéssel: lenyomáskor ~4%-kal összehúzódik, elengedéskor rugalmasan visszaugrik.
 * Az érték olvasása a graphicsLayer-ben történik, ezért nincs recomposition. Listasorokra nem való.
 */
fun Modifier.bounceClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(interactionSource = source, indication = LocalIndication.current, enabled = enabled, onClick = onClick)
}

/** 0 → 1 egyszeri kitöltődés megjelenéskor (sávokhoz); az értéket graphicsLayer-ben érdemes olvasni. */
@Composable
fun rememberReveal(durationMs: Int = 650): State<Float> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing)) }
    return progress.asState()
}

/** A sáv bal széléről kitöltődő megjelenés. */
fun Modifier.revealFromStart(reveal: State<Float>): Modifier = graphicsLayer {
    scaleX = reveal.value
    transformOrigin = TransformOrigin(0f, 0.5f)
}

private val COUNT_RE = Regex("^([^\\d]*)(\\d{1,3}(?:[ \\u00A0\\u202F]\\d{3})+|\\d+)([^\\d]*)$")

private fun groupThousands(v: Long): String =
    String.format(Locale.US, "%,d", v).replace(',', ' ')

/**
 * Szám-felszámolás: az egész, ezres tagolású összeget („13 050 Ft”, „+3 000 Ft”) 0-ról (vagy az előző értékről)
 * az új értékig számolja fel. Más alakú szöveget (tizedes, szó) változatlanul kiír.
 */
@Composable
fun CountUpText(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 1) {
    val m = remember(text) { COUNT_RE.matchEntire(text) }
    val target = remember(text) { m?.groupValues?.get(2)?.filter { it.isDigit() }?.toLongOrNull() }
    if (m == null || target == null) {
        Text(text, style = style, modifier = modifier, maxLines = maxLines)
    } else {
        CountUpNumber(m.groupValues[1], target, m.groupValues[3], style, modifier, maxLines)
    }
}

@Composable
private fun CountUpNumber(
    prefix: String,
    target: Long,
    suffix: String,
    style: TextStyle,
    modifier: Modifier,
    maxLines: Int
) {
    val progress = remember { Animatable(1f) }
    var start by remember { mutableLongStateOf(0L) }
    var end by remember { mutableLongStateOf(0L) }
    LaunchedEffect(target) {
        val current = start + ((end - start) * progress.value).toLong()
        start = current
        end = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
    }
    val value = start + ((end - start) * progress.value).toLong()
    Text(prefix + groupThousands(value) + suffix, style = style, modifier = modifier, maxLines = maxLines)
}
