package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.PressureSample
import com.example.tippscores.data.local.PressureStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.PitchEvent
import com.example.tippscores.data.model.PitchEventKind
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import com.example.tippscores.data.model.PitchResult
import com.example.tippscores.data.model.PitchStat
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.notifications.AppForeground
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val POLL_MS = 5_000L
private const val MAX_TRACKS = 8

/** Ennyi ideig emeli ki a több meccses képernyő a gólt, szögletet. */
private const val ALERT_MS = 12_000L
private const val MAX_EVENTS = 4
private const val MAX_GOALS = 8

/** Ennyi ideig megy tovább magától az óra, ha nem jön új adat. */
private const val MAX_TICK_S = 90
private val BallRing = Color(0xFFFFE14D)

/**
 * "Pálya" fül: az élő meccs egy kompakt kártyán. Felül a pálya (a támadó csapat színe mutatja, meddig jutottak,
 * a labda csak akkor látszik, ha a StatPal friss helyet ad), alatta egy sor statisztika, a nyitott szelvények
 * erre a meccsre szóló tippjei, a nyomásgrafikon és az utolsó események. Szünetben az első félidő összképe látszik. Amíg a fül látható és az app előtérben van, 5 mp-enként frissül.
 */
@Composable
fun LivePitchCard(match: Match, fetch: suspend (Match) -> PitchResult) {
    val context = LocalContext.current
    val watch = remember(match.id) { PitchWatch(match) }
    LaunchedEffect(watch) { watch.run(context, fetch) }
    LivePitchCard(match, watch)
}

/** Egy meccs élő pályájának figyelője: lekérdezés, szelvények, nyomásminták. Egy vagy több meccs képernyője is használja. */
class PitchWatch(private val match: Match) {
    var result by mutableStateOf<PitchResult?>(null)
        private set
    var slips by mutableStateOf<List<Slip>>(emptyList())
        private set
    var rhythm by mutableStateOf<Int?>(null)
        private set
    var failures by mutableStateOf(0)
        private set
    var samples by mutableStateOf<List<PressureSample>>(emptyList())
        private set

    /** "Gól!" vagy "Szöglet", amíg friss; a több meccses képernyő ezzel hívja fel a figyelmet. */
    var alert by mutableStateOf<String?>(null)
        private set
    private var alertUntil = 0L
    private var lastGoals = -1
    private var lastCorners = -1

    // A main_id két meccsnél is lehet azonos, ezért a hazai csapat neve is a kulcs része
    private val pressureKey = "pitch:${match.id}:${match.homeTeam}"

    suspend fun run(context: Context, fetch: suspend (Match) -> PitchResult, startDelayMs: Long = 0L) {
        val stamps = ArrayList<Long>()
        delay(startDelayMs)
        while (true) {
            if (alert != null && System.currentTimeMillis() > alertUntil) alert = null
            if (AppForeground.inForeground) {
                slips = try {
                    withContext(Dispatchers.IO) { SlipStore(context).slips() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    slips
                }

                val fresh = try {
                    fetch(match)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PitchResult(null, "Az élő pálya most nem érhető el.")
                }

                val frame = fresh.frame
                if (frame != null) {
                    failures = 0
                    result = fresh
                    watchEvents(frame)
                    val minute = frame.minute
                    if (minute != null && minute > 0 && frame.pressure.isNotEmpty() &&
                        (samples.isEmpty() || frame.updatedTs != stamps.lastOrNull())
                    ) {
                        samples = withContext(Dispatchers.IO) {
                            PressureStore.record(context, pressureKey, minute, frame.pressure).toList()
                        }
                    }
                    if (frame.updatedTs > 0L) {
                        stamps += frame.updatedTs
                        if (stamps.size > 40) stamps.removeAt(0)
                        rhythm = LivePitch.rhythmSeconds(stamps)
                    }
                    // A szelvény képernyő élő számlálói is ebből frissülnek (csak teljes adatból)
                    val merged = LivePitch.merge(frame.record, LiveCountsCache.get(match.id))
                    if (merged != null && merged.corners != null && merged.cards != null &&
                        (merged != LiveCountsCache.get(match.id) || (LiveCountsCache.ageMs(match.id) ?: 0L) > 45_000L)
                    ) {
                        LiveCountsCache.put(match.id, merged)
                    }
                    if (frame.finished) {
                        alert = null
                        break
                    }
                } else {
                    failures++
                    // Átmeneti hibánál a korábbi jó kép marad
                    if (result?.frame == null) result = fresh
                }
            }
            delay(POLL_MS)
        }
    }

    private fun watchEvents(frame: PitchFrame) {
        val goals = frame.homeGoals + frame.awayGoals
        val corners = frame.record?.corners ?: -1
        val news = when {
            lastGoals in 0 until goals -> "Gól!"
            lastCorners in 0 until corners -> "Szöglet"
            else -> null
        }
        lastGoals = goals
        if (corners >= 0) lastCorners = corners
        if (news != null) {
            alert = news
            alertUntil = System.currentTimeMillis() + ALERT_MS
        }
    }
}

@Composable
fun LivePitchCard(match: Match, watch: PitchWatch) {
    val colors = LocalAppColors.current
    val result = watch.result
    val slips = watch.slips
    val rhythm = watch.rhythm
    val failures = watch.failures
    val samples = watch.samples

    val frame = result?.frame

    // FIGYELEM: itt nincs korai return - a Compose (1.5.x) összeomlik tőle.
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            if (frame == null) {
                Text(
                    when {
                        result == null -> "Élő pálya betöltése…"
                        result?.error != null -> result?.error.orEmpty()
                        else -> "Ehhez a meccshez a StatPal most nem ad élő pályaadatot."
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp, horizontal = 8.dp),
                    color = colors.secondaryText,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            } else {
                PitchView(frame, TeamNames.display(match.homeTeam), TeamNames.display(match.awayTeam), failures >= 3)
                if (frame.stats.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        frame.stats.forEach { PitchStatCell(it, colors, Modifier.weight(1f)) }
                    }
                }

                val record = LivePitch.merge(frame.record, LiveCountsCache.get(match.id))
                val tracks = LivePitch.tracks(slips, match.id, frame.homeGoals, frame.awayGoals, record)
                if (tracks.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                        Text(
                            "Szelvényed",
                            modifier = Modifier.weight(1f),
                            color = colors.primaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            "${tracks.count { it.state == LivePitch.TrackState.WON }}/${tracks.size} bejött",
                            color = colors.secondaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    tracks.take(MAX_TRACKS).forEach { TrackRow(it, colors) }
                    if (tracks.size > MAX_TRACKS) {
                        Text(
                            "és még ${tracks.size - MAX_TRACKS} tipp a Szelvény fülön",
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            color = colors.secondaryText,
                            fontSize = 11.sp
                        )
                    }
                }

                val bars = remember(samples) { LivePitch.momentum(samples) }
                val homeColor = Color(LivePitch.onCard(frame.homeColor, colors.isDark))
                val awayColor = Color(LivePitch.onCard(frame.awayColor, colors.isDark))
                val goals = frame.events.filter { it.kind == PitchEventKind.GOAL }
                if (bars.isNotEmpty() || goals.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    MomentumChart(
                        bars, goals, homeColor, awayColor,
                        TeamNames.display(match.homeTeam), TeamNames.display(match.awayTeam), colors
                    )
                }

                val summary = LivePitch.isSummary(frame)
                val shown = if (summary) goals.takeLast(MAX_GOALS) else frame.events.takeLast(MAX_EVENTS).asReversed()
                if (shown.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (summary) "Gólok" else "Utolsó események",
                        modifier = Modifier.padding(horizontal = 4.dp),
                        color = colors.primaryText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    shown.forEach {
                        EventRow(
                            it, if (it.home) homeColor else awayColor,
                            TeamNames.display(if (it.home) match.homeTeam else match.awayTeam), colors
                        )
                    }
                }

                rhythm?.let {
                    Text(
                        "Új adat kb. $it mp-enként",
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 4.dp),
                        color = colors.secondaryText,
                        fontSize = 10.sp,
                        textAlign = TextAlign.End
                    )
                }
            }
        }
    }
}

// ================================================================
// PÁLYA
// ================================================================

/** Maga az animált pálya, felirat nélkül; a kis és a nagy nézet is ezt használja. */
@Composable
internal fun PitchBoard(frame: PitchFrame, aspect: Float, overlay: @Composable BoxScope.() -> Unit) {
    val summary = LivePitch.isSummary(frame)
    val paints = LivePitch.paints(frame)
    // Cserénél, lapnál a festés az utolsó játékhelyzet helyén halványul el, nem ugrik félpályára
    var lastPlay by remember { mutableStateOf(frame) }
    SideEffect { if (paints) lastPlay = frame }
    val play = if (paints) frame else lastPlay

    val homeSide = play.homeSide
    val advance = LivePitch.advance(play)

    val team = when (homeSide) {
        true -> Color(frame.homeColor)
        false -> Color(frame.awayColor)
        null -> Color.White
    }
    val boost = when (homeSide) {
        true -> LivePitch.yellowish(frame.homeColor)
        false -> LivePitch.yellowish(frame.awayColor)
        null -> false
    }
    val wave by animateColorAsState(team, tween(500), label = "pitchTeam")
    val front by animateFloatAsState(
        when (homeSide) {
            true -> advance
            false -> 1f - advance
            null -> 0.5f
        },
        tween(1100), label = "pitchFront"
    )
    val strength by animateFloatAsState(
        when {
            !paints -> 0f
            boost -> 0.85f
            frame.phase == PitchPhase.POSSESSION || frame.phase == PitchPhase.GOAL_KICK -> 0.38f
            frame.phase == PitchPhase.ATTACK || frame.phase == PitchPhase.THROW_IN -> 0.52f
            else -> 0.72f
        },
        tween(500), label = "pitchStrength"
    )

    val hasBall = frame.ballX != null && frame.ballY != null
    // Az utolsó ismert hely megmarad, hogy a labda eltűnéskor ne ugorjon a pálya közepére
    var lastBall by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    LaunchedEffect(frame.ballX, frame.ballY) {
        val x = frame.ballX
        val y = frame.ballY
        if (x != null && y != null) lastBall = Offset(x, y)
    }
    val ballX by animateFloatAsState(lastBall.x, tween(1100), label = "ballX")
    val ballY by animateFloatAsState(lastBall.y, tween(1100), label = "ballY")
    val ballAlpha by animateFloatAsState(if (hasBall) 1f else 0f, tween(300), label = "ballAlpha")

    Box(modifier = Modifier.fillMaxWidth().aspectRatio(aspect)) {
        PitchCanvas(
            homeSide = homeSide,
            front = { front },
            wave = { wave },
            strength = { strength },
            tail = if (boost) 0.75f else 0.45f,
            ball = { Offset(ballX, ballY) },
            ballAlpha = { ballAlpha },
            split = if (summary) frame.homeShare else null,
            homeColor = Color(frame.homeColor),
            awayColor = Color(frame.awayColor)
        )
        overlay()
    }
}

@Composable
private fun PitchView(frame: PitchFrame, home: String, away: String, offline: Boolean) {
    val summary = LivePitch.isSummary(frame)
    val stripSide = frame.homeSide
    val strip = when (stripSide) {
        true -> Color(frame.homeColor)
        false -> Color(frame.awayColor)
        null -> Color(0xFF0A1838)
    }
    val onStrip = if (strip.luminance() > 0.45f) Color(0xFF0A1838) else Color.White

    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))) {
        PitchBoard(frame, 2.2f) {
            MatchClock(frame, Modifier.align(Alignment.TopStart).padding(6.dp))
            Pill(
                if (offline) "Nincs kapcsolat" else "${frame.homeGoals} : ${frame.awayGoals}",
                Modifier.align(Alignment.TopEnd).padding(6.dp)
            )
            val share = frame.homeShare
            if (summary && share != null) {
                val percent = Math.round(share * 100f)
                Row(
                    modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 30.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Pill("$percent%", Modifier, 22)
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Pill("Veszélyes támadások", Modifier, 11)
                    }
                    Pill("${100 - percent}%", Modifier, 22)
                }
            }
            if (frame.phase == PitchPhase.GOAL) {
                Text(
                    "GÓL!",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(10.dp))
                        .background(strip)
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    color = onStrip,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
        // Állapotsáv a támadó csapat színével, a pálya aljához simulva
        Row(
            modifier = Modifier.fillMaxWidth().background(strip).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                frame.title,
                color = onStrip,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            Spacer(Modifier.width(8.dp))
            Text(
                when (stripSide) {
                    true -> home
                    false -> away
                    null -> if (summary) "$home – $away" else ""
                },
                modifier = Modifier.weight(1f),
                color = onStrip,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MatchClock(frame: PitchFrame, modifier: Modifier) {
    Pill(clockText(frame), modifier)
}

/** A meccsóra szövege: két adat között magától megy tovább (legfeljebb [MAX_TICK_S] másodpercig). */
@Composable
internal fun clockText(frame: PitchFrame): String {
    val base = frame.clockSeconds
    var passed by remember(base, frame.ticking) { mutableStateOf(0) }
    LaunchedEffect(base, frame.ticking) {
        if (base != null && frame.ticking) {
            val start = System.currentTimeMillis()
            while (passed < MAX_TICK_S) {
                delay(1_000L)
                passed = ((System.currentTimeMillis() - start) / 1000L).toInt()
            }
        }
    }
    return if (base != null) LivePitch.formatClock(base + passed) else frame.clock
}

@Composable
private fun Pill(text: String, modifier: Modifier, textSize: Int = 12) {
    if (text.isNotBlank()) {
        Text(
            text,
            modifier = modifier
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xD90A1838))
                .padding(horizontal = 8.dp, vertical = 2.dp),
            color = Color.White,
            fontSize = textSize.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

/** Az animált értékeket csak a rajzolási fázis olvassa, így a mozgás nem okoz újrakompozíciót. */
@Composable
private fun PitchCanvas(
    homeSide: Boolean?,
    front: () -> Float,
    wave: () -> Color,
    strength: () -> Float,
    tail: Float,
    ball: () -> Offset,
    ballAlpha: () -> Float,
    split: Float?,
    homeColor: Color,
    awayColor: Color
) {
    val pulse = rememberInfiniteTransition(label = "ballPulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "ballPulse"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val mx = 14.dp.toPx()
        val my = 7.dp.toPx()
        val pw = w - 2 * mx
        val ph = h - 2 * my
        fun px(x: Float) = mx + x * pw
        fun py(y: Float) = my + y * ph

        // Fű: reflektorfényes középpel, csíkokkal
        drawRect(Color(0xFF14502E))
        drawRect(
            Brush.radialGradient(
                listOf(Color(0xFF3B9A5C), Color(0xFF1E6B3C)),
                center = Offset(w / 2f, h * 0.35f),
                radius = w * 0.62f
            ),
            topLeft = Offset(mx, my), size = Size(pw, ph)
        )
        for (i in 0 until 10 step 2) {
            drawRect(Color.White.copy(alpha = 0.05f), Offset(px(i / 10f), my), Size(pw / 10f, ph))
        }

        // Szünetben: a két csapat részesedése a veszélyes támadásokból
        if (split != null) {
            val x = px(split.coerceIn(0.04f, 0.96f))
            drawRect(homeColor.copy(alpha = 0.62f), Offset(mx, my), Size(x - mx, ph))
            drawRect(awayColor.copy(alpha = 0.62f), Offset(x, my), Size(mx + pw - x, ph))
            drawLine(Color.White, Offset(x, my), Offset(x, my + ph), 2.dp.toPx())
        }

        // A támadás hulláma
        val a = strength()
        if (homeSide != null && a > 0.01f) {
            val tip = px(front())
            val d = pw * 0.055f * (if (homeSide) 1f else -1f)
            val start = if (homeSide) px(0f) else px(1f)
            val lo = minOf(px(0f), px(1f))
            val hi = maxOf(px(0f), px(1f))
            val back = (tip - d).coerceIn(lo, hi)
            val nose = (tip + d).coerceIn(lo, hi)
            val area = Path().apply {
                moveTo(start, py(0f))
                lineTo(back, py(0f))
                lineTo(nose, py(0.5f))
                lineTo(back, py(1f))
                lineTo(start, py(1f))
                close()
            }
            val c = wave()
            drawPath(
                area,
                Brush.horizontalGradient(
                    listOf(c.copy(alpha = a * tail), c.copy(alpha = a)),
                    startX = start, endX = nose
                )
            )
            val edge = Path().apply {
                moveTo(back, py(0f))
                lineTo(nose, py(0.5f))
                lineTo(back, py(1f))
            }
            drawPath(edge, Color.White.copy(alpha = 0.9f), style = Stroke(2.dp.toPx()))
        }

        // Vonalak (a valódi pálya arányaival)
        val line = Color.White.copy(alpha = 0.75f)
        val s = Stroke(1.3.dp.toPx())
        drawRect(line, Offset(mx, my), Size(pw, ph), style = s)
        drawLine(line, Offset(px(0.5f), my), Offset(px(0.5f), my + ph), s.width)
        val r = ph * 0.135f
        drawCircle(line, r, Offset(px(0.5f), py(0.5f)), style = s)
        val boxW = pw * 0.157f
        val sixW = pw * 0.052f
        val goalW = 5.dp.toPx()
        drawRect(line, Offset(mx, py(0.204f)), Size(boxW, ph * 0.592f), style = s)
        drawRect(line, Offset(mx + pw - boxW, py(0.204f)), Size(boxW, ph * 0.592f), style = s)
        drawRect(line, Offset(mx, py(0.365f)), Size(sixW, ph * 0.27f), style = s)
        drawRect(line, Offset(mx + pw - sixW, py(0.365f)), Size(sixW, ph * 0.27f), style = s)
        drawRect(line, Offset(mx - goalW, py(0.42f)), Size(goalW, ph * 0.16f), style = s)
        drawRect(line, Offset(mx + pw, py(0.42f)), Size(goalW, ph * 0.16f), style = s)

        // Labda
        val ba = ballAlpha()
        if (ba > 0.01f) {
            val b = ball()
            val c = Offset(px(b.x), py(b.y))
            drawCircle(
                BallRing.copy(alpha = ba * (0.9f - 0.5f * pulse.value)),
                (8f + 3f * pulse.value).dp.toPx(), c, style = Stroke(2.dp.toPx())
            )
            drawCircle(Color(0xFF0A1838).copy(alpha = ba), 5.5.dp.toPx(), c)
            drawCircle(Color.White.copy(alpha = ba), 4.dp.toPx(), c)
        }
    }
}

// ================================================================
// SZÁMOK ÉS SZELVÉNY
// ================================================================

@Composable
private fun PitchStatCell(stat: PitchStat, colors: AppColorScheme, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "${stat.home} – ${stat.away}",
            color = colors.primaryText,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
        Text(stat.label, color = colors.secondaryText, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun TrackRow(track: LivePitch.Track, colors: AppColorScheme) {
    val tone = trackTone(track, colors)
    // Ha változik a szám, a sor egy pillanatra felvillan
    val flash by rememberChangeFlash(track.status)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(tone.copy(alpha = 0.28f * flash))
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                track.label,
                modifier = Modifier.weight(1f),
                color = colors.primaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(8.dp))
            Text(track.status, color = tone, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        val value = track.value
        val target = track.target
        if (value != null && target != null && target > 0) {
            Spacer(Modifier.height(4.dp))
            SegmentBar(value, target, tone, colors.divider)
        }
    }
}

/** Nyomásgrafikon: felfelé a hazai, lefelé a vendég fölénye; a gólokat pötty jelzi. */
@Composable
private fun MomentumChart(
    bars: List<LivePitch.Bar>,
    goals: List<PitchEvent>,
    homeColor: Color,
    awayColor: Color,
    home: String,
    away: String,
    colors: AppColorScheme
) {
    val maxMinute = maxOf(90, bars.lastOrNull()?.end ?: 0, goals.lastOrNull()?.minute ?: 0)
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Text("Nyomás", color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        Text("▲ $home", color = colors.secondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Canvas(modifier = Modifier.fillMaxWidth().height(64.dp)) {
            val dot = 4.dp.toPx()
            val mid = size.height / 2f
            // A szélső sáv a gólpöttyöké
            val reach = mid - 2.5f * dot
            fun x(m: Int) = m / maxMinute.toFloat() * size.width
            drawLine(colors.divider, Offset(x(45), 0f), Offset(x(45), size.height), 1.dp.toPx())
            bars.forEach { b ->
                val h = kotlin.math.abs(b.value) * reach
                val c = (if (b.value >= 0f) homeColor else awayColor).copy(alpha = if (b.average) 0.35f else 1f)
                val w = (x(b.end) - x(b.start) - 1.5.dp.toPx()).coerceAtLeast(1f)
                drawRect(c, Offset(x(b.start), if (b.value >= 0f) mid - h else mid), Size(w, h))
            }
            drawLine(colors.secondaryText, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
            goals.forEach { g ->
                val c = Offset(x(g.minute).coerceIn(dot, size.width - dot), if (g.home) dot else size.height - dot)
                drawCircle(colors.primaryText, dot, c)
                drawCircle(if (g.home) homeColor else awayColor, dot * 0.6f, c)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "▼ $away",
                modifier = Modifier.weight(1f),
                color = colors.secondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (bars.any { it.average }) {
                Text("halvány: megnyitás előtti átlag", color = colors.secondaryText, fontSize = 10.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun EventRow(event: PitchEvent, teamColor: Color, team: String, colors: AppColorScheme) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            event.clock,
            modifier = Modifier.width(46.dp),
            color = colors.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
        )
        Spacer(Modifier.size(9.dp).clip(CircleShape).background(teamColor))
        Spacer(Modifier.width(8.dp))
        Text(
            event.label,
            color = colors.primaryText,
            fontSize = 12.sp,
            fontWeight = if (event.kind == PitchEventKind.GOAL) FontWeight.ExtraBold else FontWeight.SemiBold,
            maxLines = 1
        )
        Text(
            team,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            color = colors.secondaryText, fontSize = 12.sp, textAlign = TextAlign.End,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

internal fun trackTone(track: LivePitch.Track, colors: AppColorScheme): Color = when (track.state) {
    LivePitch.TrackState.WON -> if (colors.isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
    LivePitch.TrackState.LOST -> if (colors.isDark) Color(0xFFF87171) else Color(0xFFB91C1C)
    LivePitch.TrackState.OPEN -> if (colors.isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
    LivePitch.TrackState.UNKNOWN -> colors.secondaryText
}

/** Annyi szelet, ahány gól / szöglet / lappont kell (vagy belefér). */
@Composable
private fun SegmentBar(value: Int, target: Int, tone: Color, empty: Color) {
    Canvas(modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape)) {
        val gap = 2.dp.toPx()
        val seg = (size.width - gap * (target - 1)) / target
        for (i in 0 until target) {
            drawRect(
                if (i < value) tone else empty,
                topLeft = Offset(i * (seg + gap), 0f),
                size = Size(seg, size.height)
            )
        }
    }
}
