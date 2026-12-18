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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/** Az Esti műsor: tévéújság a mai meccsekből. Koppintásra bekerül vagy kikerül egy meccs. */
@Composable
internal fun EveningGuide(today: List<Match>, slipIds: Set<String>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(EveningStore(context).ids()) }
    var all by remember { mutableStateOf(false) }
    val now by produceState(initialValue = nowMinute()) {
        while (true) {
            delay(30_000L)
            value = nowMinute()
        }
    }
    val slots = remember(today, slipIds, now) { EveningPlan.slots(today, now, slipIds) }
    val shown = remember(slots, all, chosen) {
        val main = slots.filter { it.weight > 0 || it.match.id in chosen }
        if (all || main.isEmpty()) slots else main
    }
    val picked = remember(slots, chosen) { slots.filter { it.match.id in chosen } }

    fun change(ids: Set<String>) {
        chosen = ids
        EveningStore(context).save(ids)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PageTitle("Esti műsor", if (picked.isNotEmpty()) "${picked.size} kiválasztva" else null)
        Text(
            EveningPlan.summary(picked), modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
            color = Evening.Pale, fontSize = 15.sp
        )
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            PlateButton("Ajánlj estét", false, Modifier.weight(1f)) {
                val best = EveningPlan.suggest(slots)
                if (best.isEmpty()) Toast.makeText(context, "Most nincs mit ajánlani: kevés a kiemelt meccs.", Toast.LENGTH_LONG).show()
                else change(best.map { it.match.id }.toSet())
            }
            PlateButton(if (all) "Minden meccs" else "Csak kiemelt", all, Modifier.weight(1f)) { all = !all }
        }
        if (shown.isEmpty()) {
            Text(
                "Mára már nincs több meccs a listában.", modifier = Modifier.fillMaxWidth().padding(40.dp),
                color = Color.White, fontSize = 16.sp
            )
            Spacer(Modifier.weight(1f))
        } else Timeline(shown, chosen, now, Modifier.weight(1f)) { id -> change(if (id in chosen) chosen - id else chosen + id) }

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
                    else {
                        Matchday.direct(chosen)
                    }
                }
            }
        }
    }
}

@Composable
private fun Timeline(shown: List<EveningPlan.Slot>, chosen: Set<String>, now: Int, modifier: Modifier, onTap: (String) -> Unit) {
    val from = Math.floorDiv(minOf(shown.minOf { it.start }, now) - 10, 30) * 30
    val to = Math.floorDiv(shown.maxOf { it.end } + 40, 30) * 30
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(Unit) {
        // Először a mostani időpont környéke látszik
        val start = maxOf(now - 25, shown.minOf { it.start } - 15)
        delay(60L)
        scroll.scrollTo(with(density) { ((start - from) * MINUTE).dp.toPx() }.toInt().coerceAtLeast(0))
    }
    Box(modifier = modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(scroll)) {
        val width = ((to - from) * MINUTE).dp
        for (t in from until to step 60) {
            Text(
                EveningPlan.clock(t), modifier = Modifier.offset(x = ((t - from) * MINUTE).dp).padding(start = 6.dp),
                color = Evening.Pale, fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
            Box(Modifier.offset(x = ((t - from) * MINUTE).dp).width(1.dp).fillMaxHeight().background(Color(0xFF1D4030)))
        }
        LazyColumn(modifier = Modifier.width(width).fillMaxHeight().padding(top = 26.dp)) {
            items(shown, key = { it.match.id }) { slot ->
                Box(modifier = Modifier.width(width).height(62.dp)) {
                    Block(
                        slot, slot.match.id in chosen,
                        Modifier.offset(x = ((slot.start - from) * MINUTE).dp).width((EveningPlan.LENGTH * MINUTE).dp).height(58.dp)
                    ) { onTap(slot.match.id) }
                }
            }
        }
        if (now in from..to) Box(Modifier.offset(x = ((now - from) * MINUTE).dp).width(3.dp).fillMaxHeight().background(Evening.Gold))
    }
}

@Composable
private fun Block(slot: EveningPlan.Slot, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val m = slot.match
    val (home, away) = teamColors(m)
    val names = TeamNames.display(m.homeTeam) to TeamNames.display(m.awayTeam)
    val box = if (on) Color.White else Evening.Plate
    Row(
        modifier = modifier.clip(Skewed(9.dp)).background(box).clickable(onClick = onTap)
            .semantics { contentDescription = "${names.first} – ${names.second}, ${if (on) "a műsorodban" else "nincs a műsorodban"}" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(20.dp).fillMaxHeight().background(Color(home)))
        Box(Modifier.width(9.dp).fillMaxHeight().background(Color(away)))
        Column(modifier = Modifier.weight(1f).padding(start = 10.dp, end = 12.dp)) {
            Text(
                names.first + " – " + names.second, color = if (on) Evening.Night else Color.White,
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
