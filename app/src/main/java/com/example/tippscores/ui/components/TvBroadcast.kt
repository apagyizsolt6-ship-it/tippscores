package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import com.example.tippscores.data.model.WeatherInfo
import com.example.tippscores.domain.LiveComfort
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.PitchHeat
import com.example.tippscores.domain.TvMatch
import com.example.tippscores.domain.TvWeather
import java.util.Calendar
import kotlinx.coroutines.CancellationException

private val PLAIN_NUMBERS = (1..11).map { it.toString() }

/** Melyik élő képet szeretné a felhasználó; a választás megmarad. */
object PitchStyle {
    private const val PREFS = "tippscores_pitch_style"
    private const val KEY = "broadcast"

    var broadcast by mutableStateOf(true)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (!loaded) {
            loaded = true
            broadcast = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
        }
    }

    fun choose(context: Context, value: Boolean) {
        loaded = true
        broadcast = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }
}

/** A "Közvetítés" kiegészítő adatai (időjárás, felállás); meccsenként egyszer töltődnek le. */
object TvExtras {
    class Extra(
        val weather: WeatherInfo?, val home: String?, val away: String?,
        val homeNumbers: List<String> = emptyList(), val awayNumbers: List<String> = emptyList(),
        val homeNames: List<String> = emptyList(), val awayNames: List<String> = emptyList()
    ) {
        /** Mindkét kezdőcsapat teljes, így a meccsnyitó be tudja mutatni. */
        val complete get() = homeNames.size == 11 && awayNames.size == 11
    }

    /** A MainActivity adja meg, honnan jönnek az adatok. */
    var source: (suspend (Match) -> Extra)? = null

    /** A meccs eseményei a gólszerző nevéhez. */
    var events: (suspend (Match) -> List<MatchEvent>)? = null

    private val cache = LinkedHashMap<String, Extra>()

    suspend fun of(match: Match): Extra? {
        val key = match.id + match.homeTeam
        cache[key]?.let { return it }
        val extra = try {
            source?.invoke(match)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        cache[key] = extra
        while (cache.size > 16) cache.remove(cache.keys.first())
        return extra
    }
}

/** A nagy élő kép a kiválasztott stílusban. */
@Composable
internal fun LiveScene(
    match: Match, watch: PitchWatch, frame: PitchFrame, fill: Boolean = false, overlay: @Composable BoxScope.() -> Unit = {}
) {
    // A nézett idő a Meccsalbumhoz
    val context = LocalContext.current
    LaunchedEffect(match.id, watch) { AlbumKeeper.follow(context, match, watch) }
    if (PitchStyle.broadcast) TvBroadcast(match, watch, frame, fill, overlay)
    else Stadium(match, watch, frame, fill, overlay)
}

/**
 * Tévéközvetítésszerű kép: a kamera követi a labdát, a játékosok a felállás alapján mozognak (szemléltetés), az
 * időjárás és a napszak valódi. A lelátó közönsége itt is a nyomásgrafikon.
 */
@Composable
internal fun TvBroadcast(
    match: Match, watch: PitchWatch, frame: PitchFrame, fill: Boolean, overlay: @Composable BoxScope.() -> Unit
) {
    val home = TeamNames.display(match.homeTeam)
    val away = TeamNames.display(match.awayTeam)
    val extra by produceState<TvExtras.Extra?>(initialValue = null, match.id) { value = TvExtras.of(match) }
    val sim = remember(match.id) { TvMatch() }
    LaunchedEffect(sim, extra) {
        extra?.let {
            sim.formation(true, it.home)
            sim.formation(false, it.away)
        }
    }
    SideEffect { sim.aim(TvMatch.spot(frame)) }

    val cancelled = watch.alert == LivePitch.GOAL_CANCELLED
    val party: Boolean? = when {
        cancelled -> null
        watch.alert == "Gól!" && watch.goalSide != null -> watch.goalSide
        frame.phase == PitchPhase.GOAL -> frame.homeSide
        else -> null
    }
    val columns = remember(watch.samples) { PitchHeat.stand(LivePitch.momentum(watch.samples), 9) }
    val summary = LivePitch.isSummary(frame)
    val sky = TvWeather.sky(
        extra?.weather?.condition, extra?.weather?.localTime, frame.minute,
        remember { Calendar.getInstance().get(Calendar.MONTH) + 1 }
    )
    val look by rememberUpdatedState(
        TvLook(
            sky = sky,
            home = frame.homeColor, away = frame.awayColor,
            homeCrowd = LivePitch.onCard(frame.homeColor, true), awayCrowd = LivePitch.onCard(frame.awayColor, true),
            stand = columns,
            live = !PitchHeat.paused(frame),
            attackHome = frame.homeSide,
            led = when {
                party != null -> "GÓL!   " + (if (party) home else away).uppercase() + "   "
                cancelled -> LivePitch.GOAL_CANCELLED.uppercase() + "      "
                else -> PitchHeat.caption(frame, home, away).uppercase() + "      "
            },
            party = party,
            empty = summary,
            homeNumbers = extra?.homeNumbers?.takeIf { it.size == 11 } ?: PLAIN_NUMBERS,
            awayNumbers = extra?.awayNumbers?.takeIf { it.size == 11 } ?: PLAIN_NUMBERS
        )
    )

    val view = if (fill) 84f else 46f
    // Amíg a teljes képernyős nézet vagy egy jelenet van nyitva, az alatta lévő kép áll
    val running = (fill || FullStadium.item == null) && MatchShow.item == null
    // Stadionhang: a hangulat a helyzetből és a meccs forróságából áll össze
    val context = LocalContext.current
    val sound = remember(match.id) { CrowdPlayer(context) }
    val loud = CrowdSoundSetting.on && running
    val mood = when {
        summary || frame.finished -> 0.05f
        else -> 0.08f * (watch.heat?.level ?: 1) + 0.6f * PitchHeat.danger(frame)
    }
    val feel by rememberUpdatedState(mood)
    DisposableEffect(sound, loud) {
        if (loud) sound.start()
        onDispose { sound.stop() }
    }
    LaunchedEffect(sound, party) { if (party != null) sound.synth?.goal() }
    val stopped = summary || frame.finished
    var wasStopped by remember(match.id) { mutableStateOf(stopped) }
    LaunchedEffect(sound, stopped, frame.phase) {
        if (stopped && !wasStopped) sound.synth?.whistle(1.6f)
        else if (frame.phase == PitchPhase.CARD || frame.phase == PitchPhase.FREE_KICK) sound.synth?.whistle(0.45f)
        wasStopped = stopped
    }

    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(sim, running) {
        var last = 0L
        // 60 kép másodpercenként; ha a telefon ezt nem bírja, 30-ra vált, hogy egyenletes maradjon
        var gap = 15_000_000L
        var frames = 0
        var since = 0L
        while (running) {
            withFrameNanos { now ->
                val saving = BatterySaver.active
                if (last == 0L || now - last >= LiveComfort.frameGap(gap, saving, look.empty)) {
                    // Takarékosan a ritkább kép szándékos, ilyenkor nem mérünk sebességet
                    if (saving) frames = 0
                    if (frames == 0) since = now
                    frames++
                    if (frames > 90) {
                        if (gap < 20_000_000L && (now - since) / 90 > 23_000_000L) gap = 30_000_000L
                        frames = 0
                    }
                    val dt = if (last == 0L) 0.033f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                    last = now
                    val kicks = sim.kicks
                    val misses = sim.misses
                    sound.synth?.mood = feel
                    sim.step(dt, view)
                    if (sim.kicks != kicks && !look.empty) sound.synth?.kick()
                    if (sim.misses != misses) sound.synth?.miss()
                    tick = now
                }
            }
        }
    }

    val holder = remember { RendererHolder() }
    Column(modifier = if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
    Box(
        modifier = (if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(0.96f))
            .background(Stage.Back).clipToBounds()
    ) {
        Canvas(
            modifier = Modifier.fillMaxSize()
                .semantics { contentDescription = "Élő kép: " + PitchHeat.caption(frame, home, away) }
        ) {
            // Az olvasás miatt minden új képkockánál csak a rajzolás fut újra
            if (tick >= 0L) {
                val renderer = holder.of(size.width, size.height, 1.dp.toPx(), view, if (fill) 0.545f else 0.62f)
                drawIntoCanvas { renderer.draw(it.nativeCanvas, sim, look) }
            }
        }
        if (fill) ScoreBug(match, watch, frame, Modifier.align(Alignment.TopStart).padding(8.dp))
        else ScoreBar(home, away, watch, frame, Modifier.align(Alignment.TopCenter))
        TvWeather.label(extra?.weather?.temperature, extra?.weather?.condition)?.let {
            Pill(it, Modifier.align(Alignment.TopEnd).padding(top = if (fill) 8.dp else 58.dp, end = 8.dp), 11)
        }
        val share = frame.homeShare
        if (summary && share != null) HalfTimeShare(share, Modifier.align(Alignment.Center))
        if (party != null) {
            val team = Color(if (party) frame.homeColor else frame.awayColor)
            Text(
                "GÓL!",
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(10.dp)).background(team)
                    .padding(horizontal = 22.dp, vertical = 4.dp),
                color = onTeam(team), fontSize = 34.sp, fontWeight = FontWeight.Black
            )
        } else if (cancelled) {
            Text(
                LivePitch.GOAL_CANCELLED,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(10.dp)).background(Color(0xFFFFD91A))
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                color = Color(0xFF0A1838), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold
            )
        }
        if (party == null && !cancelled && fill) {
            LowerThird(
                frame, watch.heat, home, away,
                Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 12.dp).widthIn(max = 420.dp)
            )
        }
        // Fekve a jobb alsó sarokban, a bezárás mellett; állva az időjárás alatt
        SoundButton(
            if (fill) Modifier.align(Alignment.BottomEnd).padding(end = 60.dp, bottom = 8.dp)
            else Modifier.align(Alignment.TopEnd).padding(top = 80.dp)
        )
        overlay()
    }
    // Álló nézetben a felirat a kép alatt van, nem takarja a játékot
    if (!fill) CaptionPlate(frame, watch.heat, home, away, party, cancelled)
    }
}

/** A rajzolót csak méretváltozáskor hozza létre újra. */
internal class RendererHolder {
    private var renderer: TvRenderer? = null
    private var width = 0f
    private var height = 0f

    fun of(w: Float, h: Float, dp: Float, view: Float, horizon: Float): TvRenderer {
        val old = renderer
        if (old != null && width == w && height == h) return old
        width = w
        height = h
        return TvRenderer(w, h, dp, view, horizon).also { renderer = it }
    }
}

/** Hangszóró ikon: a stadionhang ki-be kapcsolása. */
@Composable
private fun SoundButton(modifier: Modifier) {
    val context = LocalContext.current
    val on = CrowdSoundSetting.on
    Canvas(
        modifier = modifier.size(44.dp).clickable { CrowdSoundSetting.toggle(context) }.padding(12.dp)
            .semantics { contentDescription = if (on) "Stadionhang kikapcsolása" else "Stadionhang bekapcsolása" }
    ) {
        val w = size.width
        val s = 2.dp.toPx()
        val box = Path().apply {
            moveTo(0f, w * 0.34f)
            lineTo(w * 0.22f, w * 0.34f)
            lineTo(w * 0.5f, w * 0.08f)
            lineTo(w * 0.5f, w * 0.92f)
            lineTo(w * 0.22f, w * 0.66f)
            lineTo(0f, w * 0.66f)
            close()
        }
        drawPath(box, Color.White)
        if (on) {
            drawLine(Color.White, Offset(w * 0.66f, w * 0.36f), Offset(w * 0.66f, w * 0.64f), s)
            drawLine(Color.White, Offset(w * 0.82f, w * 0.24f), Offset(w * 0.82f, w * 0.76f), s)
            drawLine(Color.White, Offset(w * 0.98f, w * 0.12f), Offset(w * 0.98f, w * 0.88f), s)
        } else {
            drawLine(Color.White, Offset(w * 0.66f, w * 0.34f), Offset(w, w * 0.66f), s)
            drawLine(Color.White, Offset(w, w * 0.34f), Offset(w * 0.66f, w * 0.66f), s)
        }
    }
}

/** Széles eredménysáv a kép tetején, a csapatok színeivel. */
@Composable
internal fun ScoreBar(home: String, away: String, watch: PitchWatch, frame: PitchFrame, modifier: Modifier) {
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Row(modifier = Modifier.fillMaxSize()) {
                TeamHalf(home, Color(frame.homeColor), true, Modifier.weight(1f))
                TeamHalf(away, Color(frame.awayColor), false, Modifier.weight(1f))
            }
            Box(
                modifier = Modifier.align(Alignment.Center).width(104.dp).height(48.dp).clip(Skewed(11.dp)).background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${frame.homeGoals} : ${frame.awayGoals}", color = Color(0xFF0B1A14),
                    fontSize = 28.sp, fontWeight = FontWeight.Black, maxLines = 1
                )
            }
        }
        Box(
            modifier = Modifier.clip(Skewed(6.dp)).background(Color(0xFFFFB020)).padding(horizontal = 16.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(statusText(watch, frame), color = Color(0xFF0B1A14), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
    }
}

@Composable
private fun TeamHalf(name: String, team: Color, left: Boolean, modifier: Modifier) {
    val deep = Color(
        red = team.red * 0.58f, green = team.green * 0.58f, blue = team.blue * 0.58f
    )
    // A név alatt az eredeti szín marad, csak a kép széle sötétebb
    val shades = if (left) listOf(deep, team, team) else listOf(team, team, deep)
    Box(
        modifier = modifier.height(48.dp).background(Brush.horizontalGradient(shades))
            .padding(start = if (left) 10.dp else 56.dp, end = if (left) 56.dp else 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name, color = onTeam(team), fontSize = if (name.length > 13) 13.sp else if (name.length > 9) 16.sp else 19.sp,
            fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun statusText(watch: PitchWatch, frame: PitchFrame): String = when {
    watch.failures >= 3 -> "Nincs kapcsolat"
    LivePitch.isSummary(frame) -> frame.title
    else -> clockText(frame)
}

/** Tévés eredményjelző a kép sarkában. */
@Composable
private fun ScoreBug(match: Match, watch: PitchWatch, frame: PitchFrame, modifier: Modifier) {
    val plate = Skewed(6.dp)
    Row(
        modifier = modifier.height(30.dp).clip(plate).background(Color(0xFF0B1A14)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(12.dp).height(30.dp).background(Color(frame.homeColor)))
        BugText(LivePitch.code(TeamNames.display(match.homeTeam)), Color.White, 13)
        Box(Modifier.height(30.dp).clip(plate).background(Color.White), contentAlignment = Alignment.Center) {
            BugText("${frame.homeGoals} : ${frame.awayGoals}", Color(0xFF0B1A14), 16)
        }
        BugText(LivePitch.code(TeamNames.display(match.awayTeam)), Color.White, 13)
        Box(Modifier.height(30.dp).clip(plate).background(Color(frame.awayColor))) {
            Box(
                Modifier.padding(start = 6.dp).height(30.dp).clip(plate).background(Color(0xFFFFB020)),
                contentAlignment = Alignment.Center
            ) {
                BugText(
                    statusText(watch, frame),
                    Color(0xFF0B1A14), 13
                )
            }
        }
    }
}

@Composable
private fun BugText(text: String, color: Color, size: Int) {
    Text(
        text, modifier = Modifier.padding(horizontal = 10.dp), color = color,
        fontSize = size.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
    )
}

/** Mi valódi a képen. */
@Composable
internal fun SceneNote(frame: PitchFrame, soft: Color, modifier: Modifier) {
    if (PitchStyle.broadcast && !LivePitch.isSummary(frame)) {
        Text(
            if (TvMatch.spot(frame).estimated) "A labda helye most becslés a helyzetből. A passzok és a játékosok mozgása szemléltetés."
            else "A labda minden új adatnál a valódi helyére kerül. Közben a passzok és a játékosok mozgása szemléltetés.",
            modifier = modifier.padding(top = 8.dp), color = soft, fontSize = 11.sp
        )
        // A CC BY engedély feltétele a készítő megnevezése
        if (CrowdSoundSetting.on) {
            Text(
                "Hangok: paulw2k (CC BY 4.0) és blaukreuz (CC0), freesound.org, vágott változat.",
                modifier = modifier.padding(top = 3.dp), color = soft, fontSize = 11.sp
            )
        }
    }
}

/** A két nézet közti váltó. */
@Composable
internal fun SceneSwitch(context: Context, ink: Color, box: Color) {
    Row(
        modifier = Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(box),
        horizontalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        listOf(true to "Közvetítés", false to "Stadion").forEach { (value, name) ->
            val on = PitchStyle.broadcast == value
            Text(
                name,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (on) Color(0xFF14703A) else Color.Transparent)
                    .clickable { PitchStyle.choose(context, value) }.padding(vertical = 11.dp),
                color = if (on) Color.White else ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
            )
        }
    }
}
