package com.example.tippscores.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.PressureStore
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchDetails
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.LegText
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.MatchIntro
import com.example.tippscores.domain.SlipLive
import com.example.tippscores.domain.StatTrail
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Élő és lejátszott meccs egy oldalon: a tipped, a támadások hulláma, az események és a fő számok. */
@Composable
internal fun MatchNowPage(match: Match, details: MatchDetails?, finished: Boolean, onOpen: (Int) -> Unit, links: List<PageLink>) {
    val context = LocalContext.current
    val tone = PageTone.now()
    val (hi, ai) = teamColors(match)
    val h = Color(hi)
    val a = Color(ai)
    val stats = details?.statistics.orEmpty()
    val minute = currentMinuteOf(match.status) ?: 90
    var samples by remember(match.id) { mutableStateOf(PressureStore.samples(context, match.id)) }
    var recent by remember(match.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(stats, match.isLive) {
        if (match.isLive && stats.isNotEmpty()) {
            samples = PressureStore.record(context, match.id, minute, stats)
            recent = StatTrail.recentShots(match.id, minute, stats)
        }
    }
    val marks = remember(details?.events, match.id) { details?.events.orEmpty().mapNotNull { toMark(it, match.homeTeam, match.awayTeam) } }
    val bars = remember(samples) { intervalBars(samples) }
    val rows = remember(stats) { StatTrail.rows(stats) }
    // Későn megnyitott meccsnél egyetlen lapos csík lenne a hullám: ilyenkor az egész meccs aránya látszik
    val wave = bars.size >= 3
    val share = remember(stats) { PressureStore.indexOf(stats) }?.let { (x, y) -> if (x + y > 0f) x / (x + y) else null }
    val top = wave || share != null
    var subs by remember(match.id) { mutableStateOf(false) }

    MyTipNow(match, finished, tone)
    PagePanel(tone) {
        val home = TeamNames.display(match.homeTeam)
        val away = TeamNames.display(match.awayTeam)
        if (wave) {
            PageTitle("Ki támad?", "felül a hazai, alul a vendég", tone, first = true)
            Wave(bars, marks, h, a, tone)
        } else if (share != null) {
            PageTitle("Ki támadott többet?", "az egész meccsen", tone, first = true)
            ShareBar(share, h, a, tone)
        }
        if (marks.isNotEmpty()) {
            PageTitle("Események", "", tone, first = !top)
            val swaps = marks.count { it.mark == Mark.SUBSTITUTION }
            marks.filter { subs || it.mark != Mark.SUBSTITUTION }.sortedByDescending { it.minute }.forEach { EventRow(it, tone) }
            if (swaps > 0) Text(
                if (subs) "Cserék elrejtése" else "$swaps csere, megnézem", textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(Skewed(9.dp)).background(tone.line).clickable { subs = !subs }.padding(vertical = 11.dp),
                color = tone.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
        }
        if (rows.isNotEmpty()) {
            PageTitle("Számokban", recent?.takeIf { it.first + it.second > 0 }?.let { "utolsó 10 perc: lövés ${it.first}–${it.second}" }.orEmpty(), tone, first = !top && marks.isEmpty())
            rows.forEach { TugRow(MatchIntro.Compare(it.label, it.home, it.away, it.a, it.b), h, a, tone) }
        }
        if (!top && marks.isEmpty() && rows.isEmpty()) {
            Text("$home – $away: ehhez a meccshez még nem érkezett esemény vagy statisztika.", color = tone.soft, fontSize = 15.sp, lineHeight = 21.sp)
        }
        PageLinks(links, tone, onOpen)
    }
}

@Composable
private fun ShareBar(home: Float, h: Color, a: Color, tone: PageTone) {
    val p = (home * 100).toInt().coerceIn(0, 100)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$p%", modifier = Modifier.weight(1f), color = tone.ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
        Text("${100 - p}%", color = tone.ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
    }
    Row(modifier = Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.weight(home.coerceIn(0.03f, 0.97f)).height(16.dp).clip(Skewed(4.dp)).background(h))
        Box(Modifier.weight((1f - home).coerceIn(0.03f, 0.97f)).height(16.dp).clip(Skewed(4.dp)).background(a))
    }
    Text("Lövésekből, szögletekből és támadásokból számolva.", modifier = Modifier.padding(top = 5.dp), color = tone.soft, fontSize = 13.sp)
}

@Composable
private fun Wave(bars: List<PressureBar>, marks: List<TimelineMark>, h: Color, a: Color, tone: PageTone) {
    val goals = marks.filter { it.mark == Mark.GOAL || it.mark == Mark.OWN_GOAL }
    val full = maxOf(90, bars.maxOf { it.endMinute })
    Canvas(Modifier.fillMaxWidth().height(116.dp).semantics { contentDescription = "Melyik csapat támadott többet, percről percre" }) {
        val mid = size.height / 2f
        val room = mid - 14.dp.toPx()
        bars.forEach { b ->
            val x = b.startMinute / full.toFloat() * size.width
            val w = ((b.endMinute - b.startMinute) / full.toFloat() * size.width - 1.5f).coerceAtLeast(2f)
            val t = (abs(b.value) * room).coerceAtLeast(2f)
            drawRect(if (b.value >= 0f) h else a, Offset(x, if (b.value >= 0f) mid - t else mid), Size(w, t))
        }
        drawLine(tone.soft, Offset(0f, mid), Offset(size.width, mid), 1.5.dp.toPx())
        val half = 45f / full * size.width
        drawLine(tone.soft, Offset(half, 0f), Offset(half, size.height), 1.dp.toPx())
        goals.forEach { g ->
            // Az öngól a másik csapatnak számít
            val top = g.home != (g.mark == Mark.OWN_GOAL)
            val at = Offset((g.minute / full * size.width).coerceIn(7.dp.toPx(), size.width - 7.dp.toPx()), if (top) 7.dp.toPx() else size.height - 7.dp.toPx())
            drawCircle(PageTone.NIGHT, 6.5.dp.toPx(), at)
            drawCircle(PageTone.GOLD, 5.dp.toPx(), at)
        }
    }
    Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
        Text("0", modifier = Modifier.weight(1f), color = tone.soft, fontSize = 12.sp)
        Text("félidő", color = tone.soft, fontSize = 12.sp)
        Text("$full", modifier = Modifier.weight(1f), color = tone.soft, fontSize = 12.sp, textAlign = TextAlign.End)
    }
}

@Composable
private fun EventRow(e: TimelineMark, tone: PageTone) {
    val goal = e.mark == Mark.GOAL || e.mark == Mark.OWN_GOAL
    val what = when (e.mark) {
        Mark.GOAL -> "Gól"
        Mark.OWN_GOAL -> "Öngól"
        Mark.YELLOW -> "Sárga lap"
        Mark.RED -> "Piros lap"
        Mark.SUBSTITUTION -> "Csere"
    }
    val text = what + if (e.player.isBlank()) "" else ", " + e.player
    val weight = if (goal || e.mark == Mark.RED) FontWeight.ExtraBold else FontWeight.Normal
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (e.home) text else "", modifier = Modifier.weight(1f), color = tone.ink, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = weight,
            textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Box(
            Modifier.padding(horizontal = 8.dp).width(42.dp).height(26.dp).clip(Skewed(5.dp))
                .background(if (goal) PageTone.GOLD else if (e.mark == Mark.RED) Color(0xFFC9404B) else tone.line),
            contentAlignment = Alignment.Center
        ) {
            Text("${e.minute.toInt()}", color = if (goal) PageTone.NIGHT else if (e.mark == Mark.RED) Color.White else tone.ink, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
        Text(
            if (e.home) "" else text, modifier = Modifier.weight(1f), color = tone.ink, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = weight,
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}

private class MyTip(val text: String, val state: String, val good: Boolean?, val money: String, val lost: Boolean)

/** A saját, leadott tippek ezen a meccsen, a mostani állás szerint. */
@Composable
private fun MyTipNow(match: Match, finished: Boolean, tone: PageTone) {
    val context = LocalContext.current
    var tips by remember(match.id) { mutableStateOf<List<MyTip>>(emptyList()) }
    LaunchedEffect(match.id, match.homeScore, match.awayScore, finished) {
        tips = withContext(Dispatchers.Default) {
            SlipStore(context).slips().filter { (it.status == SlipStatus.OPEN || finished) && it.cashOut == null }.flatMap { slip ->
                slip.legs.filter { it.matchId == match.id }.map { leg ->
                    val x = match.homeScore
                    val y = match.awayScore
                    val now = if (leg.won != null) (if (leg.won == true) LegLive.WON else LegLive.LOST)
                    else if (x == null || y == null) null else SlipLive.state(leg.market, leg.outcome, x, y, finished, LiveCountsCache.get(match.id))
                    // Darabszámnál az ütem szerinti állás, ugyanúgy, mint a szelvényen
                    val pace = if (finished || leg.won != null || x == null || y == null || now == LegLive.LOST) null else com.example.tippscores.domain.CountTracks.status(
                        leg.market, leg.outcome, leg.homeTeam, leg.awayTeam, x, y, LiveCountsCache.get(match.id), com.example.tippscores.domain.CountTracks.minuteOf(match.status)
                    )
                    MyTip(
                        LegText.of(leg, TeamNames.display(leg.homeTeam), TeamNames.display(leg.awayTeam)),
                        pace?.first?.replaceFirstChar { it.uppercase() } ?: when (now) {
                            LegLive.WON -> "Bejött"
                            LegLive.LOST -> "Nem jött be"
                            LegLive.WINNING -> "Most nyerésre áll"
                            LegLive.LOSING -> "Most vesztésre áll"
                            null -> "Még nem tudni"
                        },
                        if (pace != null) when (pace.second) {
                            com.example.tippscores.domain.CountTrack.State.DONE, com.example.tippscores.domain.CountTrack.State.GOOD -> true
                            com.example.tippscores.domain.CountTrack.State.UNKNOWN -> null
                            else -> false
                        } else now?.let { it == LegLive.WON || it == LegLive.WINNING },
                        if (slip.legs.size == 1) FibSeries.money(slip.stake * slip.combinedOdd) else "${slip.legs.size} tippes szelvény",
                        now == LegLive.LOST
                    )
                }
            }
        }
    }
    // Az elbukott tippek egy halk sorban, azonos tipp csak egyszer
    val gone = tips.filter { it.lost }.groupBy { it.text }
    if (gone.isNotEmpty()) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(tone.page).padding(horizontal = 14.dp, vertical = 9.dp)) {
            gone.entries.take(4).forEach { (text, list) ->
                Text("$text: nem jött be" + if (list.size > 1) ", ${list.size} szelvényen" else "", color = tone.soft, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
    tips.filter { !it.lost }.take(3).forEach { t ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(PageTone.NIGHT).padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(t.text, color = PageTone.PALE, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    t.state, color = if (t.good == true) Color(0xFF6FDDA8) else if (t.good == false) Color(0xFFFF9AA2) else Color.White, fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 1
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(t.money, color = PageTone.GOLD, fontSize = if (t.money.endsWith("szelvény")) 14.sp else 19.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
    }
}
