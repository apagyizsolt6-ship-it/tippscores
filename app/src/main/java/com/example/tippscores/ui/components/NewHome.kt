package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.KickoffClock
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.SettingFind
import com.example.tippscores.domain.TodayPlan
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Amit az új főképernyő a meccslistától kap. */
class NewHomeData(
    val matches: List<Match>, val offset: Int, val lastUpdated: String?, val loading: Boolean, val error: String?,
    val extras: (Match) -> RowExtras, val actions: RowActions,
    val leagueKey: (Match) -> String,
    /** Kisebb szám előrébb; 200 fölött nem kiemelt bajnokság. */
    val leagueOrder: (Match) -> Int
)

class NewHomeActions(
    val onDay: (Int) -> Unit, val onRefresh: () -> Unit, val onSettings: () -> Unit, val onMatch: (String) -> Unit,
    val onFavorite: (String) -> Unit, val onSlip: () -> Unit, val onAll: () -> Unit, val onLive: () -> Unit, val onLeague: (Match) -> Unit
)

/** Az „Új” stílus két meccsoldala: a Ma ([all] = false) és a Meccsek ([all] = true). */
@Composable
fun NewHomeScreen(all: Boolean, data: NewHomeData, go: NewHomeActions, active: Boolean) {
    val context = LocalContext.current
    val tone = PageTone.now()
    var draft by remember { mutableStateOf<List<SlipLeg>>(emptyList()) }
    var open by remember { mutableStateOf<List<Slip>>(emptyList()) }
    var tick by remember { mutableStateOf(0) }
    // Más oldalon is változhat a szelvény, ezért amíg ez az oldal látszik, időnként újranézzük
    LaunchedEffect(data.matches, tick, active) {
        while (active) {
            try {
                val (d, o) = withContext(Dispatchers.IO) {
                    val store = SlipStore(context)
                    store.draft() to store.slips().filter { it.status == SlipStatus.OPEN }
                }
                draft = d
                open = o
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("NewHome", e)
            }
            delay(2500)
        }
    }
    val picks = remember(draft) { draft.associate { it.matchId to (it.market to it.outcome) } }
    val tools = RowTools(
        extras = data.extras,
        actions = RowActions(
            onTogglePin = data.actions.onTogglePin,
            onAddLeg = { m, o, odd -> data.actions.onAddLeg(m, o, odd); tick++ },
            onAddManualLeg = { m, market, o, odd -> data.actions.onAddManualLeg(m, market, o, odd); tick++ }
        ),
        onOpen = { go.onMatch(it.id) }, onFavorite = { go.onFavorite(it.id) }, picked = { picks[it] },
        onDrop = {
            SlipStore(context).removeFromDraft(it.id)
            tick++
        }
    )
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize().background(tone.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            val leagues = remember(data.matches) { data.matches.map(data.leagueKey).distinct().size }
            NewHead(
                if (all) "Meccsek" else dayTitle(data.offset),
                if (all) "${dayTitle(data.offset)}, $leagues bajnokság" else "${dayDate(data.offset)}, ${data.matches.size} meccs"
            ) {
                HeadButton(LineIcon.SEARCH, "Keresés", if (searching) PageTone.GOLD else Color.White) {
                    searching = !searching
                    if (!searching) query = ""
                }
                HeadButton(LineIcon.RELOAD, "Frissítés" + (data.lastUpdated?.let { ", $it" } ?: ""), onClick = go.onRefresh)
                HeadButton(LineIcon.TUNE, "Beállítások", onClick = go.onSettings)
            }
            DayStrip(data.offset, go.onDay)
            if (searching) OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                placeholder = { Text("Csapat, bajnokság vagy ország", fontSize = 16.sp) }
            )
            when {
                data.matches.isEmpty() -> Note(
                    when {
                        data.loading -> "Meccsek betöltése…"
                        !data.error.isNullOrEmpty() -> data.error
                        else -> "Ezen a napon nincs meccs. Válassz egy másik napot fent."
                    }, tone
                )
                query.isNotBlank() -> {
                    val hits = remember(data.matches, query) {
                        data.matches.filter { m ->
                            SettingFind.matches(query, "${m.homeTeam} ${m.awayTeam} ${TeamNames.display(m.homeTeam)} ${TeamNames.display(m.awayTeam)} ${m.leagueName} ${m.leagueCountry}")
                        }.sortedBy { TodayPlan.minuteOf(it.status) ?: if (it.isLive) -1 else 9999 }
                    }
                    if (hits.isEmpty()) Note("Nincs találat erre: „${query.trim()}”.", tone)
                    else LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 12.dp, bottom = 80.dp)) {
                        items(hits, key = { it.id }) { AnyRow(it, tools, tone) }
                    }
                }
                all -> AllPage(data, go, tools, tone, Modifier.weight(1f))
                else -> TodayPage(data, go, tools, tone, open, Modifier.weight(1f))
            }
        }
        if (draft.isNotEmpty()) DraftBar(draft, Modifier.align(Alignment.BottomCenter), go.onSlip) {
            SlipStore(context).clearDraft()
            draft = emptyList()
        }
    }
}

@Composable
private fun Note(text: String, tone: PageTone) {
    Text(text, modifier = Modifier.fillMaxWidth().padding(28.dp), color = tone.soft, fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
}

@Composable
private fun AnyRow(m: Match, tools: RowTools, tone: PageTone) {
    StyleFx(m, "new") {
        if (!m.isLive && ListFilter.isUpcoming(m)) SwipeToSlip(m, null) { NextRow(m, tools, tone) } else ScoreRow(m, tools, tone)
    }
}

/** Percenként lép, hogy az elkezdődött meccs frissítés nélkül is kikerüljön a hátralévők közül. */
@Composable
private fun rememberClock(data: NewHomeData): TodayPlan.Clock {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            now = System.currentTimeMillis()
        }
    }
    return remember(now, data.offset, data.matches) {
        val c = java.util.Calendar.getInstance()
        c.add(java.util.Calendar.DAY_OF_YEAR, data.offset)
        listOf(java.util.Calendar.HOUR_OF_DAY, java.util.Calendar.MINUTE, java.util.Calendar.SECOND, java.util.Calendar.MILLISECOND).forEach { c.set(it, 0) }
        TodayPlan.Clock(c.timeInMillis, System.currentTimeMillis(), KickoffClock::get)
    }
}

// ================================================================ Ma

@Composable
private fun TodayPage(data: NewHomeData, go: NewHomeActions, tools: RowTools, tone: PageTone, open: List<Slip>, modifier: Modifier) {
    val plan = TodayPlan.day(data.matches, { isMineMatch(it, data.extras(it).marks) }, { data.leagueOrder(it) < 200 }, rememberClock(data))
    val slips = remember(open, data.matches) { TodayPlan.slips(open, data.matches) }
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(bottom = 84.dp)) {
        items(plan.live, key = { "l" + it.id }) { StyleFx(it, "newl") { LiveBand(it, tools) } }
        if (plan.liveTotal > plan.live.size) item(key = "live-all") { MoreLine("Mind a ${plan.liveTotal} élő meccs", tone) { NewListTab.tab = 2; go.onAll() } }
        if (slips != null) item(key = "slips") {
            Row(
                modifier = Modifier.fillMaxWidth().background(PageTone.GOLD).clickable(onClick = go.onSlip).padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(slips.title, modifier = Modifier.weight(1f), color = PageTone.NIGHT, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text(slips.note, color = PageTone.NIGHT, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        rows("A te meccseid", "m", plan.mine, tools, tone)
        rows(if (data.offset == 0) "Ma még ezek jönnek" else "Ezek a meccsek jönnek", "n", plan.next, tools, tone)
        if (plan.nextTotal > plan.mine.size + plan.next.size) item(key = "next-all") { MoreLine("Minden meccs bajnokságonként", tone) { NewListTab.tab = 0; go.onAll() } }
        if (plan.done.isNotEmpty() && (plan.nextTotal < 8 || data.offset < 0)) {
            rows("Eredmények", "d", plan.done, tools, tone)
            if (plan.doneTotal > plan.done.size) item(key = "done-all") { MoreLine("Mind a ${plan.doneTotal} eredmény", tone) { NewListTab.tab = 0; go.onAll() } }
        }
    }
}

private fun LazyListScope.rows(title: String, key: String, list: List<Match>, tools: RowTools, tone: PageTone) {
    if (list.isNotEmpty()) {
        item(key = "t$key") {
            Text(title, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp), color = tone.ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        }
        items(list, key = { key + it.id }) { Box(Modifier.padding(start = 16.dp, end = 12.dp)) { AnyRow(it, tools, tone) } }
    }
}

@Composable
private fun MoreLine(text: String, tone: PageTone, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, modifier = Modifier.weight(1f), color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text("›", color = tone.soft, fontSize = 22.sp)
    }
}

// ================================================================ Meccsek

/** A Meccsek oldal kért füle (a Ma oldal „Mind az élő” sora ide ugrik). */
internal object NewListTab {
    var tab by mutableStateOf(0)
}

@Composable
private fun AllPage(data: NewHomeData, go: NewHomeActions, tools: RowTools, tone: PageTone, modifier: Modifier) {
    val mine: (Match) -> Boolean = { isMineMatch(it, data.extras(it).marks) }
    // A kézzel nyitott vagy csukott bajnokságok; a többi az alapállapotát követi
    var flipped by rememberSaveable { mutableStateOf("") }
    val changed = remember(flipped) { flipped.split("\u0001").filter { it.isNotEmpty() }.toSet() }
    val names = remember { Collator.getInstance(Locale("hu", "HU")).let { c -> Comparator<String> { x, y -> c.compare(x, y) } } }
    val live = data.matches.count { it.isLive }
    val clock = rememberClock(data)
    Column(modifier = modifier) {
        SlantTabs(
            listOf("Ligák", "Idő szerint", if (live > 0) "Élő $live" else "Élő", "Kedvenc"), NewListTab.tab, tone, Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
        ) { NewListTab.tab = it }
        val list = when (NewListTab.tab) {
            1 -> TodayPlan.ahead(data.matches, clock)
            2 -> data.matches.filter { it.isLive }.sortedByDescending(mine)
            3 -> data.matches.filter(mine).sortedBy { TodayPlan.minuteOf(it.status) ?: if (it.isLive) -1 else 9999 }
            else -> emptyList()
        }
        if (NewListTab.tab == 0) {
            val leagues = TodayPlan.leagues(data.matches, data.leagueKey, data.leagueOrder, mine, names)
            LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 84.dp)) {
                leagues.forEach { l ->
                    val shown = l.open != (l.key in changed)
                    item(key = "h" + l.key) {
                        LeagueHead(l, shown, tone, onOpen = { go.onLeague(l.matches.first()) }) {
                            flipped = (if (l.key in changed) changed - l.key else changed + l.key).joinToString("\u0001")
                        }
                    }
                    if (shown) items(l.matches, key = { it.id }) { Box(Modifier.padding(start = 16.dp, end = 12.dp)) { StyleFx(it, "news") { ScoreRow(it, tools, tone) } } }
                }
            }
        } else if (list.isEmpty()) {
            Note(if (NewListTab.tab == 1) "Ezen a napon már nincs hátralévő meccs." else if (NewListTab.tab == 2) "Most nincs élő meccs." else "Még nincs kedvenc meccsed ezen a napon. Nyomj hosszan egy meccsre, és jelöld kedvencnek.", tone)
        } else LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 84.dp)) {
            if (NewListTab.tab == 2) {
                items(list, key = { it.id }) { StyleFx(it, "newl") { LiveBand(it, tools) } }
                item(key = "live-tab") { MoreLine("Élő szorzók és szelvényeim élőben", tone, go.onLive) }
            } else items(list, key = { it.id }) { Box(Modifier.padding(start = 16.dp, end = 12.dp)) { AnyRow(it, tools, tone) } }
        }
    }
}

@Composable
private fun LeagueHead(l: TodayPlan.League, shown: Boolean, tone: PageTone, onOpen: () -> Unit, onFlip: () -> Unit) {
    // A bajnokság jele az országából kap állandó színt
    val color = remember(l.country) { Color.hsv(((l.country.hashCode() and 0x7FFFFFFF) % 24) * 15f, 0.72f, 0.72f) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).background(tone.line).clickable(onClick = onFlip).heightIn(min = 50.dp)
            .semantics { contentDescription = "${l.name}, ${l.country}, ${l.matches.size} meccs, " + if (shown) "nyitva" else "csukva" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(22.dp).height(50.dp).clip(Skewed(9.dp)).background(color))
        Column(modifier = Modifier.weight(1f).padding(horizontal = 11.dp, vertical = 6.dp)) {
            Text(l.name, color = tone.ink, fontSize = 16.sp, lineHeight = 19.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (l.country.isNotBlank()) Text(l.country, color = tone.soft, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1)
        }
        Text("${l.matches.size}", color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("Tabella", modifier = Modifier.clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 14.dp), color = tone.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

// ================================================================ készülő szelvény

@Composable
private fun DraftBar(draft: List<SlipLeg>, modifier: Modifier, onOpen: () -> Unit, onClear: () -> Unit) {
    val odd = draft.fold(1.0) { x, l -> x * l.odd }
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp).clip(Skewed(12.dp)).background(PageTone.NIGHT).clickable(onClick = onOpen).padding(start = 24.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(vertical = 9.dp)) {
            Text("Készülő szelvény, ${draft.size} tipp", color = PageTone.PALE, fontSize = 13.sp, maxLines = 1)
            Text(oddShort(odd), color = PageTone.GOLD, fontSize = 22.sp, lineHeight = 25.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
        Text("Megnézem", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.width(4.dp))
        Text("×", modifier = Modifier.clickable(onClick = onClear).padding(horizontal = 16.dp, vertical = 14.dp).semantics { contentDescription = "A készülő szelvény törlése" }, color = PageTone.PALE, fontSize = 22.sp)
    }
}
