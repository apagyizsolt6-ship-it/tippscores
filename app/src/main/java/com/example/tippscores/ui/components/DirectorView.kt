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
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.Director
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.PitchHeat
import com.example.tippscores.domain.ShowGoal
import kotlinx.coroutines.delay

private val Gold = Color(0xFFFFB020)
private val Night = Color(0xFF0B1A14)
private val Plate = Color(0xFF12301F)
private val Pale = Color(0xFFC9DAD1)

/** Egy kapcsolás adatai az átvezetőhöz. */
private class Wipe(val match: Match, val look: ShowLook, val score: String, val reason: String, val goal: Boolean)

/**
 * Rendező mód: mint a tévés körkapcsolás. Magától mindig arra a pályára vált, ahol történik valami; gólnál
 * visszajátszást is ad. A meccsek figyelői az Élő pályák képernyőéi, ezért külön lekérdezés nincs.
 */
@Composable
fun DirectorView(
    shown: List<Match>, watches: Map<String, PitchWatch>, active: Boolean, onStop: () -> Unit, onOpenMatch: (Match) -> Unit
) {
    val director = remember { Director() }
    var onAir by remember { mutableStateOf<String?>(null) }
    var reason by remember { mutableStateOf("") }
    var locked by remember { mutableStateOf(false) }
    var wipe by remember { mutableStateOf<Wipe?>(null) }
    var replay by remember { mutableStateOf<String?>(null) }
    val list by rememberUpdatedState(shown)
    val portrait = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
    val upright by rememberUpdatedState(portrait)

    // A telefon letéve se sötétüljön el; a visszajátszás a végén kikapcsolná, ezért utána újra kérjük
    val view = LocalView.current
    val show = MatchShow.item
    LaunchedEffect(show, active) { if (show == null) view.keepScreenOn = active }
    DisposableEffect(view) { onDispose { view.keepScreenOn = false } }

    LaunchedEffect(active) {
        while (active) {
            // Amíg egy jelenet megy, nem vágunk alá
            if (MatchShow.item == null && FullStadium.item == null && wipe == null) {
                val feeds = list.mapNotNull { m ->
                    val w = watches[m.id] ?: return@mapNotNull null
                    Director.Feed(m.id, w.result?.frame, w.heat?.rate ?: 0f, isMine(m, w))
                }
                val cut = director.step(System.currentTimeMillis(), feeds, locked)
                val match = cut?.let { c -> list.firstOrNull { it.id == c.id } }
                val frame = match?.let { watches[it.id]?.result?.frame }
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
    LaunchedEffect(replay) {
        val id = replay
        if (id != null) {
            // Előbb a gólrobbanás és az ünneplés, utána a visszajátszás
            delay(6_500L)
            while (GoalBlast.item != null || wipe != null) delay(300L)
            val match = list.firstOrNull { it.id == id }
            val watch = watches[id]
            val frame = watch?.result?.frame
            val known = frame != null && ShowGoal.latest(frame, watch.goalSide) != null
            if (active && upright && onAir == id && match != null && watch != null && known && PitchStyle.broadcast && MatchShow.item == null) {
                MatchShow.show(match, watch, MatchShow.Kind.REPLAY, seconds = 8f)
            }
            replay = null
        }
    }

    fun choose(id: String) {
        director.pick(System.currentTimeMillis(), id)
        onAir = id
        reason = "Te választottad"
        replay = null
    }

    val match = shown.firstOrNull { it.id == onAir }
    val watch = match?.let { watches[it.id] }
    val frame = watch?.result?.frame
    Box(modifier = Modifier.fillMaxSize().background(Stage.Back).clipToBounds()) {
        if (portrait) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopLine(shown.size, onStop)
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
                            if (shown.isEmpty()) "Most nincs élő meccs, amit kapcsolgatni lehetne. Ha elindul egy, itt magától adásba kerül."
                            else "Felvesszük a kapcsolatot a pályákkal…",
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 90.dp),
                            color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center
                        )
                    }
                    val rest = shown.filter { it.id != onAir }
                    if (rest.isNotEmpty() && match != null) {
                        Text(
                            "A többi pályán", modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp),
                            color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold
                        )
                        rest.forEach { m -> key(m.id) { Other(m, watches[m.id]) { choose(m.id) } } }
                    }
                    if (match != null) {
                        Text(
                            "A Rendező a StatPal adataiból dolgozik, ezért a kapcsolás a valósághoz képest 15-30 másodpercet késhet.",
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), color = Pale, fontSize = 12.sp
                        )
                    }
                }
            }
        } else if (match != null && watch != null && frame != null) {
            // Fekve tévéként: csak a kép, alul a vezérlés
            key(match.id) { LiveScene(match, watch, frame, fill = true) }
            Row(modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                PlateButton(if (locked) "Itt maradunk" else "Maradj itt", locked, Modifier.width(150.dp)) { locked = !locked }
                PlateButton("Kilépés", false, Modifier.width(110.dp), onStop)
            }
        }
        val w = wipe
        if (w != null) {
            WipeScene(w, onCovered = { onAir = w.match.id }, onDone = { if (wipe === w) wipe = null })
        }
    }
}

private fun isMine(m: Match, w: PitchWatch) =
    m.isFavorite || w.slips.any { s -> s.status == SlipStatus.OPEN && s.legs.any { it.matchId == m.id } }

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
private fun Other(m: Match, watch: PitchWatch?, onClick: () -> Unit) {
    val frame = watch?.result?.frame
    val home = TeamNames.display(m.homeTeam)
    val away = TeamNames.display(m.awayTeam)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).height(58.dp).clip(Skewed(10.dp)).background(Plate)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(22.dp).height(58.dp).background(Color(frame?.homeColor ?: 0xFF56636C.toInt())))
        Spacer(Modifier.width(6.dp).height(58.dp).background(Color(frame?.awayColor ?: 0xFF39434A.toInt())))
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
            Text("$home – $away", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                watch?.alert ?: if (frame == null) "Nincs élő kép" else PitchHeat.caption(frame, home, away),
                color = if (watch?.alert != null) Gold else Pale, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Column(modifier = Modifier.padding(end = 24.dp), horizontalAlignment = Alignment.End) {
            Text(
                "${frame?.homeGoals ?: m.homeScore ?: 0} : ${frame?.awayGoals ?: m.awayScore ?: 0}",
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1
            )
            Text(if (frame == null) m.status else if (LivePitch.isSummary(frame)) frame.title else clockText(frame), color = Gold, fontSize = 12.sp, maxLines = 1)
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
