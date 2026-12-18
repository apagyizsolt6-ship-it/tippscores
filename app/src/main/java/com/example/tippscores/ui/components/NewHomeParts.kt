package com.example.tippscores.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.LegTone
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.TeamSkin
import com.example.tippscores.domain.TodayPlan
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// Az „Új” stílus közös elemei: fejléc, napsáv, meccssorok, alsó sáv.

internal const val X12_MARKET = "Mérkőzés kimenetele (1X2)"
internal val X12_OUTCOMES = listOf("Hazai", "Döntetlen", "Vendég")

/** Egyszerű vonalas ikonok 24 × 24-es rajzlapon. */
internal enum class LineIcon { DAY, LIST, TICKET, STEPS, STAR, BARS, SEARCH, RELOAD, TUNE, EDIT }

internal fun DrawScope.lineIcon(icon: LineIcon, color: Color) {
    val k = size.width / 24f
    val p = Path()
    fun line(vararg xy: Float) {
        p.moveTo(xy[0] * k, xy[1] * k)
        for (i in 2 until xy.size step 2) p.lineTo(xy[i] * k, xy[i + 1] * k)
    }
    val stroke = Stroke(width = 2.2f * k, cap = StrokeCap.Square)
    when (icon) {
        LineIcon.DAY -> {
            line(4f, 6f, 20f, 6f, 20f, 20f, 4f, 20f, 4f, 6f)
            line(4f, 10.5f, 20f, 10.5f)
            line(8f, 3.5f, 8f, 6f)
            line(16f, 3.5f, 16f, 6f)
        }
        LineIcon.LIST -> listOf(6f, 12f, 18f).forEach { line(4f, it, 20f, it) }
        LineIcon.TICKET -> {
            line(4f, 7f, 20f, 7f, 20f, 10f, 18f, 12f, 20f, 14f, 20f, 17f, 4f, 17f, 4f, 14f, 6f, 12f, 4f, 10f, 4f, 7f)
            line(14f, 8f, 14f, 16f)
        }
        LineIcon.STEPS -> line(3.5f, 20f, 8f, 20f, 8f, 15f, 13f, 15f, 13f, 9.5f, 18f, 9.5f, 18f, 4f, 20.5f, 4f)
        LineIcon.STAR -> line(12f, 3.5f, 14.6f, 9f, 20.5f, 9.6f, 16f, 13.6f, 17.4f, 19.5f, 12f, 16.4f, 6.6f, 19.5f, 8f, 13.6f, 3.5f, 9.6f, 9.4f, 9f, 12f, 3.5f)
        LineIcon.BARS -> {
            line(5f, 20f, 5f, 12f)
            line(12f, 20f, 12f, 5f)
            line(19f, 20f, 19f, 14.5f)
        }
        LineIcon.SEARCH -> {
            drawCircle(color, 6.6f * k, Offset(10.8f * k, 10.8f * k), style = stroke)
            line(16.2f, 16.2f, 20.5f, 20.5f)
        }
        LineIcon.RELOAD -> {
            drawArc(color, -50f, 290f, false, Offset(5f * k, 5f * k), Size(14f * k, 14f * k), style = stroke)
            line(17f, 2.5f, 17f, 7f, 12.5f, 7f)
        }
        LineIcon.TUNE -> {
            line(4f, 7f, 12f, 7f)
            line(18f, 7f, 20f, 7f)
            line(15f, 4.5f, 15f, 9.5f)
            line(4f, 17f, 6f, 17f)
            line(12f, 17f, 20f, 17f)
            line(9f, 14.5f, 9f, 19.5f)
        }
        LineIcon.EDIT -> {
            line(5f, 19f, 5f, 15f, 15.5f, 4.5f, 19.5f, 8.5f, 9f, 19f, 5f, 19f)
            line(13f, 7f, 17f, 11f)
        }
    }
    drawPath(p, color, style = stroke)
}

@Composable
internal fun HeadButton(icon: LineIcon, label: String, color: Color = Color.White, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).clickable(onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(24.dp).drawBehind { lineIcon(icon, color) })
    }
}

/** Az új stílus éjzöld fejléce: nagy cím, alatta egy sor, jobbra a gombok. */
@Composable
internal fun NewHead(title: String, note: String, buttons: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(PageTone.NIGHT).padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note.isNotEmpty()) Text(note, color = PageTone.PALE, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        buttons()
    }
}

/** Ferde napválasztó egy héttel előre és hátra. */
@Composable
internal fun DayStrip(selected: Int, onSelect: (Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (selected + 7 - 2).coerceAtLeast(0))
    LazyRow(
        state = state, modifier = Modifier.fillMaxWidth().background(PageTone.NIGHT).padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(horizontal = 8.dp)
    ) {
        items((-7..7).toList()) { off ->
            val day = remember(off) { Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, off) } }
            val name = if (off == 0) "Ma" else DAY_SHORT[day.get(Calendar.DAY_OF_WEEK) - 1]
            val on = off == selected
            Column(
                modifier = Modifier.width(54.dp).clip(Skewed(10.dp)).background(if (on) PageTone.GOLD else Color(0xFF1F4A39)).clickable { onSelect(off) }
                    .padding(vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = dayTitle(off) + if (on) ", kiválasztva" else "" },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(name, color = if (on) PageTone.NIGHT else Color.White, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("${day.get(Calendar.DAY_OF_MONTH)}", color = if (on) PageTone.NIGHT else Color.White, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

private val DAY_SHORT = listOf("V", "H", "K", "Sze", "Cs", "P", "Szo")

/** „Ma”, „Holnap”, „Tegnap”, különben a nap neve. */
internal fun dayTitle(offset: Int): String = when (offset) {
    0 -> "Ma"
    1 -> "Holnap"
    -1 -> "Tegnap"
    else -> SimpleDateFormat("EEEE", Locale("hu", "HU")).format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }.time).replaceFirstChar { it.uppercase() }
}

internal fun dayDate(offset: Int): String =
    SimpleDateFormat("EEEE, MMMM d.", Locale("hu", "HU")).format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }.time)

/** Ami egy meccssorhoz kell; a lista egyszer rakja össze. */
internal class RowTools(
    val extras: (Match) -> RowExtras,
    val actions: RowActions,
    val onOpen: (Match) -> Unit,
    val onFavorite: (Match) -> Unit,
    /** A készülő szelvényen lévő tipp: piac és kimenetel. */
    val picked: (String) -> Pair<String, String>?,
    val onDrop: (Match) -> Unit
)

/** Koppintás: megnyitás; hosszú nyomás: gyorsmenü (kedvenc, kitűzés, kézi szorzó). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MatchTap(m: Match, tools: RowTools, modifier: Modifier, content: @Composable () -> Unit) {
    var menu by remember(m.id) { mutableStateOf(false) }
    Box(modifier = modifier.combinedClickable(onClick = { tools.onOpen(m) }, onLongClick = { menu = true })) {
        content()
        if (menu) MatchQuickMenu(
            expanded = true, onDismiss = { menu = false }, match = m, extras = tools.extras(m), actions = tools.actions,
            onOpen = { tools.onOpen(m) }, onToggleFavorite = { tools.onFavorite(m) }
        )
    }
}

private fun inkOn(color: Int): Color =
    if (TeamSkin.contrast(color, -1) >= TeamSkin.contrast(color, 0xFF0B1A14.toInt())) Color.White else Color(0xFF0B1A14)

internal fun isMineMatch(m: Match, marks: com.example.tippscores.domain.RowMarks) = marks.onSlip || m.isFavorite || m.isHomeTeamFollowed || m.isAwayTeamFollowed

private fun toneColor(t: LegTone) = when (t) {
    LegTone.GOOD -> SettingOn
    LegTone.BAD -> Color(0xFFC9404B)
    else -> PageTone.GOLD
}

/** Élő meccs: a két csapat színe, középen az állás. Az alsó csík a szelvényed állását mutatja. */
@Composable
internal fun LiveBand(m: Match, tools: RowTools) {
    val (h, a) = teamColors(m)
    val marks = tools.extras(m).marks
    val home = TeamNames.display(m.homeTeam)
    val away = TeamNames.display(m.awayTeam)
    MatchTap(m, tools, Modifier.fillMaxWidth().padding(bottom = 2.dp).semantics(mergeDescendants = true) {
        contentDescription = "$home ${m.homeScore ?: 0} : ${m.awayScore ?: 0} $away, ${m.status}" + if (marks.onSlip) ", a szelvényeden van" else ""
    }) {
        Row(
            modifier = Modifier.fillMaxWidth().height(66.dp).drawBehind {
                val lean = 14.dp.toPx()
                drawRect(Color(a))
                drawPath(Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width / 2f + lean / 2f, 0f)
                    lineTo(size.width / 2f - lean / 2f, size.height)
                    lineTo(0f, size.height)
                    close()
                }, Color(h))
                if (marks.onSlip) drawRect(toneColor(marks.legTone), Offset(0f, size.height - 5.dp.toPx()), Size(size.width, 5.dp.toPx()))
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                home, modifier = Modifier.weight(1f).padding(start = 14.dp, end = 6.dp), color = inkOn(h), fontSize = 17.sp, lineHeight = 19.sp, fontWeight = FontWeight.ExtraBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Column(
                modifier = Modifier.width(86.dp).clip(Skewed(10.dp)).background(Color.White).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("${m.homeScore ?: 0}–${m.awayScore ?: 0}", color = Color(0xFF0B1A14), fontSize = 23.sp, lineHeight = 26.sp, fontWeight = FontWeight.Black, maxLines = 1)
                Text(m.status, color = Color(0xFF0B1A14), fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Text(
                away, modifier = Modifier.weight(1f).padding(start = 6.dp, end = 14.dp), color = inkOn(a), fontSize = 17.sp, lineHeight = 19.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A két csapat színe egy kis ferde jelben. */
@Composable
internal fun TeamPair(h: Int, a: Int) {
    Row(Modifier.width(19.dp).height(34.dp).clip(Skewed(7.dp))) {
        Box(Modifier.weight(1f).height(34.dp).background(Color(h)))
        Box(Modifier.weight(1f).height(34.dp).background(Color(a)))
    }
}

/** Még nem kezdődött meccs a három fő szorzóval; szorzó nélkül „+”, amire kézzel írható be. */
@Composable
internal fun NextRow(m: Match, tools: RowTools, tone: PageTone) {
    val context = LocalContext.current
    val (h, a) = teamColors(m)
    val ex = tools.extras(m)
    val version = TypedOdds.version
    val typed = remember(m.id, version) { TypedOdds.of(context, m.id) }
    val picked = tools.picked(m.id)
    var asking by remember(m.id) { mutableStateOf<String?>(null) }
    val home = TeamNames.display(m.homeTeam)
    val away = TeamNames.display(m.awayTeam)
    asking?.let { o ->
        TypeOddDialog(m, X12_MARKET, o, when (o) { "Hazai" -> "$home nyer"; "Vendég" -> "$away nyer"; else -> "Döntetlen" }, onDismiss = { asking = null }) {
            tools.actions.onAddManualLeg(m, X12_MARKET, o, it)
        }
    }
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(tone.line))
        MatchTap(m, tools, Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m.status, modifier = Modifier.width(50.dp), color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                TeamPair(h, a)
                Column(modifier = Modifier.weight(1f).padding(horizontal = 9.dp)) {
                    Text(home, color = tone.ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(away, color = tone.ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val odds = ex.odds
                val feed = if (odds == null) listOf(null, null, null) else listOf(odds.home, odds.draw, odds.away)
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    X12_OUTCOMES.forEachIndexed { i, o ->
                        val hand = typed["$X12_MARKET|$o"]
                        val v = hand ?: feed[i]
                        val on = picked?.first == X12_MARKET && picked.second == o
                        Text(
                            v?.let { oddShort(it) } ?: "+",
                            modifier = Modifier.width(47.dp).clip(RoundedCornerShape(6.dp)).background(if (on) tone.pick else tone.box).clickable {
                                when {
                                    on -> tools.onDrop(m)
                                    v == null -> asking = o
                                    hand != null -> tools.actions.onAddManualLeg(m, X12_MARKET, o, hand)
                                    else -> tools.actions.onAddLeg(m, o, v)
                                }
                            }.padding(vertical = 12.dp).semantics { contentDescription = "$o, " + (v?.let { "szorzó ${oddShort(it)}" } ?: "nincs szorzó, beírható") + if (on) ", szelvényen" else "" },
                            color = if (on) (if (tone.dark) PageTone.NIGHT else Color(0xFFFFC24D)) else tone.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center, maxLines = 1
                        )
                    }
                }
            }
        }
        if (ex.marks.onSlip) Text(
            "A szelvényeden van", modifier = Modifier.padding(start = 78.dp, bottom = 7.dp), color = tone.soft, fontSize = 13.sp, maxLines = 1
        )
    }
}

internal fun oddShort(v: Double): String = String.format(Locale("hu", "HU"), if (v >= 100) "%.0f" else if (v >= 10) "%.1f" else "%.2f", v)

/** Egysoros meccs: hazai, idő vagy állás, vendég. A győztes vastagabb. */
@Composable
internal fun ScoreRow(m: Match, tools: RowTools, tone: PageTone) {
    val (h, a) = teamColors(m)
    val hs = m.homeScore
    val aws = m.awayScore
    val started = (m.isLive || ListFilter.isFinished(m)) && hs != null && aws != null
    val lead = if (started) (hs ?: 0).compareTo(aws ?: 0) else 0
    val marks = tools.extras(m).marks
    Column {
        MatchTap(m, tools, Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                TeamPair(h, a)
                Text(
                    TeamNames.display(m.homeTeam), modifier = Modifier.weight(1f).padding(start = 8.dp, end = 9.dp), color = tone.ink, fontSize = 15.sp, lineHeight = 18.sp,
                    fontWeight = if (lead > 0) FontWeight.Black else FontWeight.Medium, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Column(
                    modifier = Modifier.width(66.dp).clip(Skewed(8.dp)).background(if (m.isLive) PageTone.GOLD else tone.line).padding(vertical = if (m.isLive) 3.dp else 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val ink = if (m.isLive) PageTone.NIGHT else tone.ink
                    Text(if (started) "$hs–$aws" else m.status, color = ink, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    if (m.isLive) Text(m.status, color = ink, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                Text(
                    TeamNames.display(m.awayTeam), modifier = Modifier.weight(1f).padding(start = 9.dp), color = tone.ink, fontSize = 15.sp, lineHeight = 18.sp,
                    fontWeight = if (lead < 0) FontWeight.Black else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (marks.onSlip) Box(Modifier.width(9.dp).height(22.dp).clip(Skewed(3.dp)).background(toneColor(marks.legTone)).semantics { contentDescription = "a szelvényeden van" })
                else if (m.isFavorite) Text("★", color = tone.soft, fontSize = 15.sp)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(tone.line))
    }
}

/** Az alsó sáv egy eleme. */
internal class NavEntry(val icon: LineIcon, val label: String, val on: Boolean, val badge: Int, val go: () -> Unit)

@Composable
internal fun NewNavBar(entries: List<NavEntry>) {
    val tone = PageTone.now()
    Row(modifier = Modifier.fillMaxWidth().background(tone.box).navigationBarsPadding()) {
        entries.forEach { e ->
            val ink = if (e.on) tone.ink else tone.soft
            Column(
                modifier = Modifier.weight(1f).clickable(onClick = e.go).drawBehind {
                    if (e.on) drawRect(PageTone.GOLD, Offset(0f, 0f), Size(size.width, 5.dp.toPx()))
                }.padding(top = 12.dp, bottom = 8.dp).semantics(mergeDescendants = true) { contentDescription = e.label + (if (e.badge > 0) ", ${e.badge}" else "") + if (e.on) ", kiválasztva" else "" },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(24.dp).drawBehind { lineIcon(e.icon, ink) })
                    if (e.badge > 0) Text(
                        "${e.badge}", modifier = Modifier.padding(start = 3.dp).clip(Skewed(3.dp)).background(PageTone.GOLD).padding(horizontal = 6.dp, vertical = 1.dp),
                        color = PageTone.NIGHT, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    e.label, color = ink, fontSize = if (entries.size > 5) 11.sp else 13.sp, fontWeight = if (e.on) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
