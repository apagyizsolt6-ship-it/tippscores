package com.example.tippscores.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.domain.MarketCatalog
import com.example.tippscores.domain.MarketEntry
import com.example.tippscores.domain.MarketInput
import com.example.tippscores.domain.MoreMarkets
import com.example.tippscores.domain.ReadLeg
import com.example.tippscores.domain.ReadTip

/** Tipp megadása kézzel: előbb a piac, kereséssel, aztán a kimenetele. Egy tipp több részből is állhat. */
@Composable
internal fun TipPicker(home: String, away: String, tip: ReadTip?, picture: Bitmap?, read: ReadLeg, tone: PageTone, onClose: () -> Unit, onParts: (List<String>) -> Unit) {
    var query by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<MarketEntry?>(null) }
    val raw = tip?.raw.orEmpty()
    val entry = chosen
    Panel(entry?.name ?: "Mi volt a tipp?", tone, onClose) {
        if (picture != null) LegPicture(picture, read)
        if (raw.isNotBlank()) Text("A szelvényen: $raw", modifier = Modifier.padding(top = 6.dp, bottom = 8.dp), color = tone.soft, fontSize = 14.sp, lineHeight = 19.sp)
        if (entry == null) {
            val list = remember(query) { MarketCatalog.find(query, raw) }
            OutlinedTextField(value = query, onValueChange = { query = it.take(40) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Keresés, például: szabály, hendi") })
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                list.forEach { e ->
                    Column(modifier = Modifier.fillMaxWidth().clickable { chosen = e }.padding(vertical = 10.dp)) {
                        Text(e.name, color = tone.ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                        if (e.note.isNotEmpty()) Text(e.note, color = tone.soft, fontSize = 14.sp, lineHeight = 18.sp)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(tone.line))
                }
                if (list.isEmpty()) Text("Nincs ilyen piac. Próbáld rövidebb szóval.", modifier = Modifier.padding(vertical = 14.dp), color = tone.soft, fontSize = 15.sp)
            }
            if (raw.count { it.isLetter() } >= 4) ScanButton("Így mentem, én zárom le", tone.line, tone.ink, Modifier.padding(top = 10.dp)) { onParts(listOf(MoreMarkets.hand(raw))) }
        } else {
            Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { Outcome(entry, home, away, tone, onParts) }
            ScanButton("Másik piac", tone.line, tone.ink, Modifier.padding(top = 12.dp)) { chosen = null }
        }
    }
}

@Composable
private fun Outcome(e: MarketEntry, home: String, away: String, tone: PageTone, onParts: (List<String>) -> Unit) {
    var half by remember(e) { mutableStateOf<Int?>(null) }
    var team by remember(e) { mutableStateOf<String?>(null) }
    var player by remember(e) { mutableStateOf("") }
    var problem by remember(e) { mutableStateOf<String?>(null) }
    fun named(s: String) = s.replace("Hazai", "\u0001").replace("Vendég", "\u0002").replace("\u0001", home).replace("\u0002", away)
    fun give(outcome: String, minutes: String = "") {
        val p = MarketCatalog.parts(e, outcome, team, half, player, minutes)
        if (p == null) problem = if (e.input is MarketInput.Player) "Írd be a játékos nevét." else "Ezt így nem tudom értelmezni, nézd meg a számokat." else onParts(p)
    }
    if (e.team) Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(null to "Egész meccs", "Hazai" to home, "Vendég" to away).forEach { (t, n) -> Choice(n, team == t, tone) { team = t } }
    }
    if (e.half) Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(null to "Rendes játékidő", 1 to "1. félidő", 2 to "2. félidő").forEach { (h, n) -> Choice(n, half == h, tone) { half = h } }
    }
    when (val i = e.input) {
        is MarketInput.Pick -> i.options.forEach { o -> ScanButton(named(o), tone.box, tone.ink, Modifier.padding(bottom = 6.dp)) { give(o) } }
        is MarketInput.Line -> {
            var v by remember(e) { mutableStateOf(i.start) }
            val step = if (i.quarter) 0.25 else 1.0
            Stepper("Vonal", MarketCatalog.number(v), tone, { if (v - step >= 0.5) v -= step }, { if (v + step < 100) v += step })
            OverUnder(MarketCatalog.number(v), tone) { give(it) }
        }
        is MarketInput.Handicap -> {
            var v by remember(e) { mutableStateOf(if (i.quarter) -0.5 else -1.0) }
            val step = if (i.quarter) 0.25 else 1.0
            fun move(d: Double) {
                val n = v + d
                // Egész hendikepnél a nulla maga az 1X2
                v = if (!i.quarter && n == 0.0) n + d else n
            }
            Stepper("$home előnye", MarketCatalog.signed(v), tone, { if (v > -20) move(-step) }, { if (v < 20) move(step) })
            Spacer(Modifier.height(8.dp))
            ScanButton("$home (${MarketCatalog.signed(v)})", tone.box, tone.ink, Modifier.padding(bottom = 6.dp)) { give("Hazai (${MarketCatalog.signed(v)})") }
            if (!i.quarter) ScanButton("Döntetlen ($home ${MarketCatalog.signed(v)})", tone.box, tone.ink, Modifier.padding(bottom = 6.dp)) { give("Döntetlen - (Hazai ${MarketCatalog.signed(v)})") }
            ScanButton("$away (${MarketCatalog.signed(-v)})", tone.box, tone.ink, Modifier.padding(bottom = 6.dp)) { give("Vendég (${MarketCatalog.signed(-v)})") }
        }
        is MarketInput.Range -> {
            var from by remember(e) { mutableStateOf(i.from) }
            var to by remember(e) { mutableStateOf(i.to) }
            Stepper("Legalább", "$from", tone, { if (from > 0) from-- }, { from++; if (to < from) to = from })
            Stepper("Legfeljebb", "$to", tone, { if (to > from) to-- }, { to++ })
            ScanButton(if (from == to) "Pontosan $from" else "$from és $to között", tone.pick, tone.onPick, Modifier.padding(top = 10.dp)) { give(if (from == to) "$from" else "$from-$to") }
            if (from > 0) ScanButton("$from vagy több", tone.box, tone.ink, Modifier.padding(top = 6.dp)) { give("$from+") }
        }
        is MarketInput.Score -> {
            var h by remember(e) { mutableStateOf(1) }
            var a by remember(e) { mutableStateOf(0) }
            Stepper(home, "$h", tone, { if (h > 0) h-- }, { if (h < 15) h++ })
            Stepper(away, "$a", tone, { if (a > 0) a-- }, { if (a < 15) a++ })
            ScanButton("Pontos eredmény $h:$a", tone.pick, tone.onPick, Modifier.padding(top = 10.dp)) { give("$h:$a") }
        }
        is MarketInput.Minutes -> {
            var from by remember(e) { mutableStateOf(1) }
            var to by remember(e) { mutableStateOf(15) }
            Stepper("Ettől a perctől", "$from", tone, { if (from > 1) from -= if (from > 5) 5 else from - 1 }, { if (from + 5 < to) from += 5 })
            Stepper("Eddig a percig", "$to", tone, { if (to - 5 > from) to -= 5 }, { if (to < 90) to = minOf(90, to + 5) })
            val span = "${from - 1}:00-${to - 1}:59"
            ScanButton("Lesz gól", tone.pick, tone.onPick, Modifier.padding(top = 10.dp)) { give("Igen", span) }
            ScanButton("Nem lesz gól", tone.box, tone.ink, Modifier.padding(top = 6.dp)) { give("Nem", span) }
        }
        is MarketInput.Player -> {
            var v by remember(e) { mutableStateOf(0.5) }
            OutlinedTextField(value = player, onValueChange = { player = it.take(40).replace("+", "").replace(":", ""); problem = null }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("A játékos neve") })
            if (i.line) {
                Stepper("Vonal", MarketCatalog.number(v), tone, { if (v > 0.5) v -= 1.0 }, { if (v < 20) v += 1.0 })
                OverUnder(MarketCatalog.number(v), tone) { give("${player.trim()}: $it") }
            } else ScanButton("Rendben", tone.pick, tone.onPick, Modifier.padding(top = 10.dp)) { give(player.trim()) }
        }
    }
    problem?.let { Text(it, modifier = Modifier.padding(top = 8.dp), color = tone.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun OverUnder(line: String, tone: PageTone, onPick: (String) -> Unit) {
    ScanButton("Több, mint $line", tone.pick, tone.onPick, Modifier.padding(top = 10.dp)) { onPick("Több, mint $line") }
    ScanButton("Kevesebb, mint $line", tone.box, tone.ink, Modifier.padding(top = 6.dp)) { onPick("Kevesebb, mint $line") }
}
