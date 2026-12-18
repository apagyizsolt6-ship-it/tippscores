package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AlbumStore
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.domain.AlbumCard
import com.example.tippscores.domain.MatchAlbum
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun seasonOf(card: AlbumCard): Int = Calendar.getInstance().let {
    it.timeInMillis = card.at
    MatchAlbum.season(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1)
}

private fun metal(tier: AlbumCard.Tier?) = when (tier) {
    AlbumCard.Tier.GOLD -> Color(0xFFF2C14A)
    AlbumCard.Tier.SILVER -> Color(0xFFC9D3DB)
    AlbumCard.Tier.BRONZE -> Color(0xFFC98A55)
    null -> Color(0xFF56636C)
}

/** A Meccsalbum: minden végignézett meccs egy kártya, az évad számaival és jelvényekkel. */
@Composable
internal fun AlbumPage() {
    val context = LocalContext.current
    val version = AlbumKeeper.version
    val all by produceState<List<AlbumCard>?>(initialValue = null, version) {
        value = try {
            withContext(Dispatchers.IO) { AlbumStore(context).all() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("Album", e)
            value ?: emptyList()
        }
    }
    val ready = all.orEmpty().filter { it.tier != null }
    val seasons = remember(all) { ready.map { seasonOf(it) }.distinct().sortedDescending() }
    var chosen by remember { mutableStateOf<Int?>(null) }
    val season = chosen?.takeIf { it in seasons } ?: seasons.firstOrNull()
    val cards = remember(all, season) { ready.filter { seasonOf(it) == season } }
    val soon = all.orEmpty().filter { it.tier == null && !it.finished }
    val summary = remember(cards) { MatchAlbum.summary(cards) }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item(key = "head") {
            Column {
                PageTitle("Meccsalbum", season?.let { MatchAlbum.seasonName(it) })
                if (seasons.size > 1) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        seasons.forEach { s -> PlateButton(MatchAlbum.seasonName(s), s == season, Modifier) { chosen = s } }
                    }
                }
                if (all != null && cards.isEmpty()) {
                    Text(
                        "Még üres az albumod. Nézd egy meccs élő pályáját legalább ${AlbumCard.Tier.BRONZE.minutes} percig, és megkapod az első kártyát!",
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp), color = Color.White, fontSize = 17.sp, lineHeight = 24.sp
                    )
                }
                if (cards.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Number("${summary.matches}", "meccs", Modifier.weight(1f))
                        Number("${summary.goals}", "gól", Modifier.weight(1f))
                        Number("${summary.minutes / 60}:${(summary.minutes % 60).toString().padStart(2, '0')}", "óra", Modifier.weight(1f))
                        Number("${summary.teams}", "csapat", Modifier.weight(1f))
                    }
                    summary.favorite?.let {
                        Text("A legtöbbet látott csapatod: $it", modifier = Modifier.padding(horizontal = 20.dp), color = Evening.Pale, fontSize = 14.sp)
                    }
                }
                soon.take(2).forEach { c ->
                    val left = AlbumCard.Tier.BRONZE.minutes - c.seconds / 60
                    Text(
                        "Készül: ${c.home} – ${c.away}, még $left perc", modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
                        color = Evening.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "Bronz ${AlbumCard.Tier.BRONZE.minutes}, ezüst ${AlbumCard.Tier.SILVER.minutes}, arany ${AlbumCard.Tier.GOLD.minutes} perc nézés után.",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 10.dp), color = Evening.Pale, fontSize = 13.sp
                )
            }
        }
        items(cards.chunked(2), key = { it.first().key }) { pair ->
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { Card(it, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item(key = "badges") {
            Column(modifier = Modifier.padding(top = 18.dp, bottom = 28.dp)) {
                Text("Jelvények", modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black)
                MatchAlbum.badges(cards).forEach { b ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(Skewed(10.dp))
                            .background(if (b.done) Evening.Gold else Evening.Plate).padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(b.name, color = if (b.done) Evening.Night else Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black, maxLines = 1)
                            Text(b.text, color = if (b.done) Evening.Night else Evening.Pale, fontSize = 13.sp)
                        }
                        Text(
                            if (b.done) "Megvan" else "${b.have}/${b.need}", color = if (b.done) Evening.Night else Evening.Pale,
                            fontSize = 15.sp, fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Number(value: String, name: String, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(value, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Text(name, color = Evening.Pale, fontSize = 14.sp)
    }
}

/** Egy gyűjthető kártya: felül a két csapat színe és címere, alul az eredmény; a kerete bronz, ezüst vagy arany. */
@Composable
private fun Card(c: AlbumCard, modifier: Modifier) {
    val home = Color(c.homeColor)
    val away = Color(c.awayColor)
    val frame = metal(c.tier)
    Column(modifier = modifier.background(frame).padding(4.dp).background(Evening.Night)) {
        Box(
            modifier = Modifier.fillMaxWidth().height(104.dp).drawBehind {
                drawRect(away)
                val lean = size.width * 0.12f
                val p = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width / 2 + lean, 0f)
                    lineTo(size.width / 2 - lean, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(p, home)
            }
        ) {
            TeamBadge(c.home, c.homeLogo, 46.dp, Modifier.align(Alignment.CenterStart).padding(start = 14.dp), country = c.country, teamId = c.homeId)
            TeamBadge(c.away, c.awayLogo, 46.dp, Modifier.align(Alignment.CenterEnd).padding(end = 14.dp), country = c.country, teamId = c.awayId)
        }
        Box(modifier = Modifier.fillMaxWidth().height(42.dp).background(Color.White), contentAlignment = Alignment.Center) {
            Text("${c.homeGoals} : ${c.awayGoals}", color = Evening.Night, fontSize = 28.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
        Column(modifier = Modifier.fillMaxWidth().height(92.dp).padding(horizontal = 8.dp, vertical = 7.dp)) {
            Text(
                "${c.home} – ${c.away}", modifier = Modifier.fillMaxWidth(), color = Color.White, fontSize = 13.sp, lineHeight = 16.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            val goals = c.goalList
            Text(
                if (goals.isEmpty()) c.league else "Gólok: " + goals.joinToString(", ") { "${it.first}." },
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp), color = Evening.Pale, fontSize = 12.sp, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                "${c.tier?.label.orEmpty()}, " + SimpleDateFormat("MMM d.", Locale("hu", "HU")).format(Date(c.at)),
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp), color = frame, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center, maxLines = 1
            )
        }
    }
}
