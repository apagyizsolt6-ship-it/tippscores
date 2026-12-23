package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
    val draft by androidx.compose.runtime.produceState(emptyMap<String, Pair<String, String>>(), slipTick, matches) {
        value = try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.tippscores.data.local.SlipStore(context).draft().associate { it.matchId to (it.market to it.outcome) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }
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
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp, top = if (showTabs) 0.dp else 10.dp)) {
            item { top() }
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
            }
            items(list, key = { it.id }) { m -> ColorTile(m, tints + odds + TypedOdds.version, onMatch, pick, extras(m), mine[m.id].orEmpty()) }
        }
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
private fun ColorTile(m: Match, refresh: Int, onMatch: (String) -> Unit, pick: ColorPick, ex: RowExtras, legs: List<ColorLeg>) {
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
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 6.dp).clip(shape).background(col.copy(alpha = if (dark) 0.16f else 0.09f))
            .border(1.dp, col.copy(alpha = if (dark) 0.35f else 0.22f), shape).clickable { onMatch(m.id) }.padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (m.isLive) minuteOf(m) else if (done) "Vége" else m.status.trim(), modifier = Modifier.width(52.dp).clip(RoundedCornerShape(50)).background(if (m.isLive) t.bad else if (done) t.soft else col).padding(vertical = 6.dp),
            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1
        )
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
        }
        if (m.isLive || done) {
            Text(
                "${m.homeScore ?: 0} – ${m.awayScore ?: 0}", modifier = Modifier.clip(RoundedCornerShape(50)).background(t.ink).padding(horizontal = 12.dp, vertical = 4.dp),
                color = t.bg, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold
            )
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
                    Text(
                        label,
                        modifier = Modifier.width(if (dir != 0) 50.dp else 44.dp).clip(RoundedCornerShape(50)).background(if (on) t.accent else t.box)
                            .border(1.dp, if (v == null) t.line else Color.Transparent, RoundedCornerShape(50))
                            .clickable {
                                when {
                                    on -> pick.drop(m)
                                    v == null -> asking = side
                                    hand != null -> pick.addManual(m, side, hand)
                                    else -> pick.add(m, side, v)
                                }
                            }.padding(vertical = 6.dp),
                        color = if (on) t.onAccent else if (v == null) t.soft else if (fav && UiLayout.visible(UiLayout.COL_FAV)) t.accent else t.ink, fontSize = if (v == null) 16.sp else 13.sp,
                        fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1
                    )
                }
            }
        }
    }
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
                Box {
                    Text(e.icon, fontSize = 19.sp, color = if (e.on) t.accent else t.soft)
                    if (e.badge > 0) Text(
                        "${e.badge}", modifier = Modifier.align(Alignment.TopEnd).padding(start = 18.dp).clip(RoundedCornerShape(50)).background(t.bad).padding(horizontal = 5.dp),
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

