package com.example.tippscores.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.key
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.KickoffClock
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.local.UiLayout
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ListOddsService
import com.example.tippscores.ui.theme.ColorLook
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Calendar
import java.util.Locale

/** A színes kinézet aktuális tónusa (világos vagy sötét, az app témája szerint). */
@Composable
internal fun colorTone(): ColorLook.Tone = ColorLook.tone(LocalAppColors.current.isDark)

/** Színes, átmenetes fejléc: cím, alcím, jobbra opcionális gombok. */
@Composable
internal fun ColorHead(title: String, sub: String, right: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Brush.linearGradient(ColorLook.HEAD)).statusBarsPadding().padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 30.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        right()
    }
}

/** Kerek gomb a színes fejlécben. */
@Composable
internal fun ColorHeadButton(text: String, onClick: () -> Unit) {
    Text(
        text, modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold
    )
}

/** Kerek kapcsolósáv (például Hátralévő / Élő). */
@Composable
internal fun ColorPills(items: List<Pair<String, Int?>>, selected: Int, liveDot: Int = -1, onPick: (Int) -> Unit) {
    val t = colorTone()
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 10.dp).clip(RoundedCornerShape(50)).background(t.box)
            .border(1.dp, t.line, RoundedCornerShape(50)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEachIndexed { i, (label, count) ->
            val on = i == selected
            Row(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) t.ink else Color.Transparent).clickable { onPick(i) }.padding(vertical = 9.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                if (i == liveDot) Box(modifier = Modifier.padding(end = 6.dp).size(8.dp).clip(CircleShape).background(t.bad))
                Text(label, color = if (on) t.bg else t.soft, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                count?.let {
                    Text(
                        "$it", modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(50)).background(if (on) t.bg else t.chip).padding(horizontal = 7.dp, vertical = 1.dp),
                        color = t.ink, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

/** Kétszínű mezkarika. */
@Composable
internal fun KitDot(color: Color, size: Int = 12) {
    Box(
        modifier = Modifier.size(size.dp).clip(CircleShape)
            .background(Brush.linearGradient(0.5f to color, 0.5f to Color.White, start = androidx.compose.ui.geometry.Offset.Zero, end = androidx.compose.ui.geometry.Offset(size * 3f, size * 3f)))
            .border(0.5.dp, Color.Black.copy(alpha = 0.15f), CircleShape)
    )
}

/** Hátralévő: még el nem kezdődött, nem befejezett meccs. */
internal fun isUpcoming(m: Match): Boolean =
    !m.isLive && m.homeScore == null && !TipStore.isFinishedStatus(m.status) && m.status != "Elhalasztva" && m.status != "Törölve" && m.status.contains(':')

/** A kezdés időpontja (ezredmásodperc): a pontos letöltött kezdés, különben a nap + az „óó:pp” a listából. */
private fun kick(m: Match, offset: Int = 0): Long = KickoffClock.get(m.id) ?: run {
    val p = m.status.trim().split(":").mapNotNull { it.take(2).toIntOrNull() }
    if (p.size < 2) Long.MAX_VALUE
    else {
        val at = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, offset)
            set(Calendar.HOUR_OF_DAY, p[0]); set(Calendar.MINUTE, p[1]); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        // A mai listán egy éjfél utáni kezdés (pl. 00:30) a holnapi napra esik: 12 óránál régebbi időpontot holnapra teszünk
        if (offset == 0 && at < System.currentTimeMillis() - 12 * 3_600_000L) at + 24 * 3_600_000L else at
    }
}

private fun minuteOf(m: Match): String = m.status.trim().let { s -> if (s.firstOrNull()?.isDigit() == true && !s.contains(':')) s.removeSuffix("'") + "'" else s }

/**
 * A színes meccslista: felül Hátralévő / Élő, alatta kompakt, kerek, a bajnokság színével színezett csempék, időrendben.
 * A „Ma ▾” gombbal másik napra lehet ugrani. Minden eleme ki-be kapcsolható a fül testreszabásában.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ColorMatchList(
    matches: List<Match>,
    offset: Int,
    loading: Boolean,
    error: String?,
    onDay: (Int) -> Unit,
    onMatch: (String) -> Unit,
    onEdit: () -> Unit,
    actions: RowActions = RowActions(),
    extras: (Match) -> RowExtras = { RowExtras() },
    onOpenSlip: () -> Unit = {},
    onSwipe: () -> Unit = {},
    onSlot: () -> Unit = {},
    onRecipe: () -> Unit = {},
    onBomb: () -> Unit = {},
    startLive: Boolean = false,
    top: @Composable () -> Unit = {}
) {
    val t = colorTone()
    val context = LocalContext.current
    var tab by remember(startLive) { mutableIntStateOf(if (startLive) 1 else 0) }
    var dayOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var tints by remember { mutableIntStateOf(0) }
    val odds = ListOddsService.version
    val q = query.trim().lowercase()
    fun hit(m: Match) = q.isEmpty() || m.homeTeam.lowercase().contains(q) || m.awayTeam.lowercase().contains(q) || m.leagueName.lowercase().contains(q) ||
        TeamNames.display(m.homeTeam).lowercase().contains(q) || TeamNames.display(m.awayTeam).lowercase().contains(q)
    // Percenként újranézzük az órát: ami már elkezdődött (és nem élő), az eltűnik a Hátralévőből
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            now = System.currentTimeMillis()
        }
    }
    val minute = now / 60_000L
    // Elmúlt napokon nincs hátralévő meccs: ott az eredmények látszanak
    val past = offset < 0
    val upcoming = remember(matches, q, offset, minute) {
        if (past) matches.filter { !it.isLive && it.homeScore != null && hit(it) }.sortedWith(compareBy<Match> { kick(it, offset) }.thenBy { it.leagueName })
        else matches.filter { isUpcoming(it) && hit(it) && kick(it, offset) > now }.sortedWith(compareBy<Match> { kick(it, offset) }.thenBy { it.leagueName })
    }
    // A készülő szelvény tippjei: a kiválasztott szorzó kiemelve látszik
    var slipTick by remember { mutableIntStateOf(0) }
    val draftLegs by androidx.compose.runtime.produceState(emptyList<com.example.tippscores.data.local.SlipLeg>(), slipTick, matches, SlipBarSignal.version, com.example.tippscores.data.local.DraftSignal.version) {
        value = try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.tippscores.data.local.SlipStore(context).draft()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    val draft = remember(draftLegs) { draftLegs.associate { it.matchId to (it.market to it.outcome) } }
    // Repülő tippek: a koppintott szorzó ívben a lenti szelvénysávba száll
    val flights = remember { androidx.compose.runtime.mutableStateListOf<ColorFlight>() }
    var rootAt by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var rootSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    // Saját tippek meccsenként: nyitott és lezárt szelvény (feltéve), készülő és mentett szelvény (tervezett)
    val mine by androidx.compose.runtime.produceState(emptyMap<String, List<ColorLeg>>(), slipTick, matches) {
        value = try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val out = HashMap<String, MutableList<ColorLeg>>()
                val byId = matches.associateBy { it.id }
                fun ok(l: com.example.tippscores.data.local.SlipLeg): Boolean {
                    val mm = byId[l.matchId]
                    return mm == null || com.example.tippscores.domain.LegMatch.compatible(l, mm)
                }
                val store = com.example.tippscores.data.local.SlipStore(context)
                store.slips().forEach { sl -> sl.legs.filter(::ok).forEach { out.getOrPut(it.matchId) { ArrayList() }.add(ColorLeg(it, true)) } }
                store.draft().filter(::ok).forEach { out.getOrPut(it.matchId) { ArrayList() }.add(ColorLeg(it, false)) }
                com.example.tippscores.data.local.SavedSlipStore(context).all().forEach { sv ->
                    sv.legs.filter(::ok).forEach { out.getOrPut(it.matchId) { ArrayList() }.add(ColorLeg(it, false)) }
                }
                out as Map<String, List<ColorLeg>>
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }
    val pick = ColorPick(
        fly = { at, label -> if (UiLayout.visible(UiLayout.PR_FLY) && at != androidx.compose.ui.geometry.Offset.Zero) flights.add(ColorFlight(System.nanoTime(), at, label)) },
        picked = { draft[it] },
        add = { m, o, v -> actions.onAddLeg(m, o, v); slipTick++ },
        addManual = { m, o, v -> actions.onAddManualLeg(m, ROW_X12, o, v); slipTick++ },
        drop = { m -> com.example.tippscores.data.local.SlipStore(context).removeFromDraft(m.id); slipTick++ }
    )
    val live = remember(matches, q) { matches.filter { it.isLive && hit(it) } }
    // A mezszínek a címerekből jönnek: egyszer betöltjük őket
    LaunchedEffect(matches.size) {
        val ids = (upcoming + live).take(60).flatMap { listOf(it.homeTeamId, it.awayTeamId) }.filterNotNull().distinct()
        var n = 0
        for (id in ids) {
            if (TeamTints.known(id) == null) try { TeamTints.load(context, id); n++ } catch (_: Exception) { }
            if (n > 0 && n % 8 == 0) tints++
        }
        tints++
    }
    val dayName = remember(offset) {
        when (offset) {
            0 -> "Ma"; 1 -> "Holnap"; -1 -> "Tegnap"
            else -> Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }.let { c -> String.format(Locale("hu"), "%d. %d.", c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)) }
        }
    }
    val dateText = remember(offset) {
        Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }.let { c ->
            val days = listOf("vasárnap", "hétfő", "kedd", "szerda", "csütörtök", "péntek", "szombat")
            val months = listOf("január", "február", "március", "április", "május", "június", "július", "augusztus", "szeptember", "október", "november", "december")
            "${days[c.get(Calendar.DAY_OF_WEEK) - 1].replaceFirstChar { it.uppercase() }}, ${months[c.get(Calendar.MONTH)]} ${c.get(Calendar.DAY_OF_MONTH)}."
        }
    }
    val barOn = UiLayout.visible(UiLayout.PR_FLY) && draftLegs.isNotEmpty()
    Box(modifier = Modifier.fillMaxSize().androidx_onPlaced { at, size -> rootAt = at; rootSize = size }) {
    Column(modifier = Modifier.fillMaxSize().background(t.bg)) {
        ColorHead("Meccsek", dateText) {
            if (UiLayout.visible(UiLayout.COL_SEARCH)) ColorHeadButton(if (searchOpen) "✕" else "🔍") { searchOpen = !searchOpen; if (!searchOpen) query = "" }
            if (UiLayout.visible(UiLayout.COL_EDIT)) ColorHeadButton("✎", onEdit)
            if (UiLayout.visible(UiLayout.COL_DAY)) ColorHeadButton("$dayName ▾") { dayOpen = !dayOpen }
        }
        if (dayOpen) DayRow(offset) { onDay(it); dayOpen = false }
        if (searchOpen) {
            androidx.compose.material3.OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("Csapat vagy bajnokság…", color = t.soft) },
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp)
            )
        }
        val showTabs = UiLayout.visible(UiLayout.COL_TABS)
        if (showTabs) ColorPills(listOf((if (past) "Eredmények" else "Hátralévő") to upcoming.size, "Élő" to live.size), tab, liveDot = if (live.isNotEmpty()) 1 else -1) { tab = it }
        val list = if (tab == 1 && showTabs) live else upcoming
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        val tiltConn = rememberTiltConnection(listState)
        val byIdList = remember(list) { list.associateBy { it.id } }
        Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().then(if (ListFx.on(UiLayout.FX_TILT)) Modifier.nestedScroll(tiltConn) else Modifier), contentPadding = PaddingValues(bottom = if (barOn) 96.dp else 16.dp, top = if (showTabs) 0.dp else 10.dp)) {
            item { top() }
            if (ListFx.on(UiLayout.FX_STRIP)) item(key = "liveSlipStrip") { LiveSlipStrip(matches, slipTick, onOpenSlip) }
            // Húzogatós tippelés és tipp-automata
            val acts = listOfNotNull(
                ("🃏 Húzogatós" to onSwipe).takeIf { UiLayout.visible(UiLayout.PR_SWIPE) },
                ("🎰 Meglepetés" to onSlot).takeIf { UiLayout.visible(UiLayout.PR_SLOT) },
                ("💣 Bomba" to onBomb).takeIf { UiLayout.visible(UiLayout.PR_BOMB) },
                ("🧩 Recept" to onRecipe).takeIf { UiLayout.visible(UiLayout.PR_RECIPE) }
            )
            if (offset >= 0 && tab == 0 && acts.isNotEmpty()) item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    acts.forEach { (label, go) -> ColorActionPill(label, Modifier.padding(horizontal = 0.dp), go) }
                }
            }
            if (list.isEmpty()) item {
                Text(
                    when {
                        loading -> "Betöltés…"
                        error != null -> error
                        tab == 1 -> "Most nincs élő meccs."
                        past -> "Erre a napra nincs lezárt meccs."
                        else -> "Erre a napra nincs több hátralévő meccs."
                    },
                    modifier = Modifier.fillMaxWidth().padding(24.dp), color = t.soft, fontSize = 15.sp, textAlign = TextAlign.Center
                )
                if (!loading && error == null && ListFx.on(UiLayout.FX_ENTER)) RollingBall(Modifier.padding(horizontal = 24.dp))
            }
            items(list, key = { it.id }) { m ->
                Box(if (ListFx.on(UiLayout.FX_MOVE)) Modifier.animateItemPlacement() else Modifier) {
                    SwipeActions(
                        ListFx.on(UiLayout.FX_SWIPE),
                        listOfNotNull(
                            SwipeButton("📌", if (extras(m).marks.pinned) "Levesz" else "Kitűz", Color(0xFFFFE8A3)) { actions.onTogglePin(m) },
                            ListOddsService.get(m.id)?.takeIf { !m.isLive && m.homeScore == null }?.let { o ->
                                val side = ROW_SIDES[o.favourite]
                                val v = listOf(o.home, o.draw, o.away)[o.favourite]
                                SwipeButton("🎫", "Esélyes ${oddShort(v)}", Color(0xFFD9D2FF)) { pick.add(m, side, v) }
                            }
                        )
                    ) {
                        ColorTile(m, tints + odds + TypedOdds.version, onMatch, pick, extras(m), mine[m.id].orEmpty(), offset)
                    }
                }
            }
        }
        if (ListFx.on(UiLayout.FX_STICKY)) StickyLeagueChip(listState, byIdList, Modifier.align(Alignment.TopCenter))
        }
    }
    if (barOn && turboOn) TurboDock(draftLegs, remember(draftLegs.size) { com.example.tippscores.data.local.QuickStake.last(context) }, Modifier.align(Alignment.BottomCenter), onOpenSlip)
    else if (barOn) ColorSlipBar(draftLegs, Modifier.align(Alignment.BottomCenter), onOpenSlip)
    // A repülő szorzók a sáv felé
    val density = androidx.compose.ui.platform.LocalDensity.current
    flights.toList().forEach { f ->
        key(f.id) {
            val k = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(Unit) {
                k.animateTo(1f, androidx.compose.animation.core.tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                flights.remove(f)
                SlipBarSignal.bump++
            }
            val from = f.from - rootAt
            val to = with(density) { androidx.compose.ui.geometry.Offset(rootSize.width / 2f, rootSize.height - 48.dp.toPx()) }
            val lift = with(density) { 160.dp.toPx() }
            val x = from.x + (to.x - from.x) * k.value
            val y = from.y + (to.y - from.y) * k.value - kotlin.math.sin(k.value * Math.PI).toFloat() * lift
            Text(
                f.label, modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset((x - with(density) { 24.dp.toPx() }).toInt(), (y - with(density) { 15.dp.toPx() }).toInt()) }
                    .graphicsLayer { scaleX = 1f - 0.35f * k.value; scaleY = 1f - 0.35f * k.value; alpha = 1f - 0.4f * k.value }
                    .width(48.dp).clip(RoundedCornerShape(50)).background(t.accent).padding(vertical = 6.dp),
                color = t.onAccent, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
            )
        }
    }
    }
}

/** Egy szelvény felé repülő szorzó. */
internal class ColorFlight(val id: Long, val from: androidx.compose.ui.geometry.Offset, val label: String)

/** Ha máshonnan (húzogatós pakli, automata) kerül tipp a szelvényre, a sáv ebből tudja, hogy újra kell olvasni. */
internal object SlipBarSignal {
    var version by androidx.compose.runtime.mutableIntStateOf(0)
    var bump by androidx.compose.runtime.mutableIntStateOf(0)
}

private fun Modifier.androidx_onPlaced(block: (androidx.compose.ui.geometry.Offset, androidx.compose.ui.unit.IntSize) -> Unit): Modifier =
    onGloballyPositioned { block(it.positionInRoot(), it.size) }

@Composable
private fun ColorActionPill(text: String, modifier: Modifier, onClick: () -> Unit) {
    val t = colorTone()
    Text(
        text, modifier = modifier.clip(RoundedCornerShape(50)).background(t.box).border(1.dp, t.line, RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        color = t.ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
    )
}

/** A lenti szelvénysáv: hány tipp, eredő szorzó (megugrik minden új tippnél) és a várható nyeremény. */
@Composable
private fun ColorSlipBar(legs: List<com.example.tippscores.data.local.SlipLeg>, modifier: Modifier, onOpen: () -> Unit) {
    val t = colorTone()
    val context = LocalContext.current
    val odd = legs.fold(1.0) { a, l -> a * l.odd }
    val stake = remember(legs.size) { com.example.tippscores.data.local.QuickStake.last(context) }
    val bump = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(SlipBarSignal.bump, legs.size) {
        bump.snapTo(1.25f)
        bump.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 500f))
    }
    Row(
        modifier = modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Color(0xFF141B34))
            .clickable(onClick = onOpen).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("🎟 ${legs.size} tipp", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "→ " + String.format(Locale("hu", "HU"), "%,d Ft", Math.round(odd * stake)), modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            color = Color(0xFFC9CEE6), fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1
        )
        Text(
            String.format(Locale("hu", "HU"), "%.2f×", odd), modifier = Modifier.graphicsLayer { scaleX = bump.value; scaleY = bump.value },
            color = Color(0xFFB9FF66), fontSize = 21.sp, fontWeight = FontWeight.Black
        )
    }
}

@Composable
private fun DayRow(offset: Int, onDay: (Int) -> Unit) {
    val t = colorTone()
    Row(modifier = Modifier.fillMaxWidth().background(t.bg).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (-2..4).forEach { off ->
            val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, off) }
            val on = off == offset
            Column(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (on) t.ink else t.box).border(1.dp, t.line, RoundedCornerShape(14.dp)).clickable { onDay(off) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(if (off == 0) "Ma" else listOf("V", "H", "K", "Sz", "Cs", "P", "Sz")[c.get(Calendar.DAY_OF_WEEK) - 1], color = if (on) t.bg else t.soft, fontSize = 11.sp)
                Text("${c.get(Calendar.DAY_OF_MONTH)}", color = if (on) t.bg else t.ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/** Egy meccs kompakt, kerek csempéje: időkapszula a bajnokság színében, mezkarikák, szorzók vagy állás. */
@Composable
private fun ColorTile(m: Match, refresh: Int, onMatch: (String) -> Unit, pick: ColorPick, ex: RowExtras, legs: List<ColorLeg>, offset: Int = 0) {
    val t = colorTone()
    val context = LocalContext.current
    var asking by remember(m.id) { mutableStateOf<String?>(null) }
    asking?.let { o ->
        TypeOddDialog(m, ROW_X12, o, when (o) { "Hazai" -> TeamNames.display(m.homeTeam) + " nyer"; "Vendég" -> TeamNames.display(m.awayTeam) + " nyer"; else -> "Döntetlen" }, onDismiss = { asking = null }) {
            pick.addManual(m, o, it)
            asking = null
        }
    }
    val dark = LocalAppColors.current.isDark
    val col = ColorLook.league(m.leagueName)
    val home = remember(m.homeTeamId, refresh) { ColorLook.home(m) }
    val away = remember(m.awayTeamId, refresh) { ColorLook.away(m) }
    val shape = RoundedCornerShape(22.dp)
    val done = !m.isLive && m.homeScore != null
    val tag = colorSlipTag(m, legs, done)
    // Animációk: esemény (gól, kezdés, lefújás, tipp bejött), beúszás, besüppedés
    remember { ListFx.reduceMotion(context) }
    val fxEvRaw = if (ListFx.on(UiLayout.FX_GOAL) || ListFx.on(UiLayout.FX_KICK) || ListFx.on(UiLayout.FX_TIP)) ListFx.observe(m, tag?.second) else null
    val fxEv = fxEvRaw?.takeIf { e ->
        when (e.kind) {
            ListFx.Kind.GOAL, ListFx.Kind.FLIP, ListFx.Kind.EQUAL -> ListFx.on(UiLayout.FX_GOAL)
            ListFx.Kind.TIPWIN -> ListFx.on(UiLayout.FX_TIP)
            else -> ListFx.on(UiLayout.FX_KICK)
        }
    }
    val fxK = rememberFxProgress(fxEv?.at, 3200)
    val fxEnter = rememberEnter("$offset|${m.id}", ListFx.on(UiLayout.FX_ENTER))
    val (fxPress, fxPressS) = rememberPress(ListFx.on(UiLayout.FX_PRESS))
    val fxBump = if (fxEv != null && fxK < 1f && fxEv.kind in setOf(ListFx.Kind.GOAL, ListFx.Kind.FLIP, ListFx.Kind.EQUAL, ListFx.Kind.TIPWIN))
        1f + 0.05f * kotlin.math.sin((fxK * 3f).coerceAtMost(1f) * Math.PI.toFloat()) else 1f
    // Veszély-izzás: élő meccsen a szöglet- és lapütemből, gól után zöld villanás
    val pressure = if (m.isLive && UiLayout.visible(UiLayout.PR_DANGER)) {
        com.example.tippscores.domain.LiveCountsCache.version
        com.example.tippscores.domain.LivePressure.level(m.id)
    } else 0f
    GoalPulseMemory.version.intValue
    val goalAge = if (m.isLive && UiLayout.visible(UiLayout.PR_DANGER)) GoalPulseMemory.elapsedMs(m.id) else Long.MAX_VALUE
    // Kezdésig-óra: a szelvényen lévő meccs az utolsó 15 percben
    val clockOn = !m.isLive && !done && legs.isNotEmpty() && UiLayout.visible(UiLayout.PR_CLOCK)
    var nowMs by remember(m.id) { mutableStateOf(System.currentTimeMillis()) }
    val left = if (clockOn) kick(m, offset) - nowMs else Long.MAX_VALUE
    val counting = left in 1..15 * 60_000L
    if (clockOn && left in 1..(16 * 60_000L)) LaunchedEffect(m.id) {
        while (true) { kotlinx.coroutines.delay(1000L); nowMs = System.currentTimeMillis() }
    }
    val glow = rememberInfiniteTransition(label = "glow")
    val pulse by glow.animateFloat(0.35f, 1f, infiniteRepeatable(tween(if (pressure > 0.6f) 500 else 900), RepeatMode.Reverse), label = "pulse")
    val glowColor = when {
        goalAge < 25_000L -> t.good
        pressure > 0.25f -> t.bad
        counting -> t.accent
        else -> Color.Transparent
    }
    val glowA = when {
        goalAge < 25_000L -> (1f - goalAge / 25_000f) * pulse
        pressure > 0.25f -> pressure * pulse
        counting -> 0.5f + 0.5f * pulse
        else -> 0f
    }
    Box(modifier = Modifier.graphicsLayer {
        alpha = fxEnter; translationY = (1f - fxEnter) * 48f
        val sc = fxPressS * fxBump; scaleX = sc; scaleY = sc
        rotationX = ListTilt.deg
    }) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 6.dp)
            .then(if (glowA > 0f) Modifier.border(3.dp, glowColor.copy(alpha = glowA.coerceIn(0f, 1f)), shape) else Modifier)
            .clip(shape).background(if (goalAge < 25_000L) t.good.copy(alpha = 0.18f * (1f - goalAge / 25_000f)) else col.copy(alpha = if (dark) 0.16f else 0.09f))
            .border(1.dp, col.copy(alpha = if (dark) 0.35f else 0.22f), shape)
            .clickable(interactionSource = fxPress, indication = androidx.compose.foundation.LocalIndication.current) { onMatch(m.id) }.padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
    if (pressure > 0.6f || counting) {
        val mm = (left / 60_000L).toInt()
        val ss = ((left / 1000L) % 60).toInt()
        Text(
            if (counting) String.format(Locale.ROOT, "⏱ kezdésig %02d:%02d", mm, ss) else "⚡ nagy nyomás",
            modifier = Modifier.padding(start = 62.dp, bottom = 4.dp).clip(RoundedCornerShape(50)).background(if (counting) t.accent else t.bad).padding(horizontal = 10.dp, vertical = 3.dp),
            color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.width(52.dp), contentAlignment = Alignment.Center) {
            if (m.isLive && ListFx.on(UiLayout.FX_LIVE)) LiveRing(t.bad, Modifier.matchParentSize())
            Text(
                if (m.isLive) minuteOf(m) else if (done) "Vége" else m.status.trim(), modifier = Modifier.width(52.dp).clip(RoundedCornerShape(50)).background(if (m.isLive) t.bad else if (done) t.soft else if (counting) t.accent else col).padding(vertical = 6.dp),
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1
            )
            if (counting) androidx.compose.foundation.Canvas(modifier = Modifier.matchParentSize()) {
                val frac = left / (15 * 60_000f)
                drawRoundRect(Color.White.copy(alpha = 0.35f), size = androidx.compose.ui.geometry.Size(size.width * frac, 3.dp.toPx()),
                    topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - 3.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
            }
        }
        // Szünetben átforduló homokóra
        if (m.isLive && ListFx.on(UiLayout.FX_KICK) && m.status.trim().lowercase().let { it.contains("szünet") || it == "ht" || it.contains("félidő") }) HourGlass(Modifier.padding(top = 2.dp))
        // Kiírt hosszabbítás (ha az élő adatfolyam közölte)
        if (m.isLive) {
            com.example.tippscores.domain.AddedTime.get(m.id, com.example.tippscores.domain.LiveModel.parseMinute(m.status))?.let { a ->
                Text("⏱ +${a.minutes}'", modifier = Modifier.padding(top = 3.dp), color = Color(0xFFF59E0B), fontSize = 11.sp, fontWeight = FontWeight.Black, maxLines = 1)
            }
        }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            listOf(m.homeTeam to home, m.awayTeam to away).forEach { (name, c) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (UiLayout.visible(UiLayout.COL_KIT)) {
                        KitDot(c)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(TeamNames.display(name), color = t.ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // Jelölések: értékes tipp, kitűzött
            val flags = (if (ex.marks.valueTip) "💎 " else "") + (if (ex.marks.pinned) "📌 " else "")
            if (UiLayout.visible(UiLayout.COL_LEAGUE)) Text(flags + m.leagueName, color = col, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else if (flags.isNotEmpty()) Text(flags.trim(), fontSize = 12.sp)
            if (!done && UiLayout.visible(UiLayout.COL_SIM) && UiLayout.visible(UiLayout.PR_SIM)) {
                rememberSimBadge(m)?.let { b ->
                    Text(
                        b, modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(50)).background(Color(0xFF7C3AED).copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 1.dp),
                        color = Color(0xFF7C3AED), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                    )
                }
            }
        }
        if (m.isLive || done) {
            val redFill = m.isLive && UiLayout.visible(UiLayout.COL_LIVE_RED)
            androidx.compose.animation.AnimatedContent(
                targetState = "${m.homeScore ?: 0} – ${m.awayScore ?: 0}",
                transitionSpec = {
                    if (ListFx.on(UiLayout.FX_GOAL)) (androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn()) togetherWith (androidx.compose.animation.slideOutVertically { -it } + androidx.compose.animation.fadeOut())
                    else androidx.compose.animation.fadeIn(tween(0)) togetherWith androidx.compose.animation.fadeOut(tween(0))
                },
                label = "score"
            ) { sc ->
            Text(
                sc,
                // Élőben választható: piros alapon fehér vagy fehér alapon piros; a lezárt meccs marad a régi (sötét)
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (!m.isLive) t.ink else if (redFill) t.bad else Color.White)
                    .then(if (m.isLive) Modifier.border(1.5.dp, t.bad, RoundedCornerShape(50)) else Modifier).padding(horizontal = 12.dp, vertical = 4.dp),
                color = if (!m.isLive) t.bg else if (redFill) Color.White else t.bad, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold
            )
            }
        } else if (UiLayout.visible(UiLayout.COL_ODDS)) {
            val o = remember(m.id, refresh) { ListOddsService.get(m.id) }
            val typed = remember(m.id, refresh) { TypedOdds.of(context, m.id) }
            val feed = if (o == null) listOf(null, null, null) else listOf(o.home, o.draw, o.away)
            val chosen = pick.picked(m.id)
            val move = ex.oddsMove
            // Szorzó nélkül „+”: koppintásra kézzel beírható, és a tipp a szelvényre kerül
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                // A szorzó forrása: P = TippmixPRO, T = Tippmix
                if (o != null && o.src.isNotEmpty() && UiLayout.visible(UiLayout.COL_SRC)) {
                    Text(o.src, color = t.accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
                ROW_SIDES.forEachIndexed { i, side ->
                    val hand = typed["$ROW_X12|$side"]
                    val v = hand ?: feed[i]
                    val on = chosen?.first == ROW_X12 && chosen.second == side
                    val dir = if (hand == null && UiLayout.visible(UiLayout.COL_MOVE)) move?.at(i) ?: 0 else 0
                    val fav = o != null && hand == null && o.favourite == i
                    val label = androidx.compose.ui.text.buildAnnotatedString {
                        append(v?.let { oddShort(it) } ?: "+")
                        if (dir != 0 && v != null) {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = if (on) t.onAccent else if (dir > 0) t.good else t.bad, fontSize = 9.sp))
                            append(if (dir > 0) "▲" else "▼")
                            pop()
                        }
                    }
                    val oddMv = if (hand == null && ListFx.on(UiLayout.FX_ODDS)) ListFx.odd("${m.id}|$i", feed[i]) else null
                    val oddK = rememberFxProgress(oddMv?.second, 2500)
                    val oddFlash = if (oddMv != null && oddK < 1f) (if (oddMv.first > 0) t.good else t.bad).copy(alpha = 0.5f * (1f - oddK)) else Color.Transparent
                    var at by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                    Text(
                        label,
                        modifier = Modifier.width(if (dir != 0) 50.dp else 44.dp).onGloballyPositioned { at = it.boundsInRoot().center }
                            .clip(RoundedCornerShape(50)).background(if (on) t.accent else t.box).background(oddFlash)
                            .border(1.dp, if (v == null) t.line else Color.Transparent, RoundedCornerShape(50))
                            .clickable {
                                when {
                                    on -> pick.drop(m)
                                    v == null -> asking = side
                                    hand != null -> { pick.fly(at, oddShort(hand)); pick.addManual(m, side, hand) }
                                    else -> { pick.fly(at, oddShort(v)); pick.add(m, side, v) }
                                }
                            }.padding(vertical = 6.dp),
                        color = if (on) t.onAccent else if (v == null) t.soft else if (fav && UiLayout.visible(UiLayout.COL_FAV)) t.accent else t.ink, fontSize = if (v == null) 16.sp else 13.sp,
                        fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1
                    )
                }
            }
        }
    }
    if (m.isLive && ListFx.on(UiLayout.FX_LIVE)) {
        LiveProgressBar(com.example.tippscores.domain.LiveModel.parseMinute(m.status), t.bad, t.line, Modifier.padding(start = 62.dp, top = 6.dp, end = 6.dp))
    }
    if (m.isLive && ListFx.on(UiLayout.FX_FOLLOW)) FollowFx(m, Modifier.padding(start = 62.dp, top = 4.dp, end = 6.dp))
    if (!m.isLive && m.homeScore == null && ListFx.on(UiLayout.FX_CHANCE) && UiLayout.visible(UiLayout.COL_ODDS)) ChanceBar(m, refresh, Modifier.padding(start = 62.dp, top = 6.dp, end = 6.dp))
    if (tag != null && UiLayout.visible(UiLayout.COL_SLIPTAG)) {
        val (txt, tone) = tag
        Text(
            txt, modifier = Modifier.padding(start = 62.dp, top = 6.dp).clip(RoundedCornerShape(50))
                .background(when (tone) { 1 -> t.good.copy(alpha = 0.16f); 2 -> t.bad.copy(alpha = 0.16f); else -> t.box })
                .padding(horizontal = 10.dp, vertical = 4.dp),
            color = when (tone) { 1 -> t.good; 2 -> t.bad; else -> t.ink }, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
    }
    // Átfutó szalag vagy pecsét az eseménynél
    if (fxEv != null && fxK < 1f) FxRibbon(fxEv, fxK, Modifier.matchParentSize().padding(start = 12.dp, end = 12.dp, bottom = 6.dp).clip(shape))
    // Tipp-jelvény: ha tipped van a meccsen
    if (legs.isNotEmpty() && !done && ListFx.on(UiLayout.FX_TIP)) {
        TicketBadge(if (m.isLive) tag?.second ?: 0 else 0, Modifier.align(Alignment.TopEnd).padding(end = 6.dp))
    }
    }
}

/** Saját tipp a meccsen: a láb, és hogy feltett szelvényen van-e (különben tervezett). */
internal class ColorLeg(val leg: com.example.tippscores.data.local.SlipLeg, val placed: Boolean)

private fun colorLegLabel(leg: com.example.tippscores.data.local.SlipLeg): String = when {
    leg.market.contains("1X2") -> when (leg.outcome) { "Hazai" -> "1"; "Döntetlen" -> "X"; "Vendég" -> "2"; else -> leg.outcome }
    leg.market.contains("Mindkét") -> "G/G " + leg.outcome.lowercase(Locale.ROOT)
    else -> leg.outcome
}

/** A csempe alatti szelvény-címke és hangulata (0 = vár, 1 = jó, 2 = rossz), mint a kártyás listán. */
private fun colorSlipTag(m: Match, legs: List<ColorLeg>, finished: Boolean): Pair<String, Int>? {
    if (legs.isEmpty()) return null
    val placed = legs.filter { it.placed }
    val shown = placed.ifEmpty { legs }.first()
    val leg = shown.leg
    val extra = legs.size - 1
    val head = (if (shown.placed) "Szelvényen: " else "Tervezett: ") + colorLegLabel(leg) + " @" +
        String.format(Locale("hu", "HU"), "%.2f", leg.odd) + if (extra > 0) " (+$extra)" else ""
    val h = m.homeScore
    val a = m.awayScore
    if (h == null || a == null || !shown.placed) return head to 0
    val st = com.example.tippscores.domain.SlipLive.state(leg.market, leg.outcome, h, a, finished)
    return when {
        finished -> when (st) {
            com.example.tippscores.domain.LegLive.WON, com.example.tippscores.domain.LegLive.WINNING -> "$head · nyert" to 1
            com.example.tippscores.domain.LegLive.LOST, com.example.tippscores.domain.LegLive.LOSING -> "$head · bukott" to 2
            else -> head to 0
        }
        m.isLive -> when (st) {
            com.example.tippscores.domain.LegLive.WINNING -> "$head · nyerésre áll" to 1
            com.example.tippscores.domain.LegLive.WON -> "$head · bejött" to 1
            com.example.tippscores.domain.LegLive.LOSING -> "$head · bukásra áll" to 2
            com.example.tippscores.domain.LegLive.LOST -> "$head · elbukott" to 2
            null -> "$head · még nem teljesült" to 0
        }
        else -> head to 0
    }
}

/** A csempék szorzóinak műveletei: a szelvényen lévő tipp, hozzáadás listás vagy kézi szorzóval, levétel. */
internal class ColorPick(
    val fly: (androidx.compose.ui.geometry.Offset, String) -> Unit,
    val picked: (String) -> Pair<String, String>?,
    val add: (Match, String, Double) -> Unit,
    val addManual: (Match, String, Double) -> Unit,
    val drop: (Match) -> Unit
)

/** Az alsó sáv egy eleme a színes kinézetben. */
internal class ColorNavItem(val icon: String, val label: String, val on: Boolean, val badge: Int, val go: () -> Unit)

@Composable
internal fun ColorNavBar(items: List<ColorNavItem>) {
    val t = colorTone()
    Row(modifier = Modifier.fillMaxWidth().background(t.nav).navigationBarsPadding()) {
        items.forEach { e ->
            Column(
                modifier = Modifier.weight(1f).clickable(onClick = e.go).padding(top = 8.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val navOn = ListFx.on(UiLayout.FX_NAV)
                val jump by androidx.compose.animation.core.animateFloatAsState(
                    if (e.on && navOn) 1.2f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 500f), label = "nav"
                )
                val badgeInf = rememberInfiniteTransition(label = "badge")
                val badgePulse by badgeInf.animateFloat(1f, if (navOn) 1.18f else 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "bp")
                Box {
                    Text(e.icon, fontSize = 19.sp, color = if (e.on) t.accent else t.soft, modifier = Modifier.graphicsLayer { scaleX = jump; scaleY = jump; translationY = -(jump - 1f) * 30f })
                    if (e.badge > 0) Text(
                        "${e.badge}", modifier = Modifier.align(Alignment.TopEnd).padding(start = 18.dp).graphicsLayer { scaleX = badgePulse; scaleY = badgePulse }.clip(RoundedCornerShape(50)).background(t.bad).padding(horizontal = 5.dp),
                        color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold
                    )
                }
                Text(e.label, color = if (e.on) t.accent else t.soft, fontSize = 12.sp, fontWeight = if (e.on) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

/** Egy csempe a Több menüben. */
internal class ColorMoreItem(val icon: String, val title: String, val sub: String, val color: Color, val go: () -> Unit)

/** A Több menü: minden, ami nincs az alsó sávban, színes csempékben. */
@Composable
internal fun ColorMorePage(items: List<ColorMoreItem>, onEdit: () -> Unit) {
    val t = colorTone()
    Column(modifier = Modifier.fillMaxSize().background(t.bg)) {
        ColorHead("Több", "Minden más egy helyen") { ColorHeadButton("✎ Elrendezés", onEdit) }
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items.chunked(2)) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { it ->
                        val shape = RoundedCornerShape(24.dp)
                        Column(
                            modifier = Modifier.weight(1f).clip(shape).background(it.color.copy(alpha = 0.10f)).border(1.dp, it.color.copy(alpha = 0.25f), shape).clickable(onClick = it.go).padding(12.dp)
                        ) {
                            Box(modifier = Modifier.size(38.dp).clip(CircleShape).background(it.color), contentAlignment = Alignment.Center) { Text(it.icon, fontSize = 18.sp) }
                            Text(it.title, modifier = Modifier.padding(top = 8.dp), color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            Text(it.sub, color = t.soft, fontSize = 12.sp, maxLines = 2)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item {
                Text(
                    "Az alsó sávba legfeljebb 4 fül fér. Amit kiveszel onnan, az ide kerül; az Elrendezésben áthelyezheted, ki- és bekapcsolhatod őket.",
                    modifier = Modifier.padding(4.dp), color = t.soft, fontSize = 13.sp
                )
            }
        }
    }
}

/** A színes kinézet egyszerű fejléce a többi fülhöz (Szelvény, Tippek…). */
@Composable
internal fun ColorSectionHead(title: String, onEdit: () -> Unit, onSettings: () -> Unit) {
    ColorHead(title.replace(Regex("^[^\\p{L}]+"), ""), "") {
        ColorHeadButton("✎", onEdit)
        ColorHeadButton("⚙", onSettings)
    }
}

