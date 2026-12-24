package com.example.tippscores.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.tippscores.data.local.DraftSignal
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.UiLayout
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.ColorLook
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

// =====================================================================
// Turbó szelvényépítő: minden stílus a saját köntösében
// (Színes, Új, Kártyás, Klasszikus, Pálya, Eredményjelző, Stúdió)
// =====================================================================

enum class TurboKind { COLOR, NEW, CARD, CLASSIC, PITCH, SCORE, STUDIO }

/** Ferde (paralelogramma) forma az Új stílushoz. */
private val SkewShape: Shape = GenericShape { size, _ ->
    val s = minOf(size.height * 0.28f, 40f)
    moveTo(s, 0f); lineTo(size.width, 0f); lineTo(size.width - s, size.height); lineTo(0f, size.height); close()
}

class TurboLook(
    val kind: TurboKind,
    val bg: Color,
    val card: Color,
    val ink: Color,
    val soft: Color,
    val acc: Color,
    val onAcc: Color,
    val head: Brush,
    val onHead: Color,
    val headSoft: Color,
    val btn: Brush,
    val onBtn: Color,
    val track: Color,
    val good: Color,
    val win: Brush,
    val onWin: Color,
    val shape: Shape,
    val pill: Shape,
    val mono: Boolean,
    val border: Color? = null,
    val dashed: Boolean = false
) {
    val font: FontFamily? get() = if (mono) FontFamily.Monospace else null
}

private val COLOR_GRAD = listOf(Color(0xFF5B3DF5), Color(0xFFB23CF0), Color(0xFFFF5C8A))
private val AMBER = Color(0xFFFFB020)
private val NIGHT = Color(0xFF0B2119)
private val LIME = Color(0xFFD4FF00)
private val CHALK_YELLOW = Color(0xFFFFD60A)
private val PITCH_DARK = Color(0xFF0B3D1E)
private val T_RED = Color(0xFFE63946)
private val T_GREEN = Color(0xFF12B76A)

/** Igaz, ha a turbó szelvényépítő be van kapcsolva. */
val turboOn: Boolean get() = UiLayout.visible(UiLayout.PR_TURBO)

fun turboKind(): TurboKind = when {
    CardHomeSettings.isColor -> TurboKind.COLOR
    CardHomeSettings.style == CardHomeSettings.STYLE_NEW -> TurboKind.NEW
    CardHomeSettings.style == CardHomeSettings.STYLE_CARD -> when (CardHomeSettings.sport) {
        CardHomeSettings.SPORT_PITCH -> TurboKind.PITCH
        CardHomeSettings.SPORT_SCOREBOARD -> TurboKind.SCORE
        CardHomeSettings.SPORT_STUDIO -> TurboKind.STUDIO
        else -> TurboKind.CARD
    }
    else -> TurboKind.CLASSIC
}

@Composable
fun turboLook(): TurboLook {
    val app = LocalAppColors.current
    val dark = app.isDark
    return when (turboKind()) {
        TurboKind.COLOR -> TurboLook(
            TurboKind.COLOR, if (dark) Color(0xFF10122B) else Color(0xFFF4F5FB), if (dark) Color(0xFF1A1D3D) else Color.White,
            if (dark) Color(0xFFF1F2FA) else Color(0xFF141B34), if (dark) Color(0xFF9AA0C3) else Color(0xFF5F6782),
            if (dark) Color(0xFFF1F2FA) else Color(0xFF141B34), if (dark) Color(0xFF141B34) else Color.White,
            Brush.linearGradient(COLOR_GRAD), Color.White, Color.White.copy(alpha = 0.8f),
            Brush.horizontalGradient(COLOR_GRAD), Color.White, if (dark) Color(0xFF252950) else Color(0xFFECEEF6), T_GREEN,
            Brush.linearGradient(listOf(Color(0xFF12B76A), Color(0xFF0E9F6E))), Color.White,
            RoundedCornerShape(20.dp), RoundedCornerShape(50), false
        )
        TurboKind.NEW -> TurboLook(
            TurboKind.NEW, Color(0xFF06140F), Color(0xFF0F2A20), Color.White, Color(0xFFB4C7BC), AMBER, NIGHT,
            SolidColor(NIGHT), Color.White, Color(0xFFB4C7BC), SolidColor(AMBER), NIGHT, Color.White.copy(alpha = 0.1f), AMBER,
            SolidColor(Color(0xFF0F2A20)), AMBER, SkewShape, SkewShape, false
        )
        TurboKind.CARD -> {
            val p = CardHomeSettings.palette
            TurboLook(
                TurboKind.CARD, p.page, p.card, p.text, p.sub, p.tint, p.dark,
                Brush.linearGradient(listOf(p.dark, p.mid)), Color.White, Color.White.copy(alpha = 0.8f),
                SolidColor(p.selected), p.onSelected, p.tint, p.selected, SolidColor(p.selected), p.onSelected,
                RoundedCornerShape(18.dp), RoundedCornerShape(14.dp), false
            )
        }
        TurboKind.CLASSIC -> TurboLook(
            TurboKind.CLASSIC, app.screenBackground, app.cardBackground, app.primaryText, app.secondaryText, app.cardBackground, app.primaryText,
            SolidColor(app.cardBackground), app.primaryText, app.secondaryText, SolidColor(ThemeSettings.accent), Color.White, app.divider,
            Color(0xFF16A34A), SolidColor(app.cardBackground), Color(0xFF16A34A), RoundedCornerShape(12.dp), RoundedCornerShape(50), false,
            border = app.divider
        )
        TurboKind.PITCH -> TurboLook(
            TurboKind.PITCH, Color(0xFF16A34A), Color(0xD1062915), Color.White, Color(0xFF9FD3AE), CHALK_YELLOW, PITCH_DARK,
            SolidColor(PITCH_DARK), Color.White, Color(0xFF9FD3AE), SolidColor(CHALK_YELLOW), PITCH_DARK, Color.White.copy(alpha = 0.2f), CHALK_YELLOW,
            SolidColor(PITCH_DARK), CHALK_YELLOW, RoundedCornerShape(14.dp), RoundedCornerShape(50), false,
            border = Color.White.copy(alpha = 0.6f), dashed = true
        )
        TurboKind.SCORE -> TurboLook(
            TurboKind.SCORE, Color(0xFF0A0A0F), Color(0xFF17171F), Color(0xFFF4F4F5), Color(0xFF8B8B99), Color(0xFF0A0A0F), LIME,
            SolidColor(Color(0xFF17171F)), Color(0xFFF4F4F5), Color(0xFF8B8B99), SolidColor(LIME), Color(0xFF0A0A0F), Color(0xFF24242F), LIME,
            SolidColor(Color(0xFF17171F)), LIME, RoundedCornerShape(12.dp), RoundedCornerShape(8.dp), true,
            border = LIME.copy(alpha = 0.5f)
        )
        TurboKind.STUDIO -> TurboLook(
            TurboKind.STUDIO, Color(0xFF06140F), Color.White, NIGHT, Color(0xFF4A6157), AMBER, NIGHT,
            Brush.linearGradient(listOf(NIGHT, Color(0xFF1B5A40))), Color.White, Color.White.copy(alpha = 0.8f),
            SolidColor(Color.White), NIGHT, Color.White.copy(alpha = 0.15f), AMBER, SolidColor(AMBER), NIGHT,
            RectangleShape, RectangleShape, false
        )
    }
}

private fun tOdd(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')
private fun tMoney(v: Double): String = String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"

/** A kártya kerete: pálya-stílusban szaggatott krétavonal. */
private fun Modifier.turboFrame(look: TurboLook): Modifier {
    val b = look.border ?: return this
    if (!look.dashed) return this.border(1.dp, b, look.shape)
    return this.drawWithContent {
        drawContent()
        val o = look.shape.createOutline(size, layoutDirection, this)
        drawOutline(o, b, style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
    }
}

// ---------------------------------------------------------------- görgő számláló

/** Gördülő számjegyek: ami változik, az függőlegesen átpörög. */
@Composable
fun TurboOdometer(text: String, color: Color, size: TextUnit, mono: Boolean = false, weight: FontWeight = FontWeight.Black) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { i, ch ->
            key(i) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = { (slideInVertically { it } + fadeIn(tween(220))) togetherWith (slideOutVertically { -it } + fadeOut(tween(220))) },
                    label = "odo"
                ) { c ->
                    Text(c.toString(), color = color, fontSize = size, fontWeight = weight, fontFamily = if (mono) FontFamily.Monospace else null, maxLines = 1)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- lebegő buborék / sáv

/** A készülő szelvény alsó sávja stílusonként: hány tipp, tét, mennyi lehet belőle. */
@Composable
fun TurboDock(legs: List<SlipLeg>, stake: Int, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val look = turboLook()
    val odd = legs.fold(1.0) { a, l -> a * l.odd }
    val n = legs.size
    val bump = remember { Animatable(1f) }
    var plus by remember { mutableIntStateOf(0) }
    var lastN by remember { mutableIntStateOf(n) }
    LaunchedEffect(n) {
        if (n > lastN) {
            plus++
            bump.snapTo(1.12f)
            bump.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 500f))
        }
        lastN = n
    }
    val win = if (stake > 0) "Ha bejön: " + tMoney(stake * odd) else "Add meg a tétet"
    val sub = "$n tipp" + (if (stake > 0) " · " + tMoney(stake.toDouble()) else "")
    Box(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        // „+1 tipp” felirat
        key(plus) {
            if (plus > 0) {
                val k = remember { Animatable(0f) }
                LaunchedEffect(Unit) { k.animateTo(1f, tween(1100)) }
                if (k.value < 1f) Text(
                    if (look.kind == TurboKind.SCORE) "+1" else "+1 tipp",
                    modifier = Modifier.align(Alignment.TopCenter).offset { IntOffset(0, (-40 - 50 * k.value).dp.roundToPx()) }.graphicsLayer { alpha = 1f - k.value },
                    color = when (look.kind) { TurboKind.CLASSIC -> ThemeSettings.accent; TurboKind.CARD -> look.onAcc; TurboKind.SCORE -> LIME; TurboKind.COLOR -> Color(0xFF5B3DF5); else -> look.acc },
                    fontSize = 16.sp, fontWeight = FontWeight.Black, fontFamily = look.font
                )
            }
        }
        val inner = Modifier.fillMaxWidth().graphicsLayer { scaleX = bump.value; scaleY = bump.value }
        when (look.kind) {
            TurboKind.STUDIO -> Column(inner.clickable(onClick = onOpen)) {
                Box(Modifier.fillMaxWidth().background(AMBER).padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                    Text("$n TIPP • ${win.uppercase()} • ${tOdd(odd)}×", color = NIGHT, fontSize = 12.sp, fontWeight = FontWeight.Black, maxLines = 1)
                }
                Box(Modifier.fillMaxWidth().background(Color.White).padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text("▶ Szelvény megnyitása", color = NIGHT, fontSize = 14.sp, fontWeight = FontWeight.Black)
                }
            }
            else -> {
                val bg: Brush = when (look.kind) {
                    TurboKind.COLOR -> Brush.horizontalGradient(COLOR_GRAD)
                    TurboKind.NEW -> SolidColor(AMBER)
                    TurboKind.PITCH -> SolidColor(PITCH_DARK)
                    TurboKind.SCORE -> SolidColor(Color(0xFF17171F))
                    else -> SolidColor(look.card)
                }
                val shape = if (look.kind == TurboKind.NEW) SkewShape else if (look.kind == TurboKind.SCORE) RoundedCornerShape(12.dp) else if (look.kind == TurboKind.CLASSIC) RoundedCornerShape(16.dp) else RoundedCornerShape(50)
                val onBg = when (look.kind) { TurboKind.COLOR, TurboKind.PITCH -> Color.White; TurboKind.NEW -> NIGHT; TurboKind.SCORE -> LIME; else -> look.ink }
                val subC = when (look.kind) { TurboKind.COLOR -> Color.White.copy(alpha = 0.85f); TurboKind.PITCH -> look.soft; TurboKind.NEW -> NIGHT.copy(alpha = 0.75f); else -> look.soft }
                var m = inner.clip(shape).background(bg, shape)
                if (look.kind == TurboKind.SCORE) m = m.border(1.5.dp, LIME, shape)
                if (look.kind == TurboKind.PITCH) m = m.border(2.dp, Color.White, shape)
                if (look.kind == TurboKind.CARD || look.kind == TurboKind.CLASSIC) m = m.border(1.dp, LocalAppColors.current.divider, shape)
                Row(m.clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val badgeBg = when (look.kind) { TurboKind.COLOR -> Color.White.copy(alpha = 0.22f); TurboKind.NEW -> NIGHT; TurboKind.PITCH -> CHALK_YELLOW; TurboKind.SCORE -> Color.Transparent; TurboKind.CARD -> look.acc; else -> ThemeSettings.accent }
                    val badgeInk = when (look.kind) { TurboKind.NEW -> AMBER; TurboKind.PITCH -> PITCH_DARK; TurboKind.SCORE -> LIME; TurboKind.CARD -> look.onAcc; else -> Color.White }
                    Box(Modifier.size(40.dp).clip(if (look.kind == TurboKind.NEW) SkewShape else CircleShape).background(badgeBg), contentAlignment = Alignment.Center) {
                        Text(if (look.kind == TurboKind.PITCH) "⚽" else "$n", color = badgeInk, fontSize = 17.sp, fontWeight = FontWeight.Black, fontFamily = look.font)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(if (look.kind == TurboKind.SCORE) sub.uppercase() else sub, color = subC, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, fontFamily = look.font)
                        Text(if (look.kind == TurboKind.SCORE) win.uppercase() else win, color = if (look.kind == TurboKind.CLASSIC || look.kind == TurboKind.CARD) look.good else onBg, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.font)
                    }
                    TurboOdometer(tOdd(odd) + "×", if (look.kind == TurboKind.COLOR) Color(0xFFB9FF66) else onBg, 20.sp, look.mono)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- fejléc

/** A szelvény fejléce: görgő eredő szorzó, esély-kijelző és címkék, stílusonként. */
@Composable
fun TurboHeader(legs: List<SlipLeg>, combinedOdd: Double, chance: Double) {
    val look = turboLook()
    val ch by animateFloatAsState(chance.toFloat().coerceIn(0f, 1f), tween(700), label = "ch")
    val values = legs.count { it.modelProb > 0 && it.odd > 1 && it.modelProb - 1.0 / it.odd >= 0.03 }
    val weak = legs.count { it.blendedProb in 0.01..0.499 }
    val center = look.kind == TurboKind.PITCH || look.kind == TurboKind.SCORE || look.kind == TurboKind.STUDIO
    val shape = when (look.kind) { TurboKind.STUDIO -> RectangleShape; TurboKind.NEW -> RoundedCornerShape(4.dp); else -> RoundedCornerShape(22.dp) }
    var m = Modifier.fillMaxWidth().clip(shape).background(look.head, shape)
    if (look.kind == TurboKind.CLASSIC) m = m.border(1.dp, LocalAppColors.current.divider, shape)
    if (look.kind == TurboKind.SCORE) m = m.border(1.dp, LIME.copy(alpha = 0.4f), shape)
    Column(m.padding(16.dp), horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start) {
        // fejléc felirat stílusonként
        when (look.kind) {
            TurboKind.NEW -> {
                Text("SZELVÉNY", color = AMBER, fontSize = 12.sp, fontWeight = FontWeight.Black)
                Text("Piszkozat", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
            }
            TurboKind.STUDIO -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("● ÉLŐ", modifier = Modifier.background(T_RED, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 3.dp), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black)
                Text("  A mai szelvény", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
            }
            TurboKind.SCORE -> Text("SZELVÉNY", color = look.soft, fontSize = 12.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
            TurboKind.PITCH -> Text("SZELVÉNY", color = CHALK_YELLOW, fontSize = 12.sp, fontWeight = FontWeight.Black)
            TurboKind.CLASSIC -> Text("Szelvény", color = look.onHead, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            else -> Text("Szelvényem", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (center) Arrangement.Center else Arrangement.Start) {
            Column(if (center) Modifier else Modifier.weight(1f), horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start) {
                Text("eredő szorzó", color = look.headSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                val big = if (look.kind == TurboKind.STUDIO) AMBER else if (look.kind == TurboKind.SCORE) LIME else look.onHead
                TurboOdometer(tOdd(combinedOdd) + if (look.kind == TurboKind.CLASSIC || look.kind == TurboKind.NEW || look.kind == TurboKind.SCORE) "" else "×", big, 44.sp, look.mono)
            }
            if (!center) ChanceGauge(look, ch)
        }
        if (center) { Spacer(Modifier.height(8.dp)); ChanceGauge(look, ch) }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TurboChip(look, "${legs.size} tipp", true)
            if (values > 0) TurboChip(look, "💎 $values érték", false)
            if (weak > 0) TurboChip(look, "⚠ $weak gyenge láb", false)
        }
    }
}

@Composable
private fun TurboChip(look: TurboLook, text: String, main: Boolean) {
    val (bg, ink) = when (look.kind) {
        TurboKind.CLASSIC -> (if (main) ThemeSettings.accent else look.track) to (if (main) Color.White else look.ink)
        TurboKind.NEW, TurboKind.STUDIO, TurboKind.PITCH -> (if (main) AMBER.let { if (look.kind == TurboKind.PITCH) CHALK_YELLOW else it } else Color.White.copy(alpha = 0.12f)) to (if (main) NIGHT else Color.White)
        TurboKind.SCORE -> (if (main) LIME else Color(0xFF24242F)) to (if (main) Color(0xFF0A0A0F) else LIME)
        else -> (if (main) Color.White else Color.White.copy(alpha = 0.2f)) to (if (main) Color(0xFF5B3DF5).let { if (look.kind == TurboKind.CARD) look.onAcc else it } else Color.White)
    }
    Text(
        if (look.kind == TurboKind.SCORE) text.uppercase() else text,
        modifier = Modifier.clip(if (look.kind == TurboKind.NEW) SkewShape else look.pill).background(bg).padding(horizontal = 12.dp, vertical = 6.dp),
        color = ink, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = look.font
    )
}

@Composable
private fun ChanceGauge(look: TurboLook, ch: Float) {
    val pct = "${(ch * 100).roundToInt()}%"
    when (look.kind) {
        TurboKind.COLOR, TurboKind.CARD -> Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                drawArc(Color.White.copy(alpha = 0.22f), 0f, 360f, false, style = Stroke(10.dp.toPx()))
                drawArc(Color.White, -90f, 360f * ch, false, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(pct, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text("esély", color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
            }
        }
        TurboKind.NEW -> Column(horizontalAlignment = Alignment.End) {
            Text("esély", color = look.headSoft, fontSize = 12.sp)
            Text(pct, color = AMBER, fontSize = 28.sp, fontWeight = FontWeight.Black)
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(10) { i -> Box(Modifier.width(11.dp).height(10.dp).clip(SkewShape).background(if (i < (ch * 22).roundToInt()) AMBER else Color.White.copy(alpha = 0.12f))) }
            }
        }
        TurboKind.CLASSIC -> Column(Modifier.width(120.dp), horizontalAlignment = Alignment.End) {
            Text("Bejövés esélye  $pct", color = ThemeSettings.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(look.track)) {
                Box(Modifier.fillMaxWidth((ch * 2f).coerceIn(0f, 1f)).fillMaxHeight().background(ThemeSettings.accent))
            }
        }
        TurboKind.PITCH -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("esély $pct", color = look.headSoft, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { repeat(5) { i -> Box(Modifier.size(12.dp).clip(CircleShape).background(if (i < (ch * 10).roundToInt()) CHALK_YELLOW else Color.White.copy(alpha = 0.2f))) } }
        }
        TurboKind.SCORE -> Text("ESÉLY $pct", color = look.soft, fontSize = 13.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
        TurboKind.STUDIO -> Text("ESÉLY $pct", modifier = Modifier.background(AMBER).padding(horizontal = 16.dp, vertical = 6.dp), color = NIGHT, fontSize = 14.sp, fontWeight = FontWeight.Black)
    }
}

// ---------------------------------------------------------------- tippkártyák

/**
 * A tippek kártyákon: balra húzva törlés, nyomva tartva (és húzva) átrendezés.
 * [below]: a kártya alá kerülő sor (pl. jegyzet).
 */
@Composable
fun TurboLegList(
    legs: List<SlipLeg>,
    matches: List<Match>,
    onRemove: (SlipLeg) -> Unit,
    onReorder: (List<SlipLeg>) -> Unit,
    below: @Composable (SlipLeg) -> Unit = {}
) {
    val look = turboLook()
    val density = LocalDensity.current
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val heights = remember { HashMap<String, Int>() }
    val byId = remember(matches) { matches.associateBy { it.id } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        legs.forEachIndexed { index, leg ->
            key(leg.matchId) {
                val swipe = remember { Animatable(0f) }
                var width by remember { mutableIntStateOf(1) }
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val dragging = dragId == leg.matchId
                Column(
                    Modifier.zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) dragY else 0f; scaleX = if (dragging) 1.03f else 1f; scaleY = if (dragging) 1.03f else 1f }
                        .onSizeChanged { heights[leg.matchId] = it.height; width = it.width }
                ) {
                    Box(Modifier.fillMaxWidth()) {
                        // törlés háttér
                        if (swipe.value < -4f) {
                            Box(
                                Modifier.matchParentSize().clip(look.shape).background(if (look.kind == TurboKind.SCORE) Color(0xFF3A0A0A) else T_RED).padding(end = 20.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) { Text(if (look.kind == TurboKind.SCORE) "TÖRLÉS" else "🗑 Törlés", color = if (look.kind == TurboKind.SCORE) Color(0xFFFF4D4D) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black, fontFamily = look.font) }
                        }
                        Box(
                            Modifier.offset { IntOffset(swipe.value.roundToInt(), 0) }
                                .pointerInput(leg.matchId) {
                                    detectHorizontalDragGestures(
                                        onDragEnd = {
                                            scope.launch {
                                                if (swipe.value < -width * 0.35f) {
                                                    swipe.animateTo(-width.toFloat() * 1.1f, tween(180))
                                                    onRemove(leg)
                                                } else swipe.animateTo(0f, spring())
                                            }
                                        },
                                        onDragCancel = { scope.launch { swipe.animateTo(0f, spring()) } }
                                    ) { change, amount ->
                                        change.consume()
                                        scope.launch { swipe.snapTo((swipe.value + amount).coerceAtMost(0f)) }
                                    }
                                }
                                .pointerInput(leg.matchId, legs.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { dragId = leg.matchId; dragY = 0f },
                                        onDragEnd = {
                                            val h = heights[leg.matchId]?.takeIf { it > 0 } ?: 1
                                            val gap = with(density) { 10.dp.toPx() }
                                            val steps = (dragY / (h + gap)).roundToInt()
                                            val to = (index + steps).coerceIn(0, legs.size - 1)
                                            if (to != index) {
                                                val list = legs.toMutableList()
                                                val item = list.removeAt(index)
                                                list.add(to, item)
                                                onReorder(list)
                                            }
                                            dragId = null; dragY = 0f
                                        },
                                        onDragCancel = { dragId = null; dragY = 0f }
                                    ) { change, amount ->
                                        change.consume()
                                        dragY += amount.y
                                    }
                                }
                        ) { TurboLegCard(look, leg, index + 1, byId[leg.matchId]) }
                    }
                    below(leg)
                }
            }
        }
        if (legs.size >= 2) {
            Text(
                "Balra húzva törlöd · nyomva tartva átrendezed",
                modifier = Modifier.fillMaxWidth(), color = LocalAppColors.current.tertiaryText, fontSize = 11.sp, textAlign = TextAlign.Center
            )
        }
    }
}


@Composable
private fun TurboLegCard(look: TurboLook, leg: SlipLeg, no: Int, match: Match?) {
    val title = TeamNames.display(leg.homeTeam) + " – " + TeamNames.display(leg.awayTeam)
    val p = leg.blendedProb.takeIf { it in 0.01..0.99 }
    val pc = when { p == null -> look.soft; p >= 0.6 -> T_GREEN; p >= 0.5 -> Color(0xFFF59E0B); else -> T_RED }
    val live = match?.isLive == true
    val pulse = if (live) {
        val inf = rememberInfiniteTransition(label = "live")
        inf.animateFloat(0.4f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p").value
    } else 1f
    val liveText = if (live) "● ${match?.status ?: ""} ${match?.homeScore ?: 0}–${match?.awayScore ?: 0}" else null
    val leagueCol = ColorLook.league(leg.leagueName)
    if (look.kind == TurboKind.STUDIO) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().background(Color.White), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(8.dp).height(58.dp).background(leagueCol))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(title, color = NIGHT, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(leg.outcome, color = look.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    if (liveText != null) Text(liveText, color = T_RED.copy(alpha = pulse), fontSize = 11.sp, fontWeight = FontWeight.Black)
                }
                Box(Modifier.width(80.dp).height(58.dp).background(AMBER), contentAlignment = Alignment.Center) { Text(tOdd(leg.odd), color = NIGHT, fontSize = 18.sp, fontWeight = FontWeight.Black) }
            }
            Text(leg.leagueName.uppercase(), modifier = Modifier.background(NIGHT).padding(horizontal = 12.dp, vertical = 3.dp), color = AMBER, fontSize = 10.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().clip(look.shape).background(look.card).turboFrame(look),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when (look.kind) {
            TurboKind.NEW -> Box(Modifier.width(26.dp).height(90.dp).clip(SkewShape).background(leagueCol))
            TurboKind.SCORE -> Box(Modifier.padding(start = 2.dp).width(4.dp).height(60.dp).background(LIME))
            TurboKind.COLOR -> Box(Modifier.width(6.dp).height(90.dp).background(leagueCol))
            else -> {}
        }
        if (look.kind == TurboKind.CARD) Box(Modifier.padding(start = 14.dp).size(30.dp).clip(CircleShape).background(look.good), contentAlignment = Alignment.Center) { Text("$no", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black) }
        if (look.kind == TurboKind.PITCH) Text("⚽", modifier = Modifier.padding(start = 14.dp), fontSize = 18.sp)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (look.kind == TurboKind.NEW || look.kind == TurboKind.SCORE) leg.leagueName.uppercase() else leg.leagueName,
                    modifier = Modifier.weight(1f), color = if (look.kind == TurboKind.COLOR) leagueCol else look.soft, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.font
                )
                if (liveText != null) Text(liveText, color = T_RED.copy(alpha = pulse), fontSize = 11.sp, fontWeight = FontWeight.Black, fontFamily = look.font)
            }
            Text(if (look.kind == TurboKind.SCORE) title.uppercase() else title, color = look.ink, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.font)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val chipCol = when (look.kind) { TurboKind.NEW, TurboKind.PITCH -> look.acc; TurboKind.COLOR -> leagueCol; TurboKind.CARD -> look.good; else -> look.soft }
                Text(
                    leg.outcome, modifier = Modifier.weight(1f, fill = false).clip(RoundedCornerShape(50)).background(if (look.kind == TurboKind.COLOR) leagueCol.copy(alpha = 0.12f) else Color.Transparent).padding(horizontal = if (look.kind == TurboKind.COLOR) 8.dp else 0.dp, vertical = 2.dp),
                    color = chipCol, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.font
                )
                if (p != null) {
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.width(60.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(look.track)) { Box(Modifier.fillMaxWidth(p.toFloat()).fillMaxHeight().background(pc)) }
                    Text(" ${(p * 100).roundToInt()}%", color = pc, fontSize = 11.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        Text(
            tOdd(leg.odd),
            modifier = Modifier.padding(end = 14.dp).clip(look.pill).background(if (look.kind == TurboKind.COLOR) look.acc else look.acc)
                .then(if (look.kind == TurboKind.CLASSIC) Modifier.border(1.dp, LocalAppColors.current.divider, look.pill) else Modifier)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            color = look.onAcc, fontSize = 16.sp, fontWeight = FontWeight.Black, fontFamily = look.font
        )
    }
}

// ---------------------------------------------------------------- nyeremény-kártya

/** Tét és nyeremény: a tét változásával együtt gördülő számok. */
@Composable
fun TurboWinCard(stake: Int, odd: Double, chance: Double) {
    val look = turboLook()
    val shape = when (look.kind) { TurboKind.NEW -> SkewShape; TurboKind.STUDIO -> RectangleShape; else -> RoundedCornerShape(20.dp) }
    var m = Modifier.fillMaxWidth().clip(shape).background(look.win, shape)
    if (look.kind == TurboKind.CLASSIC) m = m.border(1.dp, LocalAppColors.current.divider, shape)
    if (look.kind == TurboKind.SCORE) m = m.border(1.5.dp, LIME, shape)
    if (look.kind == TurboKind.PITCH) m = m.turboFrame(look)
    val soft = when (look.kind) { TurboKind.CLASSIC -> look.soft; TurboKind.STUDIO -> NIGHT.copy(alpha = 0.75f); TurboKind.SCORE -> look.soft; else -> Color.White.copy(alpha = 0.85f) }
    Column(m.padding(horizontal = 18.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (look.kind == TurboKind.SCORE) "HA BEJÖN" else "Ha bejön", color = soft, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = look.font)
        TurboOdometer(if (stake > 0) tMoney(stake * odd) else "–", look.onWin, 32.sp, look.mono)
        if (stake > 0) {
            Text("Tiszta nyereség: " + tMoney(stake * odd - stake), color = soft, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = look.font)
            if (chance > 0) Text("Várható visszatérés: " + tMoney(stake * odd * chance) + " (${(chance * 100).roundToInt()}%)", color = soft, fontSize = 11.sp, fontFamily = look.font)
        }
    }
}

// ---------------------------------------------------------------- repülő tipp

/** A szelvényre kerülő tipp „repül” az alsó sáv felé, a koppintás helyéről. */
object TurboFly {
    internal var lastTap = Offset.Zero
    internal var lastTapAt = 0L
    internal class Flight(val id: Long, val from: Offset, val label: String)
    internal val flights = mutableStateListOf<Flight>()

    /** A gyökér-elemre téve megjegyzi az utolsó koppintás helyét (nem veszi el az eseményt). */
    fun Modifier.watchTaps(): Modifier = this.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                ev.changes.firstOrNull { it.changedToDown() }?.let { lastTap = it.position; lastTapAt = System.currentTimeMillis() }
            }
        }
    }
}

/** A repülő tippek és a mentés-animáció rétege: a képernyő legfelső szintjén. */
@Composable
fun TurboLayer() {
    if (!turboOn) return
    val kind = turboKind()
    val density = LocalDensity.current
    LaunchedEffect(DraftSignal.added) {
        if (DraftSignal.added == 0 || kind == TurboKind.COLOR || !UiLayout.visible(UiLayout.PR_FLY)) return@LaunchedEffect
        val fresh = System.currentTimeMillis() - TurboFly.lastTapAt < 2500
        TurboFly.flights.add(TurboFly.Flight(System.nanoTime(), if (fresh) TurboFly.lastTap else Offset(-1f, -1f), DraftSignal.label))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        TurboFly.flights.toList().forEach { f ->
            key(f.id) {
                val k = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    k.animateTo(1f, tween(if (kind == TurboKind.CLASSIC) 450 else 700, easing = FastOutSlowInEasing))
                    TurboFly.flights.remove(f)
                }
                val from = if (f.from.x < 0) Offset(wPx / 2f, hPx * 0.45f) else f.from
                val to = Offset(wPx * (if (kind == TurboKind.CLASSIC) 0.8f else 0.15f), hPx - with(density) { 150.dp.toPx() })
                val lift = with(density) { (if (kind == TurboKind.PITCH) 220.dp else if (kind == TurboKind.CLASSIC || kind == TurboKind.STUDIO) 0.dp else 160.dp).toPx() }
                val t = k.value
                val x = from.x + (to.x - from.x) * t
                val y = from.y + (to.y - from.y) * t - sin(t * Math.PI).toFloat() * lift
                val look = turboLook()
                Box(Modifier.offset { IntOffset((x - 30.dp.toPx()).roundToInt(), (y - 16.dp.toPx()).roundToInt()) }
                    .graphicsLayer {
                        rotationZ = when (kind) { TurboKind.NEW -> 180f * t; TurboKind.CARD -> 360f * t; else -> 0f }
                        alpha = when (kind) { TurboKind.SCORE -> if (((t * 14).toInt() % 2) == 0) 1f else 0.3f; TurboKind.CLASSIC -> 1f - 0.6f * t; else -> 1f - 0.3f * t }
                        val s = 1f - 0.3f * t; scaleX = s; scaleY = s
                    }) {
                    if (kind == TurboKind.PITCH) Text("⚽", fontSize = 28.sp)
                    else Text(
                        (if (kind == TurboKind.STUDIO) "+ " else "") + f.label,
                        modifier = Modifier.width(60.dp).clip(look.pill).background(if (kind == TurboKind.CLASSIC) ThemeSettings.accent else if (kind == TurboKind.SCORE) Color(0xFF0A0A0F) else if (kind == TurboKind.CARD) look.good else look.acc)
                            .then(if (kind == TurboKind.SCORE) Modifier.border(1.dp, LIME, look.pill) else Modifier).padding(vertical = 7.dp),
                        color = when (kind) { TurboKind.SCORE -> LIME; TurboKind.CLASSIC, TurboKind.CARD -> Color.White; else -> look.onAcc },
                        fontSize = 13.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, fontFamily = look.font
                    )
                }
            }
        }
        TurboSaveFx()
    }
}

// ---------------------------------------------------------------- mentés

/** A mentett szelvény adatai az animációhoz. */
class TurboShot(val id: Long, val lines: List<Pair<String, String>>, val stake: Int, val win: Double)

object TurboSave {
    var shot by mutableStateOf<TurboShot?>(null)
        internal set

    fun show(legs: List<SlipLeg>, stake: Int, odd: Double) {
        if (!turboOn) return
        shot = TurboShot(
            System.nanoTime(),
            legs.take(4).map { (TeamNames.display(it.homeTeam) + " – " + TeamNames.display(it.awayTeam)) to tOdd(it.odd) },
            stake, stake * odd
        )
    }
}

@Composable
private fun TurboSaveFx() {
    val shot = TurboSave.shot ?: return
    val look = turboLook()
    key(shot.id) {
        val t = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            t.animateTo(1f, tween(3200, easing = LinearEasing))
            TurboSave.shot = null
        }
        val v = t.value
        fun seg(a: Float, b: Float) = ((v - a) / (b - a)).coerceIn(0f, 1f)
        val fly = FastOutSlowInEasing.transform(seg(0.78f, 1f))
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val h = maxHeight
            if (look.kind == TurboKind.CLASSIC) {
                // Klasszikus: csak egy alsó jelzés
                val a = seg(0f, 0.12f) * (1f - seg(0.85f, 1f))
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 96.dp).fillMaxWidth()
                        .graphicsLayer { alpha = a; translationY = (1f - a) * 80f }.clip(RoundedCornerShape(8.dp)).background(Color(0xFF323232)).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("✓ Szelvény elmentve", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(tMoney(shot.win), color = Color(0xFF8AB4F8), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                return@BoxWithConstraints
            }
            // A mentett szelvény kártyája, a végén lerepül a Szelvény fülre
            val enter = when (look.kind) {
                TurboKind.COLOR -> FastOutSlowInEasing.transform(seg(0f, 0.3f))
                else -> FastOutSlowInEasing.transform(seg(0f, 0.15f))
            }
            val cardAlpha = if (look.kind == TurboKind.COLOR) 1f else enter
            Box(
                Modifier.align(Alignment.Center).padding(horizontal = 40.dp).fillMaxWidth()
                    .graphicsLayer {
                        alpha = cardAlpha * (1f - 0.6f * fly)
                        translationY = (if (look.kind == TurboKind.COLOR) -(1f - enter) * h.toPx() * 0.6f else 0f) + fly * h.toPx() * 0.42f
                        val s = 1f - 0.82f * fly; scaleX = s; scaleY = s
                        if (look.kind == TurboKind.CARD) rotationY = 180f * seg(0.3f, 0.55f).let { if (it > 0.5f) it - 1f else it }
                        cameraDistance = 12f * density
                    }
            ) {
                val back = look.kind == TurboKind.CARD && seg(0.3f, 0.55f) > 0.5f
                if (back) {
                    Column(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(22.dp)).background(look.head), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("ELMENTVE ✓", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                        Text(tMoney(shot.win) + " lehet belőle", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                } else SavedTicket(look, shot)
            }
            // stílusonkénti hatás
            when (look.kind) {
                TurboKind.COLOR -> Stamp(Modifier.align(Alignment.Center), seg(0.32f, 0.42f), 1f - fly, Color(0xFF12B76A), "ELMENTVE ✓")
                TurboKind.NEW -> {
                    val sw = seg(0.05f, 0.35f)
                    if (sw in 0.001f..0.999f) Box(Modifier.fillMaxHeight().width(160.dp).graphicsLayer { translationX = (sw * 2.4f - 0.6f) * size.width * 3f; rotationZ = 14f; alpha = 1f - seg(0.3f, 0.4f) }.background(AMBER.copy(alpha = 0.85f)))
                    val b = FastOutSlowInEasing.transform(seg(0.3f, 0.45f))
                    if (b > 0f && fly < 0.3f) Text(
                        "ELMENTVE ✓", modifier = Modifier.align(Alignment.TopCenter).padding(top = 110.dp).fillMaxWidth().padding(horizontal = 20.dp)
                            .graphicsLayer { translationX = -(1f - b) * size.width }.clip(SkewShape).background(AMBER).padding(vertical = 14.dp),
                        color = NIGHT, fontSize = 22.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center
                    )
                }
                TurboKind.PITCH -> {
                    val wh = seg(0.05f, 0.25f)
                    if (wh in 0.001f..0.999f) Text("📣", modifier = Modifier.align(Alignment.TopCenter).padding(top = 90.dp).graphicsLayer { scaleX = 1f + wh; scaleY = 1f + wh; alpha = 1f - wh }, fontSize = 40.sp)
                    val cd = seg(0.28f, 0.45f)
                    if (cd > 0f && fly < 0.25f) {
                        val sp = springish(cd)
                        Column(
                            Modifier.align(Alignment.Center).offset(x = 70.dp).graphicsLayer { translationY = (1f - sp) * h.toPx(); rotationZ = 30f * (1f - cd) + 8f }
                                .size(112.dp, 160.dp).clip(RoundedCornerShape(10.dp)).background(CHALK_YELLOW),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                        ) {
                            Text("ELMENTVE", color = PITCH_DARK, fontSize = 15.sp, fontWeight = FontWeight.Black)
                            Text("✓", color = PITCH_DARK, fontSize = 34.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
                TurboKind.SCORE -> if (fly < 0.2f) {
                    val run = seg(0.05f, 0.7f)
                    val blink = ((v * 30).toInt() % 2) == 0
                    Box(
                        Modifier.align(Alignment.TopCenter).padding(top = 90.dp, start = 16.dp, end = 16.dp).fillMaxWidth().height(90.dp)
                            .clip(RoundedCornerShape(12.dp)).background(Color(0xFF17171F)).border(2.dp, if (blink) LIME else LIME.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            "MENTVE ✓", modifier = Modifier.align(Alignment.CenterStart).graphicsLayer { translationX = size.width * 2.2f * (1f - run) - size.width * 0.9f },
                            color = LIME, fontSize = 40.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false
                        )
                    }
                }
                TurboKind.STUDIO -> if (fly < 0.2f) {
                    val br = FastOutSlowInEasing.transform(seg(0.05f, 0.22f))
                    val wr = FastOutSlowInEasing.transform(seg(0.15f, 0.32f))
                    Column(Modifier.align(Alignment.TopStart).padding(top = 90.dp)) {
                        Text("RENDKÍVÜLI", modifier = Modifier.graphicsLayer { translationX = -(1f - br) * size.width }.background(T_RED).padding(horizontal = 16.dp, vertical = 8.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black)
                        Text("Elmentve a mai szelvény", modifier = Modifier.graphicsLayer { translationX = -(1f - wr) * size.width * 1.5f }.background(Color.White).padding(horizontal = 16.dp, vertical = 10.dp), color = NIGHT, fontSize = 16.sp, fontWeight = FontWeight.Black)
                    }
                }
                else -> {}
            }
        }
    }
}

private fun springish(k: Float): Float = if (k >= 1f) 1f else (1f - Math.pow(2.0, -9.0 * k) * kotlin.math.cos(k * 9 * 1.2)).toFloat()

@Composable
private fun Stamp(modifier: Modifier, k: Float, alpha: Float, color: Color, text: String) {
    if (k <= 0f) return
    val s = 2.2f - 1.2f * FastOutSlowInEasing.transform(k)
    Text(
        text, modifier = modifier.offset(x = 50.dp, y = (-10).dp).graphicsLayer { scaleX = s; scaleY = s; rotationZ = -14f; this.alpha = k * alpha * 0.92f }
            .border(4.dp, color, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
        color = color, fontSize = 20.sp, fontWeight = FontWeight.Black
    )
}

@Composable
private fun SavedTicket(look: TurboLook, shot: TurboShot) {
    val paper = look.kind == TurboKind.COLOR
    val bg = if (paper) Color(0xFFFFFDF6) else if (look.kind == TurboKind.STUDIO) Color.White else look.card.copy(alpha = 1f)
    val ink = if (paper) Color(0xFF141B34) else look.ink
    val soft = if (paper) Color(0xFF5F6782) else look.soft
    var m = Modifier.fillMaxWidth().clip(if (paper) RectangleShape else look.shape).background(bg)
    if (look.kind == TurboKind.SCORE) m = m.border(1.5.dp, LIME, look.shape)
    if (look.kind == TurboKind.PITCH) m = m.background(PITCH_DARK)
    Column(m.padding(18.dp)) {
        if (paper) Text("TIPPSCORES", modifier = Modifier.fillMaxWidth(), color = ink, fontSize = 16.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Text("${shot.lines.size} tipp · " + tMoney(shot.stake.toDouble()), color = soft, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = look.font)
        Spacer(Modifier.height(8.dp))
        shot.lines.forEach { (t, o) ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text(t, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), fontFamily = look.font)
                Text(o, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Black, fontFamily = look.font)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row {
            Text("Ha bejön", color = soft, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), fontFamily = look.font)
            Text(tMoney(shot.win), color = if (paper) T_GREEN else if (look.kind == TurboKind.STUDIO) NIGHT else look.good, fontSize = 16.sp, fontWeight = FontWeight.Black, fontFamily = look.font)
        }
        if (paper) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().height(34.dp), horizontalArrangement = Arrangement.Center) {
                repeat(34) { i -> Box(Modifier.padding(end = 3.dp).width(((i * 7) % 3 + 1).dp).fillMaxHeight().background(ink)) }
            }
        }
    }
}
