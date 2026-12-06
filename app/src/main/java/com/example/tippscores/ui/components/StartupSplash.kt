package com.example.tippscores.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Indító animáció (~12 mp). Koppintásra vagy a Vissza gombbal átugorható.
 *
 * Stabilitás: egyetlen Animatable fut, az értékét KIZÁRÓLAG a rajzolási fázisban
 * olvassuk (Canvas / graphicsLayer lambda) – így az animáció alatt nincs recomposition,
 * és a mögötte betöltődő főképernyőt nem lassítja.
 */
private const val SPLASH_MS = 12_000

private val NAVY = Color(0xFF0B1F4D)
private val TEAL = Color(0xFF0B4F6C)
private val GREEN = Color(0xFF0F8A5F)
private val LIME = Color(0xFFA3E635)
private val GOLD = Color(0xFFFACC15)
private val INK = Color(0xFF0B1B3A)
private val RIM = Color(0xFFCBD5E1)

private fun seg(p: Float, from: Float, to: Float): Float =
    ((p - from) / (to - from)).coerceIn(0f, 1f)

private fun easeOut(t: Float): Float {
    val u = 1f - t
    return 1f - u * u * u
}

private fun bounceOut(t: Float): Float {
    val n = 7.5625f
    val d = 2.75f
    return when {
        t < 1f / d -> n * t * t
        t < 2f / d -> { val x = t - 1.5f / d; n * x * x + 0.75f }
        t < 2.5f / d -> { val x = t - 2.25f / d; n * x * x + 0.9375f }
        else -> { val x = t - 2.625f / d; n * x * x + 0.984375f }
    }
}

// Részecskék: (x 0..108, kezdő y, sebesség, méret, szín-index)
private val PARTICLES: List<FloatArray> = List(18) { i ->
    floatArrayOf(
        (i * 37 % 108).toFloat(),
        (i * 53 % 120).toFloat(),
        0.35f + (i % 5) * 0.12f,
        0.6f + (i % 3) * 0.5f,
        (i % 2).toFloat()
    )
}

@Composable
fun StartupSplash(
    modifier: Modifier = Modifier,
    onFinished: () -> Unit
) {
    val progress = remember { Animatable(0f) }
    val skipFade = remember { Animatable(0f) }
    var skipped by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val measurer = rememberTextMeasurer()

    fun finishOnce() {
        if (!finished) {
            finished = true
            onFinished()
        }
    }

    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(SPLASH_MS, easing = LinearEasing))
        finishOnce()
    }
    LaunchedEffect(skipped) {
        if (skipped) {
            skipFade.animateTo(1f, tween(260, easing = LinearEasing))
            finishOnce()
        }
    }

    BackHandler(enabled = !finished) { skipped = true }

    val titleStyle = remember {
        TextStyle(fontSize = 38.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
    }
    val tagStyle = remember {
        TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
    }
    val hintStyle = remember { TextStyle(fontSize = 12.sp) }

    val titleLayout = remember(measurer) { measurer.measure("TippScores", titleStyle) }
    val tagLayout = remember(measurer) { measurer.measure("Tippelj okosabban. Nyerj okosabban.", tagStyle) }
    val hintLayout = remember(measurer) { measurer.measure("Koppints a kihagyáshoz", hintStyle) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = progress.value
                val natural = 1f - seg(p, 0.95f, 1f)
                alpha = natural * (1f - skipFade.value)
            }
            .pointerInput(Unit) {
                detectTapGestures { if (!skipped) skipped = true }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = progress.value
            val w = size.width
            val h = size.height

            // ---------- háttér ----------
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(NAVY, TEAL, GREEN),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )

            // Világ-koordináta: 108 egységes négyzet, középen, a magasság felső részén
            val s = min(w, h * 0.62f) / 108f * 0.92f
            val ox = (w - 108f * s) / 2f
            val oy = h * 0.5f - 108f * s * 0.62f

            // ---------- pálya-vonalak (rajzolódnak) ----------
            val lines = easeOut(seg(p, 0.00f, 0.16f))
            val lineColor = Color.White.copy(alpha = 0.14f * lines)
            val cx = w / 2f
            val cy = oy + 54f * s
            drawLine(lineColor, Offset(0f, cy), Offset(w * lines, cy), strokeWidth = 2f * s)
            drawCircle(lineColor, radius = 30f * s * lines, center = Offset(cx, cy), style = Stroke(2f * s))
            drawCircle(lineColor, radius = 1.6f * s, center = Offset(cx, cy))

            // ---------- részecskék ----------
            val pt = seg(p, 0.05f, 0.95f)
            for (a in PARTICLES) {
                val y = ((a[1] - pt * 130f * a[2]) % 120f + 120f) % 120f
                val tw = 0.5f + 0.5f * sin((pt * 14f + a[0]) % 6.283f)
                val col = if (a[4] > 0.5f) GOLD else LIME
                drawCircle(
                    col.copy(alpha = 0.55f * tw * seg(p, 0.05f, 0.2f)),
                    radius = a[3] * s,
                    center = Offset(ox + a[0] * s, oy + (y - 6f) * s)
                )
            }

            translate(left = ox, top = oy) {
                scale(s, s, pivot = Offset.Zero) {

                    // ---------- labda: pattan + forog ----------
                    val bt = seg(p, 0.08f, 0.36f)
                    if (bt > 0f) {
                        val drop = (1f - bounceOut(bt)) * -52f
                        val spin = 540f * (1f - easeOut(bt)) + p * 40f
                        val bc = Offset(47f, 62f + drop)
                        val pop = 0.6f + 0.4f * easeOut(seg(p, 0.08f, 0.16f))

                        // árnyék a „talajon"
                        drawOval(
                            Color.Black.copy(alpha = 0.22f * bt),
                            topLeft = Offset(47f - 15f * pop * (0.6f + 0.4f * bt), 83f),
                            size = androidx.compose.ui.geometry.Size(30f * pop * (0.6f + 0.4f * bt), 4.5f)
                        )

                        scale(pop, pop, pivot = bc) {
                            rotate(spin, pivot = bc) {
                                drawCircle(Color.White, radius = 19f, center = bc)
                                val ball = Path().apply {
                                    addOval(
                                        androidx.compose.ui.geometry.Rect(
                                            bc.x - 19f, bc.y - 19f, bc.x + 19f, bc.y + 19f
                                        )
                                    )
                                }
                                clipPath(ball) {
                                    for (k in 0 until 5) {
                                        val ang = (-90.0 + k * 72.0 + 36.0) * PI / 180.0
                                        drawCircle(
                                            INK,
                                            radius = 6.2f,
                                            center = Offset(
                                                bc.x + (21.5f * cos(ang)).toFloat(),
                                                bc.y + (21.5f * sin(ang)).toFloat()
                                            )
                                        )
                                    }
                                }
                                val pent = Path()
                                for (k in 0 until 5) {
                                    val ang = (-90.0 + k * 72.0) * PI / 180.0
                                    val x = bc.x + (6.8 * cos(ang)).toFloat()
                                    val y = bc.y + (6.8 * sin(ang)).toFloat()
                                    if (k == 0) pent.moveTo(x, y) else pent.lineTo(x, y)
                                    val ax = bc.x + (15.5 * cos(ang)).toFloat()
                                    val ay = bc.y + (15.5 * sin(ang)).toFloat()
                                    drawLine(INK, Offset(x, y), Offset(ax, ay), strokeWidth = 1.4f, cap = StrokeCap.Round)
                                }
                                pent.close()
                                drawPath(pent, INK, style = Fill)
                                drawCircle(RIM, radius = 19f, center = bc, style = Stroke(1f))
                            }
                        }
                    }

                    // ---------- nyíl: kirajzolódik ----------
                    val at = easeOut(seg(p, 0.34f, 0.56f))
                    if (at > 0f) {
                        val sx = 52f
                        val sy = 47f
                        val ex = 72f
                        val ey = 31f
                        drawLine(
                            LIME,
                            Offset(sx, sy),
                            Offset(sx + (ex - sx) * at, sy + (ey - sy) * at),
                            strokeWidth = 5.5f,
                            cap = StrokeCap.Round
                        )
                        val ht = easeOut(seg(p, 0.50f, 0.60f))
                        if (ht > 0f) {
                            scale(ht, ht, pivot = Offset(72f, 31f)) {
                                val head = Path().apply {
                                    moveTo(80f, 26f)
                                    lineTo(66f, 27.5f)
                                    lineTo(75.5f, 38.5f)
                                    close()
                                }
                                drawPath(head, LIME, style = Fill)
                                drawPath(
                                    head, LIME,
                                    style = Stroke(2f, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }

                    // ---------- csillogás ----------
                    val st = seg(p, 0.52f, 0.66f)
                    if (st > 0f) {
                        val pulse = 1f + 0.12f * sin(p * 38f)
                        val k = easeOut(st) * pulse
                        scale(k, k, pivot = Offset(30f, 40f)) {
                            rotate(p * 60f, pivot = Offset(30f, 40f)) {
                                val spark = Path().apply {
                                    moveTo(30f, 32f); lineTo(32f, 38f); lineTo(38f, 40f)
                                    lineTo(32f, 42f); lineTo(30f, 48f); lineTo(28f, 42f)
                                    lineTo(22f, 40f); lineTo(28f, 38f); close()
                                }
                                drawPath(spark, GOLD, style = Fill)
                            }
                        }
                    }
                }
            }

            // ---------- cím (betűnként előúszik) + szlogen ----------
            val tt = easeOut(seg(p, 0.60f, 0.76f))
            if (tt > 0f) {
                val tw = titleLayout.size.width.toFloat()
                val th = titleLayout.size.height.toFloat()
                val ty = oy + 108f * s * 0.92f + (1f - tt) * 24f
                drawText(
                    titleLayout,
                    color = Color.White.copy(alpha = tt),
                    topLeft = Offset((w - tw) / 2f, ty)
                )
                val gt = easeOut(seg(p, 0.72f, 0.86f))
                if (gt > 0f) {
                    drawText(
                        tagLayout,
                        color = LIME.copy(alpha = gt),
                        topLeft = Offset((w - tagLayout.size.width) / 2f, ty + th + 6f)
                    )
                }
            }

            // ---------- átugrás tipp ----------
            val hint = seg(p, 0.08f, 0.16f) * (1f - seg(p, 0.90f, 0.95f))
            if (hint > 0f) {
                drawText(
                    hintLayout,
                    color = Color.White.copy(alpha = 0.55f * hint),
                    topLeft = Offset((w - hintLayout.size.width) / 2f, h - hintLayout.size.height - 36f)
                )
            }
        }
    }
}
