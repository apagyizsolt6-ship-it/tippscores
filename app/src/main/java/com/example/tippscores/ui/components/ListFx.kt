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
