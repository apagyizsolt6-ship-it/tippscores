package com.example.tippscores.ui.components

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.remote.StatpalLogoCache
import com.example.tippscores.domain.GoalScene
import com.example.tippscores.domain.IntroScene
import com.example.tippscores.domain.LiveComfort
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.MatchFinale
import com.example.tippscores.domain.ShowGoal
import com.example.tippscores.ui.theme.AppColorScheme
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Gold = Color(0xFFFFB020)
private val Night = Color(0xFF06140F)
private val Pale = Color(0xFFC9DAD1)

/** A látványos, teljes képernyős jelenetek kérése: meccsnyitó, gól-visszajátszás, gólkártya. */
object MatchShow {
    enum class Kind { INTRO, REPLAY, CARD, SUMMARY }

    /** [seconds]: ennyi idő után magától bezárul (a Rendező visszajátszása). */
    class Item(val match: Match, val watch: PitchWatch, val kind: Kind, val seconds: Float? = null)

    var item: Item? by mutableStateOf(null)
        private set

    private val greeted = HashSet<String>()
    private val ended = HashSet<String>()

    fun show(match: Match, watch: PitchWatch, kind: Kind, seconds: Float? = null) {
        if (kind == Kind.INTRO) greeted += match.id + match.homeTeam
        item = Item(match, watch, kind, seconds)
    }

    /** A meccs első perceiben egyszer magától elindul a nyitó, ha megvan a két kezdőcsapat. */
    suspend fun welcome(match: Match, watch: PitchWatch, owner: String) {
        val key = match.id + match.homeTeam
        val minute = watch.result?.frame?.minute ?: return
        if (minute > WELCOME_MINUTE || !PitchStyle.broadcast || BatterySaver.active || key in greeted) return
        if (TvExtras.of(match)?.complete != true) return
        if (item == null && FullStadium.item == null && FullStadium.screen == owner && greeted.add(key)) {
            item = Item(match, watch, Kind.INTRO)
        }
    }

    /** Meccs végén egyszer magától megjelenik az összefoglaló, ha nincs más a képernyőn. */
    fun finale(match: Match, watch: PitchWatch, owner: String) {
        if (PitchStyle.broadcast && item == null && FullStadium.item == null && FullStadium.screen == owner &&
            ended.add(match.id + match.homeTeam)
        ) item = Item(match, watch, Kind.SUMMARY)
    }

    fun close() {
        item = null
    }

    private const val WELCOME_MINUTE = 5
}

/** Gombok a kép alatt: nyitó, és gól után a visszajátszás és a kártya. */
@Composable
internal fun ShowButtons(match: Match, watch: PitchWatch, frame: PitchFrame, colors: AppColorScheme, modifier: Modifier) {
    if (PitchStyle.broadcast) {
        val goal = remember(frame, watch.goalSide) { ShowGoal.latest(frame, watch.goalSide) }
        val fresh = watch.alert == "Gól!"
        Row(modifier = modifier.fillMaxWidth().padding(top = 10.dp)) {
            if (goal != null) {
                ShowButton("Gól újra", if (fresh) Gold else colors.chipBackground, if (fresh) Night else colors.primaryText) {
                    MatchShow.show(match, watch, MatchShow.Kind.REPLAY)
                }
                ShowButton("Gólkártya", colors.chipBackground, colors.primaryText) {
                    MatchShow.show(match, watch, MatchShow.Kind.CARD)
                }
            }
            if (frame.finished) {
                ShowButton("Összefoglaló", Gold, Night) { MatchShow.show(match, watch, MatchShow.Kind.SUMMARY) }
            } else {
                ShowButton(if (goal != null) "Nyitó" else "Meccsnyitó", colors.chipBackground, colors.primaryText) {
                    MatchShow.show(match, watch, MatchShow.Kind.INTRO)
                }
            }
        }
    }
}

@Composable
private fun RowScope.ShowButton(name: String, box: Color, ink: Color, onClick: () -> Unit) {
    Text(
        name,
        modifier = Modifier.weight(1f).clip(Skewed(8.dp)).background(box).clickable(onClick = onClick).padding(vertical = 13.dp),
        color = ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1
    )
}

/** Minden más fölött jelenik meg, ezért a MainActivity rajzolja ki. */
@Composable
fun MatchShowScreen(activity: Activity) {
    val item = MatchShow.item
    if (item != null) {
        val view = LocalView.current
        BackHandler { MatchShow.close() }
        LaunchedEffect(item) {
            val seconds = item.seconds
            if (seconds != null) {
                delay((seconds * 1000).toLong())
                if (MatchShow.item === item) MatchShow.close()
            }
        }
        DisposableEffect(item) {
            val bars = WindowCompat.getInsetsController(activity.window, view)
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
            view.keepScreenOn = true
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            onDispose {
                bars.show(WindowInsetsCompat.Type.systemBars())
                view.keepScreenOn = false
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        val frame = item.watch.result?.frame
        Surface(modifier = Modifier.fillMaxSize().clickable(enabled = false) { }, color = Night) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (frame != null) {
                    when (item.kind) {
                        MatchShow.Kind.INTRO -> Intro(item.match, frame)
                        MatchShow.Kind.REPLAY -> GoalView(item, frame, replay = true)
                        MatchShow.Kind.CARD -> GoalView(item, frame, replay = false)
                        MatchShow.Kind.SUMMARY -> Finale(item, frame)
                    }
                }
                if (item.kind != MatchShow.Kind.INTRO) {
                    CloseButton(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun CloseButton(modifier: Modifier) {
    Canvas(
        modifier = modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xB806140F))
            .clickable { MatchShow.close() }.padding(16.dp).semantics { contentDescription = "Bezárás" }
    ) {
        val s = 2.5.dp.toPx()
        drawLine(Color.White, Offset(0f, 0f), Offset(size.width, size.height), s)
        drawLine(Color.White, Offset(size.width, 0f), Offset(0f, size.height), s)
    }
}

/** A jelenet órája másodpercben; a [turn] változásakor újraindul, [loop] másodpercenként ismétlődik. */
@Composable
internal fun sceneClock(turn: Any?, loop: Float?): State<Float> {
    val time = remember(turn) { mutableStateOf(0f) }
    LaunchedEffect(turn) {
        var start = 0L
        var last = 0L
        var gap = 15_000_000L
        var frames = 0
        var since = 0L
        while (true) {
            withFrameNanos { now ->
                if (start == 0L) start = now
                val saving = BatterySaver.active
                if (last == 0L || now - last >= LiveComfort.frameGap(gap, saving, still = false)) {
                    if (saving) frames = 0
                    if (frames == 0) since = now
                    // Ha a telefon nem bírja a 60 képet, 30-ra vált, hogy egyenletes maradjon
                    if (++frames > 60) {
                        if (gap < 20_000_000L && (now - since) / 60 > 23_000_000L) gap = 30_000_000L
                        frames = 0
                    }
                    last = now
                    val t = (now - start) / 1e9f
                    time.value = if (loop != null) t % loop else t
                }
            }
        }
    }
    return time
}

internal class ShowHolder {
    private var renderer: ShowRenderer? = null
    private var width = 0f
    private var height = 0f

    fun of(w: Float, h: Float): ShowRenderer {
        val old = renderer
        if (old != null && width == w && height == h) return old
        width = w
        height = h
        return ShowRenderer(w, h).also { renderer = it }
    }
}

// ================================================================
// MECCSNYITÓ
// ================================================================

@Composable
private fun Intro(match: Match, frame: PitchFrame) {
    val home = TeamNames.display(match.homeTeam)
    val away = TeamNames.display(match.awayTeam)
    val extra by produceState<TvExtras.Extra?>(initialValue = null, match.id) { value = TvExtras.of(match) }
    val lineups = extra?.complete == true
    var scene by remember { mutableStateOf(IntroScene.TITLE) }
    val time = sceneClock(scene, null)
    val look = remember(frame.homeColor, frame.awayColor, extra) {
        ShowLook(frame.homeColor, frame.awayColor, extra?.homeNumbers.orEmpty(), extra?.awayNumbers.orEmpty())
    }
    val ready by rememberUpdatedState(lineups)
    LaunchedEffect(scene) {
        delay((scene.seconds * 1000).toLong())
        val next = scene.next(ready)
        if (next != null) scene = next else MatchShow.close()
    }
    val holder = remember { ShowHolder() }
    Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
        Canvas(
            modifier = Modifier.fillMaxSize()
                .semantics { contentDescription = "Meccsnyitó: $home és $away felsorakozik a pályán" }
        ) {
            val t = time.value
            val renderer = holder.of(size.width, size.height)
            drawIntoCanvas {
                val c = it.nativeCanvas
                renderer.intro(c, scene, (t / scene.seconds).coerceAtMost(1f), t, look)
                val e = extra
                if (e != null && (scene == IntroScene.HOME || scene == IntroScene.AWAY)) {
                    val first = scene == IntroScene.HOME
                    renderer.lineup(
                        c, 0.52f * (size.height - 54.dp.toPx()) + 54.dp.toPx(), size.height, t,
                        if (first) e.home else e.away, if (first) e.homeNames else e.awayNames,
                        if (first) e.homeNumbers else e.awayNumbers,
                        if (first) look.home else look.away, if (first) look.homeKeeper else look.awayKeeper
                    )
                }
            }
        }
        when (scene) {
            IntroScene.TITLE -> Title(match, home, away, frame, time)
            IntroScene.HOME -> TeamPlate(home, extra?.home, Color(frame.homeColor))
            IntroScene.AWAY -> TeamPlate(away, extra?.away, Color(frame.awayColor))
            IntroScene.READY -> Ready(home, away, frame)
        }
        Text(
            if (scene == IntroScene.READY) "Meccsre" else "Kihagyás",
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 10.dp).clip(RoundedCornerShape(8.dp))
                .background(Color(0xB806140F)).clickable { MatchShow.close() }.padding(horizontal = 18.dp, vertical = 13.dp),
            color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold
        )
    }
}

/** Beúszás: [from] másodpercnél indul, 0,7 másodpercig tart; 0 → 1. */
private fun arrive(time: Float, from: Float): Float {
    val k = 1f - ((time - from) / 0.7f).coerceIn(0f, 1f)
    return 1f - k * k * k
}

@Composable
private fun BoxScope.Title(match: Match, home: String, away: String, frame: PitchFrame, time: State<Float>) {
    Column(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = 64.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp)) {
            TeamBadge(
                match.homeTeam, match.homeTeamLogo, 96.dp,
                Modifier.graphicsLayer { translationX = -(1f - arrive(time.value, 0.2f)) * 200.dp.toPx() },
                country = match.leagueCountry, teamId = match.homeTeamId
            )
            Spacer(Modifier.weight(1f))
            TeamBadge(
                match.awayTeam, match.awayTeamLogo, 96.dp,
                Modifier.graphicsLayer { translationX = (1f - arrive(time.value, 0.2f)) * 200.dp.toPx() },
                country = match.leagueCountry, teamId = match.awayTeamId
            )
        }
        Spacer(Modifier.height(18.dp))
        BigPlate(
            home, Color(frame.homeColor), TextAlign.Start,
            Modifier.fillMaxWidth(0.86f).graphicsLayer { translationX = -(1f - arrive(time.value, 0.5f)) * 460.dp.toPx() }
        )
        BigPlate(
            away, Color(frame.awayColor), TextAlign.End,
            Modifier.align(Alignment.End).fillMaxWidth(0.86f)
                .graphicsLayer { translationX = (1f - arrive(time.value, 0.65f)) * 460.dp.toPx() }
        )
        Text(
            match.leagueName,
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp, start = 20.dp, end = 20.dp)
                .graphicsLayer { alpha = arrive(time.value, 1.3f) },
            color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2
        )
    }
}

@Composable
private fun BigPlate(name: String, team: Color, align: TextAlign, modifier: Modifier) {
    Text(
        name,
        modifier = modifier.clip(Skewed(13.dp)).background(team).padding(horizontal = 28.dp, vertical = 9.dp),
        color = onTeam(team), fontSize = if (name.length > 18) 24.sp else if (name.length > 12) 30.sp else 40.sp,
        fontWeight = FontWeight.Black, textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun TeamPlate(name: String, formation: String?, team: Color) {
    Column(modifier = Modifier.fillMaxSize()) {
        Spacer(Modifier.weight(0.52f))
        Row(
            modifier = Modifier.fillMaxWidth().height(54.dp).background(team).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                name, modifier = Modifier.weight(1f), color = onTeam(team),
                fontSize = if (name.length > 16) 21.sp else 27.sp, fontWeight = FontWeight.Black,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (formation != null) Text(formation, color = onTeam(team), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        // A maradékot a vászon tölti ki a felállással; a sáv 52%-nál kezdődik
        Spacer(Modifier.weight(0.48f))
    }
}

@Composable
private fun BoxScope.Ready(home: String, away: String, frame: PitchFrame) {
    val minute = frame.minute ?: 0
    Column(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 60.dp)) {
        Text(
            if (minute <= 2) "Kezdődik a meccs!" else if (LivePitch.isSummary(frame)) frame.title else "Élőben, $minute. perc",
            color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black
        )
        if (minute > 2) {
            Text(
                "$home ${frame.homeGoals} : ${frame.awayGoals} $away", modifier = Modifier.padding(top = 4.dp),
                color = Pale, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2
            )
        }
        BigChances(frame, home, away, Stage.colors, Modifier.padding(top = 18.dp))
    }
}

// ================================================================
// GÓL: VISSZAJÁTSZÁS ÉS KÁRTYA
// ================================================================

@Composable
private fun GoalView(item: MatchShow.Item, frame: PitchFrame, replay: Boolean) {
    val match = item.match
    // A megnyitáskori gól marad, akkor is, ha közben új esik
    val first = remember(item) { ShowGoal.latest(frame, item.watch.goalSide) }
    val spot = remember(item) { item.watch.shotFrom }
    var goal by remember(item) { mutableStateOf(first) }
    LaunchedEffect(item) {
        val base = first
        if (base != null) {
            // A gólszerző az adatban fél-két perccel a gól után jelenik meg
            var tries = 0
            while (tries < 12 && goal?.player == null) {
                if (tries > 0) delay(12_000L)
                tries++
                try {
                    val events = withContext(Dispatchers.IO) { TvExtras.events?.invoke(match) }.orEmpty()
                    val named = ShowGoal.named(base, events)
                    val extra = TvExtras.of(match)
                    goal = named.copy(
                        number = if (named.own || extra == null) null
                        else if (named.home) ShowGoal.number(named.player, extra.homeNames, extra.homeNumbers)
                        else ShowGoal.number(named.player, extra.awayNames, extra.awayNumbers)
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("GoalView", e)
                }
            }
        }
    }
    val now = goal
    if (now == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Ehhez a meccshez most nincs góladat.", color = Color.White, fontSize = 16.sp)
        }
    } else {
        val look = remember(frame.homeColor, frame.awayColor) { ShowLook(frame.homeColor, frame.awayColor) }
        if (replay) Replay(item, now, spot, look) else Card(item, now, spot, look)
    }
}

@Composable
private fun Replay(item: MatchShow.Item, goal: ShowGoal, spot: Pair<Float, Float>?, look: ShowLook) {
    val home = TeamNames.display(item.match.homeTeam)
    val away = TeamNames.display(item.match.awayTeam)
    var side by remember { mutableStateOf(false) }
    var turn by remember { mutableStateOf(0) }
    val time = sceneClock(turn, GoalScene.LENGTH_S + 0.6f)
    val scene = remember(goal.number, goal.penalty, spot) { GoalScene.of(spot, goal.home, goal) }
    val holder = remember { ShowHolder() }
    val team = Color(if (goal.home) look.home else look.away)
    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            Canvas(
                modifier = Modifier.fillMaxSize().semantics { contentDescription = "A gól visszajátszása animációval" }
            ) {
                val t = time.value
                val renderer = holder.of(size.width, size.height)
                val k = GoalScene.pace((t / GoalScene.LENGTH_S).coerceAtMost(1f))
                drawIntoCanvas { renderer.replay(it.nativeCanvas, scene, k, t, side, goal, look) }
            }
            Text(
                "Visszajátszás",
                modifier = Modifier.align(Alignment.TopStart).padding(top = 14.dp, start = 12.dp).clip(Skewed(8.dp)).background(Gold)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                color = Night, fontSize = 16.sp, fontWeight = FontWeight.Black
            )
        }
        Row(modifier = Modifier.fillMaxWidth().height(84.dp).background(team), verticalAlignment = Alignment.CenterVertically) {
            val number = goal.number
            if (number != null) {
                Box(
                    modifier = Modifier.width(104.dp).height(84.dp).clip(Skewed(16.dp)).background(Color(0x47000000)),
                    contentAlignment = Alignment.Center
                ) { Text(number, color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Black, maxLines = 1) }
            }
            Column(modifier = Modifier.weight(1f).padding(start = 18.dp, end = 12.dp)) {
                val name = goal.player?.let { ShowGoal.shortName(it) } ?: if (goal.home) home else away
                Text(
                    name, color = onTeam(team), fontSize = if (name.length > 13) 22.sp else 30.sp, fontWeight = FontWeight.Black,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (goal.minute != null) "${goal.title} a ${goal.minute}. percben" else goal.title,
                    color = onTeam(team), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                )
            }
        }
        Column(modifier = Modifier.fillMaxWidth().background(Night).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScoreName(home, TextAlign.Start, Modifier.weight(1f))
                Text("${goal.homeGoals} : ${goal.awayGoals}", color = Gold, fontSize = 34.sp, fontWeight = FontWeight.Black, maxLines = 1)
                ScoreName(away, TextAlign.End, Modifier.weight(1f))
            }
            Canvas(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp).height(5.dp)) {
                drawRect(Color(0xFF25483A))
                drawRect(Gold, Offset(0f, 0f), Size(size.width * (time.value / GoalScene.LENGTH_S).coerceAtMost(1f), size.height))
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                Choice("Kapu mögül", !side, Modifier.weight(1f)) { side = false; turn++ }
                Choice("Oldalról", side, Modifier.weight(1f)) { side = true; turn++ }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Choice("Még egyszer", false, Modifier.weight(1f)) { turn++ }
                Choice("Gólkártya", false, Modifier.weight(1f)) { MatchShow.show(item.match, item.watch, MatchShow.Kind.CARD) }
            }
            Text(
                if (spot != null && !goal.penalty) "Animáció, nem a valódi felvétel. A lövés a labda utolsó ismert helyéről indul."
                else "Animáció, nem a valódi felvétel.",
                modifier = Modifier.padding(top = 10.dp), color = Pale, fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun ScoreName(name: String, align: TextAlign, modifier: Modifier) {
    Text(
        name, modifier = modifier, color = Color.White, fontSize = if (name.length > 12) 15.sp else 19.sp,
        fontWeight = FontWeight.ExtraBold, textAlign = align, maxLines = 2, overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun Choice(name: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Text(
        name,
        modifier = modifier.clip(Skewed(9.dp)).background(if (on) Gold else Color(0xFF1B3F31)).clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        color = if (on) Night else Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center, maxLines = 1
    )
}

@Composable
private fun Card(item: MatchShow.Item, goal: ShowGoal, spot: Pair<Float, Float>?, look: ShowLook) {
    val context = LocalView.current.context
    val scope = rememberCoroutineScope()
    val match = item.match
    val picture by produceState<Bitmap?>(initialValue = null, goal) {
        value = withContext(Dispatchers.Default) {
            try {
                drawCard(context, match, goal, spot, look)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                AppLog.warn("GoalCard", e)
                null
            }
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 66.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.weight(1f).aspectRatio(CARD_W / CARD_H.toFloat()), contentAlignment = Alignment.Center) {
            val p = picture
            if (p != null) {
                Image(
                    p.asImageBitmap(), contentDescription = "Gólkártya",
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                )
            } else Text("Készül a kártya…", color = Pale, fontSize = 15.sp)
        }
        if (goal.player == null) {
            Text(
                "A gólszerző neve még nem érkezett meg. Ha megjön, magától rákerül.",
                modifier = Modifier.padding(top = 10.dp), color = Pale, fontSize = 13.sp, textAlign = TextAlign.Center
            )
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            Choice("Küldés", true, Modifier.weight(1f)) {
                picture?.let { p -> scope.launch { share(context, p, "golkartya.png") } }
            }
            if (Build.VERSION.SDK_INT >= 29) {
                Choice("Mentés képként", false, Modifier.weight(1f)) {
                    picture?.let { p -> scope.launch { save(context, p) } }
                }
            }
        }
    }
}

// ================================================================
// MECCS VÉGE
// ================================================================

/** Ennyi hely marad alul a gomboknak (390 egység széles képhez mérve). */
private const val FINALE_BUTTONS = 92f

@Composable
private fun Finale(item: MatchShow.Item, frame: PitchFrame) {
    val context = LocalView.current.context
    val scope = rememberCoroutineScope()
    val match = item.match
    val events by produceState(initialValue = emptyList<MatchEvent>(), item) {
        try {
            value = withContext(Dispatchers.IO) { TvExtras.events?.invoke(match) }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("Finale", e)
        }
    }
    val data = remember(frame, events, item.watch.slips) { MatchFinale.of(frame, match, events, item.watch.slips) }
    val look = remember(frame.homeColor, frame.awayColor) { ShowLook(frame.homeColor, frame.awayColor) }
    val words = remember(match) {
        ShowRenderer.FinaleText(TeamNames.display(match.homeTeam), TeamNames.display(match.awayTeam), match.leagueName)
    }
    val wave = remember(item.watch.samples, frame) {
        val bars = LivePitch.momentum(item.watch.samples).map { Triple(it.start, it.end, it.value) }
        ShowRenderer.FinaleWave(bars, maxOf(90, bars.lastOrNull()?.second ?: 0, data.goals.maxOfOrNull { it.first } ?: 0))
    }
    val time = sceneClock(item, null)
    val holder = remember { ShowHolder() }
    Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
        Canvas(
            modifier = Modifier.fillMaxSize().semantics {
                contentDescription = "Vége: ${words.home} ${data.homeGoals} : ${data.awayGoals} ${words.away}"
            }
        ) {
            val t = time.value
            val renderer = holder.of(size.width, size.height)
            drawIntoCanvas { renderer.finale(it.nativeCanvas, t, data, look, words, wave, FINALE_BUTTONS, share = false) }
        }
        Row(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 18.dp)) {
            Choice("Kép küldése", true, Modifier.weight(1f)) {
                scope.launch {
                    val picture = withContext(Dispatchers.Default) {
                        try {
                            Bitmap.createBitmap(CARD_W, STORY_H, Bitmap.Config.ARGB_8888).also {
                                ShowRenderer(CARD_W.toFloat(), STORY_H.toFloat())
                                    .finale(android.graphics.Canvas(it), 5f, data, look, words, wave, 34f, share = true)
                            }
                        } catch (e: Throwable) {
                            AppLog.warn("Finale", e)
                            null
                        }
                    }
                    if (picture != null) share(context, picture, "meccsvege.png")
                }
            }
            if (ShowGoal.latest(frame, item.watch.goalSide) != null) {
                Choice("Gól újra", false, Modifier.weight(1f)) { MatchShow.show(match, item.watch, MatchShow.Kind.REPLAY) }
            }
        }
    }
}

private const val STORY_H = 1920
private const val CARD_W = 1080
private const val CARD_H = 1500

private fun drawCard(context: Context, match: Match, goal: ShowGoal, spot: Pair<Float, Float>?, look: ShowLook): Bitmap {
    val bitmap = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val home = TeamNames.display(match.homeTeam)
    val away = TeamNames.display(match.awayTeam)
    // A csapat címere, ha már letöltöttük; különben rajzolt pajzs a csapat rövidítésével
    val logo = StatpalLogoCache.cachedFile(context, if (goal.home) match.homeTeamId else match.awayTeamId)
        ?.let { BitmapFactory.decodeFile(it.path) }
    val crest: ((android.graphics.Canvas, Float, Float, Float) -> Unit)? = if (logo == null) null else { c, x, y, s ->
        val k = minOf(s / logo.width, s / logo.height)
        val w = logo.width * k
        val h = logo.height * k
        val left = x + (s - w) / 2
        val top = y + (s - h) / 2
        c.drawBitmap(logo, null, RectF(left, top, left + w, top + h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    }
    ShowRenderer(CARD_W.toFloat(), CARD_H.toFloat()).card(
        canvas, GoalScene.of(spot, goal.home, goal), goal, look,
        ShowRenderer.CardText(home, away, match.leagueName, LivePitch.code(if (goal.home) home else away)), crest
    )
    return bitmap
}

private suspend fun share(context: Context, picture: Bitmap, name: String) {
    try {
        val uri = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val file = File(dir, name)
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Kép küldése"))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.warn("GoalCard", e)
        Toast.makeText(context, "A képet most nem sikerült elküldeni.", Toast.LENGTH_LONG).show()
    }
}

/** Android 10-től a Képek mappába, külön engedély nélkül. */
private suspend fun save(context: Context, picture: Bitmap) {
    val done = try {
        withContext(Dispatchers.IO) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "tippscores-gol-${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Tippscores")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            uri != null && context.contentResolver.openOutputStream(uri)?.use {
                picture.compress(Bitmap.CompressFormat.PNG, 100, it)
            } == true
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.warn("GoalCard", e)
        false
    }
    Toast.makeText(
        context, if (done) "Elmentve a Képek / Tippscores mappába." else "A mentés most nem sikerült.", Toast.LENGTH_LONG
    ).show()
}
