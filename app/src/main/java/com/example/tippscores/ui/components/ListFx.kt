package com.example.tippscores.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.width
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.UiLayout
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

// =====================================================================
// Animált meccslista: események felismerése (gól, kezdés, lefújás,
// szorzó-mozgás, tipp bejött) és a hozzájuk tartozó rövid animációk.
// =====================================================================

object ListFx {
    /** Esemény a csempén. */
    enum class Kind { GOAL, FLIP, EQUAL, KICKOFF, HALF, FINISH, TIPWIN }
    class Ev(val kind: Kind, val at: Long, val text: String, val tone: Int = 0)

    private val score = HashMap<String, Pair<Int, Int>>()
    private val phase = HashMap<String, Int>()      // 0 vár, 1 élő, 2 szünet, 3 vége
    private val tones = HashMap<String, Int>()
    private val events = HashMap<String, Ev>()
    private val odds = HashMap<String, Double>()
    private val oddMoves = HashMap<String, Pair<Int, Long>>()
    private val seen = HashSet<String>()
    private var burstAt = 0L
    private var burstN = 0

    @Volatile
    private var reduced: Boolean? = null

    /** A telefon „animációk kikapcsolása” beállítása. */
    fun reduceMotion(context: Context): Boolean = reduced ?: runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false).also { reduced = it }

    fun on(key: String): Boolean = reduced != true && UiLayout.visible(key)

    private fun phaseOf(m: Match): Int {
        val s = m.status.trim().lowercase()
        return when {
            m.isLive && (s.contains("szünet") || s == "ht" || s.contains("félidő")) -> 2
            m.isLive -> 1
            m.homeScore != null && (TipStore.isFinishedStatus(m.status) || !m.isLive) -> 3
            else -> 0
        }
    }

    /**
     * A meccs friss állapotának összevetése az előzővel. Visszaadja a legutóbbi eseményt, ha még friss (< 4 mp).
     * [tone]: a szelvény-címke hangulata (0 vár, 1 jó, 2 rossz), ha van tipped a meccsen.
     */
    fun observe(m: Match, tone: Int?): Ev? {
        val now = System.currentTimeMillis()
        val h = m.homeScore
        val a = m.awayScore
        val ph = phaseOf(m)
        val oldPh = phase.put(m.id, ph)
        if (h != null && a != null) {
            val old = score.put(m.id, h to a)
            if (old != null && (h + a) > (old.first + old.second) && ph >= 1) {
                val wasLead = old.first.compareTo(old.second)
                val nowLead = h.compareTo(a)
                val scorer = if (h > old.first) com.example.tippscores.data.localization.TeamNames.display(m.homeTeam) else com.example.tippscores.data.localization.TeamNames.display(m.awayTeam)
                events[m.id] = when {
                    wasLead != 0 && nowLead == -wasLead -> Ev(Kind.FLIP, now, "🔄 FORDÍTOTT! $scorer")
                    nowLead == 0 -> Ev(Kind.EQUAL, now, "🤝 EGYENLÍTETT! $scorer")
                    else -> Ev(Kind.GOAL, now, "⚽ GÓÓÓL! $scorer")
                }
            }
        }
        if (oldPh != null && oldPh != ph) {
            when {
                oldPh == 0 && ph == 1 -> events[m.id] = Ev(Kind.KICKOFF, now, "📣 Kezdődik!")
                ph == 2 -> events[m.id] = Ev(Kind.HALF, now, "⏸ Félidő ${h ?: 0}–${a ?: 0}")
                ph == 3 && oldPh in 1..2 -> events[m.id] = Ev(Kind.FINISH, now, "VÉGE", tone ?: 0)
            }
        }
        if (tone != null) {
            val old = tones.put(m.id, tone)
            if (old != null && old != 1 && tone == 1 && ph in 1..2) events[m.id] = Ev(Kind.TIPWIN, now, "✅ Most nyerő a tipped!", 1)
        }
        return events[m.id]?.takeIf { now - it.at < 4_000 }
    }

    /** Szorzó-mozgás: irány (+1/-1) és mikor történt; null, ha nem mozdult az utóbbi 3 mp-ben. */
    fun odd(key: String, v: Double?): Pair<Int, Long>? {
        if (v == null) return null
        val old = odds.put(key, v)
        if (old != null && abs(old - v) >= 0.009) oddMoves[key] = (if (v > old) 1 else -1) to System.currentTimeMillis()
        return oddMoves[key]?.takeIf { System.currentTimeMillis() - it.second < 3_000 }
    }

    /** Belépő animáció késleltetése (ms); null, ha ezt a csempét már láttuk ebben a munkamenetben. */
    fun enterDelay(key: String): Long? {
        if (!seen.add(key)) return null
        val now = System.currentTimeMillis()
        if (now - burstAt > 700) { burstAt = now; burstN = 0 }
        return (burstN++ * 45L).coerceAtMost(450L)
    }
}

/** 0→1 haladás egy esemény óta (1 = vége); az [at] változására újraindul. */
@Composable
fun rememberFxProgress(at: Long?, durationMs: Int): Float {
    val k = remember(at) { Animatable(if (at == null) 1f else ((System.currentTimeMillis() - at).toFloat() / durationMs).coerceIn(0f, 1f)) }
    LaunchedEffect(at) {
        if (at != null && k.value < 1f) k.animateTo(1f, tween(((1f - k.value) * durationMs).roundToInt().coerceAtLeast(1), easing = LinearEasing))
    }
    return k.value
}

/** Beúszás: átlátszóság és eltolás (0 = kész). */
@Composable
fun rememberEnter(key: String, enabled: Boolean): Float {
    val delay = remember(key) { if (enabled) ListFx.enterDelay(key) else null }
    val k = remember(key) { Animatable(if (delay == null) 1f else 0f) }
    LaunchedEffect(key) {
        if (delay != null) { kotlinx.coroutines.delay(delay); k.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
    }
    return k.value
}

/** Koppintáskor besüppedő kártya: a kattintáshoz adandó [MutableInteractionSource] és a méret. */
@Composable
fun rememberPress(enabled: Boolean): Pair<MutableInteractionSource, Float> {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (enabled && pressed) 0.97f else 1f, tween(120), label = "press")
    return src to s
}

/** Átfutó szalag a csempén (gól, kezdés, lefújás…). [k]: 0→1 haladás. */
@Composable
fun FxRibbon(ev: ListFx.Ev, k: Float, modifier: Modifier = Modifier) {
    val bg = when (ev.kind) {
        ListFx.Kind.GOAL -> Color(0xFFF59E0B)
        ListFx.Kind.FLIP -> Color(0xFF7C3AED)
        ListFx.Kind.EQUAL -> Color(0xFF1A73E8)
        ListFx.Kind.KICKOFF -> Color(0xFFE63946)
        ListFx.Kind.HALF -> Color(0xFF5F6782)
        ListFx.Kind.TIPWIN -> Color(0xFF12B76A)
        ListFx.Kind.FINISH -> if (ev.tone == 1) Color(0xFF12B76A) else if (ev.tone == 2) Color(0xFFE63946) else Color(0xFF141B34)
    }
    BoxWithConstraints(modifier) {
        val w = maxWidth
        if (ev.kind == ListFx.Kind.FINISH) {
            // pecsét: nagyról kicsire csapódik
            val e = FastOutSlowInEasing.transform((k * 4f).coerceIn(0f, 1f))
            val s = 2.2f - 1.2f * e
            Text(
                "VÉGE" + when (ev.tone) { 1 -> " ✅"; 2 -> " ❌"; else -> "" },
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 70.dp)
                    .graphicsLayer { scaleX = s; scaleY = s; rotationZ = -12f; alpha = e * (1f - ((k - 0.8f) * 5f).coerceIn(0f, 1f)) }
                    .clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.9f)).padding(horizontal = 10.dp, vertical = 4.dp),
                color = bg, fontSize = 16.sp, fontWeight = FontWeight.Black
            )
        } else {
            // szalag balról jobbra
            val x = (-0.7f + 1.7f * FastOutSlowInEasing.transform(k)) * w.value
            Text(
                ev.text,
                modifier = Modifier.align(Alignment.CenterStart).offset { IntOffset(x.dp.roundToPx(), 0) }
                    .graphicsLayer { alpha = (1f - ((k - 0.85f) * 6f).coerceIn(0f, 1f)) }
                    .clip(RoundedCornerShape(10.dp)).background(bg.copy(alpha = 0.94f)).padding(horizontal = 14.dp, vertical = 6.dp),
                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false
            )
            if (ev.kind == ListFx.Kind.TIPWIN || ev.kind == ListFx.Kind.GOAL) {
                // csillogás
                val sx = (-0.3f + 1.6f * k)
                Canvas(Modifier.matchParentSize()) {
                    val cx = size.width * sx
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent), startX = cx - 90f, endX = cx + 90f)
                    )
                }
            }
        }
    }
}

/** Élő meccs-idő csík labdával. */
@Composable
fun LiveProgressBar(minute: Int?, color: Color, track: Color, modifier: Modifier = Modifier) {
    val p by animateFloatAsState(((minute ?: 0) / 90f).coerceIn(0f, 1f), tween(800), label = "prog")
    Canvas(modifier.fillMaxWidth().height(10.dp)) {
        val y = size.height / 2
        drawLine(track, Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(color, Offset(0f, y), Offset(size.width * p, y), 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(Color.White, 5.dp.toPx(), Offset(size.width * p, y))
        drawCircle(color, 5.dp.toPx(), Offset(size.width * p, y), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}

/** Lüktető gyűrű az élő perc pirula körül. */
@Composable
fun LiveRing(color: Color, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "ring")
    val r by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1300), RepeatMode.Restart), label = "r")
    Canvas(modifier) {
        val grow = 6.dp.toPx() * r
        drawRoundRect(
            color.copy(alpha = (1f - r) * 0.6f),
            topLeft = Offset(-grow, -grow),
            size = androidx.compose.ui.geometry.Size(size.width + grow * 2, size.height + grow * 2),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2 + grow),
            style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())
        )
    }
}

/** Forgó 🎫 jelvény: zöld = épp nyerő, piros = épp vesztő, lila = vár. */
@Composable
fun TicketBadge(tone: Int, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "tk")
    val rot by inf.animateFloat(-14f, 14f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "rot")
    val pu by inf.animateFloat(0.7f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pu")
    val c = when (tone) { 1 -> Color(0xFF12B76A); 2 -> Color(0xFFE63946); else -> Color(0xFF7C3AED) }
    Box(
        modifier.size(26.dp).graphicsLayer { rotationZ = rot; scaleX = pu; scaleY = pu }.clip(RoundedCornerShape(50)).background(c),
        contentAlignment = Alignment.Center
    ) { Text("🎫", fontSize = 12.sp) }
}

/** Átforduló homokóra (szünetben). */
@Composable
fun HourGlass(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "hg")
    val r by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "hgr")
    Text("⏳", modifier = modifier.graphicsLayer { rotationZ = if (r < 180f) 0f else ((r - 180f) / 180f) * 180f }, fontSize = 13.sp)
}

/** Üres lista: a kapu felé guruló labda. */
@Composable
fun RollingBall(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "ball")
    val k by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "k")
    BoxWithConstraints(modifier.fillMaxWidth().height(90.dp)) {
        val w = maxWidth.value
        val bounce = abs(sin(k * Math.PI * 3)).toFloat() * 34f * (1f - k * 0.5f)
        Text("🥅", modifier = Modifier.align(Alignment.BottomEnd).padding(end = 24.dp), fontSize = 40.sp)
        Text(
            "⚽",
            modifier = Modifier.align(Alignment.BottomStart).offset { IntOffset(((24 + k * (w - 110)).dp).roundToPx(), (-bounce).dp.roundToPx()) }
                .graphicsLayer { rotationZ = k * 720f },
            fontSize = 26.sp
        )
    }
}

// ===================================================================== bővítések

/** Görgetési lendület: a kártyák ennyi fokkal dőlnek meg (a lista állítja, a csempék rajzoláskor olvassák). */
object ListTilt {
    var deg by androidx.compose.runtime.mutableFloatStateOf(0f)
}

/**
 * Általános animációs keret a többi stílus soraihoz (Új, Kártyás, Klasszikus):
 * beúszás, megugrás és átfutó szalag gólnál, kezdésnél, lefújásnál.
 */
@Composable
fun FxWrap(m: Match, key: String, content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { ListFx.reduceMotion(context) }
    val raw = if (ListFx.on(UiLayout.FX_GOAL) || ListFx.on(UiLayout.FX_KICK)) ListFx.observe(m, null) else null
    val ev = raw?.takeIf { e ->
        when (e.kind) {
            ListFx.Kind.GOAL, ListFx.Kind.FLIP, ListFx.Kind.EQUAL -> ListFx.on(UiLayout.FX_GOAL)
            ListFx.Kind.TIPWIN -> false
            else -> ListFx.on(UiLayout.FX_KICK)
        }
    }
    val k = rememberFxProgress(ev?.at, 3200)
    val enter = rememberEnter("$key|${m.id}", ListFx.on(UiLayout.FX_ENTER))
    val bump = if (ev != null && k < 1f && ev.kind in setOf(ListFx.Kind.GOAL, ListFx.Kind.FLIP, ListFx.Kind.EQUAL)) 1f + 0.04f * sin((k * 3f).coerceAtMost(1f) * Math.PI.toFloat()) else 1f
    Box(Modifier.graphicsLayer {
        alpha = enter; translationY = (1f - enter) * 40f; scaleX = bump; scaleY = bump
        rotationX = ListTilt.deg
    }) {
        content()
        if (ev != null && k < 1f) FxRibbon(ev, k, Modifier.matchParentSize().clip(RoundedCornerShape(14.dp)))
    }
}

/** Appon belüli értesítés (felülről lepottyan). */
object InAppNote {
    class Note(val id: Long, val title: String, val sub: String, val color: Long)
    var note by androidx.compose.runtime.mutableStateOf<Note?>(null)
        private set

    fun show(title: String, sub: String, color: Long = 0xFF5B3DF5) {
        if (!ListFx.on(UiLayout.FX_NOTE)) return
        note = Note(System.nanoTime(), title, sub, color)
    }

    internal fun clear(id: Long) { if (note?.id == id) note = null }
}

/** A lepottyanó értesítések rétege (a képernyő tetején). */
@Composable
fun InAppNoteHost() {
    val n = InAppNote.note ?: return
    androidx.compose.runtime.key(n.id) {
        val k = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            k.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 300f))
            kotlinx.coroutines.delay(3200)
            k.animateTo(0f, tween(260))
            InAppNote.clear(n.id)
        }
        Box(Modifier.fillMaxWidth().padding(top = 36.dp, start = 12.dp, end = 12.dp)) {
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().graphicsLayer { translationY = (k.value - 1f) * 260f; alpha = k.value.coerceIn(0f, 1f) }
                    .clip(RoundedCornerShape(18.dp)).background(Color(n.color)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text(n.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1)
                    Text(n.sub, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Kirajzolódó pipa (nyert) vagy x (vesztett) a szelvény lábainál. */
@Composable
fun AnimatedCheck(won: Boolean, key: String, modifier: Modifier = Modifier, sizeDp: Int = 18) {
    val k = remember(key) { Animatable(if (ListFx.on(UiLayout.FX_SLIPS)) 0f else 1f) }
    LaunchedEffect(key) { if (k.value < 1f) k.animateTo(1f, tween(650)) }
    val c = if (won) Color(0xFF12B76A) else Color(0xFFE63946)
    Canvas(modifier.size(sizeDp.dp)) {
        val v = k.value
        val fill = (v * 2f).coerceAtMost(1f)
        drawCircle(c.copy(alpha = 0.18f + 0.82f * fill), radius = size.minDimension / 2 * (0.6f + 0.4f * fill))
        val draw = ((v - 0.4f) / 0.6f).coerceIn(0f, 1f)
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(2.2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val w = size.width; val h = size.height
        val path = androidx.compose.ui.graphics.Path()
        if (won) {
            val p1 = Offset(w * 0.28f, h * 0.52f); val p2 = Offset(w * 0.44f, h * 0.68f); val p3 = Offset(w * 0.74f, h * 0.36f)
            path.moveTo(p1.x, p1.y)
            val a = (draw * 2f).coerceAtMost(1f)
            path.lineTo(p1.x + (p2.x - p1.x) * a, p1.y + (p2.y - p1.y) * a)
            if (draw > 0.5f) { val b = (draw - 0.5f) * 2f; path.lineTo(p2.x + (p3.x - p2.x) * b, p2.y + (p3.y - p2.y) * b) }
        } else {
            val a = draw
            path.moveTo(w * 0.32f, h * 0.32f); path.lineTo(w * (0.32f + 0.36f * a), h * (0.32f + 0.36f * a))
            if (a > 0.5f) { path.moveTo(w * 0.68f, h * 0.32f); val b = (a - 0.5f) * 2f; path.lineTo(w * (0.68f - 0.36f * b), h * (0.32f + 0.36f * b)) }
        }
        if (draw > 0f) drawPath(path, Color.White, style = stroke)
    }
}

/**
 * Elhúzós gyorsgombok: a tartalmat balra húzva előjönnek a [buttons] (ikon, felirat, szín, művelet).
 */
@Composable
fun SwipeActions(enabled: Boolean, buttons: List<SwipeButton>, content: @Composable () -> Unit) {
    if (!enabled || buttons.isEmpty()) content() else SwipeActionsImpl(buttons, content)
}

@Composable
private fun SwipeActionsImpl(buttons: List<SwipeButton>, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val widthPx = with(density) { (64.dp * buttons.size).toPx() }
    val off = remember { Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Box {
        if (off.value < -2f) {
            androidx.compose.foundation.layout.Row(
                Modifier.matchParentSize().padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End, verticalAlignment = Alignment.CenterVertically
            ) {
                buttons.forEach { b ->
                    val pop = remember { Animatable(1f) }
                    androidx.compose.foundation.layout.Column(
                        Modifier.width(60.dp).clickable {
                            scope.launch { pop.snapTo(1.4f); pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f)) }
                            b.action(); scope.launch { off.animateTo(0f, tween(220)) }
                        },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(Modifier.size(40.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (pop.value - 1f) * 360f }.clip(RoundedCornerShape(50)).background(b.color), contentAlignment = Alignment.Center) {
                            Text(b.icon, fontSize = 18.sp)
                        }
                        Text(b.label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF5F6782), maxLines = 1)
                    }
                }
            }
        }
        Box(Modifier.offset { IntOffset(off.value.roundToInt(), 0) }.pointerInput(widthPx) {
            detectHorizontalDragGestures(
                onDragEnd = { scope.launch { off.animateTo(if (off.value < -widthPx * 0.45f) -widthPx else 0f, tween(200)) } },
                onDragCancel = { scope.launch { off.animateTo(0f, tween(200)) } }
            ) { change, d ->
                change.consume()
                scope.launch { off.snapTo((off.value + d).coerceIn(-widthPx * 1.1f, 0f)) }
            }
        }) { content() }
    }
}

class SwipeButton(val icon: String, val label: String, val color: Color, val action: () -> Unit)

