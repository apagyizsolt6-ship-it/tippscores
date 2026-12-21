package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.KickoffClock
import com.example.tippscores.data.local.LookPrefs
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.CountTracks
import com.example.tippscores.domain.LegMatch
import com.example.tippscores.domain.LegText
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.ui.theme.AppColorScheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TlGood = Color(0xFF1E9A63)
private val TlBad = Color(0xFFB8242C)
private val TlGold = Color(0xFFFFB020)

/** Egy meccs az idővonalon a rajta lévő tippjeiddel. state: 0 vár, 1 él, 2 vége. */
private class TlNode(val match: Match, val at: Long?, val legs: List<SlipLeg>, val state: Int)

/** Lista vagy Idővonal a Szelvény fülön. */
@Composable
internal fun TimelineSwitch(colors: AppColorScheme) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(modifier = Modifier.fillMaxWidth()) {
        listOf(false to "Lista", true to "Idővonal").forEach { (v, t) ->
            val on = LookPrefs.timeline == v
            Text(
                t, modifier = Modifier.weight(1f).padding(end = if (!v) 6.dp else 0.dp).clip(Skewed(6.dp)).background(if (on) TlGold else colors.chipBackground)
                    .clickable { LookPrefs.set(context, LookPrefs.TIMELINE, v) }.padding(vertical = 10.dp),
                color = if (on) Color(0xFF0B1A14) else colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
            )
        }
    }
}

/** A nap meccsei időrendben, a tippjeiddel; a jelen pillanatot arany vonal jelzi. */
@Composable
internal fun DayTimeline(slips: List<Slip>, matches: List<Match>, colors: AppColorScheme, onOpenMatch: (Match) -> Unit) {
    val nodes = remember(slips, matches) {
        val legs = slips.filter { !it.isCashedOut }.flatMap { it.legs }
        legs.mapNotNull { l -> LegMatch.find(l, matches)?.let { it to l } }.groupBy { it.first.id }.values.map { pairs ->
            val m = pairs.first().first
            val fin = TipStore.isFinishedStatus(m.status)
            TlNode(m, KickoffClock.get(m.id), pairs.map { it.second }.distinctBy { it.market + "|" + it.outcome }, if (m.isLive) 1 else if (fin) 2 else 0)
        }.sortedWith(compareBy<TlNode>({ it.at ?: Long.MAX_VALUE }, { it.match.status }))
    }
    if (nodes.isEmpty()) {
        Text("Ezen a napon nincs tipped egy meccsen sem.", modifier = Modifier.fillMaxWidth().padding(20.dp), color = colors.secondaryText, fontSize = 15.sp, textAlign = TextAlign.Center)
        return
    }
    val now = System.currentTimeMillis()
    // A jelen vonala az első olyan meccs elé kerül, amelyik még hátravan
    val nowAt = nodes.indexOfFirst { it.state == 0 }.takeIf { it > 0 || (it == 0 && nodes.any { n -> n.state != 0 }) }
    Column(modifier = Modifier.fillMaxWidth()) {
        nodes.forEachIndexed { i, n ->
            if (i == nowAt) NowLine(now)
            Node(n, colors, onOpenMatch)
        }
        val done = nodes.flatMap { it.legs }.filter { it.won != null && !it.voided }
        if (done.isNotEmpty()) Text(
            "Eddig ${done.size} tipp dőlt el: ${done.count { it.won == true }} bejött, ${done.count { it.won == false }} nem.",
            modifier = Modifier.padding(start = 4.dp, top = 6.dp), color = colors.secondaryText, fontSize = 14.sp
        )
    }
}

@Composable
private fun NowLine(now: Long) {
    Row(modifier = Modifier.fillMaxWidth().padding(start = 64.dp, top = 2.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "MOST " + SimpleDateFormat("HH:mm", Locale.US).format(Date(now)), modifier = Modifier.background(TlGold).padding(horizontal = 8.dp, vertical = 1.dp),
            color = Color(0xFF0B1A14), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold
        )
        Box(modifier = Modifier.weight(1f).height(2.dp).background(TlGold))
    }
}

@Composable
private fun Node(n: TlNode, colors: AppColorScheme, onOpenMatch: (Match) -> Unit) {
    val m = n.match
    val lost = n.legs.any { it.won == false }
    val allWon = n.legs.all { it.won == true || it.voided }
    val dot = when {
        n.state == 1 -> TlBad
        n.state == 2 && lost -> TlBad
        n.state == 2 && allWon -> TlGood
        else -> colors.secondaryText
    }
    val time = n.at?.let { SimpleDateFormat("HH:mm", Locale.US).format(Date(it)) } ?: m.status
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).alpha(if (n.state == 2) 0.7f else 1f)) {
        Text(time, modifier = Modifier.width(48.dp).padding(top = 2.dp), color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End)
        Box(modifier = Modifier.width(22.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Box(modifier = Modifier.width(2.dp).fillMaxHeight().background(colors.divider))
            Box(
                modifier = Modifier.padding(top = 5.dp).size(14.dp).clip(CircleShape).background(dot)
                    .then(if (n.state == 1) Modifier.border(3.dp, TlBad.copy(alpha = 0.3f), CircleShape) else Modifier)
            )
        }
        Column(
            modifier = Modifier.weight(1f).padding(bottom = 14.dp).clip(RoundedCornerShape(8.dp)).background(colors.cardBackground)
                .clickable { onOpenMatch(m) }.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    TeamNames.display(m.homeTeam) + " – " + TeamNames.display(m.awayTeam), modifier = Modifier.weight(1f), color = colors.primaryText,
                    fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (m.homeScore != null && m.awayScore != null) Text("${m.homeScore}–${m.awayScore}", modifier = Modifier.padding(start = 8.dp), color = colors.primaryText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text(
                when (n.state) { 1 -> "Élő, ${m.status}"; 2 -> "Vége"; else -> "Még nem kezdődött" },
                color = if (n.state == 1) TlBad else colors.secondaryText, fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
            n.legs.forEach { l -> Tip(l, m, colors) }
        }
    }
}

@Composable
private fun Tip(l: SlipLeg, m: Match, colors: AppColorScheme) {
    val name = LegText.of(l, TeamNames.display(l.homeTeam), TeamNames.display(l.awayTeam))
    val track = if (l.won == null && m.isLive) CountTracks.of(l.market, l.outcome, l.homeTeam, l.awayTeam, LiveCountsCache.get(m.id), CountTracks.minuteOf(m.status)).firstOrNull { it.value != null } else null
    val (bg, ink, tail) = when {
        l.voided -> Triple(colors.chipBackground, colors.secondaryText, " ↩")
        l.won == true -> Triple(TlGood, Color.White, " ✓")
        l.won == false -> Triple(TlBad, Color.White, " ✗")
        track != null -> Triple(Color(0xFFFFEBC4), Color(0xFF0B1A14), " · ${track.value}, " + track.text.substringBefore(".").replaceFirstChar { it.lowercase() })
        else -> Triple(colors.chipBackground, colors.primaryText, "")
    }
    Text(
        name + tail, modifier = Modifier.padding(top = 6.dp).clip(Skewed(4.dp)).background(bg).padding(horizontal = 9.dp, vertical = 4.dp),
        color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis
    )
}
