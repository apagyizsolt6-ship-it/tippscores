package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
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
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.PitchHeat
import com.example.tippscores.notifications.AppForeground
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LightAppColors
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

/** Világos betét a sötét stadionon: a szelvény így kiemelkedik. */
private val PanelColors = LightAppColors.copy(
    cardBackground = Color(0xFFF4FAF5), primaryText = Color(0xFF0F2417),
    secondaryText = Color(0xFF4B6153), divider = Color(0xFFD5E3D9)
)

/**
 * "Pálya" fül: az élő meccs egy kompakt kártyán. Felül a térhatású pálya (a labda csak akkor látszik,
 * ha a StatPal friss helyet ad), alatta a forróság, egy sor statisztika, a nyitott szelvények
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

    /** Mennyire forró most a meccs; null, amíg nincs adat. */
    var heat by mutableStateOf<PitchHeat.Heat?>(null)
        private set

    /** "Gól!", "Gól visszavonva" vagy "Szöglet", amíg friss; a több meccses képernyő ezzel hívja fel a figyelmet. */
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
                    heat = PitchHeat.track(pressureKey, frame)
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
        val news = LivePitch.news(lastGoals, goals, lastCorners, corners)
        lastGoals = goals
        if (corners >= 0) lastCorners = corners
        if (news != null) {
            alert = news
            alertUntil = System.currentTimeMillis() + if (news == LivePitch.GOAL_CANCELLED) 2 * ALERT_MS else ALERT_MS
        }
    }
}

@Composable
fun LivePitchCard(match: Match, watch: PitchWatch, stage: Boolean = false) {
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
        shape = RoundedCornerShape(if (stage) 0.dp else 16.dp),
        color = if (stage) colors.screenBackground else colors.cardBackground,
        border = if (stage) null else BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = if (stage) Modifier else Modifier.padding(8.dp)) {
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
                val home = TeamNames.display(match.homeTeam)
                val away = TeamNames.display(match.awayTeam)
                PitchView(
                    frame, home, away, failures >= 3, pills = !stage,
                    note = watch.alert.takeIf { it == LivePitch.GOAL_CANCELLED }
                )
                Column(modifier = if (stage) Modifier.padding(horizontal = 12.dp) else Modifier) {
                PitchHeat.insight(watch.heat, frame, home, away)?.let { text ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val level = watch.heat?.level ?: 0
                        if (level > 0) {
                            HeatBars(level, 30.dp, 19.dp, colors.divider)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(text, color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (frame.stats.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        frame.stats.forEach { PitchStatCell(it, colors, Modifier.weight(1f)) }
                    }
                }

                val record = LivePitch.merge(frame.record, LiveCountsCache.get(match.id))
                val tracks = LivePitch.tracks(slips, match.id, frame.homeGoals, frame.awayGoals, record)
                val panel = if (stage) PanelColors else colors
                val minute = if (frame.finished) null else frame.minute
                // Tipp nélkül a szögletek várható végső száma látszik
                val corners = if (tracks.isEmpty() && (minute ?: 0) >= 10) record?.corners else null
                val cornerCount = LivePitch.countOf(BetMarkets.CORNER, 'T')
                val cornerForecast =
                    if (corners != null && cornerCount != null) PitchHeat.forecast(corners, cornerCount, minute) else null
                if (tracks.isNotEmpty() || cornerForecast != null) {
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = if (stage) {
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(panel.cardBackground)
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        } else Modifier.fillMaxWidth()
                    ) {
                        if (tracks.isNotEmpty()) {
                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                                Text(
                                    "Szelvényed",
                                    modifier = Modifier.weight(1f),
                                    color = panel.primaryText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    "${tracks.count { it.state == LivePitch.TrackState.WON }}/${tracks.size} bejött",
                                    color = panel.secondaryText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            tracks.take(MAX_TRACKS).forEach { TrackRow(it, PitchHeat.forecast(it, minute), panel) }
                            if (tracks.size > MAX_TRACKS) {
                                Text(
                                    "és még ${tracks.size - MAX_TRACKS} tipp a Szelvény fülön",
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                                    color = panel.secondaryText,
                                    fontSize = 11.sp
                                )
                            }
                        } else if (cornerForecast != null && corners != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Szöglet a végére",
                                    modifier = Modifier.weight(1f),
                                    color = panel.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    "most $corners, várható ${cornerForecast.range}",
                                    color = panel.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            ForecastBar(corners, cornerForecast, null, panel)
                        }
                        if (cornerForecast != null || tracks.take(MAX_TRACKS).any { PitchHeat.forecast(it, minute) != null }) {
                            Text(
                                "A várható szám becslés, nem biztos adat.",
                                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
                                color = panel.secondaryText,
                                fontSize = 11.sp
                            )
                        }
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
}

// ================================================================
// PÁLYA
// ================================================================

/** [pills]: óra és állás a pálya sarkaiban; a több meccses képernyőn ezek a fejlécben vannak. */
@Composable
private fun PitchView(frame: PitchFrame, home: String, away: String, offline: Boolean, pills: Boolean, note: String?) {
    val summary = LivePitch.isSummary(frame)
    Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(if (pills) 12.dp else 0.dp))) {
        PitchStage(frame, home, away, note) {
            if (pills) {
                MatchClock(frame, Modifier.align(Alignment.TopStart).padding(6.dp))
                Pill("${frame.homeGoals} : ${frame.awayGoals}", Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
            if (offline) Pill("Nincs kapcsolat", Modifier.align(Alignment.TopCenter).padding(6.dp))
            val share = frame.homeShare
            if (summary && share != null) {
                val percent = Math.round(share * 100f)
                Row(
                    modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 46.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Pill("$percent%", Modifier, 20)
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Pill("Veszélyes támadások", Modifier, 11)
                    }
                    Pill("${100 - percent}%", Modifier, 20)
                }
            }
            if (frame.phase == PitchPhase.GOAL) {
                val pop = remember { Animatable(0.2f) }
                LaunchedEffect(Unit) {
                    pop.animateTo(1.25f, tween(260))
                    pop.animateTo(1f, tween(180))
                }
                val strip = Color(if (frame.homeSide == false) frame.awayColor else frame.homeColor)
                Text(
                    "GÓL!",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                        .clip(RoundedCornerShape(10.dp))
                        .background(strip)
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    color = if (strip.luminance() > 0.45f) Color(0xFF0A1838) else Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black
                )
            }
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
private fun TrackRow(track: LivePitch.Track, forecast: PitchHeat.Forecast?, colors: AppColorScheme) {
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
            if (forecast != null) ForecastBar(value, forecast, if (track.under) target + 0.5f else target - 0.5f, colors)
            else SegmentBar(value, target, tone, colors.divider)
        }
        if (forecast != null) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 3.dp)) {
                Text(
                    "Várható vége: ${forecast.range}",
                    modifier = Modifier.weight(1f),
                    color = colors.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                )
                val word = forecast.verdict.orEmpty()
                Text(
                    word,
                    color = when (word) {
                        "jó úton" -> if (colors.isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
                        "nehéz" -> if (colors.isDark) Color(0xFFF87171) else Color(0xFFB91C1C)
                        else -> if (colors.isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
                    },
                    fontSize = 12.sp, fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

/** Zöld: a mostani szám; világos narancs: a várható vég sávja; függőleges vonal: a tipp vonala. */
@Composable
private fun ForecastBar(value: Int, forecast: PitchHeat.Forecast, line: Float?, colors: AppColorScheme) {
    Canvas(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(16.dp)) {
        val unit = size.width / PitchHeat.scale(forecast.high, line)
        val y = size.height / 2f
        val h = 10.dp.toPx()
        // Kerek végű, vízszintes sáv [0, n] között
        fun bar(n: Float, c: Color) {
            if (n > 0f) drawLine(c, Offset(h / 2f, y), Offset(maxOf(n * unit - h / 2f, h / 2f), y), h, StrokeCap.Round)
        }
        bar(PitchHeat.scale(forecast.high, line), colors.divider)
        bar(forecast.high.toFloat(), if (colors.isDark) Color(0xFF9A5B1E) else Color(0xFFFFC58A))
        bar(value.toFloat(), if (colors.isDark) Color(0xFF4ADE80) else Color(0xFF14703A))
        if (line != null) drawLine(colors.primaryText, Offset(line * unit, 0f), Offset(line * unit, size.height), 2.5.dp.toPx())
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
        Text("Ki támad?", color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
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
                val c = (if (b.value >= 0f) homeColor else awayColor).copy(alpha = if (b.average) (if (colors.isDark) 0.5f else 0.35f) else 1f)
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
