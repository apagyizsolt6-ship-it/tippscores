package com.example.tippscores.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.ui.theme.CardHomeSettings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Az új, „kártyás” főképernyő (1. lépés: váz).
 * Fejléc + 15 napos sáv + Összes / Élő / Befejezett / Kedvencek fülek + egyetlen, folyamatos lista.
 * A lista soraiban a bajnokság kis felirat; a szorzók, a részletek és a szelvény-jelzések a következő lépésekben jönnek.
 */
@Composable
fun CardHomeScreen(
    matches: List<Match>,
    selectedOffset: Int,
    lastUpdated: String?,
    isLoading: Boolean,
    errorMessage: String?,
    onDateSelected: (Int) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onMatchClick: (String) -> Unit
) {
    val pal = CardHomeSettings.palette
    var tab by rememberSaveable { mutableStateOf(0) }

    val liveCount = remember(matches) { matches.count { it.isLive } }
    val shown = remember(matches, tab) {
        when (tab) {
            1 -> matches.filter { it.isLive }
            2 -> matches.filter { ListFilter.isFinished(it) }.asReversed()
            3 -> matches.filter { it.isFavorite || it.isHomeTeamFollowed || it.isAwayTeamFollowed }
            else -> matches
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(pal.page)) {
        CardHeader(pal.dark, pal.accent, selectedOffset, lastUpdated, onDateSelected, onRefresh, onOpenSettings)

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Összes", if (liveCount > 0) "Élő $liveCount" else "Élő", "Befejezett", "★ Kedvencek").forEachIndexed { i, label ->
                val on = tab == i
                Surface(
                    modifier = Modifier.weight(1f).clickable { tab = i },
                    shape = RoundedCornerShape(12.dp),
                    color = if (on) pal.selected else Color.White,
                    shadowElevation = 1.dp
                ) {
                    Text(
                        label,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        textAlign = TextAlign.Center,
                        color = if (on) pal.onSelected else Color(0xFF222222),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        when {
            isLoading && matches.isEmpty() ->
                CenterNote("Betöltés…")
            !errorMessage.isNullOrEmpty() && matches.isEmpty() ->
                CenterNote(errorMessage)
            shown.isEmpty() ->
                CenterNote(
                    when (tab) {
                        1 -> "Most nincs élő meccs."
                        2 -> "Még nincs befejezett meccs ezen a napon."
                        3 -> "Nincs kedvenc meccs ezen a napon."
                        else -> "Nincs meccs ezen a napon."
                    }
                )
            else -> {
                Surface(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    shadowElevation = 1.dp
                ) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(shown, key = { it.id }) { m ->
                            CardMatchRow(m, pal.dark) { onMatchClick(m.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterNote(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Color(0xFF475467), fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CardHeader(
    dark: Color,
    accent: Color,
    selectedOffset: Int,
    lastUpdated: String?,
    onDateSelected: (Int) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val today = remember { Calendar.getInstance() }
    val dateText = remember { SimpleDateFormat("yyyy. MMMM d.", Locale("hu", "HU")).format(Date()) }
    val listState = rememberLazyListState()
    // induláskor a mai nap körül kezdünk (a -7 … +7 sávban a mai a 8. elem)
    LaunchedEffect(Unit) { listState.scrollToItem((selectedOffset + 7 - 3).coerceAtLeast(0)) }

    Column(modifier = Modifier.fillMaxWidth().background(dark).padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Foci", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    dateText + if (!lastUpdated.isNullOrBlank()) " · Frissítve $lastUpdated" else "",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Frissítés", tint = Color.White) }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "Beállítások", tint = Color.White) }
        }
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(end = 6.dp)
        ) {
            items((-7..7).toList()) { off ->
                val day = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, off) }
                val letter = when (day.get(Calendar.DAY_OF_WEEK)) {
                    Calendar.MONDAY -> "H"
                    Calendar.TUESDAY -> "K"
                    Calendar.WEDNESDAY -> "Sz"
                    Calendar.THURSDAY -> "Cs"
                    Calendar.FRIDAY -> "P"
                    Calendar.SATURDAY -> "Sz"
                    else -> "V"
                }
                val on = off == selectedOffset
                Column(
                    modifier = Modifier
                        .width(50.dp)
                        .background(if (on) accent else Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .clickable { onDateSelected(off) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(letter, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
                    Text(day.get(Calendar.DAY_OF_MONTH).toString(), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (off == 0) "MA" else off.toString(),
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CardMatchRow(m: Match, dark: Color, onClick: () -> Unit) {
    val finished = ListFilter.isFinished(m)
    val hasScore = m.homeScore != null && m.awayScore != null
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.width(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (finished) "Vége" else m.status,
                    color = if (m.isLive) Color(0xFFB42318) else Color(0xFF222222),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (m.isLive) {
                    Text(
                        "ÉLŐ",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.background(Color(0xFFB42318), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(
                    if (m.leagueCountry.isNotBlank()) "${m.leagueName} · ${m.leagueCountry}" else m.leagueName,
                    color = Color(0xFF667085),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(m.homeTeam, color = dark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(m.awayTeam, color = dark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (hasScore) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(28.dp)) {
                    Text("${m.homeScore}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF111111))
                    Text("${m.awayScore}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF111111))
                }
            }
        }
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 0.dp).background(Color(0x0F000000)).padding(top = 1.dp))
    }
}
