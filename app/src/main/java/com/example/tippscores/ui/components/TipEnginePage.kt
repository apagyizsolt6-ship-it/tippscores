package com.example.tippscores.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.example.tippscores.data.local.ManualOddsStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.TipEngine
import com.example.tippscores.data.repository.ValueScanService
import com.example.tippscores.domain.DailyPicks
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.domain.ModelLab
import com.example.tippscores.domain.PlayerEdge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A tippmotor oldalának megnyitása bárhonnan: a meccslistával együtt. */
object TipEngineRequest {
    internal var matches: List<Match>? by mutableStateOf(null)
    fun open(list: List<Match>) {
        matches = list
    }
    fun close() {
        matches = null
    }
}

private val Ink = Color(0xFF0B1A14)
private val Soft = Color(0xFF4A6157)
private val Night = Color(0xFF0B2119)
private val Gold = Color(0xFFFFB020)
private val Green = Color(0xFF1E9A63)
private val Red = Color(0xFFB8242C)
private val Line = Color(0xFFD8E4DE)
private val Page = Color(0xFFEDF3F0)
private val GoodBox = Color(0xFFD5EFE1)
private val WarnBox = Color(0xFFFFEBC4)
private val Box1 = Color(0xFFEEF3F0)

/** A tippmotor teljes képernyős oldala; a főképernyő legfelső rétegében. */
@Composable
fun TipEngineHost() {
    val list = TipEngineRequest.matches ?: return
    BackHandler { TipEngineRequest.close() }
    val context = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf<String?>(null) }
    val result by produceState<TipEngine.Result?>(null, list, reload) {
        value = try {
            withContext(Dispatchers.Default) {
                val tips = ValueScanService.cached(list)?.tips ?: ValueScanService.lastTips().takeIf { it.isNotEmpty() }
                TipEngine.run(context, list, tips)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("TipEngine", e)
            null
        }
    }
    Column(modifier = Modifier.fillMaxSize().background(Page).clickable(enabled = false) { }) {
        Column(modifier = Modifier.fillMaxWidth().background(Night).statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Mai tippek", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    Text("A tippmotor ajánlata", color = Color(0xFFB4C7BC), fontSize = 15.sp)
                }
                Text("✕", modifier = Modifier.clickable { TipEngineRequest.close() }.padding(8.dp), color = Color.White, fontSize = 22.sp)
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf("Tippek", "Kombó", "Labor", "Erősséged").forEachIndexed { i, t ->
                Text(
                    t, modifier = Modifier.weight(1f).clip(Skewed(6.dp)).background(if (tab == i) Gold else Line).clickable { tab = i }.padding(vertical = 11.dp),
                    color = Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1
                )
            }
        }
        val r = result
        if (r == null) {
            Text("Számolok…", modifier = Modifier.padding(20.dp), color = Soft, fontSize = 16.sp)
        } else {
            val byId = r.matches
            fun add(p: DailyPicks.Pick, odd: Double) {
                val m = byId[p.matchId] ?: return
                note = if (TipEngine.add(context, m, p, odd)) "Felkerült a szelvényre: ${p.label}, ${TipEngine.odd(odd)}" else "Nem fért fel a szelvényre."
            }
            Box(modifier = Modifier.weight(1f)) {
                when (tab) {
                    0 -> TipsList(r, ::add) { p, odd ->
                        ManualOddsStore(context).put(p.matchId, TipEngine.oddKey(p.market, p.outcome), odd)
                        reload++
                    }
                    1 -> ComboList(r) { c -> c.legs.forEach { add(it.pick, it.pick.odd!!) } }
                    2 -> LabList(r)
                    else -> EdgeList(r)
                }
            }
            note?.let { n ->
                Text(
                    n, modifier = Modifier.fillMaxWidth().background(Night).clickable { note = null }.navigationBarsPadding().padding(14.dp),
                    color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White)) { content() }
}

@Composable
private fun Head(title: String, sub: String) {
    Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)) {
        Text(title, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        if (sub.isNotEmpty()) Text(sub, color = Soft, fontSize = 14.sp)
    }
}

@Composable
private fun Pair2(a: String, b: String, color: Color = Ink, sub: String? = null) {
    Row(modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(a, color = Ink, fontSize = 15.sp)
            sub?.let { Text(it, color = Soft, fontSize = 13.sp) }
        }
        Text(b, color = color, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun Verdict(text: String, bg: Color) {
    Text(text, modifier = Modifier.fillMaxWidth().padding(12.dp).background(bg).padding(10.dp), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp)
}

@Composable
private fun Big(n: String, l: String, c: Color = Ink, modifier: Modifier) {
    Column(modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(l, color = Soft, fontSize = 13.sp)
        Text(n, color = c, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun TipsList(r: TipEngine.Result, onAdd: (DailyPicks.Pick, Double) -> Unit, onTyped: (DailyPicks.Pick, Double) -> Unit) {
    val d = r.day
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("${d.picks.size}" to "tipp ma", "${r.matches.size}" to "meccsből", FibSeries.money(d.picks.sumOf { it.stake?.stake ?: 0 }.toDouble()) to "össztét").forEach { (n, l) ->
                    Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color.White).padding(10.dp)) {
                        Text(l, color = Soft, fontSize = 13.sp)
                        Text(n, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }
            }
            if (r.noScan) Text("Az érték-tippek keresése még nem futott: a végeredmény- és gólpiacok a Tippek fülön a keresés után jönnek ide.", modifier = Modifier.padding(top = 8.dp), color = Soft, fontSize = 14.sp)
            if (r.bankroll <= 0.0) Text("Tétjavaslathoz állítsd be a keretet (Beállítások / Bankroll).", modifier = Modifier.padding(top = 6.dp), color = Soft, fontSize = 14.sp)
        }
        if (d.picks.isEmpty()) item { Card { Verdict("Ma egyik meccsen sem talált a motor elég értéket. Néha ez a legjobb tipp.", Box1) } }
        items(d.picks.withIndex().toList(), key = { it.value.pick.key }) { (i, rk) -> PickCard(i + 1, rk, null, onAdd) }
        if (d.ask.isNotEmpty()) item {
            Text("Nézd meg a szorzót", modifier = Modifier.padding(top = 6.dp), color = Ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text("Ezekhez nincs letöltött szorzó. A motor megmondja, mekkorától éri meg: írd be, amit a Tippmixen látsz.", color = Soft, fontSize = 14.sp)
        }
        items(d.ask, key = { "ask" + it.pick.key }) { rk -> PickCard(null, rk, onTyped, onAdd) }
        item { Text("${d.skipped} meccsen nem talált értéket, ezeken nem ajánl semmit.", modifier = Modifier.padding(top = 4.dp), color = Soft, fontSize = 15.sp) }
    }
}

@Composable
private fun PickCard(rank: Int?, rk: DailyPicks.Ranked, onTyped: ((DailyPicks.Pick, Double) -> Unit)?, onAdd: (DailyPicks.Pick, Double) -> Unit) {
    val p = rk.pick
    var open by remember(p.key) { mutableStateOf(false) }
    var typing by remember(p.key) { mutableStateOf(false) }
    var typed by remember(p.key) { mutableStateOf("") }
    Card {
        Column(modifier = Modifier.padding(12.dp)) {
            Row {
                Text("${p.kickoff}, ${p.league}", modifier = Modifier.weight(1f), color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                rank?.let { Text("#$it", color = Soft, fontSize = 13.sp) }
            }
            Text("${TeamNames.display(p.home)} – ${TeamNames.display(p.away)}", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.label, modifier = Modifier.weight(1f), color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(p.odd?.let { TipEngine.odd(it) } ?: "?", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            Row(modifier = Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Esély ${TipEngine.pct(p.prob)}", color = Ink, fontSize = 14.sp)
                Text(p.value?.let { "Érték ${TipEngine.signed(it)}" } ?: "Valós szorzó ${TipEngine.odd(p.fair)}", color = if ((p.value ?: 0.0) > 0) Green else Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                rk.stake?.takeIf { it.stake > 0 }?.let { Text("Tét ${FibSeries.money(it.stake.toDouble())}", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
            Row(modifier = Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Chip(p.source.label, Box1)
                if (rk.boost > 1.0) Chip("Erős piacod ★", Color(0xFFFFF1CC))
                if (rk.labOk) Chip("Labor ✓", GoodBox)
            }
            if (p.why.isNotEmpty()) Text(p.why, modifier = Modifier.padding(top = 4.dp), color = Soft, fontSize = 14.sp, lineHeight = 19.sp)
            if (p.odd == null) {
                Text(
                    "${TipEngine.odd(p.fair)} felett éri meg. Mennyi most a Tippmixen?", modifier = Modifier.fillMaxWidth().padding(top = 8.dp).background(WarnBox).padding(10.dp),
                    color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold
                )
            }
            if (open) {
                if (p.pros.isNotEmpty()) Text("Miért ajánlja", modifier = Modifier.padding(top = 10.dp), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                p.pros.forEach { (a, b) -> Why(a, b, Green) }
                if (p.cons.isNotEmpty()) Text("Mi szól ellene", modifier = Modifier.padding(top = 8.dp), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                p.cons.forEach { (a, b) -> Why(a, b, Red) }
                rk.stake?.takeIf { it.kelly > 0 }?.let { s ->
                    Text("Tétszámítás", modifier = Modifier.padding(top = 8.dp), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Why("A matematikailag ideális tét", TipEngine.one(s.kelly * 100) + "%", Ink)
                    Why("A bizonytalanság miatt", "×" + TipEngine.one(s.uncertainty), Ink)
                    if (s.overlap < 1.0) Why("Már van tipped erre a meccsre", "×" + TipEngine.one(s.overlap), Ink)
                    Why("A keret ennyi része", TipEngine.one(s.share * 100) + "%", Ink)
                }
            }
            if (typing && onTyped != null) {
                Column(modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).background(Box1).padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text("Tippmix szorzó most", color = Soft, fontSize = 13.sp)
                    Text(typed.ifEmpty { "–" }, color = Ink, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    val v = typed.replace(',', '.').toDoubleOrNull()
                    if (v != null && v >= 1.01) {
                        val value = p.prob * v - 1.0
                        Text(
                            if (value >= DailyPicks.MIN_VALUE) "Megéri: ${TipEngine.signed(value)} érték." else "Nem éri meg: ${TipEngine.signed(value)}.",
                            color = if (value >= DailyPicks.MIN_VALUE) Green else Red, fontSize = 15.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
                OddPad { k ->
                    typed = when {
                        k == "⌫" -> typed.dropLast(1)
                        k == "," -> if (typed.contains(',')) typed else typed.ifEmpty { "1" } + ","
                        typed.contains(',') && typed.substringAfter(',').length >= 2 -> typed
                        typed.length >= 5 -> typed
                        else -> typed + k
                    }
                }
            }
            Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val odd = p.odd
                if (odd != null) Button("Szelvényre", Night, Color.White, Modifier.weight(1f)) { onAdd(p, odd) }
                else if (onTyped != null) {
                    if (!typing) Button("Beírom a szorzót", Night, Color.White, Modifier.weight(1f)) { typing = true }
                    else Button("Mentés", Night, Color.White, Modifier.weight(1f)) {
                        typed.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.01..500.0 }?.let { onTyped(p, it) }
                    }
                }
                Button(if (open) "Bezár" else "Miért?", Line, Ink, Modifier.weight(1f)) { open = !open }
            }
        }
    }
}

@Composable
private fun Why(a: String, b: String, c: Color) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(a, modifier = Modifier.weight(1f), color = Ink, fontSize = 14.sp, lineHeight = 18.sp)
        if (b.isNotEmpty()) Text(b, modifier = Modifier.padding(start = 8.dp), color = c, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun Chip(t: String, bg: Color) {
    Text(t, modifier = Modifier.background(bg).padding(horizontal = 8.dp, vertical = 2.dp), color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun Button(t: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Text(
        t, modifier = modifier.clip(Skewed(6.dp)).background(bg).clickable(onClick = onClick).padding(vertical = 10.dp),
        color = fg, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
    )
}

@Composable
private fun ComboCard(title: String, sub: String, c: DailyPicks.Combo, onAdd: ((DailyPicks.Combo) -> Unit)?) {
    Card {
        Head(title, sub)
        c.legs.forEach { rk -> Pair2("${TeamNames.display(rk.pick.home)} – ${TeamNames.display(rk.pick.away)}", TipEngine.odd(rk.pick.odd!!), sub = rk.pick.label) }
        Row {
            Big(TipEngine.odd(c.odd), "Eredő szorzó", modifier = Modifier.weight(1f))
            Big(TipEngine.pct(c.prob), "Esély", modifier = Modifier.weight(1f))
            Big(TipEngine.signed(c.value), "Érték", if (c.value > 0) Green else Red, Modifier.weight(1f))
        }
        if (c.value > 0) Verdict("Ez a kötés megéri.", GoodBox)
        else Verdict("Kötésben az előny elfogy: a tippek egyenként jobbak.", WarnBox)
        if (onAdd != null && c.value > 0) Box(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { Button("Kötés a szelvényre", Night, Color.White, Modifier.fillMaxWidth()) { onAdd(c) } }
    }
}

@Composable
private fun ComboList(r: TipEngine.Result, onAdd: (DailyPicks.Combo) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val top = r.top
        val best = r.combo
        if (top == null) item { Card { Verdict("A kötéshez legalább két, különböző meccsre szóló, szorzós tipp kell.", Box1) } }
        top?.let { t -> item { ComboCard("A motor kombója", "A mai legjobb tippekből, különböző meccsekről", t, onAdd) } }
        if (best != null && (top == null || best.legs.map { it.pick.key } != top.legs.map { it.pick.key })) item {
            ComboCard("Ha mégis kötést szeretnél", "A még értékes összeállítás", best, onAdd)
        }
        item { Text("A fogadáskészítőket a motor egy meccsen belül árazza: azt a Tippek fülön találod.", color = Soft, fontSize = 14.sp) }
    }
}

@Composable
private fun LabRow(s: ModelLab.Score) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(s.name, color = Ink, fontSize = 15.sp)
            Text("${s.n} lezárt", color = Soft, fontSize = 13.sp)
        }
        Text(three(s.model), modifier = Modifier.width(52.dp), color = Ink, fontSize = 14.sp, textAlign = TextAlign.End)
        Text(three(s.market), modifier = Modifier.width(52.dp), color = Soft, fontSize = 14.sp, textAlign = TextAlign.End)
        Text(
            if (!s.enough) "kevés" else if (s.beats) "veri ✓" else "óvatos", modifier = Modifier.width(70.dp),
            color = if (!s.enough) Soft else if (s.beats) Green else Red, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End
        )
    }
}

@Composable
private fun LabHeader() {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text("Hiba: a kisebb a jobb", modifier = Modifier.weight(1f), color = Soft, fontSize = 13.sp)
        Text("Motor", modifier = Modifier.width(52.dp), color = Soft, fontSize = 13.sp, textAlign = TextAlign.End)
        Text("Piac", modifier = Modifier.width(52.dp), color = Soft, fontSize = 13.sp, textAlign = TextAlign.End)
        Box(modifier = Modifier.width(70.dp))
    }
}

@Composable
private fun LabList(r: TipEngine.Result) {
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card {
                Head("Piaconként", "A lezárt meccseken: a motor vagy a piac esélye volt pontosabb")
                LabHeader()
                if (r.groups.isEmpty()) Verdict("Még nincs lezárt jóslat. A keresések után a lezárt meccsekből gyűlik.", Box1)
                r.groups.forEach { LabRow(it) }
                Verdict("Ahol a motor nem veri a piacot, ott a piac esélyével számol, és onnan nem ad tippet. Legalább ${ModelLab.MIN_SAMPLE} lezárt meccs kell a döntéshez.", Box1)
            }
        }
        if (r.leagues.isNotEmpty()) item {
            Card {
                Head("Bajnokságonként", "Gólszám 2,5 piac")
                LabHeader()
                r.leagues.take(12).forEach { LabRow(it) }
            }
        }
        if (r.calibration.isNotEmpty()) item {
            Card {
                Head("Kalibráció", "Amikor X%-ot mond, tényleg X%-ban jön be?")
                r.calibration.forEach { b ->
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)) {
                        Row {
                            Text("${b.from}–${b.to}%", modifier = Modifier.weight(1f), color = Ink, fontSize = 14.sp)
                            Text("mondott ${TipEngine.pct(b.said)}, bejött ${TipEngine.pct(b.came)} (${b.n})", color = Soft, fontSize = 14.sp)
                        }
                        Box(modifier = Modifier.fillMaxWidth().padding(top = 3.dp).height(8.dp).background(Box1)) {
                            Box(modifier = Modifier.fillMaxWidth(b.came.toFloat().coerceIn(0f, 1f)).height(8.dp).background(if (kotlin.math.abs(b.said - b.came) <= 0.05) Green else Gold))
                        }
                    }
                }
                val drift = ModelLab.drift(r.calibration)
                Verdict(
                    if (drift <= 0.04) "Az esélyek reálisak: átlagosan ${Math.round(drift * 100)} százalékpont az eltérés."
                    else "Átlagosan ${Math.round(drift * 100)} százalékpont az eltérés: a motor ott óvatosabb, ahol a piac pontosabb.",
                    if (drift <= 0.04) GoodBox else WarnBox
                )
            }
        }
    }
}

@Composable
private fun RoiRow(l: PlayerEdge.Line) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(l.name, color = Ink, fontSize = 15.sp)
            Text("${l.n} tipp", color = Soft, fontSize = 13.sp)
        }
        val c = if (l.roi >= 0) Green else Red
        Row(modifier = Modifier.width(120.dp).height(10.dp).background(Box1)) {
            Box(modifier = Modifier.weight(1f).height(10.dp), contentAlignment = Alignment.CenterEnd) {
                if (l.roi < 0) Box(modifier = Modifier.fillMaxWidth((-l.roi / 0.3).toFloat().coerceIn(0.02f, 1f)).height(10.dp).background(c))
            }
            Box(modifier = Modifier.weight(1f).height(10.dp)) {
                if (l.roi >= 0) Box(modifier = Modifier.fillMaxWidth((l.roi / 0.3).toFloat().coerceIn(0.02f, 1f)).height(10.dp).background(c))
            }
        }
        Text(TipEngine.signed(l.roi), modifier = Modifier.width(56.dp), color = c, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End)
    }
}

@Composable
private fun EdgeList(r: TipEngine.Result) {
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card {
                Head("Hozam piaconként", "A lezárt tippjeidből, egyes tippként számolva")
                if (r.edge.isEmpty()) Verdict("Még nincs lezárt tipped.", Box1)
                r.edge.forEach { RoiRow(it) }
                val strong = r.edge.filter { it.strong }.map { it.name }
                val weak = r.edge.filter { it.weak }.map { it.name }
                if (strong.isNotEmpty() || weak.isNotEmpty()) Verdict(
                    (if (strong.isNotEmpty()) "Itt vagy nyerő: ${strong.joinToString(", ")}. A motor ezekből előbb ajánl. " else "") +
                        (if (weak.isNotEmpty()) "Itt veszítesz: ${weak.joinToString(", ")}. Innen hátrébb sorolja a tippeket." else ""),
                    if (strong.isNotEmpty()) GoodBox else WarnBox
                )
                Text("Legalább 15 lezárt tipp kell, hogy egy piac erősnek vagy gyengének számítson.", modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), color = Soft, fontSize = 13.sp)
            }
        }
        if (r.bands.isNotEmpty()) item {
            Card {
                Head("Szorzósávonként", "")
                r.bands.forEach { RoiRow(it) }
                Box(modifier = Modifier.height(6.dp))
            }
        }
        item {
            Card {
                Head("Okos tétméret", if (r.bankroll > 0) "Keret most: ${FibSeries.money(r.bankroll)}" else "Nincs beállítva keret")
                Verdict(
                    "A tét a motor esélyéből és a szorzóból jön (Kelly), aztán csökken a bizonytalansággal, és ha ugyanarra a meccsre már van tipped. Legfeljebb a keret ${Math.round(com.example.tippscores.domain.SmartStake.MAX_SHARE * 100)}%-a. A részleteket minden tippnél a Miért? alatt látod.",
                    Box1
                )
            }
        }
    }
}

private fun three(v: Double): String = String.format(java.util.Locale.US, "%.3f", v).replace('.', ',')

/** Belépő a tippmotorhoz (az Érték-tippek fül tetején). */
@Composable
fun TipEngineEntry(matches: List<Match>) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Night).clickable { TipEngineRequest.open(matches) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("🧠 Mai tippek", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Text("A tippmotor ajánlata: érték, darabszám, fogadáskészítő, tét", color = Color(0xFFB4C7BC), fontSize = 14.sp)
        }
        Text("Megnyit", modifier = Modifier.clip(Skewed(6.dp)).background(Gold).padding(horizontal = 14.dp, vertical = 9.dp), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
    }
}
