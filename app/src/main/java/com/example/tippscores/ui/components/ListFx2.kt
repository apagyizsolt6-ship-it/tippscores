package com.example.tippscores.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.UiLayout
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ListOddsService
import com.example.tippscores.domain.LegNow
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.LivePressure
import com.example.tippscores.ui.theme.ColorLook
import kotlin.math.PI
import kotlin.math.sin

// ===================================================================== görgetés: dőlés

/** A lista görgetési lendületéből dönti meg a kártyákat; elengedéskor visszarugózik. */
@Composable
fun rememberTiltConnection(state: LazyListState): NestedScrollConnection {
    val on = ListFx.on(UiLayout.FX_TILT)
    val conn = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (ListFx.on(UiLayout.FX_TILT)) ListTilt.deg = (ListTilt.deg * 0.7f + available.y * 0.09f).coerceIn(-6f, 6f)
                return Offset.Zero
            }
        }
    }
    val scrolling = state.isScrollInProgress
    LaunchedEffect(scrolling, on) {
        if (!scrolling || !on) animate(ListTilt.deg, 0f, animationSpec = tween(320)) { v, _ -> ListTilt.deg = v }
    }
    DisposableEffect(Unit) { onDispose { ListTilt.deg = 0f } }
    return conn
}

// ===================================================================== lebegő bajnokság-címke

/** Görgetés közben a lista tetején az épp látható meccs bajnoksága (váltáskor átúszik). */
@Composable
fun StickyLeagueChip(state: LazyListState, byId: Map<String, Match>, modifier: Modifier = Modifier) {
    val league by remember(byId) {
        derivedStateOf {
            if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset < 40) null
            else state.layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { info -> (info.key as? String)?.let { byId[it] } }?.leagueName
        }
    }
    val shown = league
    Box(modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedContent(
            targetState = shown,
            transitionSpec = { (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it / 2 } + fadeOut()) },
            label = "stickyLeague"
        ) { name ->
            if (name != null) {
                val c = ColorLook.league(name)
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.96f)).padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(c))
                    Spacer(Modifier.width(6.dp))
                    Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1B1F33), maxLines = 1)
                }
            } else {
                Spacer(Modifier.height(0.dp))
            }
        }
    }
}

// ===================================================================== élő szelvénysáv

private class StripItem(val id: String, val label: String, val good: Int, val total: Int, val danger: Boolean)

/** A lista tetején: a ma élő szelvényeid, és hogy hány lábuk áll épp nyerésre. */
@Composable
fun LiveSlipStrip(matches: List<Match>, tick: Int, onOpen: () -> Unit) {
    val context = LocalContext.current
    val items by produceState(emptyList<StripItem>(), tick, matches) {
        value = try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val ids = matches.filter { it.isLive }.map { it.id }.toSet()
                if (ids.isEmpty()) emptyList() else SlipStore(context).slips()
                    .filter { s -> s.status == SlipStatus.OPEN && s.legs.any { it.matchId in ids } }
                    .take(6)
                    .mapIndexed { i, s -> stripOf(s, i, matches) }
            }
        } catch (_: Exception) { emptyList() }
    }
    if (items.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEach { StripCard(it, onOpen) }
        }
    }
}

private fun stripOf(s: Slip, i: Int, matches: List<Match>): StripItem {
    val st = legNowStates(s, matches)
    val good = st.count { it == LegNow.WON || it == LegNow.WINNING }
    val bad = st.any { it == LegNow.LOST || it == LegNow.LOSING }
    return StripItem(s.id, s.name?.takeIf { it.isNotBlank() } ?: "Szelvény ${i + 1}", good, s.legs.size, bad)
}

@Composable
private fun StripCard(s: StripItem, onOpen: () -> Unit) {
    val frac by animateFloatAsState(if (s.total == 0) 0f else s.good.toFloat() / s.total, tween(900), label = "strip")
    val tone = if (s.danger) Color(0xFFE63946) else Color(0xFF12B76A)
    Column(
        Modifier.width(150.dp).clip(RoundedCornerShape(16.dp)).background(tone.copy(alpha = 0.12f)).clickable { onOpen() }.padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🎫 ", fontSize = 12.sp)
            Text(s.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = Color(0xFF1B1F33), modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
        AnimatedContent(targetState = s.good, transitionSpec = { (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut()) }, label = "stripN") { n ->
            Text("$n / ${s.total} nyerő", fontSize = 15.sp, fontWeight = FontWeight.Black, color = tone)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(tone.copy(alpha = 0.18f))) {
            Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(50)).background(tone))
        }
    }
}

// ===================================================================== 1/X/2 esélycsík

/** A szorzókból számolt 1/X/2 esély (fogadóiroda-árrés nélkül), szétnyíló csíkként. */
@Composable
fun ChanceBar(m: Match, refresh: Int, modifier: Modifier = Modifier) {
    val o = remember(m.id, refresh) { ListOddsService.get(m.id) }
    if (o != null && o.home > 1.0 && o.draw > 1.0 && o.away > 1.0) {
        val ih = 1 / o.home; val id = 1 / o.draw; val ia = 1 / o.away
        val sum = ih + id + ia
        val ph = (ih / sum).toFloat(); val pd = (id / sum).toFloat(); val pa = (ia / sum).toFloat()
        val k = remember(m.id) { Animatable(0f) }
        LaunchedEffect(m.id) { k.animateTo(1f, tween(900)) }
        val h = Color(0xFF5B3DF5); val d = Color(0xFF98A2B3); val a = Color(0xFFF79009)
        Column(modifier.fillMaxWidth()) {
            Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                val w = size.width * k.value
                val x0 = (size.width - w) / 2
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                drawRoundRect(h, topLeft = Offset(x0, 0f), size = androidx.compose.ui.geometry.Size(w * ph, size.height), cornerRadius = r)
                drawRect(d, topLeft = Offset(x0 + w * ph, 0f), size = androidx.compose.ui.geometry.Size(w * pd, size.height))
                drawRoundRect(a, topLeft = Offset(x0 + w * (ph + pd), 0f), size = androidx.compose.ui.geometry.Size(w * pa, size.height), cornerRadius = r)
            }
            Row(Modifier.fillMaxWidth().padding(top = 2.dp).graphicsLayer { alpha = k.value }) {
                Text("1 · ${(ph * 100).toInt()}%", fontSize = 10.sp, color = h, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("X · ${(pd * 100).toInt()}%", fontSize = 10.sp, color = d, fontWeight = FontWeight.Bold)
                Text("2 · ${(pa * 100).toInt()}%", fontSize = 10.sp, color = a, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}

// ===================================================================== követett meccsek: szöglet, piros lap, nyomás

/** Követett élő meccsen: pörgő szögletszám, becsúszó piros lap, nyomás-hullám. Adat nélkül nem rajzol semmit. */
@Composable
fun FollowFx(m: Match, modifier: Modifier = Modifier) {
    LiveCountsCache.version
    val rec = if (m.isLive) LiveCountsCache.get(m.id) else null
    if (rec != null) {
        val hc = rec.homeCorners; val ac = rec.awayCorners
        val hr = rec.homeRed ?: 0; val ar = rec.awayRed ?: 0
        val p = LivePressure.level(m.id)
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (hc != null && ac != null) {
                Text("⛳", fontSize = 12.sp)
                AnimatedContent(targetState = "$hc–$ac", transitionSpec = { (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut()) }, label = "corners") { s ->
                    Text(s, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF475467))
                }
            }
            if (hr + ar > 0) RedCard(hr, ar)
            if (p > 0.05f) PressureWave(p, Modifier.weight(1f).height(14.dp)) else Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun RedCard(hr: Int, ar: Int) {
    val k = remember("$hr|$ar") { Animatable(0f) }
    LaunchedEffect("$hr|$ar") { k.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 260f)) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.graphicsLayer { translationX = (1f - k.value) * 80f; rotationZ = (1f - k.value) * -25f; alpha = k.value.coerceIn(0f, 1f) }) {
        Box(Modifier.size(width = 9.dp, height = 12.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFE63946)))
        Spacer(Modifier.width(3.dp))
        Text(if (hr > 0 && ar > 0) "$hr–$ar" else if (hr > 0) "H$hr" else "V$ar", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE63946))
    }
}

@Composable
private fun PressureWave(level: Float, modifier: Modifier) {
    val tr = rememberInfiniteTransition(label = "wave")
    val ph by tr.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "ph")
    val c = Color(0xFFF79009)
    Canvas(modifier) {
        val amp = size.height / 2 * level.coerceIn(0f, 1f)
        val mid = size.height / 2
        val path = androidx.compose.ui.graphics.Path()
        val steps = 40
        for (i in 0..steps) {
            val x = size.width * i / steps
            val y = mid + amp * sin(i / steps.toFloat() * 4f * PI.toFloat() - ph)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, c.copy(alpha = 0.35f + 0.6f * level.coerceIn(0f, 1f)), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}

// ===================================================================== meccsoldal

/** A meccsoldal kinyílásának állása (0 → 1), meccsenként egyszer. */
@Composable
fun rememberOpenFx(key: String?): Float {
    val on = ListFx.on(UiLayout.FX_DETAIL)
    val k = remember(key) { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(key) { if (k.value < 1f) k.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 380f)) }
    return k.value
}

fun openFxModifier(k: Float): Modifier = if (k >= 1f) Modifier else Modifier.graphicsLayer {
    val s = 0.9f + 0.1f * k
    scaleX = s; scaleY = s
    alpha = k.coerceIn(0f, 1f)
    translationY = (1f - k) * 120f
    shape = RoundedCornerShape(((1f - k) * 28f).dp)
    clip = k < 1f
}

/** Fülváltás állapota: a tartalom becsúszik a régi fül irányából, a sorok lépcsőzetesen. */
class TabFx(val p: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, val dir: Float)

@Composable
fun rememberTabFx(tab: Int): TabFx {
    val on = ListFx.on(UiLayout.FX_DETAIL)
    val prev = remember { intArrayOf(tab) }
    val dir = if (tab >= prev[0]) 1f else -1f
    val p = remember(tab) { Animatable(if (on && tab != prev[0]) 0f else 1f) }
    LaunchedEffect(tab) {
        prev[0] = tab
        if (p.value < 1f) p.animateTo(1f, tween(900, easing = LinearEasing))
    }
    return remember(tab) { TabFx(p, dir) }
}

private fun tabSlideLayer(fx: TabFx, i: Int): Modifier = Modifier.graphicsLayer {
    val t = fx.p.value * 900f - i.coerceAtMost(10) * 60f
    val k = (t / 300f).coerceIn(0f, 1f)
    if (k < 1f) {
        alpha = k
        translationX = (1f - k) * 70f * fx.dir
    }
}

/**
 * A meccsoldal listájának egy része, amelynek minden eleme fülváltáskor becsúszik
 * (sorrendben, kicsit késleltetve). A többi elemhez nem nyúl.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
class TabSlideScope(private val base: androidx.compose.foundation.lazy.LazyListScope, private val fx: TabFx) : androidx.compose.foundation.lazy.LazyListScope {
    private var n = 0

    override fun item(key: Any?, contentType: Any?, content: @Composable androidx.compose.foundation.lazy.LazyItemScope.() -> Unit) {
        val mod = tabSlideLayer(fx, n++)
        base.item(key, contentType) {
            val scope = this
            Box(mod) { scope.content() }
        }
    }

    override fun items(count: Int, key: ((index: Int) -> Any)?, contentType: (index: Int) -> Any?, itemContent: @Composable androidx.compose.foundation.lazy.LazyItemScope.(index: Int) -> Unit) {
        val start = n
        n += count
        val f = fx
        base.items(count, key, contentType) { index ->
            val scope = this
            Box(tabSlideLayer(f, start + index)) { scope.itemContent(index) }
        }
    }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    override fun stickyHeader(key: Any?, contentType: Any?, content: @Composable androidx.compose.foundation.lazy.LazyItemScope.() -> Unit) {
        base.stickyHeader(key, contentType, content)
    }
}

/** Lépcsős beúszás az eseménysorban: [index]-edik sor késleltetve. */
@Composable
fun rememberStagger(key: String, index: Int): Float {
    val on = ListFx.on(UiLayout.FX_DETAIL)
    val k = remember(key) { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(key) {
        if (k.value < 1f) {
            kotlinx.coroutines.delay((index.coerceAtMost(14) * 55L))
            k.animateTo(1f, tween(320))
        }
    }
    return k.value
}

// ===================================================================== többi stílus

/** Az Új, Kártyás és Klasszikus stílus sorai: ha be van kapcsolva, [FxWrap]-pel animálva. */
@Composable
fun StyleFx(m: Match, key: String, content: @Composable () -> Unit) {
    if (ListFx.on(UiLayout.FX_STYLES)) FxWrap(m, key, content) else content()
}
