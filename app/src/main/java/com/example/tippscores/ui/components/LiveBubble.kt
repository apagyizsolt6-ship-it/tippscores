package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.LookPrefs
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.CountTracks
import com.example.tippscores.domain.LegMatch
import com.example.tippscores.domain.LegText
import com.example.tippscores.domain.LiveCountsCache
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Melyik szelvény buborékját zárta be a felhasználó; az app újraindításáig nem jön vissza. */
private object BubbleState {
    var closed by mutableStateOf<Set<String>>(emptySet())
    var x by mutableStateOf(0f)
    var y by mutableStateOf(0f)
}

private class BubbleData(val slipId: String, val match: Match, val text: String, val fill: Float?)

/** Lebegő mini-meccs: amíg él egy tipped, bármelyik képernyőn ott van. Koppintásra az élő szelvény nyílik, elhúzható, bezárható. */
@Composable
fun LiveBubble(matches: List<Match>, hidden: Boolean) {
    if (!LookPrefs.bubble || hidden || SlipStageRequest.id != null) return
    val context = LocalContext.current
    val data by produceState<BubbleData?>(null, matches, BubbleState.closed) {
        value = try {
            withContext(Dispatchers.IO) {
                SlipStore(context).slips().filter { it.status == SlipStatus.OPEN && it.id !in BubbleState.closed }.firstNotNullOfOrNull { s ->
                    s.legs.filter { it.won == null && !it.voided }.firstNotNullOfOrNull { l ->
                        val m = LegMatch.find(l, matches)?.takeIf { it.isLive } ?: return@firstNotNullOfOrNull null
                        val track = CountTracks.of(l.market, l.outcome, l.homeTeam, l.awayTeam, LiveCountsCache.get(m.id), CountTracks.minuteOf(m.status)).firstOrNull()
                        val text = if (track?.value != null) "${track.label}: ${track.value}, " + track.text.substringBefore(".").replaceFirstChar { it.lowercase() }
                        else LegText.of(l, TeamNames.display(l.homeTeam), TeamNames.display(l.awayTeam))
                        BubbleData(s.id, m, text, track?.takeIf { it.value != null }?.fill)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("LiveBubble", e)
            null
        }
    }
    val d = data ?: return
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 96.dp)
                .offset { IntOffset(BubbleState.x.roundToInt(), BubbleState.y.roundToInt()) }
                .pointerInput(Unit) { detectDragGestures { change, drag -> change.consume(); BubbleState.x += drag.x; BubbleState.y += drag.y } }
                .width(220.dp).shadow(10.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(Color(0xFF0B2119))
                .clickable { SlipStageRequest.show(d.slipId) }.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF4D4D)))
                Text("ÉLŐ " + d.match.status, modifier = Modifier.padding(start = 6.dp).weight(1f), color = Color(0xFFFF8A8A), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                Text("✕", modifier = Modifier.clickable { BubbleState.closed = BubbleState.closed + d.slipId }.padding(start = 8.dp, end = 2.dp), color = Color(0xFF8FA79B), fontSize = 16.sp)
            }
            Row(modifier = Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    TeamNames.display(d.match.homeTeam) + " – " + TeamNames.display(d.match.awayTeam), modifier = Modifier.weight(1f), color = Color.White,
                    fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text("${d.match.homeScore ?: 0}–${d.match.awayScore ?: 0}", modifier = Modifier.padding(start = 6.dp), color = Color(0xFFFFB020), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            }
            d.fill?.let { f ->
                Box(modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).background(Color.White.copy(alpha = 0.15f))) {
                    Box(modifier = Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).height(6.dp).background(Color(0xFFFFB020)))
                }
            }
            Text(d.text, modifier = Modifier.padding(top = 5.dp), color = Color(0xFFDCE7E1), fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
