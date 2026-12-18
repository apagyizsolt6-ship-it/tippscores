package com.example.tippscores.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.EveningStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.EveningPlan
import com.example.tippscores.notifications.ReminderScheduler
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ennyi dp egy perc az idősávon. */
private const val MINUTE = 2.3f

private fun nowMinute(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

/** Az idősávon legfeljebb ennyi kiemelt meccs látszik; a többi a listában van. */
private const val ON_LINE = 24

/** Az Esti műsor: felül idősávon a kiemelt és a kiválasztott meccsek, alatta a többi mai meccs listája. */
@Composable
internal fun EveningGuide(today: List<Match>, slipIds: Set<String>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(EveningStore(context).ids()) }
    val now by produceState(initialValue = nowMinute()) {
        while (true) {
            delay(30_000L)
            value = nowMinute()
        }
    }
    val slots = remember(today, slipIds, now) { EveningPlan.slots(today, now, slipIds) }
    val line = remember(slots, chosen) { EveningPlan.onLine(slots, chosen, ON_LINE) }
    val rest = remember(slots, line) { (slots - line.toSet()).sortedBy { if (it.live) 1 else 0 } }
    val picked = remember(slots, chosen) { slots.filter { it.match.id in chosen } }

    fun change(ids: Set<String>) {
        chosen = ids
        EveningStore(context).save(ids)
    }
    fun tap(id: String) = change(if (id in chosen) chosen - id else chosen + id)

    Column(modifier = Modifier.fillMaxSize()) {
        PageTitle("Esti műsor", if (picked.isNotEmpty()) "${picked.size} kiválasztva" else null)
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            item(key = "head") {
                Column {
                    Text(
                        EveningPlan.summary(picked), modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                        color = Evening.Pale, fontSize = 15.sp, lineHeight = 21.sp
                    )
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        PlateButton("Ajánlj estét", picked.isEmpty(), Modifier.weight(1f)) {
                            val best = EveningPlan.suggest(slots)
                            if (best.isEmpty()) Toast.makeText(context, "Most nincs mit ajánlani: kevés a kiemelt meccs.", Toast.LENGTH_LONG).show()
                            else change(best.map { it.match.id }.toSet())
                        }
                        if (picked.isNotEmpty()) PlateButton("Kiürítés", false, Modifier.weight(1f)) { change(emptySet()) }
                    }
                }
            }
            if (line.isNotEmpty()) item(key = "line") { Timeline(line, chosen, now) { tap(it) } }
            if (slots.isEmpty()) item(key = "none") {
                Text(
                    "Mára már nincs több meccs a listában.", modifier = Modifier.fillMaxWidth().padding(40.dp), color = Color.White, fontSize = 16.sp
                )
            }
            if (rest.isNotEmpty()) item(key = "rest") {
                Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp)) {
                    Text("További meccsek ma", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black)
                    Text("Koppintásra felkerül az idősávra.", color = Evening.Pale, fontSize = 14.sp)
                }
            }
            items(rest, key = { it.match.id }) { More(it) { tap(it.match.id) } }
            item(key = "end") { Spacer(Modifier.height(18.dp)) }
        }

        if (picked.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PlateButton("Emlékeztess", false, Modifier.weight(1f)) {
                    if (!ApiPreferences(context).reminderEnabled) {
                        Toast.makeText(context, "Előbb kapcsold be a meccs előtti emlékeztetőt a Beállításokban.", Toast.LENGTH_LONG).show()
                    } else scope.launch {
                        val n = withContext(Dispatchers.IO) { ReminderScheduler.syncEvening(context, picked.map { it.match }) }
                        Toast.makeText(
                            context, if (n > 0) "$n meccs előtt 10 perccel szólok." else "Ezek a meccsek már mennek, vagy mindjárt kezdődnek.", Toast.LENGTH_LONG
                        ).show()
                    }
                }
                val live = picked.count { it.live }
                PlateButton(if (live > 0) "Rendező ($live élő)" else "Rendező", live > 0, Modifier.weight(1f)) {
                    if (live == 0) Toast.makeText(context, "Még egyik kiválasztott meccs sem kezdődött el.", Toast.LENGTH_LONG).show()
                    else Matchday.direct(chosen)
                }
            }
        }
    }
}

@Composable
private fun Timeline(shown: List<EveningPlan.Slot>, chosen: Set<String>, now: Int, onTap: (String) -> Unit) {
    val from = Math.floorDiv(minOf(shown.minOf { it.start }, now) - 10, 30) * 30
    val to = Math.floorDiv(shown.maxOf { it.end } + 40, 30) * 30
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    // Kevés meccsnél nagyobb sáv, címerekkel
    val big = shown.size <= 8
    val tall = if (big) 88 else 62
    LaunchedEffect(Unit) {
        // Először a mostani időpont környéke látszik
        val start = maxOf(now - 25, shown.minOf { it.start } - 15)
        delay(60L)
        scroll.scrollTo(with(density) { ((start - from) * MINUTE).dp.toPx() }.toInt().coerceAtLeast(0))
    }
    Box(modifier = Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(scroll)) {
        val width = ((to - from) * MINUTE).dp
        Column(
            modifier = Modifier.width(width).drawWithContent {
                // Óravonalak a sávok mögött, a mostani idő fölöttük
                val one = MINUTE.dp.toPx()
                for (t in from until to step 60) drawRect(Color(0xFF1D4030), Offset((t - from) * one, 0f), Size(1.dp.toPx(), size.height))
                drawContent()
                if (now in from..to) drawRect(Evening.Gold, Offset((now - from) * one, 0f), Size(3.dp.toPx(), size.height))
            }
        ) {
            Box(modifier = Modifier.width(width).height(26.dp)) {
                for (t in from until to step 60) {
                    Text(
                        EveningPlan.clock(t), modifier = Modifier.offset(x = ((t - from) * MINUTE).dp).padding(start = 6.dp),
                        color = Evening.Pale, fontSize = 14.sp, fontWeight = FontWeight.Bold
                    )
                }
            }
            shown.forEach { slot ->
                key(slot.match.id) {
                    Box(modifier = Modifier.width(width).height((tall + 5).dp)) {
                        Block(
                            slot, slot.match.id in chosen, big,
                            Modifier.offset(x = ((slot.start - from) * MINUTE).dp).width((EveningPlan.LENGTH * MINUTE).dp).height(tall.dp)
                        ) { onTap(slot.match.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Block(slot: EveningPlan.Slot, on: Boolean, big: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val m = slot.match
    val (home, away) = teamColors(m)
    val names = TeamNames.display(m.homeTeam) to TeamNames.display(m.awayTeam)
    val ink = if (on) Evening.Night else Color.White
    Row(
        modifier = modifier.clip(Skewed(if (big) 13.dp else 9.dp)).background(if (on) Color.White else Evening.Plate).clickable(onClick = onTap)
            .semantics { contentDescription = "${names.first} – ${names.second}, ${if (on) "a műsorodban" else "nincs a műsorodban"}" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(if (big) 26.dp else 20.dp).fillMaxHeight().background(Color(home)))
        Box(Modifier.width(9.dp).fillMaxHeight().background(Color(away)))
        Column(modifier = Modifier.weight(1f).padding(start = 10.dp, end = 14.dp)) {
            if (big) {
                Side(m.homeTeam, m.homeTeamLogo, m.homeTeamId, m.leagueCountry, names.first, ink)
                Side(m.awayTeam, m.awayTeamLogo, m.awayTeamId, m.leagueCountry, names.second, ink)
            } else Text(
                names.first + " – " + names.second, color = ink,
                fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text(
                if (slot.live) "Élő, ${m.status}  ${m.homeScore ?: 0} : ${m.awayScore ?: 0}" else "${m.status}  ${m.leagueName}",
                color = if (on) Color(0xFF8A4B00) else if (slot.live) Evening.Gold else Evening.Pale,
                fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun Side(raw: String, logo: String, id: String?, country: String, name: String, ink: Color) {
    Row(modifier = Modifier.padding(bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        TeamBadge(raw, logo, 22.dp, country = country, teamId = id)
        Spacer(Modifier.width(8.dp))
        Text(name, color = ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Egy további meccs a listában. */
@Composable
private fun More(slot: EveningPlan.Slot, onTap: () -> Unit) {
    val m = slot.match
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).background(Evening.Plate).clickable(onClick = onTap)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (slot.live) "Élő" else m.status, modifier = Modifier.width(56.dp), color = Evening.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                TeamNames.display(m.homeTeam) + " – " + TeamNames.display(m.awayTeam), color = Color.White, fontSize = 15.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                (if (slot.live) "${m.homeScore ?: 0} : ${m.awayScore ?: 0}, ${m.status}, " else "") + m.leagueName + if (m.leagueCountry.isNotBlank()) ", ${m.leagueCountry}" else "",
                color = Evening.Pale, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Text("+", modifier = Modifier.padding(start = 10.dp), color = Evening.Gold, fontSize = 22.sp, fontWeight = FontWeight.Black)
    }
}
