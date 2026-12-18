package com.example.tippscores.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchResult
import com.example.tippscores.domain.Director
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.PitchHeat
import com.example.tippscores.domain.ShowGoal
import com.example.tippscores.notifications.AppForeground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Gold = Color(0xFFFFB020)
private val Night = Color(0xFF0B1A14)
private val Plate = Color(0xFF12301F)
private val Pale = Color(0xFFC9DAD1)

/** Egy kapcsolás adatai az átvezetőhöz. */
private class Wipe(val match: Match, val look: ShowLook, val score: String, val reason: String, val goal: Boolean)

/** Egy figyelt pálya legutóbbi képe. [before]: az utolsó gól előtti kép, [goalAt]: mikor láttuk a gólt. */
private class Scout(val frame: PitchFrame, val heat: PitchHeat.Heat?, val before: PitchFrame?, val goalAt: Long, val at: Long)

/** Ennél régebbi kép már nem élő: ilyen pályára nem kapcsolunk. */
private const val STALE_MS = 70_000L
private const val GOAL_NEWS_MS = 60_000L

private fun fresh(s: Scout?, now: Long) = s != null && now - s.at < STALE_MS

/**
 * Rendező mód: mint a tévés körkapcsolás. Egyetlen lekéréssel az összes élő meccset figyeli, és magától arra a pályára
 * vált, ahol történik valami; gólnál visszajátszást is ad. Sűrűbben csak az adásban lévő meccset kérdezi.
 */
@Composable
fun DirectorView(
    matches: List<Match>,
    /** Ha nem null, csak ezek a meccsek (az Esti műsorból). */
    only: Set<String>?,
    active: Boolean, fetch: suspend (Match) -> PitchResult, onStop: () -> Unit, onOpenMatch: (Match) -> Unit
) {
    val context = LocalContext.current
    val live = remember(matches, only) { matches.filter { it.isLive && (only == null || it.id in only) }.distinctBy { it.id } }
    val slips by produceState(initialValue = emptyList<Slip>(), active) {
        while (active) {
            value = try {
                withContext(Dispatchers.IO) { SlipStore(context).slips() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("Director", e)
                value
            }
            delay(30_000L)
        }
    }
    val mine = remember(slips, live) {
        val onSlip = slips.filter { it.status == SlipStatus.OPEN }.flatMap { it.legs }.map { it.matchId }.toSet()
        live.filter { it.isFavorite || it.id in onSlip }.map { it.id }.toSet()
    }
    val director = remember { Director() }
    val scouts = remember { mutableStateMapOf<String, Scout>() }
    var tries by remember { mutableStateOf(0) }
    var onAir by remember { mutableStateOf<String?>(null) }
    var goalFor by remember { mutableStateOf<String?>(null) }
    var reason by remember { mutableStateOf("") }
    var locked by remember { mutableStateOf(false) }
    var wipe by remember { mutableStateOf<Wipe?>(null) }
    var replay by remember { mutableStateOf<String?>(null) }
    var order by remember { mutableStateOf<List<String>>(emptyList()) }
    val list by rememberUpdatedState(live)
    val own by rememberUpdatedState(mine)
    val open by rememberUpdatedState(slips)
    val portrait = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
    val upright by rememberUpdatedState(portrait)

    fun accept(m: Match, frame: PitchFrame) {
        val old = scouts[m.id]
        // A két forrás közül mindig a frissebb számít, különben az állás ide-oda ugrálna
        if (old == null || frame.updatedTs <= 0L || frame.updatedTs >= old.frame.updatedTs) {
            val now = System.currentTimeMillis()
            val goal = old != null && frame.homeGoals + frame.awayGoals > old.frame.homeGoals + old.frame.awayGoals
            scouts[m.id] = Scout(
                frame, PitchHeat.track(pitchKey(m), frame), if (goal) old?.frame else old?.before, if (goal) now else old?.goalAt ?: 0L, now
            )
        }
    }

    // A telefon letéve se sötétüljön el; a visszajátszás a végén kikapcsolná, ezért utána újra kérjük
    val view = LocalView.current
    val show = MatchShow.item
    LaunchedEffect(show, active) { if (show == null) view.keepScreenOn = active }
    DisposableEffect(view) { onDispose { view.keepScreenOn = false } }

    // Felderítés: az összes élő meccs egy lekéréssel; ha az nem megy, a hat legfontosabb egyenként
    LaunchedEffect(active) {
        var misses = 0
        while (active) {
            if (AppForeground.inForeground && list.isNotEmpty()) {
                val now = list
                val all = PitchSource.fetchAll?.invoke(now)
                if (!all.isNullOrEmpty()) {
                    misses = 0
                    now.forEach { m -> all[m.id]?.let { accept(m, it) } }
                } else if (++misses >= 2) {
                    LivePitch.choose(now, open, true).forEach { m -> fetch(m).frame?.let { accept(m, it) } }
                }
                tries++
            }
            delay(if (list.isEmpty()) 3_000L else if (BatterySaver.active) 24_000L else 12_000L)
        }
    }

    LaunchedEffect(active) {
        while (active) {
            // Amíg egy jelenet megy, nem vágunk alá
            if (MatchShow.item == null && FullStadium.item == null && wipe == null) {
                val now = System.currentTimeMillis()
                val feeds = list.map { m ->
                    val s = scouts[m.id]
                    Director.Feed(m.id, if (fresh(s, now)) s?.frame else null, s?.heat?.rate ?: 0f, m.id in own)
                }
                val cut = director.step(now, feeds, locked)
                val match = cut?.let { c -> list.firstOrNull { it.id == c.id } }
                val frame = match?.let { scouts[it.id]?.frame }
                if (cut != null && match != null && frame != null) {
                    reason = cut.reason
                    if (cut.id != onAir) {
                        if (onAir == null) onAir = cut.id
                        else wipe = Wipe(
                            match, ShowLook(frame.homeColor, frame.awayColor), "${frame.homeGoals} : ${frame.awayGoals}", cut.reason, cut.goal
                        )
                    }
                    if (cut.goal) replay = cut.id
                }
            }
            delay(500L)
        }
    }

    // A többi pálya sorrendje ritkán változik, hogy ne koppints mellé
    LaunchedEffect(active) {
        var round = 0
        while (active) {
            order = list.map { it.id }.sortedWith(compareBy({ if (it in own) 0 else 1 }, { -(scouts[it]?.heat?.level ?: 0) }))
            round++
            delay(if (round < 5) 3_000L else 45_000L)
        }
    }

    val match = matches.firstOrNull { it.id == onAir }
    // Minden kapcsolásnál új figyelő indul a már ismert képpel; gólnál a gól előtti állásból, így azt is megünnepli
    val watch = remember(match?.id) {
        match?.let { m ->
            PitchWatch(m).also { w -> scouts[m.id]?.let { s -> w.seed(s.frame, if (goalFor == m.id) s.before ?: s.frame else s.frame) } }
        }
    }
    LaunchedEffect(watch, active) { if (active && watch != null) watch.run(context, fetch, if (goalFor == onAir) 1_300L else 200L) }
    val frame = watch?.result?.frame
    LaunchedEffect(frame) { if (match != null && frame != null) accept(match, frame) }
    val onWatch by rememberUpdatedState(watch)

    LaunchedEffect(replay) {
        val id = replay
        if (id != null) {
            // Előbb a gólrobbanás és az ünneplés, utána a visszajátszás
            delay(6_500L)
            while (GoalBlast.item != null || wipe != null) delay(300L)
            val m = list.firstOrNull { it.id == id }
            val w = onWatch
            val f = w?.result?.frame
            val known = f != null && ShowGoal.latest(f, w.goalSide) != null
            if (active && upright && onAir == id && m != null && w != null && known && PitchStyle.broadcast && MatchShow.item == null) {
                MatchShow.show(m, w, MatchShow.Kind.REPLAY, seconds = 8f)
            }
            replay = null
        }
    }

    fun choose(id: String) {
        director.pick(System.currentTimeMillis(), id)
        goalFor = null
        onAir = id
        reason = "Te választottad"
        replay = null
    }

    val now = System.currentTimeMillis()
    val seen = live.filter { fresh(scouts[it.id], now) }
    Box(modifier = Modifier.fillMaxSize().background(Stage.Back).clipToBounds()) {
        if (portrait) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopLine(seen.size, onStop)
                Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                    if (match != null && watch != null && frame != null) {
                        key(match.id) { LiveScene(match, watch, frame) }
                        if (reason.isNotEmpty()) {
                            Text(
                                reason, modifier = Modifier.padding(start = 16.dp, top = 10.dp), color = Gold, fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold, maxLines = 1
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            PlateButton(if (locked) "Itt maradunk" else "Maradj itt", locked, Modifier.weight(1f)) { locked = !locked }
                            PlateButton("Meccs oldala", false, Modifier.weight(1f)) { onOpenMatch(match) }
                        }
                        Tips(match, watch)
                    } else {
                        Text(
                            when {
                                live.isEmpty() -> "Most nincs élő meccs, amit kapcsolgatni lehetne. Ha elindul egy, itt magától adásba kerül."
                                tries >= 3 -> "Most egyik élő meccshez sincs pályaadat. Figyelek tovább, és ha jön, kapcsolok."
                                else -> "Felvesszük a kapcsolatot a pályákkal…"
                            },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 90.dp),
                            color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center
                        )
                    }
                    val rest = seen.filter { it.id != onAir }.sortedBy { m -> order.indexOf(m.id).let { if (it < 0) Int.MAX_VALUE else it } }
                    if (rest.isNotEmpty() && match != null) {
                        Text(
                            "A többi pályán", modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp),
                            color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold
                        )
                        rest.forEach { m ->
                            key(m.id) { scouts[m.id]?.let { s -> Other(m, s, m.id in mine, now - s.goalAt < GOAL_NEWS_MS) { choose(m.id) } } }
                        }
                    }
                    if (match != null) {
                        val dark = live.size - seen.size
                        Text(
                            (if (dark > 0) "További $dark élő meccshez a StatPal most nem ad pályaadatot. " else "") +
                                "Az adat miatt a kapcsolás a valósághoz képest 15-30 másodpercet késhet.",
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), color = Pale, fontSize = 12.sp
                        )
                    }
                }
            }
        } else if (match != null && watch != null && frame != null) {
            // Fekve tévéként: csak a kép, felül a vezérlés
            key(match.id) { LiveScene(match, watch, frame, fill = true) }
            Row(modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                PlateButton(if (locked) "Itt maradunk" else "Maradj itt", locked, Modifier.width(150.dp)) { locked = !locked }
                PlateButton("Kilépés", false, Modifier.width(110.dp), onStop)
            }
        }
        val w = wipe
        if (w != null) {
            WipeScene(
                w,
                onCovered = {
                    goalFor = if (w.goal) w.match.id else null
                    onAir = w.match.id
                },
                onDone = { if (wipe === w) wipe = null }
            )
        }
    }
}

@Composable
private fun TopLine(count: Int, onStop: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "‹", modifier = Modifier.clickable(onClick = onStop).padding(horizontal = 20.dp, vertical = 10.dp)
                .semantics { contentDescription = "Kilépés a Rendező módból" },
            color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold
        )
        Text("Rendező mód", modifier = Modifier.weight(1f), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
        Text("$count pálya", color = Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** A nézett meccsre szóló tippek állása. */
@Composable
private fun Tips(match: Match, watch: PitchWatch) {
    val frame = watch.result?.frame
    val record = LivePitch.merge(frame?.record, LiveCountsCache.get(match.id))
    val tracks = if (frame == null) emptyList() else LivePitch.tracks(watch.slips, match.id, frame.homeGoals, frame.awayGoals, record)
    tracks.take(3).forEach { t ->
        Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t.label, modifier = Modifier.weight(1f), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.status, color = trackTone(t, Stage.colors), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
    }
}

/** Egy másik meccs sora; koppintásra oda kapcsolunk. */
@Composable
private fun Other(m: Match, scout: Scout, own: Boolean, goal: Boolean, onClick: () -> Unit) {
    val frame = scout.frame
    val home = TeamNames.display(m.homeTeam)
    val away = TeamNames.display(m.awayTeam)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).height(58.dp).clip(Skewed(10.dp)).background(Plate)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(22.dp).height(58.dp).background(Color(frame.homeColor)))
        Spacer(Modifier.width(6.dp).height(58.dp).background(Color(frame.awayColor)))
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
            Text("$home – $away", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (if (own) "★ " else "") + if (goal) "Gól!" else PitchHeat.caption(frame, home, away),
                color = if (goal) Gold else Pale, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Column(modifier = Modifier.padding(end = 24.dp), horizontalAlignment = Alignment.End) {
            Text(
                "${frame.homeGoals} : ${frame.awayGoals}",
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1
            )
            Text(if (LivePitch.isSummary(frame)) frame.title else clockText(frame), color = Gold, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/** „Kapcsolunk!”: a két csapat színe összecsap a képen, alatta cserélődik a pálya. */
@Composable
private fun WipeScene(wipe: Wipe, onCovered: () -> Unit, onDone: () -> Unit) {
    val time = sceneClock(wipe, null)
    val holder = remember { MagazineHolder() }
    val home = TeamNames.display(wipe.match.homeTeam)
    val away = TeamNames.display(wipe.match.awayTeam)
    LaunchedEffect(wipe) {
        delay((MagazineRenderer.COVER_S * 1000).toLong() + 60L)
        onCovered()
        delay(((MagazineRenderer.WIPE_S - MagazineRenderer.COVER_S) * 1000).toLong())
        onDone()
    }
    Canvas(modifier = Modifier.fillMaxSize().semantics { contentDescription = "Kapcsolunk: $home – $away, ${wipe.reason}" }) {
        val t = time.value
        val renderer = holder.of(size.width, size.height)
        drawIntoCanvas { renderer.wipe(it.nativeCanvas, t, wipe.look, home, away, wipe.score, wipe.reason, wipe.goal) }
    }
}

internal class MagazineHolder {
    private var renderer: MagazineRenderer? = null
    private var width = 0f
    private var height = 0f

    fun of(w: Float, h: Float): MagazineRenderer {
        val old = renderer
        if (old != null && width == w && height == h) return old
        width = w
        height = h
        return MagazineRenderer(w, h).also { renderer = it }
    }
}

/** Ferde gomb a Meccsest képernyőin. */
@Composable
internal fun PlateButton(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Text(
        text,
        modifier = modifier.clip(Skewed(8.dp)).background(if (on) Gold else Color(0xFF1B3F31)).clickable(onClick = onClick).padding(vertical = 13.dp, horizontal = 14.dp),
        color = if (on) Night else Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1
    )
}
