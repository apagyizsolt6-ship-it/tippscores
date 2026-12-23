package com.example.tippscores.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.LiveCountsService
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.SlipLiveInsights
import com.example.tippscores.domain.SlipStage
import com.example.tippscores.domain.StudioColors
import com.example.tippscores.notifications.AppForeground
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Ground = Color(0xFF081C14)
private val Pale = Color(0xFFC9DAD1)
private val Gold = Color(0xFFFFB020)
private val Won = Color(0xFF17924F)
private val WonPlate = Color(0xFF136A3A)
private val Lost = Color(0xFFB3202A)
private val LostPlate = Color(0xFF571A1F)
private val Plate = Color(0xFF12301F)
private val Empty = Color(0xFF2B5040)

/** A „Szelvény élőben” nézet kérése; a MainActivity jeleníti meg. */
object SlipStageRequest {
    var id: String? by mutableStateOf(null)
        private set

    fun show(slipId: String) {
        id = slipId
    }

    fun close() {
        id = null
    }
}

/** Gomb a Szelvény fülön. */
@Composable
internal fun SlipStageButton(slip: Slip, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().clip(Skewed(10.dp)).background(Color(0xFF14703A))
            .clickable { SlipStageRequest.show(slip.id) }.padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Szelvény élőben", modifier = Modifier.weight(1f), color = Color.White, fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold, maxLines = 1
        )
        Text("${slip.legs.size} tipp", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Egy nyitott szelvény teljes képernyőn: mi jött be, mi kell még, mekkora az esély. */
@Composable
fun SlipStageScreen(matches: List<Match>, onOpenMatch: (Match) -> Unit) {
    val id = SlipStageRequest.id
    if (id != null) {
        val context = LocalContext.current
        BackHandler { SlipStageRequest.close() }
        var tick by remember { mutableStateOf(0) }
        val slips by produceState<List<Slip>?>(initialValue = null, matches, tick) {
            value = try {
                withContext(Dispatchers.IO) { SlipStore(context).slips() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("SlipStage", e)
                value
            }
        }
        val byId = remember(matches) { matches.associateBy { it.id } }
        val slip = slips?.firstOrNull { it.id == id }
        // Lapozni az élő, nyitott szelvények között lehet; a megnyitott akkor is marad, ha közben lezárult
        val turn = remember(slips, byId, id) {
            slips.orEmpty().filter { it.id == id || SlipStage.hasLive(it, byId) }
        }
        val freshMatches by rememberUpdatedState(matches)
        LaunchedEffect(slip?.id) {
            while (slip != null) {
                if (AppForeground.inForeground) {
                    try {
                        // A szöglet- és lapszámok legfeljebb percenként frissülnek
                        LiveCountsService.refresh(context, listOf(slip), freshMatches)
                        tick++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLog.warn("SlipStage", e)
                    }
                }
                delay(20_000L)
            }
        }
        Surface(modifier = Modifier.fillMaxSize().clickable(enabled = false) { }, color = Ground) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (slip != null) {
                    StageBody(slip, matches, byId, tick, turn, onOpenMatch)
                } else if (slips != null) {
                    Text(
                        "Ez a szelvény már nincs meg.", modifier = Modifier.align(Alignment.Center),
                        color = Color.White, fontSize = 16.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun StageBody(
    slip: Slip, matches: List<Match>, byId: Map<String, Match>, tick: Int, turn: List<Slip>, onOpenMatch: (Match) -> Unit
) {
    val stage = remember(slip, matches, tick) {
        val insight = SlipLiveInsights.compute(slip, matches)
        SlipStage.of(slip, byId, insight.legs.map { it.probability }, insight.legs.map { it.need }) { LiveCountsCache.get(it) }
    }
    val wins = stage.legs.count { it.state == SlipStage.State.WON }
    // Új nyertes tippnél konfetti
    var known by remember(slip.id) { mutableStateOf(wins) }
    var party by remember(slip.id) { mutableStateOf(false) }
    LaunchedEffect(wins) {
        val more = wins > known
        known = wins
        if (more) {
            party = true
            delay(5_000L)
            party = false
        }
    }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            NavText("‹ Vissza") { SlipStageRequest.close() }
            Spacer(Modifier.weight(1f))
            val at = turn.indexOfFirst { it.id == slip.id }
            if (turn.size > 1 && at >= 0) {
                NavText("‹") { SlipStageRequest.show(turn[(at + turn.size - 1) % turn.size].id) }
                Text("${at + 1}/${turn.size}", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                NavText("›") { SlipStageRequest.show(turn[(at + 1) % turn.size].id) }
            }
        }
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text(slip.name ?: "Szelvényed élőben", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stage.title, color = if (stage.lost) Color(0xFFFF9A9F) else Color.White,
                fontSize = if (stage.title.length > 15) 34.sp else 44.sp, fontWeight = FontWeight.Black, maxLines = 1
            )
            Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    FibSeries.money(slip.stake.toDouble()) + " tét, szorzó " + String.format(Locale("hu", "HU"), "%.2f", slip.combinedOdd),
                    modifier = Modifier.weight(1f), color = Pale, fontSize = 15.sp, maxLines = 1
                )
                Text(
                    FibSeries.money(slip.stake * slip.combinedOdd), color = if (stage.lost) Pale else Gold,
                    fontSize = 23.sp, fontWeight = FontWeight.Black, maxLines = 1
                )
            }
        }
        Chain(stage, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp))
        stage.legs.forEach { leg -> LegPlate(leg, onOpenMatch) }
        if (!stage.lost) androidx.compose.foundation.layout.Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { CashOutAdvisorCard(slip, matches) }
        Text(
            "Az esélyek becslések, nem biztos adatok.",
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), color = Pale, fontSize = 13.sp
        )
    }
    if (party) {
        val time = sceneClock(party, null)
        val holder = remember { ShowHolder() }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val t = time.value
            val renderer = holder.of(size.width, size.height)
            drawIntoCanvas { renderer.confetti(it.nativeCanvas, t + 1f, 0xFF36C878.toInt(), 0f, size.height) }
        }
    }
}

@Composable
private fun NavText(text: String, onClick: () -> Unit) {
    Text(
        text, modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold
    )
}

/** Az egész szelvény egy láncban: zöld, ami bejött, arany, ahol tart. */
@Composable
private fun Chain(stage: SlipStage, modifier: Modifier) {
    val wins = stage.legs.count { it.state == SlipStage.State.WON }
    Row(
        modifier = modifier.fillMaxWidth().semantics { contentDescription = "$wins tipp jött be a ${stage.legs.size} közül" },
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        stage.legs.forEach { leg ->
            val part by animateFloatAsState(leg.part, tween(800), label = "chain")
            Box(
                modifier = Modifier.weight(1f).height(28.dp).clip(Skewed(if (stage.legs.size > 8) 3.dp else 6.dp)).background(Empty)
                    .drawBehind {
                        drawRect(tone(leg.state), size = size.copy(width = size.width * part))
                    }
            )
        }
    }
}

private fun tone(state: SlipStage.State) = when (state) {
    SlipStage.State.WON -> Won
    SlipStage.State.LOST -> Lost
    else -> Gold
}

/** Ferde lap, bal szélén a két csapat színével. */
private fun DrawScope.plate(color: Color, home: Color, away: Color) {
    val s = 20.dp.toPx()
    fun slab(x0: Float, x1: Float, c: Color) {
        val p = Path().apply {
            moveTo(x0 + s, 0f)
            lineTo(x1 + s, 0f)
            lineTo(x1, size.height)
            lineTo(x0, size.height)
            close()
        }
        drawPath(p, c)
    }
    val w = 8.dp.toPx()
    val gap = 3.dp.toPx()
    slab(0f, size.width - s, color)
    slab(0f, w, home)
    slab(w + gap, 2 * w + gap, away)
}

@Composable
private fun LegPlate(item: SlipStage.Leg, onOpenMatch: (Match) -> Unit) {
    val match = item.match
    val (home, away) = if (match != null) teamColors(match) else StudioColors.UNKNOWN_HOME to StudioColors.UNKNOWN_AWAY
    val back = when (item.state) {
        SlipStage.State.WON -> WonPlate
        SlipStage.State.LOST -> LostPlate
        else -> Plate
    }
    val h = match?.homeScore
    val a = match?.awayScore
    val started = h != null && a != null && item.state != SlipStage.State.WAITING
    val goal = rememberGoalPulse(item.leg.matchId, h, a)
    Box {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)
            .drawBehind { plate(back, Color(home), Color(away)) }
            .clickable(enabled = match != null) { match?.let(onOpenMatch) }
            .padding(start = 46.dp, end = 26.dp, top = 10.dp, bottom = 11.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                TeamNames.display(item.leg.homeTeam) + " – " + TeamNames.display(item.leg.awayTeam),
                modifier = Modifier.weight(1f), color = Pale, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                listOf(if (started) "$h : $a" else item.leg.score.orEmpty(), item.clock).filter { it.isNotEmpty() }.joinToString("   "),
                modifier = Modifier.padding(start = 8.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
            )
        }
        // Fogadáskészítőnél minden rész külön sor; amíg nincs élő állás, a tipp neve látszik
        if (item.tracks.isEmpty() || item.leg.won != null) {
            // „Igen” helyett „Mindkét csapat szerez gólt”: ugyanaz a név, mint élőben
            val names = remember(item.leg) { LivePitch.legTracks(item.leg, 0, 0, null).map { it.label } }
            names.ifEmpty { listOf(item.leg.label) }.take(MAX_PARTS).forEach { LegTitle(it, "", item.state) }
        } else {
            item.tracks.take(MAX_PARTS).forEach { t -> TrackLine(t, item) }
        }
        item.note?.let {
            Text(it, modifier = Modifier.padding(top = 5.dp), color = Pale, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    GoalBurst(
        goal, when (item.state) { SlipStage.State.WON -> true; SlipStage.State.LOST -> false; else -> null },
        Modifier.matchParentSize().padding(start = 12.dp, end = 12.dp, top = 8.dp)
    )
    }
}

private const val MAX_PARTS = 6

@Composable
private fun LegTitle(label: String, right: String, state: SlipStage.State) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label, modifier = Modifier.weight(1f), color = Color.White, fontSize = if (label.length > 24) 16.sp else 19.sp,
            fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        if (right.isNotEmpty()) {
            Text(
                right, modifier = Modifier.padding(start = 10.dp), color = if (state == SlipStage.State.LOST) Color(0xFFFFB3B6) else Color.White,
                fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End, maxLines = 1
            )
        }
    }
}

@Composable
private fun TrackLine(t: LivePitch.Track, item: SlipStage.Leg) {
    val state = when (t.state) {
        LivePitch.TrackState.WON -> SlipStage.State.WON
        LivePitch.TrackState.LOST -> SlipStage.State.LOST
        else -> item.state
    }
    val value = t.value
    val target = t.target
    LegTitle(t.label, t.status, state)
    val fill = when (state) {
        SlipStage.State.WON -> Color(0xFF7CE3A4)
        SlipStage.State.LOST -> Color(0xFFFF7A80)
        else -> Gold
    }
    if (value != null && target != null && target in 1..14) {
        Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (i in 0 until target) {
                Box(Modifier.weight(1f).height(12.dp).clip(Skewed(2.5.dp)).background(if (i < value) fill else Empty))
            }
        }
    } else if (item.tracks.size == 1 || (value != null && target != null && target > 0)) {
        // Sok darabnál (21,5 szabálytalanság) egyetlen sáv mutatja, hol tart
        val part by animateFloatAsState(if (value != null && target != null && target > 0) (value / target.toFloat()).coerceIn(0f, 1f) else item.part, tween(800), label = "leg")
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(12.dp).clip(Skewed(2.5.dp)).background(Empty)
                .drawBehind { drawRect(fill, size = size.copy(width = size.width * part)) }
        )
    }
}
