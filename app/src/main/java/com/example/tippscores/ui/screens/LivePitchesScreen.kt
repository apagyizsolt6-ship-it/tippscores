package com.example.tippscores.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchResult
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.PitchHeat
import com.example.tippscores.ui.components.DirectorView
import com.example.tippscores.ui.components.HeatBars
import com.example.tippscores.ui.components.LivePitchCard
import com.example.tippscores.ui.components.PitchLane
import com.example.tippscores.ui.components.PitchStage
import com.example.tippscores.ui.components.PitchWatch
import com.example.tippscores.ui.components.PlateButton
import com.example.tippscores.ui.components.Stage
import com.example.tippscores.ui.components.clockText
import com.example.tippscores.ui.components.trackTone
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.SportStyle
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Az "Élő pályák" képernyő megnyitása az Élő fülről; a MainActivity jeleníti meg. */
object LivePitchesRequest {
    var open: Boolean by mutableStateOf(false)

    /** true: az összes élő meccsből tölti fel a helyeket, false: csak a saját meccsek. */
    var all: Boolean by mutableStateOf(false)
        private set

    /** true: Rendező módban nyílik meg. */
    var director: Boolean by mutableStateOf(false)

    /** Ha nem null, csak ezek a meccsek (az Esti műsorból). */
    var only: Set<String>? by mutableStateOf(null)
        private set

    fun show(all: Boolean, director: Boolean = false, only: Set<String>? = null) {
        this.all = all
        this.director = director
        this.only = only
        open = true
    }
}

private val AlertColor = Color(0xFFFFD91A)

@Composable
private fun chosenMatches(matches: List<Match>, all: Boolean, noData: Set<String> = emptySet(), only: Set<String>? = null): List<Match> {
    val context = LocalContext.current
    val slips by produceState(initialValue = emptyList<Slip>(), matches) {
        value = try {
            withContext(Dispatchers.IO) { SlipStore(context).slips() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    return remember(matches, slips, all, noData, only) {
        if (only == null) LivePitch.choose(matches, slips, all, noData)
        else LivePitch.choose(matches.filter { it.id in only }, slips, true, noData)
    }
}

/** Gomb az Élő fül tetején; csak akkor látszik, ha van mit követni. */
@Composable
fun LivePitchesButton(matches: List<Match>, all: Boolean) {
    val count = chosenMatches(matches, all).size
    if (count > 0) {
        val pal = CardHomeSettings.palette
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp)
                .clickable { LivePitchesRequest.show(all) },
            shape = RoundedCornerShape(12.dp),
            color = pal.selected
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    SportStyle.caps("Élő pályák"),
                    modifier = Modifier.weight(1f),
                    color = pal.onSelected,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = SportStyle.fontStyle()
                )
                Text("$count meccs  ›", color = pal.onSelected, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Az Élő pályák képernyője: a meccsek listája, vagy a Rendező mód. */
@Composable
fun LivePitchesScreen(
    matches: List<Match>,
    /** false, ha egy másik képernyő takarja (ilyenkor a Vissza gomb nem ide szól). */
    active: Boolean,
    fetch: suspend (Match) -> PitchResult,
    onOpenMatch: (Match) -> Unit,
    onBack: () -> Unit
) {
    // A Rendező, ha a listából indult, oda is lép vissza; ha kintről, akkor az egész bezárul
    val straight = remember { LivePitchesRequest.director }
    if (LivePitchesRequest.director) {
        fun stop() {
            LivePitchesRequest.director = false
            if (straight) onBack()
        }
        BackHandler(enabled = active) { stop() }
        CompositionLocalProvider(LocalAppColors provides Stage.colors) {
            Surface(modifier = Modifier.fillMaxSize(), color = Stage.Back) {
                DirectorView(matches, LivePitchesRequest.only, active, fetch, onStop = { stop() }, onOpenMatch = onOpenMatch)
            }
        }
    } else PitchesList(matches, active, fetch, onOpenMatch, onBack)
}

/**
 * Több élő meccs egyszerre: felül a legforróbb térhatású pályával, alatta a többi keskeny sorban; koppintásra az
 * egyik nagyban, ahonnan húzással vagy a felső sávval lehet a többire váltani. Amíg látszik, minden itt lévő meccs frissül.
 */
@Composable
private fun PitchesList(
    matches: List<Match>,
    /** false, ha egy másik képernyő takarja (ilyenkor a Vissza gomb nem ide szól). */
    active: Boolean,
    fetch: suspend (Match) -> PitchResult,
    onOpenMatch: (Match) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    // Amelyik meccshez többszöri próbára sincs pályaadat, átadja a helyét a következő élő meccsnek
    var noData by remember { mutableStateOf<Set<String>>(emptySet()) }
    val chosen = chosenMatches(matches, LivePitchesRequest.all, noData, LivePitchesRequest.only)

    var ids by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(chosen, matches) { ids = LivePitch.keep(ids, chosen, matches) }
    val shown = remember(ids, matches) { ids.mapNotNull { id -> matches.firstOrNull { it.id == id } } }

    val watches = remember { HashMap<String, PitchWatch>() }
    shown.forEachIndexed { i, m ->
        key(m.id) {
            val watch = watches.getOrPut(m.id) { PitchWatch(m) }
            // Eltolt indulás, hogy a lekérések ne egyszerre menjenek ki
            LaunchedEffect(watch, active) { if (active) watch.run(context, fetch, i * 500L) }
            val empty = watch.failures >= 3 && watch.result?.frame == null && watch.result?.error == null
            LaunchedEffect(empty) { if (empty) noData = noData + m.id }
        }
    }

    var selected by remember { mutableStateOf<String?>(null) }
    val current = shown.firstOrNull { it.id == selected }
    BackHandler(enabled = active) { if (current != null) selected = null else onBack() }

    // Sorrend: a legforróbb elöl. Az elején hamar beáll, utána ritkán változik, hogy ne koppints mellé;
    // amíg egy meccs nagyban van nyitva, a lapozás sorrendje nem változik.
    var order by remember { mutableStateOf<List<String>>(emptyList()) }
    val listOpen = active && current == null
    LaunchedEffect(ids, listOpen) {
        if (listOpen) {
            var round = 0
            while (true) {
                val known = order.filter { it in ids } + ids.filter { it !in order }
                val heats = HashMap<String, PitchHeat.Heat>()
                known.forEach { id -> watches[id]?.heat?.let { heats[id] = it } }
                order = PitchHeat.order(known, heats)
                round++
                delay(if (round < 6) 1_500L else 30_000L)
            }
        }
    }
    val sorted = order.mapNotNull { id -> shown.firstOrNull { it.id == id } } + shown.filter { it.id !in order }

    // Surface: a koppintás nem megy át az alatta élő meccslistára
    CompositionLocalProvider(LocalAppColors provides Stage.colors) {
        Surface(modifier = Modifier.fillMaxSize(), color = Stage.Back) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (current == null) {
                    ListHeader(sorted.size, onBack)
                    if (sorted.isNotEmpty()) {
                        PlateButton(
                            "Rendező mód: kapcsolgasson az app", true,
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                        ) { LivePitchesRequest.director = true }
                    }
                    PitchList(sorted, watches) { selected = it.id }
                } else {
                    BigHeader(sorted, current, watches, onBack = { selected = null }) { selected = it.id }
                    BigPitch(
                        sorted, current, watches[current.id],
                        onSelect = { selected = it.id },
                        onOpenMatch = { onOpenMatch(current) }
                    )
                }
            }
        }
    }
}

private fun home(m: Match) = TeamNames.display(m.homeTeam)
private fun away(m: Match) = TeamNames.display(m.awayTeam)

private fun score(m: Match, watch: PitchWatch?): String {
    val f = watch?.result?.frame
    return if (f != null) "${f.homeGoals} : ${f.awayGoals}" else "${m.homeScore ?: 0} : ${m.awayScore ?: 0}"
}

@Composable
private fun clock(m: Match, frame: PitchFrame?): String = when {
    frame == null -> m.status
    LivePitch.isSummary(frame) -> frame.title
    else -> clockText(frame)
}

@Composable
private fun BackArrow(onClick: () -> Unit) {
    Box(modifier = Modifier.size(52.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text("←", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ListHeader(count: Int, onBack: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        BackArrow(onBack)
        Text(
            "Élő pályák",
            modifier = Modifier.weight(1f),
            color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
            fontStyle = SportStyle.fontStyle(), maxLines = 1
        )
        Text(
            if (count > 1) "$count meccs, a legforróbb elöl" else "$count meccs",
            color = Stage.Soft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
        )
    }
}

@Composable
private fun PitchList(shown: List<Match>, watches: Map<String, PitchWatch>, onOpen: (Match) -> Unit) {
    // Az első, amelyikhez van pályaadat, nagyban; a többi keskeny sorban
    val hero = shown.firstOrNull { watches[it.id]?.result?.frame != null }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (shown.isEmpty()) {
            Text(
                "Most nincs követhető élő meccs.",
                modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
                color = Stage.Soft, fontSize = 14.sp, textAlign = TextAlign.Center
            )
        }
        if (hero != null) {
            key(hero.id) {
                watches[hero.id]?.let { HeroPitch(hero, it) { onOpen(hero) } }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            shown.filter { it.id != hero?.id }.forEach { m ->
                key(m.id) {
                    watches[m.id]?.let { MatchRow(m, it) { onOpen(m) } }
                }
            }
        }
    }
}

/** A legforróbb meccs térhatású pályával. */
@Composable
private fun HeroPitch(m: Match, watch: PitchWatch, onClick: () -> Unit) {
    val frame = watch.result?.frame
    if (frame != null) {
        Column(modifier = Modifier.fillMaxWidth().background(Stage.Hero).clickable(onClick = onClick)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    clock(m, frame), modifier = Modifier.width(54.dp),
                    color = Stage.Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
                Text(
                    home(m) + " – " + away(m),
                    modifier = Modifier.weight(1f),
                    color = Stage.Ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Text(
                    score(m, watch), modifier = Modifier.padding(start = 10.dp),
                    color = Stage.Ink, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                )
            }
            PitchStage(frame, home(m), away(m), note = watch.alert)
            val text = PitchHeat.insight(watch.heat, frame, home(m), away(m))
            val level = watch.heat?.level ?: 0
            if (text != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (level > 0) {
                        HeatBars(level, 34.dp, 22.dp)
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(text, modifier = Modifier.weight(1f), color = Stage.Ink, fontSize = 13.sp)
                }
            }
            val brief = brief(m, watch, frame)
            if (brief != null) {
                Text(
                    brief.label + ": " + brief.status,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                    color = trackTone(brief, Stage.colors), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
            }
        }
    }
}

private fun brief(m: Match, watch: PitchWatch, frame: PitchFrame): LivePitch.Track? {
    val record = LivePitch.merge(frame.record, LiveCountsCache.get(m.id))
    return LivePitch.brief(LivePitch.tracks(watch.slips, m.id, frame.homeGoals, frame.awayGoals, record))
}

/** Egy meccs keskeny sorban; szünetben és adat nélkül csak a fejléce látszik. */
@Composable
private fun MatchRow(m: Match, watch: PitchWatch, onClick: () -> Unit) {
    val result = watch.result
    val frame = result?.frame
    val alert = watch.alert
    val quiet = frame == null || PitchHeat.paused(frame)
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (quiet) Stage.RowQuiet else Stage.Row,
        border = if (alert != null) BorderStroke(2.dp, AlertColor) else null
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = if (quiet) 11.dp else 8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    clock(m, frame), modifier = Modifier.width(52.dp),
                    color = Stage.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
                Text(
                    home(m) + " – " + away(m),
                    modifier = Modifier.weight(1f),
                    color = if (quiet) Stage.Soft else Stage.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val level = watch.heat?.level ?: 0
                if (!quiet && level > 0) {
                    Spacer(Modifier.width(8.dp))
                    HeatBars(level, 24.dp, 14.dp)
                }
                Text(
                    score(m, watch), modifier = Modifier.padding(start = 10.dp),
                    color = Stage.Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                )
            }
            if (frame == null) {
                Text(
                    when {
                        result == null -> "Betöltés…"
                        result.error != null -> result.error.orEmpty()
                        else -> "Nincs élő pályaadat"
                    },
                    modifier = Modifier.padding(start = 52.dp),
                    color = Stage.Soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            } else {
                val brief = brief(m, watch, frame)
                if (!quiet) {
                    Spacer(Modifier.height(4.dp))
                    PitchLane(frame)
                }
                if (!quiet || alert != null || brief != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            alert ?: if (quiet) "" else PitchHeat.caption(frame, home(m), away(m)),
                            modifier = Modifier.weight(1f),
                            color = if (alert != null) AlertColor else Stage.Soft,
                            fontSize = 12.sp, fontWeight = if (alert != null) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (brief != null) {
                            Text(
                                brief.label + ": " + brief.status,
                                modifier = Modifier.padding(start = 8.dp),
                                color = trackTone(brief, Stage.colors),
                                fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
                            )
                        } else if (m.isFavorite) {
                            Text("★", color = Stage.Amber, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

/** A nagy nézet fejléce a váltógombokkal; az óra és az állás a stadion eredményjelzőjén van. */
@Composable
private fun BigHeader(
    shown: List<Match>, current: Match, watches: Map<String, PitchWatch>, onBack: () -> Unit, onSelect: (Match) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            BackArrow(onBack)
            Text(
                home(current) + " – " + away(current), modifier = Modifier.weight(1f),
                color = Stage.Ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (shown.size > 1) {
                Text(
                    "${shown.indexOfFirst { it.id == current.id } + 1}/${shown.size}",
                    color = Stage.Soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (shown.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                shown.forEach { m -> SwitchChip(m, watches[m.id], on = m.id == current.id) { onSelect(m) } }
            }
        }
    }
}

/** Váltógomb a nagy nézet tetején; gólnál, szögletnél egy ideig sárga. */
@Composable
private fun SwitchChip(m: Match, watch: PitchWatch?, on: Boolean, onClick: () -> Unit) {
    val alert = watch?.alert
    val bg = when {
        on -> Color.White
        alert != null -> AlertColor
        else -> Color.White.copy(alpha = 0.14f)
    }
    val fg = if (on || alert != null) Color(0xFF0A1838) else Color.White
    Column(
        modifier = Modifier
            .width(86.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            if (alert != null && !on) (if (alert == LivePitch.GOAL_CANCELLED) "Nincs gól" else alert)
            else LivePitch.code(TeamNames.display(m.homeTeam)) + "–" + LivePitch.code(TeamNames.display(m.awayTeam)),
            color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
        )
        Text(score(m, watch), color = fg, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun BigPitch(
    shown: List<Match>,
    current: Match,
    watch: PitchWatch?,
    onSelect: (Match) -> Unit,
    onOpenMatch: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(0f) }
    val list by rememberUpdatedState(shown)
    val now by rememberUpdatedState(current)
    val select by rememberUpdatedState(onSelect)

    // step: +1 a következő, -1 az előző meccs (körbe jár)
    fun turn(step: Int, width: Float) {
        val i = list.indexOfFirst { it.id == now.id }
        if (i >= 0 && list.size > 1) {
            val next = list[(i + step + list.size) % list.size]
            scope.launch {
                slide.animateTo(-step * width, tween(130))
                select(next)
                slide.snapTo(step * width)
                slide.animateTo(0f, tween(180))
            }
        } else {
            scope.launch { slide.animateTo(0f, tween(150)) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val w = size.width.toFloat()
                        if (abs(slide.value) > w * 0.18f) turn(if (slide.value < 0f) 1 else -1, w)
                        else scope.launch { slide.animateTo(0f, tween(150)) }
                    },
                    onDragCancel = { scope.launch { slide.animateTo(0f, tween(150)) } }
                ) { change, amount ->
                    change.consume()
                    scope.launch { slide.snapTo(slide.value + amount) }
                }
            }
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = slide.value }) {
            key(current.id) {
                if (watch != null) LivePitchCard(current, watch, stage = true)
            }
        }
        if (shown.size > 1) {
            Text(
                "Húzd oldalra a következő meccshez",
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                color = Stage.Soft, fontSize = 12.sp, textAlign = TextAlign.Center
            )
        }
        Text(
            "Meccs részletei",
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenMatch)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            color = Stage.Ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold
        )
    }
}
