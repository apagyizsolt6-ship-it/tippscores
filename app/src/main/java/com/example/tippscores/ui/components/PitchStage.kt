package com.example.tippscores.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.PitchHeat
import com.example.tippscores.ui.theme.DarkAppColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Az "esti stadion" színei: a pálya körül mindig ez a sötétzöld, az app színétől függetlenül. */
internal object Stage {
    val Back = Color(0xFF0C2C1A)
    val Hero = Color(0xFF113C23)
    val Row = Color(0xFF17472B)
    val RowQuiet = Color(0xFF0F341F)
    val Ink = Color(0xFFF4FAF5)
    val Soft = Color(0xFFB9D3C1)
    val Amber = Color(0xFFFFB35C)
    val Flame = Color(0xFFFF8A2B)
    val Line = Color(0xFF3B6A4D)

    /** Az élő pályák képernyője ezzel a színkészlettel rajzolja a meglévő elemeket is. */
    val colors = DarkAppColors.copy(
        screenBackground = Back, cardBackground = Hero, primaryText = Ink, secondaryText = Soft,
        tertiaryText = Soft, divider = Line, chipBackground = Row, statusChipBackground = Row, topBar = Back
    )
}

/** Forróságmérő: öt emelkedő oszlop. */
@Composable
internal fun HeatBars(level: Int, width: Dp, height: Dp, empty: Color = Stage.Line) {
    Canvas(
        modifier = Modifier.width(width).height(height)
            .semantics { contentDescription = "Forróság: $level az 5-ből" }
    ) {
        val w = size.width / 5.8f
        for (i in 0 until 5) {
            val h = size.height * (0.32f + 0.17f * i)
            drawRect(
                if (i < level) Stage.Flame else empty,
                Offset(i * w * 1.2f, size.height - h), Size(w, h)
            )
        }
    }
}

/**
 * Térhatású élő pálya. A gyep mindig zöld: a csapatszín csak a labda csóvája, veszélynél pedig a megtámadott
 * tizenhatos. Ha a labda helye most nem ismert, nyilak mutatják, merre és meddig jutott a támadás.
 */
@Composable
internal fun PitchBoard(
    frame: PitchFrame,
    modifier: Modifier = Modifier.fillMaxWidth().aspectRatio(2.05f),
    back: Color = Stage.Hero,
    overlay: @Composable BoxScope.() -> Unit
) {
    val paints = LivePitch.paints(frame)
    // Cserénél, lapnál az utolsó játékhelyzet iránya és színe marad meg, amíg elhalványul
    var lastPlay by remember { mutableStateOf(frame) }
    SideEffect { if (paints) lastPlay = frame }
    val play = if (paints) frame else lastPlay
    val homeSide = play.homeSide

    val team by animateColorAsState(
        when (homeSide) {
            true -> Color(frame.homeColor)
            false -> Color(frame.awayColor)
            null -> Color.White
        },
        tween(400), label = "pitchTeam"
    )
    val danger by animateFloatAsState(PitchHeat.danger(frame), tween(600), label = "pitchDanger")

    val bx = frame.ballX
    val by = frame.ballY
    val hasBall = bx != null && by != null
    // A labda előző két állomása a csóvához
    var tail by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    var from by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    var to by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    var known by remember { mutableStateOf(false) }
    val go = remember { Animatable(1f) }
    LaunchedEffect(bx, by) {
        if (bx != null && by != null) {
            val next = Offset(bx, by)
            if (!known) {
                tail = next
                from = next
                to = next
                known = true
            } else if (next != to) {
                val now = lerp(from, to, go.value)
                tail = from
                from = now
                to = next
                go.snapTo(0f)
                go.animateTo(1f, tween(1100))
            }
        } else {
            known = false
        }
    }
    // Gól: hullámok indulnak a kaputól
    val scored = frame.phase == PitchPhase.GOAL
    val burst = remember { Animatable(0f) }
    LaunchedEffect(scored) {
        burst.snapTo(0f)
        if (scored) burst.animateTo(1f, tween(2400))
    }
    val ballAlpha by animateFloatAsState(if (hasBall && known) 1f else 0f, tween(300), label = "ballAlpha")
    val arrows by animateFloatAsState(if (paints && !hasBall && !scored) 1f else 0f, tween(400), label = "pitchArrows")
    val advance by animateFloatAsState(LivePitch.advance(play), tween(1100), label = "pitchAdvance")
    val pulse = rememberInfiniteTransition(label = "pitchPulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Restart),
        label = "pitchPulse"
    )
    val share = if (LivePitch.isSummary(frame)) frame.homeShare else null

    Box(modifier = modifier.clipToBounds().background(back)) {
        // Az álló pálya külön rétegen: a labda mozgása nem rajzoltatja újra
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { }) { drawField() }
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (danger > 0.01f && homeSide != null) {
                val x = if (homeSide) 0.843f else 0f
                drawPath(quad(x, x + 0.157f, 0.2f, 0.8f), team.copy(alpha = danger.coerceIn(0f, 1f)))
                drawLines()
            }

            if (share != null) {
                // Szünetben: a veszélyes támadások megoszlása egy sávban
                val cut = share.coerceIn(0.03f, 0.97f)
                drawPath(quad(0f, cut, 0.83f, 0.93f), Color(frame.homeColor))
                drawPath(quad(cut, 1f, 0.83f, 0.93f), Color(frame.awayColor))
            }

            if (burst.value > 0f && burst.value < 1f && homeSide != null) {
                val c = at(if (homeSide) 1f else 0f, 0.5f)
                for (i in 0 until 4) {
                    val t = burst.value * 1.6f - i * 0.2f
                    if (t > 0f && t < 1f) {
                        val rx = size.width * 0.6f * t
                        val ry = rx * 0.42f
                        drawOval(
                            (if (i % 2 == 0) Color.White else team).copy(alpha = 1f - t),
                            Offset(c.x - rx, c.y - ry), Size(2 * rx, 2 * ry), style = Stroke(5.dp.toPx())
                        )
                    }
                }
            }

            if (arrows > 0.01f && homeSide != null) {
                val dir = if (homeSide) 1f else -1f
                val tip = if (homeSide) advance else 1f - advance
                for (i in 0 until 3) {
                    // A nyilak egymás után villannak fel a támadás irányába
                    val lit = 0.45f + 0.55f * (1f - ((pulse.value * 3f - (2 - i) + 3f) % 3f) / 3f)
                    // A nyilak alakja nem torzul a pályával, és a kapu mögé sem lógnak
                    val nose = at(tip.coerceIn(0.2f, 0.8f), 0.5f)
                    val x = nose.x - dir * i * 15.dp.toPx()
                    val arrow = Path().apply {
                        moveTo(x - dir * 12.dp.toPx(), nose.y - 17.dp.toPx())
                        lineTo(x, nose.y)
                        lineTo(x - dir * 12.dp.toPx(), nose.y + 17.dp.toPx())
                    }
                    // Világos szegély, hogy minden mezszín elváljon a gyeptől
                    drawPath(arrow, Color.White.copy(alpha = arrows * lit * 0.8f), style = Stroke(8.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(arrow, team.copy(alpha = arrows * lit), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
                }
            }

            if (ballAlpha > 0.01f) {
                val p = go.value
                val b = lerp(from, to, p)
                val spot = at(b.x, b.y)
                val s = PitchHeat.project(b.x, b.y).third
                drawLine(team.copy(alpha = 0.4f * ballAlpha), at(tail.x, tail.y), at(from.x, from.y), 4.dp.toPx(), StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.6f * ballAlpha), at(from.x, from.y), spot, 8.5.dp.toPx(), StrokeCap.Round)
                drawLine(team.copy(alpha = ballAlpha), at(from.x, from.y), spot, 6.dp.toPx(), StrokeCap.Round)
                // Hosszabb útnál a labda felemelkedik, az árnyéka a földön marad
                val way = (to - from).getDistance()
                val lift = sin(PI * p).toFloat() * minOf(18f, way * 45f)
                val r = 7f * s
                drawOval(
                    Color.Black.copy(alpha = 0.4f * ballAlpha),
                    Offset(spot.x - r.dp.toPx(), spot.y - 3.dp.toPx()), Size(2 * r.dp.toPx(), 6.dp.toPx())
                )
                val c = Offset(spot.x, spot.y - (lift + 5f).dp.toPx())
                drawCircle(Color(0xFF0A1F12).copy(alpha = ballAlpha), (r + 1.5f).dp.toPx(), c)
                drawCircle(Color.White.copy(alpha = ballAlpha), r.dp.toPx(), c)
            }
        }
        overlay()
    }
}

private fun lerp(a: Offset, b: Offset, t: Float) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

private fun Path.moveTo(p: Offset) = moveTo(p.x, p.y)
private fun Path.lineTo(p: Offset) = lineTo(p.x, p.y)

private fun DrawScope.at(x: Float, y: Float): Offset {
    val p = PitchHeat.project(x, y)
    return Offset(p.first * size.width, p.second * size.height)
}

private fun DrawScope.quad(x0: Float, x1: Float, y0: Float, y1: Float): Path = Path().apply {
    moveTo(at(x0, y0))
    lineTo(at(x1, y0))
    lineTo(at(x1, y1))
    lineTo(at(x0, y1))
    close()
}

private fun DrawScope.drawField() {
    drawPath(quad(0f, 1f, 0f, 1f), Color(0xFF2F9155))
    for (i in 0 until 10 step 2) drawPath(quad(i / 10f, (i + 1) / 10f, 0f, 1f), Color(0xFF38A062))
    drawLines()
    for (x in listOf(0f, 1f)) {
        val a = at(x, 0.43f)
        val b = at(x, 0.57f)
        val post = 16.dp.toPx() * PitchHeat.project(x, 0.5f).third
        val goal = Path().apply {
            moveTo(a)
            lineTo(a.x, a.y - post)
            lineTo(b.x, b.y - post)
            lineTo(b)
        }
        drawPath(goal, Color.White, style = Stroke(2.4.dp.toPx()))
    }
}

private fun DrawScope.drawLines() {
    val line = Color.White.copy(alpha = 0.8f)
    val s = Stroke(1.4.dp.toPx())
    drawPath(quad(0f, 1f, 0f, 1f), line, style = s)
    drawLine(line, at(0.5f, 0f), at(0.5f, 1f), s.width)
    val circle = Path().apply {
        for (i in 0 until 40) {
            val q = 2 * PI * i / 40
            val p = at(0.5f + 0.087f * cos(q).toFloat(), 0.5f + 0.135f * sin(q).toFloat())
            if (i == 0) moveTo(p) else lineTo(p)
        }
        close()
    }
    drawPath(circle, line, style = s)
    drawPath(quad(0f, 0.157f, 0.2f, 0.8f), line, style = s)
    drawPath(quad(0.843f, 1f, 0.2f, 0.8f), line, style = s)
    drawPath(quad(0f, 0.052f, 0.365f, 0.635f), line, style = s)
    drawPath(quad(0.948f, 1f, 0.365f, 0.635f), line, style = s)
}

/** A pálya és alatta a helyzet: melyik csapat mit csinál éppen. [note]: ha van, ez látszik a helyzet helyett. */
@Composable
internal fun PitchStage(
    frame: PitchFrame,
    home: String,
    away: String,
    note: String? = null,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    Column(
        modifier = Modifier.fillMaxWidth().background(Stage.Hero).padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PitchBoard(frame, overlay = overlay)
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .clip(CircleShape)
                .background(if (note != null) Color(0xFFFFD91A) else Stage.Ink)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val side = frame.homeSide
            if (side != null) {
                Spacer(
                    Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF0F2417)).padding(1.dp)
                        .clip(CircleShape).background(Color(if (side) frame.homeColor else frame.awayColor))
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                note ?: PitchHeat.caption(frame, home, away),
                color = Color(0xFF0F2417),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Keskeny sáv a lista soraihoz: hol jár a labda (vagy labda nélkül: meddig jutott a támadás). */
@Composable
internal fun PitchLane(frame: PitchFrame) {
    val side = frame.homeSide
    val paints = LivePitch.paints(frame)
    val ball = frame.ballX
    val reach = LivePitch.advance(frame)
    val x by animateFloatAsState(
        when {
            ball != null -> ball
            !paints || side == null -> 0.5f
            side -> reach
            else -> 1f - reach
        },
        tween(1100), label = "laneX"
    )
    val color by animateColorAsState(
        when (side) {
            true -> Color(LivePitch.onCard(frame.homeColor, true))
            false -> Color(LivePitch.onCard(frame.awayColor, true))
            null -> Stage.Soft
        },
        tween(400), label = "laneTeam"
    )
    Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
        val y = size.height / 2f
        val r = 5.5.dp.toPx()
        val px = r + x * (size.width - 2 * r)
        drawLine(Color(0xFF4A7A5C), Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
        for (m in listOf(1.dp.toPx(), size.width / 2f, size.width - 1.dp.toPx())) {
            drawLine(Color(0xFF86AE94), Offset(m, 2.dp.toPx()), Offset(m, size.height - 2.dp.toPx()), 2.dp.toPx())
        }
        if (paints && side != null) {
            val dir = if (side) 1f else -1f
            val start = (px - dir * 54.dp.toPx()).coerceIn(r, size.width - r)
            drawLine(color, Offset(start, y), Offset(px, y), 5.dp.toPx(), StrokeCap.Round)
            if (ball == null) {
                val arrow = Path().apply {
                    moveTo(px - dir * 5.dp.toPx(), y - 6.dp.toPx())
                    lineTo(px + dir * 5.dp.toPx(), y)
                    lineTo(px - dir * 5.dp.toPx(), y + 6.dp.toPx())
                    close()
                }
                drawPath(arrow, color)
            }
        }
        if (ball != null) drawCircle(Color.White, r, Offset(px, y))
    }
}
