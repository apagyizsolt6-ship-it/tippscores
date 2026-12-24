package com.example.tippscores.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.UiLayout
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ListOddsService
import com.example.tippscores.ui.theme.ColorLook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val HU = Locale("hu", "HU")
private fun ft(v: Double) = String.format(HU, "%,d Ft", v.roundToInt())
private fun odd2(v: Double) = String.format(HU, "%.2f", v)
private val HEADS = listOf(Color(0xFF5B3DF5), Color(0xFFB23CF0), Color(0xFFFF5C8A))
private val CONFETTI = listOf(Color(0xFF1A73E8), Color(0xFF7B2CBF), Color(0xFFE63946), Color(0xFFFF7A00), Color(0xFF2A9D8F), Color(0xFFF25C9A), Color(0xFF12B76A), Color(0xFFFFD166))

// ======================================================================== húzogatós tippelés

/**
 * A mai, még el nem kezdődött meccsek kártyapakliként. Jobbra húzva szelvényre (a kiemelt kimenetellel, vagy a
 * koppintott szorzóval), balra kihagy, felfelé kedvenc. A gombok ugyanezt teszik.
 */
@Composable
fun SwipeDeckDialog(
    matches: List<Match>,
    onDismiss: () -> Unit,
    onAdd: (Match, String, Double) -> Unit,
    onFavorite: (String) -> Unit
) {
    val deck = remember(matches) {
        val now = System.currentTimeMillis()
        matches.filter { !it.isLive && it.homeScore == null && it.status.contains(':') && ListOddsService.get(it.id) != null }
            .filter { (com.example.tippscores.data.local.KickoffClock.get(it.id) ?: Long.MAX_VALUE) > now }
            .sortedBy { com.example.tippscores.data.local.KickoffClock.get(it.id) ?: Long.MAX_VALUE }
            .take(40)
    }
    var index by remember { mutableIntStateOf(0) }
    var added by remember { mutableIntStateOf(0) }
    var choice by remember { mutableIntStateOf(-1) }
    val dx = remember { Animatable(0f) }
    val dy = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val t = colorTone()

    fun current(): Match? = deck.getOrNull(index)
    fun sideOf(m: Match): Int {
        val o = ListOddsService.get(m.id) ?: return 0
        return if (choice >= 0) choice else o.favourite.coerceIn(0, 2)
    }
    fun commit(dir: Int) {
        val m = current() ?: return
        scope.launch {
            val w = with(density) { 600.dp.toPx() }
            when (dir) {
                1 -> dx.animateTo(w, tween(260))
                -1 -> dx.animateTo(-w, tween(260))
                2 -> dy.animateTo(-w * 1.4f, tween(260))
            }
            when (dir) {
                1 -> ListOddsService.get(m.id)?.let { o ->
                    val i = sideOf(m)
                    onAdd(m, ROW_SIDES[i], listOf(o.home, o.draw, o.away)[i]); added++
                    SlipBarSignal.version++
                }
                2 -> onFavorite(m.id)
            }
            index++; choice = -1
            dx.snapTo(0f); dy.snapTo(0f)
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(modifier = Modifier.fillMaxSize().background(t.bg).statusBarsPadding().navigationBarsPadding()) {
            ColorHead("Húzd a szelvényre", "Jobbra: szelvény · Balra: kihagy · Fel: kedvenc") {
                Text(
                    "🎟 $added", modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f)).padding(horizontal = 12.dp, vertical = 8.dp),
                    color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold
                )
                ColorHeadButton("✕", onDismiss)
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                if (index >= deck.size) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (deck.isEmpty()) "Nincs szorzós, hátralévő meccs." else "Végigértél a paklin! 🎉", color = t.ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        Text("$added tipp került a szelvényre.", modifier = Modifier.padding(top = 6.dp), color = t.soft, fontSize = 15.sp)
                        Spacer(Modifier.height(16.dp))
                        Text("Kész", modifier = Modifier.clip(RoundedCornerShape(50)).background(t.accent).clickable(onClick = onDismiss).padding(horizontal = 28.dp, vertical = 12.dp), color = t.onAccent, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                for (j in 2 downTo 0) {
                    val m = deck.getOrNull(index + j) ?: continue
                    val top = j == 0
                    val mod = if (top) Modifier
                        .offset { IntOffset(dx.value.roundToInt(), dy.value.roundToInt()) }
                        .graphicsLayer { rotationZ = dx.value / 40f }
                        .pointerInput(index) {
                            detectDragGestures(
                                onDragEnd = {
                                    val lim = 110.dp.toPx()
                                    when {
                                        dx.value > lim -> commit(1)
                                        dx.value < -lim -> commit(-1)
                                        dy.value < -lim -> commit(2)
                                        else -> scope.launch { launch { dx.animateTo(0f, spring()) }; dy.animateTo(0f, spring()) }
                                    }
                                }
                            ) { change, drag ->
                                change.consume()
                                scope.launch { dx.snapTo(dx.value + drag.x); dy.snapTo((dy.value + drag.y).coerceAtMost(40f)) }
                            }
                        }
                    else Modifier.offset(y = (j * 14).dp).graphicsLayer { scaleX = 1f - j * 0.05f; scaleY = 1f - j * 0.05f }
                    SwipeCard(m, if (top) choice else -1, if (top) dx.value else 0f, if (top) dy.value else 0f, mod) { if (top) choice = if (choice == it) -1 else it }
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                listOf(Triple("✕", Color(0xFFFF3B5C), -1), Triple("★", Color(0xFFFFB020), 2), Triple("✓", Color(0xFF12B76A), 1)).forEach { (s, c, d) ->
                    Box(
                        modifier = Modifier.size(64.dp).clip(CircleShape).background(t.box).border(2.dp, c, CircleShape).clickable(enabled = index < deck.size) { commit(d) },
                        contentAlignment = Alignment.Center
                    ) { Text(s, color = c, fontSize = 26.sp, fontWeight = FontWeight.Black) }
                }
            }
        }
    }
}

@Composable
private fun SwipeCard(m: Match, choice: Int, dx: Float, dy: Float, modifier: Modifier, onPick: (Int) -> Unit) {
    val t = colorTone()
    val col = ColorLook.league(m.leagueName)
    val o = ListOddsService.get(m.id)
    val density = LocalDensity.current
    val lim = with(density) { 110.dp.toPx() }
    Column(modifier = modifier.widthIn(max = 340.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(t.box).border(2.dp, col.copy(alpha = 0.4f), RoundedCornerShape(30.dp))) {
        Column(modifier = Modifier.fillMaxWidth().background(col).padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(m.leagueName, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(m.status.trim(), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
        }
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(TeamNames.display(m.homeTeam), color = t.ink, fontSize = 24.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            Text("–", color = t.soft, fontSize = 18.sp)
            Text(TeamNames.display(m.awayTeam), color = t.ink, fontSize = 24.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        }
        if (o != null) Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val fav = if (choice >= 0) choice else o.favourite
            listOf(o.home, o.draw, o.away).forEachIndexed { i, v ->
                val on = i == fav
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(if (on) t.accent else t.bg).clickable { onPick(i) }.padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(listOf("1", "X", "2")[i], color = if (on) t.onAccent.copy(alpha = 0.8f) else t.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(odd2(v), color = if (on) t.onAccent else t.ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        // A húzás irányának pecsétje
        val k = maxOf(abs(dx), abs(minOf(dy, 0f))) / lim
        if (k > 0.15f) {
            val (txt, c) = when {
                dy < -abs(dx) -> "★ KEDVENC" to Color(0xFFFFB020)
                dx > 0 -> "SZELVÉNYRE" to Color(0xFF12B76A)
                else -> "KIHAGY" to Color(0xFFFF3B5C)
            }
            Text(
                txt, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp).graphicsLayer { alpha = k.coerceAtMost(1f) }
                    .border(3.dp, c, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 6.dp),
                color = c, fontSize = 20.sp, fontWeight = FontWeight.Black
            )
        }
    }
}

// ======================================================================== tipp-automata

/** Három orsó pörög, és egyenként megáll a tippmotor három legjobb mai (szorzós) tippjén. */
@Composable
fun TipSlotDialog(matches: List<Match>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val t = colorTone()
    val picks by produceState<List<com.example.tippscores.domain.DailyPicks.Pick>?>(null, matches) {
        value = try {
            withContext(Dispatchers.Default) {
                val tips = com.example.tippscores.data.repository.ValueScanService.cached(matches)?.tips
                    ?: com.example.tippscores.data.repository.ValueScanService.lastTips().takeIf { it.isNotEmpty() }
                com.example.tippscores.data.repository.TipEngine.run(context, matches, tips).day.picks.map { it.pick }.filter { it.odd != null }.take(9)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("TipSlot", e)
            emptyList()
        }
    }
    var round by remember { mutableIntStateOf(0) }
    var saved by remember { mutableStateOf(false) }
    val chosen = remember(picks, round) {
        val p = picks.orEmpty()
        if (p.size <= 3) p else if (round == 0) p.take(3) else p.shuffled().take(3)
    }
    val reels = remember(round, chosen) { List(3) { Animatable(0f) } }
    LaunchedEffect(round, chosen) {
        saved = false
        if (chosen.isEmpty()) return@LaunchedEffect
        reels.forEachIndexed { i, a ->
            launch { a.animateTo(1f, tween(1300 + i * 500, easing = FastOutSlowInEasing)) }
        }
    }
    val lever = rememberInfiniteTransition(label = "lever")
    val bob by lever.animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "bob")
    val fillers = remember(picks) { picks.orEmpty().map { it.label }.ifEmpty { listOf("1", "X", "2", "2,5 felett", "G/G igen") } }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier.fillMaxSize().background(Brush.linearGradient(HEADS)).statusBarsPadding().navigationBarsPadding().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Mai meglepetés-tipp", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                    Text("a tippmotor legjobbjai, kicsit másképp", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                }
                ColorHeadButton("✕", onDismiss)
            }
            Spacer(Modifier.height(28.dp))
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xFF141B34)).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (i in 0 until 3) {
                    val p = chosen.getOrNull(i)
                    val k = reels.getOrNull(i)?.value ?: 0f
                    val spinning = k < 1f
                    Column(
                        modifier = Modifier.weight(1f).height(170.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(6.dp),
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        when {
                            picks == null -> Text("…", color = Color(0xFF9AA0B8), fontSize = 22.sp)
                            p == null -> Text("—", color = Color(0xFF9AA0B8), fontSize = 22.sp)
                            spinning -> {
                                val roll = (k * 40).toInt()
                                for (r in -1..1) Text(
                                    fillers[(roll + r + i * 3).mod(fillers.size)], color = Color(0xFF9AA0B8).copy(alpha = if (r == 0) 1f else 0.5f),
                                    fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                            else -> {
                                Text(TeamNames.display(p.home) + " – " + TeamNames.display(p.away), color = Color(0xFF5F6782), fontSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 13.sp)
                                Text(p.label, modifier = Modifier.padding(vertical = 6.dp), color = Color(0xFF141B34), fontSize = 14.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 3, lineHeight = 17.sp)
                                Text("@ " + odd2(p.odd ?: 0.0), color = Color(0xFF5B3DF5), fontSize = 15.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            val done = chosen.isNotEmpty() && reels.all { it.value >= 1f }
            if (picks != null && picks!!.isEmpty()) {
                Text("Ma még nincs elég adat a tippmotornak. Nézz vissza később, vagy futtasd a Tippek keresését.", color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
            }
            if (done) {
                val total = chosen.fold(1.0) { a, p -> a * (p.odd ?: 1.0) }
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Color.White).padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Eredő szorzó", color = Color(0xFF5F6782), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(odd2(total) + "×", color = Color(0xFF5B3DF5), fontSize = 34.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (saved) "Szelvényre került ✓" else "Szelvényre teszem",
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (saved) Color(0xFF12B76A) else Color(0xFF5B3DF5)).clickable(enabled = !saved) {
                            chosen.forEach { p ->
                                val m = matches.firstOrNull { it.id == p.matchId } ?: return@forEach
                                try { com.example.tippscores.data.repository.TipEngine.add(context, m, p, p.odd ?: return@forEach) } catch (e: Exception) { AppLog.warn("TipSlot", e) }
                            }
                            saved = true
                            SlipBarSignal.version++
                        }.padding(horizontal = 26.dp, vertical = 12.dp),
                        color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (picks.orEmpty().size > 3) Text(
                "🎰 Újra pörgetem", modifier = Modifier.graphicsLayer { translationY = -bob * 6f }.clip(RoundedCornerShape(50)).background(Color(0xFFFFD166))
                    .clickable { round++ }.padding(horizontal = 26.dp, vertical = 14.dp),
                color = Color(0xFF141B34), fontSize = 17.sp, fontWeight = FontWeight.Black
            )
        }
    }
}

// ======================================================================== nyertes szelvény-ceremónia

/** A már megünnepelt szelvények; az első induláskor a régieket csendben felveszi, hogy ne jöjjön egy rakás ünnep. */
private object Celebrated {
    private const val PREFS = "tippscores_celebrated"
    fun fresh(context: Context, slips: List<Slip>): Slip? {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val won = slips.filter { it.status == SlipStatus.WON && !it.isCashedOut }
        val seen = p.getStringSet("ids", emptySet()).orEmpty()
        if (!p.getBoolean("ready", false)) {
            p.edit().putBoolean("ready", true).putStringSet("ids", won.map { it.id }.toSet()).apply()
            return null
        }
        return won.firstOrNull { it.id !in seen }
    }
    fun mark(context: Context, id: String) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = p.getStringSet("ids", emptySet()).orEmpty().toMutableSet()
        seen.add(id)
        if (seen.size > 400) seen.clear()
        p.edit().putStringSet("ids", seen).apply()
    }
}

/** Figyeli a szelvényeket; ha egy újonnan nyert, teljes képernyős ünneplést mutat. */
@Composable
fun WinCeremonyHost() {
    val context = LocalContext.current
    var slip by remember { mutableStateOf<Slip?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            if (slip == null && UiLayout.visible(UiLayout.PR_CELEB)) {
                val s = try {
                    withContext(Dispatchers.IO) { Celebrated.fresh(context, SlipStore(context).slips()) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                if (s != null) slip = s
            }
            delay(15_000L)
        }
    }
    slip?.let { s ->
        WinCeremony(s) {
            Celebrated.mark(context, s.id)
            slip = null
        }
    }
}

@Composable
private fun WinCeremony(slip: Slip, onClose: () -> Unit) {
    val context = LocalContext.current
    val pop = remember { Animatable(0f) }
    val money = remember { Animatable(0f) }
    var shown by remember { mutableIntStateOf(0) }
    val win = slip.payout
    LaunchedEffect(slip.id) {
        launch { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 300f)) }
        delay(500)
        launch { money.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
        for (i in slip.legs.indices) { delay(260); shown = i + 1 }
    }
    val fall = rememberInfiniteTransition(label = "confetti")
    val fallT by fall.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "fall")
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xCC10122B)), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (i in 0 until 70) {
                    val x = (i * 67 % 1000) / 1000f * size.width + sin(fallT * 6.28f * 2 + i) * 14.dp.toPx()
                    val y = ((fallT + i * 0.137f) % 1f) * (size.height + 40.dp.toPx()) - 20.dp.toPx()
                    val a = fallT * 25f + i
                    val w = 6.dp.toPx(); val h = 12.dp.toPx()
                    val c = CONFETTI[i % CONFETTI.size]
                    val dxp = cos(a) * w / 2; val dyp = sin(a) * h / 2
                    drawLine(c, Offset(x - dxp, y - dyp), Offset(x + dxp, y + dyp), strokeWidth = w)
                }
            }
            Column(
                modifier = Modifier.padding(22.dp).widthIn(max = 380.dp).fillMaxWidth().graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                    .clip(RoundedCornerShape(30.dp)).background(Color.White)
            ) {
                Column(modifier = Modifier.fillMaxWidth().background(Brush.linearGradient(HEADS)).padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🏆", fontSize = 40.sp)
                    Text("NYERT!", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Black)
                    slip.name?.let { Text(it, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                }
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ft(win * money.value), color = Color(0xFF12B76A), fontSize = 38.sp, fontWeight = FontWeight.Black)
                    Text("eredő szorzó ${odd2(slip.combinedOdd)} · tét ${ft(slip.stake.toDouble())}", color = Color(0xFF5F6782), fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    slip.legs.take(8).forEachIndexed { i, l ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).graphicsLayer { alpha = if (i < shown) 1f else 0f }
                                .clip(RoundedCornerShape(50)).background(Color(0xFFECEEF7)).padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF12B76A)), contentAlignment = Alignment.Center) {
                                Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(TeamNames.display(l.homeTeam) + " – " + TeamNames.display(l.awayTeam), modifier = Modifier.weight(1f), color = Color(0xFF141B34), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("@" + odd2(l.odd), color = Color(0xFF5B3DF5), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    if (slip.legs.size > 8) Text("+${slip.legs.size - 8} tipp", color = Color(0xFF5F6782), fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Megosztom", modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(Color(0xFF5B3DF5)).clickable {
                                val text = buildString {
                                    append("🏆 Nyertes szelvény! +").append(ft(win - slip.stake)).append(" (").append(odd2(slip.combinedOdd)).append("×)\n")
                                    slip.legs.forEach { append("✓ ").append(TeamNames.display(it.homeTeam)).append(" – ").append(TeamNames.display(it.awayTeam)).append(": ").append(it.outcome).append(" @").append(odd2(it.odd)).append('\n') }
                                    append("TippScores")
                                }
                                try {
                                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Megosztás").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                } catch (e: Exception) {
                                    AppLog.warn("WinCeremony", e)
                                }
                            }.padding(vertical = 13.dp),
                            color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
                        )
                        Text(
                            "Bezár", modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(Color(0xFFECEEF7)).clickable(onClick = onClose).padding(vertical = 13.dp),
                            color = Color(0xFF141B34), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

// ======================================================================== darabszám-mérő

/** Darabszám-mérő: körgyűrű tölt a vonalig, új eseménynél felvillan (a [CountTrackBars] színes változata). */
@Composable
internal fun CountRings(tracks: List<com.example.tippscores.domain.CountTrack>) {
    val t = colorTone()
    tracks.forEach { tr ->
        val color = when (tr.state) {
            com.example.tippscores.domain.CountTrack.State.DONE, com.example.tippscores.domain.CountTrack.State.GOOD -> t.good
            com.example.tippscores.domain.CountTrack.State.BEHIND -> Color(0xFFFF7A00)
            com.example.tippscores.domain.CountTrack.State.LOST -> t.bad
            com.example.tippscores.domain.CountTrack.State.UNKNOWN -> t.soft
        }
        val fill = remember { Animatable(0f) }
        val flash = remember { Animatable(0f) }
        LaunchedEffect(tr.fill) { fill.animateTo(tr.fill.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing)) }
        LaunchedEffect(tr.value) { if ((tr.value ?: 0) > 0) { flash.snapTo(1f); flash.animateTo(0f, tween(900)) } }
        Row(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(64.dp).graphicsLayer { scaleX = 1f + flash.value * 0.12f; scaleY = 1f + flash.value * 0.12f }, contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val sw = 7.dp.toPx()
                    val r = Size(size.width - sw, size.height - sw)
                    val tl = Offset(sw / 2, sw / 2)
                    drawArc(t.line, 0f, 360f, false, tl, r, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
                    drawArc(color, -90f, 360f * fill.value, false, tl, r, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    if (flash.value > 0f) drawCircle(color.copy(alpha = 0.35f * flash.value), radius = size.minDimension / 2 + 6.dp.toPx() * flash.value, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                }
                Text(tr.value?.toString() ?: "–", color = color, fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(tr.label, color = t.ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 18.sp)
                Text(tr.text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 18.sp)
            }
        }
    }
}
