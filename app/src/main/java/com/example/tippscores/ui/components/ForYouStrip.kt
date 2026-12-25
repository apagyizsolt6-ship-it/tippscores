package com.example.tippscores.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.LookPrefs
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.domain.LegMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A „Ma neked” sáv tartalma; null, ha nincs mit mutatni. */
internal class ForYou(val live: Pair<Slip, Match>?, val next: Pair<Match, Int>?, val week: Pair<Double, Pair<Int, Int>>?) {
    val empty: Boolean get() = live == null && next == null && week == null

    companion object {
        private const val WEEK_MS = 7 * 86_400_000L

        fun of(slips: List<Slip>, matches: List<Match>, now: Long): ForYou {
            val open = slips.filter { it.status == SlipStatus.OPEN }
            val live = open.firstNotNullOfOrNull { s ->
                s.legs.filter { it.won == null && !it.voided }.firstNotNullOfOrNull { l -> LegMatch.find(l, matches)?.takeIf { it.isLive } }?.let { s to it }
            }
            // A legtöbb tippedet érintő, még el nem kezdődött meccs; egyezésnél a korábbi
            val next = open.flatMap { s -> s.legs.filter { it.won == null && !it.voided } }
                .mapNotNull { l -> LegMatch.find(l, matches)?.takeIf { !it.isLive && it.homeScore == null } }
                .groupBy { it.id }.values.map { it.first() to it.size }
                .sortedWith(compareByDescending<Pair<Match, Int>> { it.second }.thenBy { com.example.tippscores.data.local.KickoffClock.get(it.first.id) ?: Long.MAX_VALUE })
                .firstOrNull()
            val done = slips.filter { it.status != SlipStatus.OPEN && now - it.createdAt < WEEK_MS }
            val week = if (done.isEmpty()) null else (done.sumOf { it.payout } - done.sumOf { it.stake.toDouble() }) to (done.size to done.count { it.status == SlipStatus.WON })
            return ForYou(live, next, week)
        }
    }
}

/** A Meccslista tetején: az élő szelvényed, a nap meccse és a heti mérleg, alatta Beolvasás és Új szelvény. Ha nincs mit mutatni, nem látszik. */
@Composable
fun ForYouStrip(matches: List<Match>, onOpenSlip: () -> Unit, onMatch: (String) -> Unit, modifier: Modifier = Modifier) {
    // Saját kezdőlap: ha be van kapcsolva, a „Ma neked” sáv helyett ez látszik (benne „Ma neked” kártyával)
    if (homeDeckOn) HomeDeck(matches, onOpenSlip, onMatch) else ForYouStripInner(matches, onOpenSlip, onMatch, modifier)
}

@Composable
private fun ForYouStripInner(matches: List<Match>, onOpenSlip: () -> Unit, onMatch: (String) -> Unit, modifier: Modifier = Modifier) {
    if (!LookPrefs.forYou) return
    val context = LocalContext.current
    val saved = ScanSignal.saved
    val data by produceState<ForYou?>(null, matches, saved) {
        value = try {
            withContext(Dispatchers.IO) { ForYou.of(SlipStore(context).slips(), matches, System.currentTimeMillis()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("ForYou", e)
            null
        }
    }
    val d = data ?: return
    if (d.empty) return
    Column(modifier = modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            d.live?.let { (s, m) ->
                val left = s.legs.count { it.won == null && !it.voided }
                Tile(
                    "Élő szelvényed", if (left == 1) "Még 1 kell" else "Még $left kell",
                    "${TeamNames.display(m.homeTeam)}–${TeamNames.display(m.awayTeam)} ${m.status}. Ha bejön: ${FibSeries.money(s.stake * s.combinedOdd)}",
                    Color(0xFF164A7A)
                ) { SlipStageRequest.show(s.id) }
            }
            d.next?.let { (m, n) ->
                Tile(
                    "A nap meccse", m.status,
                    "${TeamNames.display(m.homeTeam)}–${TeamNames.display(m.awayTeam)}. " + (if (n == 1) "Egy tipped van rajta" else "$n tipped van rajta"),
                    Color(0xFF0B2119)
                ) { onMatch(m.id) }
            }
            d.week?.let { (net, c) ->
                Tile(
                    "Héten eddig", (if (net >= 0.5) "+" else if (net <= -0.5) "−" else "") + FibSeries.money(kotlin.math.abs(net)),
                    "${c.first} szelvényből ${c.second} nyert", if (net >= 0) Color(0xFF12704C) else Color(0xFF8E1C23), w = 170
                ) { onOpenSlip() }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action("Beolvasás", Color(0xFFFFB020), Color(0xFF0B1A14), Modifier.weight(1f)) {
                try {
                    context.startActivity(Intent(context, com.example.tippscores.ScanSlipActivity::class.java))
                } catch (e: Exception) {
                    AppLog.warn("ForYou", e)
                }
            }
            Action("Mai tippek", Color(0xFF0B2119), Color.White, Modifier.weight(1f)) { TipEngineRequest.open(matches) }
            Action("Új szelvény", Color.White, Color(0xFF0B1A14), Modifier.weight(1f), onOpenSlip)
        }
    }
}

@Composable
private fun Tile(title: String, big: String, sub: String, bg: Color, w: Int = 200, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(w.dp).height(132.dp).clip(RoundedCornerShape(10.dp)).background(bg).clickable(onClick = onClick).padding(12.dp)
    ) {
        Text(title, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(big, modifier = Modifier.padding(top = 4.dp), color = Color.White, fontSize = 26.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, modifier = Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, lineHeight = 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Action(text: String, bg: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    Text(
        text, modifier = modifier.clip(Skewed(8.dp)).background(bg).clickable(onClick = onClick).padding(vertical = 13.dp),
        color = ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
    )
}
