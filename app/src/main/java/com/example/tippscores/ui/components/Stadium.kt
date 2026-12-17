package com.example.tippscores.ui.components

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.PitchEventKind
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.PitchHeat
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

private const val ROWS = 9
private val Led = Color(0xFF071A10)
private val Steel = Color(0xFF5C7F69)
private val Seat = Color(0xFF1D4A30)
private const val SHOUTS = 14

/**
 * Esti stadion a pálya körül: fent az eredményjelző, mögötte a lelátó, amely egyben a nyomásgrafikon (balra a kezdés,
 * jobbra a vége; minél több sor telik meg, annál nagyobb a nyomás), a pálya szélén LED-szalag. Gólnál az egész
 * lelátó a csapat színében villog. [fill]: a teljes magasságot kitölti (fekvő, teljes képernyős nézet).
 */
@Composable
internal fun Stadium(
    match: Match,
    watch: PitchWatch,
    frame: PitchFrame,
    fill: Boolean = false,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    val home = TeamNames.display(match.homeTeam)
    val away = TeamNames.display(match.awayTeam)
    val homeColor = Color(LivePitch.onCard(frame.homeColor, true))
    val awayColor = Color(LivePitch.onCard(frame.awayColor, true))
    val cancelled = watch.alert == LivePitch.GOAL_CANCELLED
    // Ki ünnepel éppen; visszavont gólnál senki
    val party: Boolean? = when {
        cancelled -> null
        watch.alert == "Gól!" && watch.goalSide != null -> watch.goalSide
        frame.phase == PitchPhase.GOAL -> frame.homeSide
        else -> null
    }
    val partyColor = if (party == false) awayColor else homeColor

    Box(modifier = (if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth()).background(Stage.Back).clipToBounds()) {
        Column(modifier = if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth().height(if (fill) 122.dp else 172.dp)) {
                Stand(watch, frame, homeColor, awayColor, if (party != null) partyColor else null, if (fill) 5.6.dp else 10.dp)
                Scoreboard(
                    home, away, homeColor, awayColor, frame,
                    offline = watch.failures >= 3,
                    party = if (party != null) partyColor else null,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
            LedStrip(
                text = when {
                    cancelled -> LivePitch.GOAL_CANCELLED
                    else -> PitchHeat.caption(frame, home, away)
                },
                color = when {
                    cancelled -> Color(0xFFFFD91A)
                    frame.homeSide == true -> homeColor
                    frame.homeSide == false -> awayColor
                    else -> Stage.Ink
                },
                shout = if (party != null) "GÓL!   " + (if (party) home else away).uppercase() + "   " else null,
                party = partyColor
            )
            Box(modifier = if (fill) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth()) {
                PitchBoard(
                    frame, if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(2.05f), Stage.Back
                ) {}
                val share = frame.homeShare
                if (LivePitch.isSummary(frame) && share != null) HalfTimeShare(share, Modifier.align(Alignment.Center))
                overlay()
            }
        }
        if (party != null) Confetti(partyColor, Modifier.matchParentSize())
    }
}

/** A lelátó: üres székek, a nyomás oszlopai, gólfáklyák és a reflektorok. */
@Composable
private fun Stand(watch: PitchWatch, frame: PitchFrame, home: Color, away: Color, party: Color?, row: Dp) {
    val columns = remember(watch.samples) { PitchHeat.stand(LivePitch.momentum(watch.samples), ROWS) }
    val count = maxOf(30, columns.size)
    val live = !PitchHeat.paused(frame)
    val goals = frame.events.filter { it.kind == PitchEventKind.GOAL }
    val beat = rememberInfiniteTransition(label = "stand").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(if (party != null) 320 else 900), RepeatMode.Reverse),
        label = "standBeat"
    )
    Box(modifier = Modifier.fillMaxSize()) {
        // Minden álló rész külön rétegen: a villogás csak az átlátszóságot változtatja
        Canvas(
            modifier = Modifier.fillMaxSize().graphicsLayer { }
                .semantics { contentDescription = "Lelátó: a csapatok nyomása a meccs elejétől" }
        ) {
            lights(if (party != null) 0.3f else 0.13f)
            val r = row.toPx()
            drawPath(seats(count, r) { c, i -> i >= abs(columns.getOrNull(c)?.rows ?: 0) || party != null }, Seat)
            if (party == null) {
                val last = if (live) columns.lastIndex else -1
                fun side(h: Boolean, average: Boolean) = seats(count, r) { c, i ->
                    val col = columns.getOrNull(c)
                    col != null && c != last && col.average == average && (col.rows > 0) == h && i < abs(col.rows)
                }
                drawPath(side(true, true), home.copy(alpha = 0.5f))
                drawPath(side(false, true), away.copy(alpha = 0.5f))
                drawPath(side(true, false), home)
                drawPath(side(false, false), away)
                // Gólfáklyák az oszlopok tetején
                val stack = HashMap<Int, Int>()
                goals.forEach { g ->
                    val c = ((g.minute - 1) / 3).coerceIn(0, count - 1)
                    val n = stack[c] ?: 0
                    stack[c] = n + 1
                    val x = (c + 0.5f) * (size.width / count)
                    val top = maxOf(abs(columns.getOrNull(c)?.rows ?: 0), 1)
                    val y = (size.height - r * (top + 0.4f) - n * 10.dp.toPx()).coerceAtLeast(6.dp.toPx())
                    drawCircle(Color(0xFFFFE9A8).copy(alpha = 0.35f), 8.dp.toPx(), Offset(x, y))
                    drawCircle(Color(0xFFFFE9A8), 5.dp.toPx(), Offset(x, y))
                    drawCircle(if (g.home) home else away, 2.8.dp.toPx(), Offset(x, y))
                }
            }
        }
        if (party != null) {
            Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.35f + 0.65f * beat.value }) {
                drawPath(seats(count, row.toPx()) { c, i -> (c * 7 + i * 5) % 3 != 0 }, party)
            }
            Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 1f - 0.65f * beat.value }) {
                drawPath(seats(count, row.toPx()) { c, i -> (c * 7 + i * 5) % 3 == 0 }, Color.White)
            }
        } else if (live && columns.isNotEmpty()) {
            // A mostani percek lüktetnek
            Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.5f + 0.5f * beat.value }) {
                val col = columns.last()
                drawPath(
                    seats(count, row.toPx()) { c, i -> c == columns.lastIndex && i < abs(col.rows) },
                    if (col.rows >= 0) home else away
                )
            }
        }
    }
}

/** A feltételnek megfelelő székek egy útvonalban; oszloponként három szék, középen (félidőnél) lépcső. */
private fun DrawScope.seats(count: Int, row: Float, want: (Int, Int) -> Boolean): Path = Path().apply {
    val column = size.width / count
    val seat = column / 3f
    val aisle = 1.5.dp.toPx()
    for (c in 0 until count) for (i in 0 until ROWS) if (want(c, i)) {
        val bottom = size.height - 3.dp.toPx() - i * row
        for (k in 0 until 3) {
            val x = c * column + k * seat + (if (c == 14 && k == 2) -aisle / 2 else if (c == 15 && k == 0) aisle / 2 else 0f)
            addRect(Rect(x + seat * 0.14f, bottom - row * 0.64f, x + seat * 0.86f, bottom))
        }
    }
}

private fun DrawScope.lights(strength: Float) {
    val w = size.width
    val h = size.height
    val x = 20.dp.toPx()
    val y = 18.dp.toPx()
    for (left in listOf(true, false)) {
        fun fx(v: Float) = if (left) v else w - v
        val cone = Path().apply {
            moveTo(fx(x), y)
            lineTo(fx(0f), h)
            lineTo(fx(w * 0.6f), h)
            close()
        }
        drawPath(cone, Color(0xFFF3FFE0).copy(alpha = strength))
        drawLine(Steel, Offset(fx(x), y), Offset(fx(x), h), 2.5.dp.toPx())
        for (i in 0 until 3) for (j in 0 until 2) {
            val lamp = fx(x + (i - 1) * 9.dp.toPx())
            drawRect(
                Color(0xFFFFFDEB),
                Offset(lamp - 3.5.dp.toPx(), 8.dp.toPx() + j * 8.dp.toPx()), Size(7.dp.toPx(), 6.dp.toPx())
            )
        }
    }
}

@Composable
private fun Scoreboard(
    home: String, away: String, homeColor: Color, awayColor: Color, frame: PitchFrame,
    offline: Boolean, party: Color?, modifier: Modifier
) {
    val back by animateColorAsState(party ?: Led, tween(300), label = "boardBack")
    val ink = if (party != null && party.luminance() > 0.4f) Color(0xFF0A1838) else Color.White
    Row(
        modifier = modifier.padding(top = 6.dp).fillMaxWidth(0.74f).widthInBoard().height(62.dp)
            .clip(RoundedCornerShape(8.dp)).background(back).border(1.5.dp, Steel, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BoardTeam(home, if (party == null) homeColor else ink, ink, Modifier.weight(1f))
        Column(modifier = Modifier.padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${frame.homeGoals} : ${frame.awayGoals}",
                color = ink, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
            )
            Text(
                when {
                    offline -> "Nincs kapcsolat"
                    LivePitch.isSummary(frame) -> frame.title
                    else -> clockText(frame)
                },
                color = if (party != null) ink else Color(0xFFFFCF94),
                fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
            )
        }
        BoardTeam(away, if (party == null) awayColor else ink, ink, Modifier.weight(1f))
    }
}

private fun Modifier.widthInBoard(): Modifier = widthIn(max = 340.dp)

@Composable
private fun BoardTeam(name: String, color: Color, ink: Color, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            name, color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.padding(top = 3.dp).width(28.dp).height(3.dp).clip(CircleShape).background(color))
    }
}

/** LED-szalag a pálya szélén: a mostani helyzet; gólnál futó felirat. */
@Composable
private fun LedStrip(text: String, color: Color, shout: String?, party: Color) {
    Box(
        modifier = Modifier.fillMaxWidth().height(28.dp).background(if (shout != null) party else Led).clipToBounds(),
        contentAlignment = if (shout != null) Alignment.CenterStart else Alignment.Center
    ) {
        if (shout != null) {
            var width by remember { mutableStateOf(0) }
            val run = rememberInfiniteTransition(label = "led").animateFloat(
                initialValue = 0f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
                label = "ledRun"
            )
            Text(
                shout.repeat(SHOUTS),
                modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true)
                    .onSizeChanged { width = it.width }
                    .graphicsLayer { translationX = -run.value * width / SHOUTS },
                color = if (party.luminance() > 0.4f) Color(0xFF0A1838) else Color.White,
                fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false
            )
        } else {
            Text(
                text,
                modifier = Modifier.padding(horizontal = 12.dp),
                color = color, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A csapat színén olvasható betűszín. */
internal fun onTeam(team: Color): Color = if (team.luminance() > 0.45f) Color(0xFF0A1838) else Color.White

@Composable
internal fun HalfTimeShare(share: Float, modifier: Modifier) {
    val percent = Math.round(share * 100f)
    Row(modifier = modifier.fillMaxWidth().padding(horizontal = 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Pill("$percent%", Modifier, 20)
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Pill("Veszélyes támadások", Modifier, 11)
        }
        Pill("${100 - percent}%", Modifier, 20)
    }
}

@Composable
private fun Confetti(team: Color, modifier: Modifier) {
    val fall = rememberInfiniteTransition(label = "confetti").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
        label = "confettiFall"
    )
    Canvas(modifier = modifier) {
        for (i in 0 until 46) {
            val seed = abs(sin(i * 12.99) * 43758.5)
            val start = (seed - floor(seed)).toFloat()
            val t = (fall.value + start) % 1f
            val x = ((i * 0.1377f) % 1f) * size.width + sin(t * 9f + i) * 12.dp.toPx()
            val p = Offset(x, t * size.height)
            rotate(t * 720f + i * 40f, p) {
                drawRect(
                    (when (i % 3) { 0 -> Color.White; 1 -> team; else -> Color(0xFFFFD94A) }).copy(alpha = 1f - 0.7f * t),
                    p, Size(5.dp.toPx(), 9.dp.toPx())
                )
            }
        }
    }
}

/** "Teljes képernyő" gomb a pálya sarkába. */
@Composable
internal fun FullScreenButton(modifier: Modifier, onClick: () -> Unit) {
    Canvas(
        modifier = modifier.size(44.dp).clickable(onClick = onClick).padding(13.dp)
            .semantics { contentDescription = "Teljes képernyő" }
    ) {
        val w = size.width
        val a = w * 0.36f
        val s = 2.dp.toPx()
        for (x in listOf(0f, w)) for (y in listOf(0f, w)) {
            drawLine(Color.White, Offset(x, y), Offset(if (x == 0f) a else w - a, y), s)
            drawLine(Color.White, Offset(x, y), Offset(x, if (y == 0f) a else w - a), s)
        }
    }
}

// ================================================================
// TELJES KÉPERNYŐ
// ================================================================

/** A fekvő, teljes képernyős stadion kérése: a telefon elfordítására vagy a gombra nyílik meg. */
object FullStadium {
    class Item(val match: Match, val watch: PitchWatch, val forced: Boolean)

    var item: Item? by mutableStateOf(null)
        private set

    /** Melyik képernyő van legfelül; a letakart pálya elfordításkor nem nyithatja meg. */
    var screen: String = ""

    fun show(match: Match, watch: PitchWatch, forced: Boolean, owner: String) {
        if (screen == owner && item == null) item = Item(match, watch, forced)
    }

    fun close() {
        item = null
    }
}

/** Minden más fölött jelenik meg, ezért a MainActivity rajzolja ki. */
@Composable
fun FullStadiumScreen(activity: Activity) {
    val item = FullStadium.item
    if (item != null) {
        val view = LocalView.current
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        BackHandler { FullStadium.close() }
        DisposableEffect(item) {
            val bars = WindowCompat.getInsetsController(activity.window, view)
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
            view.keepScreenOn = true
            if (item.forced) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose {
                bars.show(WindowInsetsCompat.Type.systemBars())
                view.keepScreenOn = false
                if (item.forced) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        // Visszafordításkor magától bezárul
        var turned by remember(item) { mutableStateOf(false) }
        LaunchedEffect(item, landscape) {
            if (landscape) turned = true else if (turned) FullStadium.close()
        }
        // Ha az alatta lévő lap közben leáll a frissítéssel, innen megy tovább
        LaunchedEffect(item) { item.watch.resume(activity) }

        val frame = item.watch.result?.frame
        Surface(modifier = Modifier.fillMaxSize().clickable(enabled = false) { }, color = Stage.Back) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (frame != null) {
                    LiveScene(item.match, item.watch, frame, fill = true)
                    val record = LivePitch.merge(frame.record, LiveCountsCache.get(item.match.id))
                    val tracks = LivePitch.tracks(item.watch.slips, item.match.id, frame.homeGoals, frame.awayGoals, record)
                    val brief = LivePitch.brief(tracks)
                    if (PitchStyle.broadcast) {
                        SidePanel(
                            item.watch, frame, TeamNames.display(item.match.homeTeam), TeamNames.display(item.match.awayTeam),
                            item.match.id, Modifier.align(Alignment.TopEnd).padding(top = 36.dp, end = 10.dp)
                        )
                    } else if (brief != null) {
                        val open = tracks.firstOrNull { it.state == brief.state && it.status == brief.status }
                        val range = open?.let { PitchHeat.forecast(it, if (frame.finished) null else frame.minute) }?.range
                        Text(
                            brief.label + ": " + brief.status + (if (range != null) ", várható $range" else ""),
                            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                                .clip(RoundedCornerShape(9.dp)).background(Stage.Ink)
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                            color = Color(0xFF0F2417), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1
                        )
                    }
                }
                Text(
                    "✕",
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(44.dp).clip(CircleShape)
                        .background(Color(0xCC071A10)).clickable { FullStadium.close() }.padding(top = 10.dp)
                        .semantics { contentDescription = "Bezárás" },
                    color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                )
            }
        }
    }
}
