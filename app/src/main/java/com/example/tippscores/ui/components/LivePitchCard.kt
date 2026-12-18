package com.example.tippscores.ui.components

import android.content.Context
import android.content.res.Configuration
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.PressureSample
import com.example.tippscores.data.local.PressureStore
import com.example.tippscores.data.local.SignalStore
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
import com.example.tippscores.domain.BallMap
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.LiveComfort
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.LiveInsight
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.PitchHeat
import com.example.tippscores.domain.SignalCheck
import com.example.tippscores.domain.TvMatch
import com.example.tippscores.notifications.AppForeground
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LightAppColors
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
 * "Pálya" fül: az élő meccs egy kompakt kártyán. Felül az élő kép (Közvetítés vagy Stadion nézetben), alatta a forróság, egy sor statisztika, a nyitott szelvények
 * erre a meccsre szóló tippjei, a nyomásgrafikon és az utolsó események. Szünetben az első félidő összképe látszik. Amíg a fül látható és az app előtérben van, 5 mp-enként frissül (akkukímélőben 10).
 */
@Composable
fun LivePitchCard(match: Match, fetch: suspend (Match) -> PitchResult) {
    val context = LocalContext.current
    val watch = remember(match.id) { PitchWatch(match) }
    LaunchedEffect(watch) { watch.run(context, fetch) }
    LivePitchCard(match, watch)
}

internal fun pitchKey(match: Match) = "pitch:${match.id}:${match.homeTeam}"

/** Egy meccs élő pályájának figyelője: lekérdezés, szelvények, nyomásminták. Egy vagy több meccs képernyője is használja. */
class PitchWatch(
    private val match: Match,
    /** true: gólnál nem rezeg és nem robban (a főképernyő kis képe ilyen). */
    private val quiet: Boolean = false
) {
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

    /** Hol járt eddig a labda. */
    var ball by mutableStateOf(BallMap())
        private set

    /** Az önellenőrzés naplója (az összes meccsé). */
    var signals by mutableStateOf<Map<String, Int>>(emptyMap())
        private set

    /** "Gól!", "Gól visszavonva" vagy "Szöglet", amíg friss; a több meccses képernyő ezzel hívja fel a figyelmet. */
    var alert by mutableStateOf<String?>(null)
        private set

    /** Ki lőtte a legutóbbi gólt (true = hazai); a stadion ünnepléséhez. */
    var goalSide by mutableStateOf<Boolean?>(null)
        private set

    /** Hol volt a labda a legutóbbi gól előtt (0–1), ha az adat megadta; a visszajátszás innen indítja a lövést. */
    var shotFrom: Pair<Float, Float>? = null
        private set
    private var lastDanger: Triple<Boolean, Float, Float>? = null
    private var alertUntil = 0L
    private var lastHome = -1

    // Egyszerre csak egy képernyő frissítheti; ha az leáll, a várakozó veszi át
    private val gate = Mutex()
    private var source: (suspend (Match) -> PitchResult)? = null

    suspend fun run(context: Context, fetch: suspend (Match) -> PitchResult, startDelayMs: Long = 0L) {
        source = fetch
        gate.withLock { poll(context, fetch, startDelayMs) }
    }

    /** A teljes képernyős nézet ezzel tartja életben a frissítést. */
    suspend fun resume(context: Context) {
        val fetch = source
        if (fetch != null) gate.withLock { poll(context, fetch, 0L) }
    }

    private var lastGoals = -1
    private var lastCorners = -1

    /**
     * Kiinduló kép a Rendezőtől, hogy ne üresen induljon. [before]: az állás a gól előtt; ha most gól miatt kapcsoltunk
     * ide, az első lekérés már gólként jelzi.
     */
    internal fun seed(now: PitchFrame, before: PitchFrame) {
        result = PitchResult(now)
        lastGoals = before.homeGoals + before.awayGoals
        lastHome = before.homeGoals
        lastCorners = now.record?.corners ?: -1
    }

    // A main_id két meccsnél is lehet azonos, ezért a hazai csapat neve is a kulcs része
    private val pressureKey = pitchKey(match)

    private suspend fun poll(context: Context, fetch: suspend (Match) -> PitchResult, startDelayMs: Long) {
        val stamps = ArrayList<Long>()
        delay(startDelayMs)
        while (true) {
            if (alert != null && System.currentTimeMillis() > alertUntil) alert = null
            if (AppForeground.inForeground) {
                BatterySaver.refresh(context)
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
                    watchEvents(context, frame)
                    heat = PitchHeat.track(pressureKey, frame)
                    SkinPulse.put(match, frame, heat?.level ?: 0)
                    ball = BallMap.track(pressureKey, frame)
                    val counts = LivePitch.merge(frame.record, LiveCountsCache.get(match.id))
                    val good = SignalCheck.signals(
                        slips, match.id, frame.homeGoals, frame.awayGoals, counts, if (frame.finished) null else frame.minute
                    )
                    val open = slips
                    signals = withContext(Dispatchers.IO) { SignalStore.update(context, good, open) }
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
            delay(LiveComfort.pollMs(BatterySaver.active))
        }
    }

    private fun watchEvents(context: Context, frame: PitchFrame) {
        val goals = frame.homeGoals + frame.awayGoals
        val corners = frame.record?.corners ?: -1
        val news = LivePitch.news(lastGoals, goals, lastCorners, corners)
        if (news == "Gól!") {
            val home = frame.homeGoals > lastHome
            goalSide = home
            shotFrom = lastDanger?.takeIf { it.first == home }?.let { it.second to it.third }
        }
        val x = frame.ballX
        val y = frame.ballY
        val side = frame.homeSide
        lastDanger = when {
            x != null && y != null && side != null && TvMatch.spot(frame).close && frame.phase != PitchPhase.CORNER ->
                Triple(side, x, y)
            // Új támadásnál a korábbi hely már nem számít
            frame.phase == PitchPhase.POSSESSION || frame.phase == PitchPhase.GOAL_KICK -> null
            else -> lastDanger
        }
        lastGoals = goals
        lastHome = frame.homeGoals
        if (corners >= 0) lastCorners = corners
        if (news != null) {
            val score = "$pressureKey ${frame.homeGoals}:${frame.awayGoals}"
            if (!quiet && news == "Gól!") {
                GoalBuzz.goal(context, score)
                goalSide?.let { GoalBlast.fire(match, frame, it, score) }
            } else if (!quiet && news == LivePitch.GOAL_CANCELLED) GoalBuzz.cancelled(context, score)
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
                val owner = if (stage) "pitches" else "match"
                // Elfordított telefonon magától megnyílik a teljes képernyős stadion
                val config = LocalConfiguration.current
                val turned = config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.smallestScreenWidthDp < 600
                LaunchedEffect(turned) { if (turned) FullStadium.show(match, watch, forced = false, owner = owner) }
                var analysis by remember(match.id) { mutableStateOf(false) }
                LiveTabs(
                    analysis, colors,
                    if (stage) Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp) else Modifier.padding(bottom = 8.dp)
                ) { analysis = it }
                if (analysis) {
                    Column(modifier = if (stage) Modifier.padding(horizontal = 12.dp) else Modifier) {
                        AnalysisTab(watch, frame, home, away, colors)
                    }
                } else {
                Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(if (stage) 0.dp else 12.dp))) {
                    LiveScene(match, watch, frame) {
                        FullScreenButton(Modifier.align(Alignment.TopEnd).padding(top = if (PitchStyle.broadcast) 122.dp else 0.dp)) {
                            FullStadium.show(match, watch, forced = true, owner = owner)
                        }
                    }
                }
                val side = if (stage) Modifier.padding(horizontal = 16.dp) else Modifier.padding(horizontal = 4.dp)
                SceneNote(frame, colors.secondaryText, side)
                ShowButtons(match, watch, frame, colors, if (stage) Modifier.padding(horizontal = 12.dp) else Modifier)
                // A meccs elején egyszer magától lejátszódik a nyitó, ha megvan a két kezdőcsapat
                LaunchedEffect(match.id) { MatchShow.welcome(match, watch, owner) }
                // Ha nézés közben lett vége, magától megjelenik az összefoglaló
                var sawLive by remember(match.id) { mutableStateOf(false) }
                LaunchedEffect(match.id, frame.finished) {
                    if (!frame.finished) sawLive = true
                    else if (sawLive) MatchShow.finale(match, watch, owner)
                }
                Column(modifier = if (stage) Modifier.padding(horizontal = 12.dp) else Modifier) {
                val record = LivePitch.merge(frame.record, LiveCountsCache.get(match.id))
                BigChances(frame, home, away, colors, Modifier.padding(start = 2.dp, end = 2.dp, top = 14.dp))
                NextTiles(LiveInsight.next(frame, record), colors, Modifier.padding(start = 2.dp, end = 2.dp, top = 14.dp))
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
                            tracks.take(MAX_TRACKS).forEach { t ->
                                val chance = PitchHeat.forecast(t, minute)?.chance
                                if (chance != null) ChanceTrack(t, chance, minute, panel) else TrackRow(t, null, panel)
                            }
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
                                "Az esélyek és a várható számok becslések, nem biztos adatok.",
                                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
                                color = panel.secondaryText,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                if (frame.stats.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        frame.stats.forEach { PitchStatCell(it, colors, Modifier.weight(1f)) }
                    }
                }

                val homeColor = Color(LivePitch.onCard(frame.homeColor, colors.isDark))
                val awayColor = Color(LivePitch.onCard(frame.awayColor, colors.isDark))
                val goals = frame.events.filter { it.kind == PitchEventKind.GOAL }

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

                StoryRibbon(watch.samples, frame, Modifier.padding(top = 14.dp))

                SceneSwitch(LocalContext.current, colors.primaryText, if (stage) Stage.Row else colors.chipBackground)
                ComfortSettings(
                    LocalContext.current, colors.primaryText, colors.secondaryText,
                    if (stage) Stage.Row else colors.chipBackground
                )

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
}

// ================================================================
// PÁLYA
// ================================================================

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
internal fun Pill(text: String, modifier: Modifier, textSize: Int = 12) {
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
