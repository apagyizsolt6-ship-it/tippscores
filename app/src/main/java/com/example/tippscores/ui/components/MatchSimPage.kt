package com.example.tippscores.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SimSettings
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchDetails
import com.example.tippscores.data.repository.ListOddsService
import com.example.tippscores.data.repository.ValueScanService
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.LiveModel
import com.example.tippscores.domain.MatchSim
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import java.util.Locale

private val SIM_GREEN = Color(0xFF16A34A)
private val SIM_ORANGE = Color(0xFFF97316)
private val SIM_AMBER = Color(0xFFEAB308)
private val SIM_HOME = Color(0xFF7C3AED)
private val SIM_AWAY = Color(0xFF2563EB)
private val SIM_HOT = Color(0xFFF43F5E)

private fun pct(v: Double): String = String.format(Locale.US, "%.1f", v * 100).replace('.', ',') + "%"
private fun oddText(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')
private fun thousands(n: Int): String = String.format(Locale.US, "%,d", n).replace(',', ' ')

/** A szimuláció bemenete és a megbízhatósága, vagy null, ha nincs elég adat. */
private class SimSetup(val input: MatchSim.Input, val confidence: Int)

private fun setup(context: android.content.Context, match: Match, details: MatchDetails?, live: Boolean): SimSetup? {
    val rated = ValueScanService.ratings(context, match)
    val odds = ListOddsService.get(match.id)
    val totals = ListOddsService.book(match.id)?.totals?.get("2.5")
    val fromOdds = odds?.let { MatchSim.fromOdds(it.home, it.draw, it.away, totals?.getOrNull(0), totals?.getOrNull(1)) }
    val sample = rated?.sample ?: 0
    val (h, a, source) = when {
        rated != null && sample >= 5 -> Triple(rated.home, rated.away, MatchSim.Source.RATINGS)
        rated != null && sample >= 2 && fromOdds != null -> Triple((rated.home + fromOdds.first) / 2, (rated.away + fromOdds.second) / 2, MatchSim.Source.MIXED)
        rated != null && sample >= 2 -> Triple(rated.home, rated.away, MatchSim.Source.MIXED)
        fromOdds != null -> Triple(fromOdds.first, fromOdds.second, MatchSim.Source.ODDS)
        else -> return null
    }
    var minute = 0
    var hg = 0
    var ag = 0
    var hr = 0
    var ar = 0
    var pressure = 0f
    if (live) {
        val st = match.status.uppercase(Locale.ROOT)
        minute = (LiveModel.parseMinute(match.status) ?: if (st.contains("HT") || st.contains("FÉL")) 45 else 1).coerceIn(1, MatchSim.FULL)
        hg = match.homeScore ?: 0
        ag = match.awayScore ?: 0
        details?.events?.forEach { e ->
            val m = toMark(e, match.homeTeam, match.awayTeam) ?: return@forEach
            if (m.mark == Mark.RED) { if (m.home) hr++ else ar++ }
        }
        pressure = com.example.tippscores.domain.LivePressure.level(match.id)
    }
    val conf = when (source) { MatchSim.Source.RATINGS -> 2; MatchSim.Source.MIXED -> 1; MatchSim.Source.ODDS -> 0 }
    return SimSetup(MatchSim.Input(h.coerceIn(0.1, 5.0), a.coerceIn(0.1, 5.0), source, minute, hg, ag, hr, ar, pressure), conf)
}

/** A szimuláció bemenete egy meccshez (élőben az aktuális állásból), vagy null, ha nincs elég adat. */
internal fun simInputFor(context: android.content.Context, match: Match, details: MatchDetails? = null): MatchSim.Input? =
    runCatching {
        val finished = com.example.tippscores.data.local.TipStore.isFinishedStatus(match.status)
        setup(context, match, details, match.isLive && !finished)?.input
    }.getOrNull()

/** A meccsoldal „Szimuláció” füle: a modell sokszor lejátssza a meccset, és ebből mutatja az esélyeket. */
@Composable
fun MatchSimPage(match: Match, details: MatchDetails?, finished: Boolean) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    LaunchedEffect(Unit) { SimSettings.load(context) }
    val live = match.isLive && !finished
    var round by remember { mutableIntStateOf(0) }
    var done by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<MatchSim.Result?>(null) }
    var simSetup by remember { mutableStateOf<SimSetup?>(null) }
    var noData by remember { mutableStateOf(false) }
    val chosen = SimSettings.runs
    val runs = if (live) minOf(chosen, MatchSim.LIVE_MAX) else chosen
    val liveKey = if (live) "${match.status}|${match.homeScore}|${match.awayScore}|${details?.events?.size}" else ""

    LaunchedEffect(match.id, runs, round, liveKey) {
        val s = withContext(Dispatchers.Default) { runCatching { setup(context, match, details, live) }.getOrNull() }
        simSetup = s
        if (s == null) { noData = true; return@LaunchedEffect }
        noData = false
        running = true
        done = 0
        val r = withContext(Dispatchers.Default) {
            MatchSim.run(s.input, runs, progress = { done = it })
        }
        if (r != null) result = r
        running = false
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (finished) {
            SimCard { SimNote("A meccs véget ért, a szimuláció a lefújás előtt használható.") }
            return@Column
        }
        if (noData) {
            SimCard { SimNote("Ehhez a meccshez nincs elég adat a szimulációhoz (se csapatadat, se szorzó).") }
            return@Column
        }
        val s = simSetup
        val r = result

        // Fejléc: lejátszások száma, megbízhatóság, folyamat
        SimCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("🎲 Szimuláció", color = colors.primaryText, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        if (live) "Élő: a ${s?.input?.minute ?: 0}. percből, ${s?.input?.homeGoals ?: 0}–${s?.input?.awayGoals ?: 0} állásból" else "A meccs lejátszva a modell szerint",
                        color = colors.secondaryText, fontSize = 11.sp
                    )
                }
                if (s != null) ConfidenceBadge(s.confidence)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MatchSim.RUN_OPTIONS.forEach { n ->
                    val on = n == chosen
                    Box(
                        modifier = Modifier.weight(1f).height(30.dp)
                            .background(if (on) ThemeSettings.accent else colors.chipBackground, RoundedCornerShape(15.dp))
                            .clickable(enabled = !running) { SimSettings.setRuns(context, n) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (n >= 1000) "${n / 1000} e" else "$n", color = if (on) Color.White else colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(thousands(if (running) done else (r?.runs ?: runs)), color = colors.primaryText, fontSize = 26.sp, fontWeight = FontWeight.Black)
                Text(if (running) " / ${thousands(runs)} lejátszás" else " lejátszott meccs", color = colors.secondaryText, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                Spacer(Modifier.weight(1f))
                if (!running) {
                    Text(
                        "↻ Újra", color = ThemeSettings.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { round++ }.padding(6.dp)
                    )
                }
            }
            SimBar(if (running) done.toFloat() / runs.coerceAtLeast(1) else 1f, ThemeSettings.accent)
            if (live && chosen > MatchSim.LIVE_MAX) {
                Spacer(Modifier.height(6.dp))
                SimNote("Élőben percenként újraszámol, ezért legfeljebb ${thousands(MatchSim.LIVE_MAX)} lejátszással (kíméli az akkut).")
            }
            if (s != null && s.input.homeReds + s.input.awayReds > 0) {
                SimNote("🟥 Piros lap beszámítva: ${s.input.homeReds} – ${s.input.awayReds}")
            }
        }

        if (r == null || s == null) return@Column

        ScoreHeatCard(r, match)
        MarketsCard(r, match, live)
        TimelineCard(r, match, s.input)
        ReplayCard(s.input, match)
        SimNote("Tájékoztató becslés a csapatadatokból és a szorzókból. A több lejátszás stabilabb számot ad, de okosabbá nem teszi a modellt.")
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SimCard(content: @Composable () -> Unit) {
    val colors = LocalAppColors.current
    Column(
        modifier = Modifier.fillMaxWidth()
            .background(colors.cardBackground, RoundedCornerShape(18.dp))
            .border(0.8.dp, colors.divider.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) { content() }
}

@Composable
private fun SimTitle(text: String, sub: String? = null) {
    val colors = LocalAppColors.current
    Text(text, color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
    if (sub != null) Text(sub, color = colors.secondaryText, fontSize = 11.sp)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SimNote(text: String) {
    Text(text, color = LocalAppColors.current.secondaryText, fontSize = 11.sp, lineHeight = 15.sp)
}

@Composable
private fun SimBar(fraction: Float, color: Color, height: Int = 8) {
    Box(Modifier.fillMaxWidth().height(height.dp).background(LocalAppColors.current.chipBackground, RoundedCornerShape(height.dp))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(color, RoundedCornerShape(height.dp)))
    }
}

@Composable
private fun ConfidenceBadge(level: Int) {
    val (c, t) = when (level) {
        2 -> SIM_GREEN to "Magas"
        1 -> SIM_AMBER to "Közepes"
        else -> SIM_ORANGE to "Alacsony"
    }
    Row(
        modifier = Modifier.background(c.copy(alpha = 0.14f), RoundedCornerShape(12.dp)).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).background(c, CircleShape))
        Text(" $t", color = c, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ScoreHeatCard(r: MatchSim.Result, match: Match) {
    val colors = LocalAppColors.current
    SimCard {
        SimTitle("Végeredmények", "${TeamNames.display(match.homeTeam)} gólja ↓ · ${TeamNames.display(match.awayTeam)} gólja →")
        val max = r.grid.maxOf { row -> row.max() }.coerceAtLeast(0.0001)
        val show = 4
        for (h in 0..show) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                for (a in 0..show) {
                    val v = if (h == show || a == show) {
                        // az utolsó sor/oszlop a „4+” gyűjtő
                        var sum = 0.0
                        for (hh in (if (h == show) show..MatchSim.CAP else h..h)) for (aa in (if (a == show) show..MatchSim.CAP else a..a)) sum += r.grid[hh][aa]
                        sum
                    } else r.grid[h][a]
                    val k = (v / max).toFloat().coerceIn(0f, 1f)
                    val bg = SIM_HOME.copy(alpha = 0.08f + 0.82f * k)
                    Column(
                        modifier = Modifier.weight(1f).height(44.dp).background(bg, RoundedCornerShape(8.dp)),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                    ) {
                        val tc = if (k > 0.45f) Color.White else colors.primaryText
                        Text("${if (h == show) "4+" else "$h"}–${if (a == show) "4+" else "$a"}", color = tc, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        Text(pct(v), color = tc.copy(alpha = 0.85f), fontSize = 9.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Legvalószínűbb végeredmények", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        val top = r.top(4)
        val best = top.firstOrNull()?.third ?: 1.0
        top.forEach { (h, a, p) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text("$h–$a", color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(44.dp))
                Box(Modifier.weight(1f)) { SimBar((p / best).toFloat(), SIM_HOME, 10) }
                Text(pct(p), color = colors.secondaryText, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
            }
        }
    }
}

private class SimMarket(val label: String, val prob: Double, val odd: Double?, val market: String, val outcome: String, val allOdds: String? = null)

@Composable
private fun MarketsCard(r: MatchSim.Result, match: Match, live: Boolean) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val o = ListOddsService.get(match.id)
    val book = ListOddsService.book(match.id)
    val m1x2 = "Mérkőzés kimenetele (1X2)"
    val all1x2 = o?.let { String.format(Locale.US, "Hazai=%.2f;Döntetlen=%.2f;Vendég=%.2f", it.home, it.draw, it.away) }
    val list = listOf(
        SimMarket("Hazai (1)", r.homeWin, o?.home, m1x2, "Hazai", all1x2),
        SimMarket("Döntetlen (X)", r.draw, o?.draw, m1x2, "Döntetlen", all1x2),
        SimMarket("Vendég (2)", r.awayWin, o?.away, m1x2, "Vendég", all1x2),
        SimMarket("1,5 gól felett", r.over[1], book?.totals?.get("1.5")?.getOrNull(0), BetMarkets.LINE_PREFIX + "1,5", "Több mint 1,5"),
        SimMarket("2,5 gól felett", r.over[2], book?.totals?.get("2.5")?.getOrNull(0), "Gólok száma (2,5)", "Több mint 2,5"),
        SimMarket("3,5 gól felett", r.over[3], book?.totals?.get("3.5")?.getOrNull(0), BetMarkets.LINE_PREFIX + "3,5", "Több mint 3,5"),
        SimMarket("Mindkét csapat lő", r.btts, book?.btts?.getOrNull(0), "Mindkét csapat szerez gólt", "Igen")
    )
    SimCard {
        SimTitle("Piacok és érték", if (live) "Élő esélyek (a szorzók a meccs előttiek, ezért értéket élőben nem jelölünk)" else "A szimuláció esélye és amit a szorzó mutat (fekete vonal)")
        list.forEach { mk ->
            val implied = mk.odd?.takeIf { it > 1.0 }?.let { 1.0 / it }
            val value = !live && implied != null && mk.prob - implied >= 0.03
            Column(Modifier.padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(mk.label, color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (value) {
                        Text(
                            "💎 érték +${String.format(Locale.US, "%.0f", (mk.prob - implied!!) * 100)}%",
                            color = SIM_GREEN, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.background(SIM_GREEN.copy(alpha = 0.12f), RoundedCornerShape(10.dp)).padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(pct(mk.prob), color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    if (mk.odd != null) Text("  @${oddText(mk.odd)}", color = colors.secondaryText, fontSize = 12.sp)
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        SimBar(mk.prob.toFloat(), if (value) SIM_GREEN else SIM_HOME)
                        if (implied != null) {
                            Row(Modifier.fillMaxWidth()) {
                                if (implied > 0.005) Spacer(Modifier.weight(implied.toFloat().coerceIn(0.005f, 0.995f)))
                                Box(Modifier.width(2.dp).height(12.dp).background(colors.primaryText))
                                Spacer(Modifier.weight((1f - implied.toFloat()).coerceIn(0.005f, 0.995f)))
                            }
                        }
                    }
                    if (!live && mk.odd != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "+", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
                            modifier = Modifier.size(26.dp).background(ThemeSettings.accent, CircleShape).clickable {
                                val ok = SlipStore(context).addToDraft(
                                    SlipLeg(
                                        matchId = match.id, homeTeam = match.homeTeam, awayTeam = match.awayTeam, leagueName = match.leagueName,
                                        market = mk.market, outcome = mk.outcome, odd = mk.odd, modelProb = mk.prob,
                                        marketProb = (1.0 / mk.odd).coerceIn(0.001, 0.999),
                                        allOdds = mk.allOdds ?: (mk.outcome + "=" + String.format(Locale.US, "%.2f", mk.odd))
                                    )
                                )
                                Toast.makeText(context, if (ok) "Szelvényre téve: ${mk.label} @${oddText(mk.odd)}" else "Ez már a szelvényen van", Toast.LENGTH_SHORT).show()
                            }.padding(top = 1.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineCard(r: MatchSim.Result, match: Match, input: MatchSim.Input) {
    val colors = LocalAppColors.current
    SimCard {
        SimTitle(if (input.live) "A hátralévő idő" else "Mikor jönnek a gólok?", "Gól esélye 15 perces szakaszonként")
        val max = r.segments.max().coerceAtLeast(0.01)
        val labels = listOf("0–15", "15–30", "30–45", "45–60", "60–75", "75–90")
        val hottest = r.segments.indices.maxByOrNull { r.segments[it] } ?: 5
        Row(Modifier.fillMaxWidth().height(130.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            r.segments.forEachIndexed { i, v ->
                val past = input.live && (i + 1) * 15 <= input.minute
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (past) "–" else "${(v * 100).toInt()}%", color = colors.secondaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(3.dp))
                    Box(
                        Modifier.fillMaxWidth().height((8 + 82 * (v / max)).toInt().dp)
                            .background(if (past) colors.chipBackground else if (i == hottest) SIM_HOT else SIM_HOME, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(labels[i], color = colors.tertiaryText, fontSize = 9.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(if (input.live) "Ki szerzi a következő gólt?" else "Ki szerzi az első gólt?", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        listOf(
            Triple(TeamNames.display(match.homeTeam), r.nextHome, SIM_HOME),
            Triple(TeamNames.display(match.awayTeam), r.nextAway, SIM_AWAY),
            Triple(if (input.live) "Nem lesz több gól" else "Nem lesz gól", 1.0 - r.moreGoal, colors.tertiaryText)
        ).forEach { (name, p, c) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text(name, color = colors.primaryText, fontSize = 12.sp, maxLines = 1, modifier = Modifier.width(110.dp))
                Box(Modifier.weight(1f)) { SimBar(p.toFloat(), c) }
                Text(pct(p), color = colors.secondaryText, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
            }
        }
        r.nextMinute?.let { m ->
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().background(SIM_HOME.copy(alpha = 0.10f), RoundedCornerShape(12.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (input.live) "Következő gól várható ideje" else "Első gól várható ideje", color = colors.secondaryText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text("kb. a ${m.toInt()}. percben", color = SIM_HOME, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun ReplayCard(input: MatchSim.Input, match: Match) {
    val colors = LocalAppColors.current
    var seed by remember { mutableLongStateOf(System.nanoTime()) }
    val replay = remember(seed, input.minute, input.homeGoals, input.awayGoals) { MatchSim.sample(input, seed) }
    var shown by remember(replay) { mutableIntStateOf(0) }
    LaunchedEffect(replay) {
        shown = 0
        while (shown < replay.events.size) { delay(550); shown++ }
    }
    val visible = replay.events.take(shown)
    val hg = input.homeGoals + visible.count { it.kind == MatchSim.Kind.GOAL && it.home }
    val ag = input.awayGoals + visible.count { it.kind == MatchSim.Kind.GOAL && !it.home }
    val dark = Color(0xFF1E1B4B)
    Column(
        Modifier.fillMaxWidth().background(dark, RoundedCornerShape(18.dp)).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Egy lehetséges meccs", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
        Text("a lejátszások egyike, gyorsítva", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(TeamNames.display(match.homeTeam), color = Color.White, fontSize = 12.sp, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text("  $hg – $ag  ", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
            Text(TeamNames.display(match.awayTeam), color = Color.White, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
        }
        val minuteNow = if (shown >= replay.events.size) MatchSim.FULL else visible.lastOrNull()?.minute ?: input.minute
        Text(if (shown >= replay.events.size) "Lefújás" else "$minuteNow'", color = SIM_HOT, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(3.dp))) {
            Box(Modifier.fillMaxWidth(minuteNow / MatchSim.FULL.toFloat()).fillMaxHeight().background(SIM_HOT, RoundedCornerShape(3.dp)))
        }
        Spacer(Modifier.height(10.dp))
        if (replay.events.isEmpty()) {
            Text("Gól és lap nélküli meccs ebben a lejátszásban.", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        }
        visible.forEach { e ->
            val icon = when (e.kind) { MatchSim.Kind.GOAL -> "⚽"; MatchSim.Kind.YELLOW -> "🟨"; MatchSim.Kind.RED -> "🟥" }
            val team = TeamNames.display(if (e.home) match.homeTeam else match.awayTeam)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${e.minute}'", color = SIM_HOT, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp))
                Text("$icon  $team", color = Color.White, fontSize = 12.sp, fontWeight = if (e.kind == MatchSim.Kind.GOAL) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "↻ Másik lehetséges meccs", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.background(ThemeSettings.accent, RoundedCornerShape(16.dp)).clickable { seed = System.nanoTime() }.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

/** Kis 🎲 jelvény a meccslistára: a szimuláció szerinti legvalószínűbb kimenetel és esélye. */
internal object SimBadge {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val lock = kotlinx.coroutines.sync.Mutex()
    private const val RUNS = 3_000

    private fun key(m: Match) = if (m.isLive) "${m.id}|${m.status}|${m.homeScore}|${m.awayScore}" else m.id

    fun peek(m: Match): String? = cache[key(m)]

    suspend fun compute(context: android.content.Context, m: Match): String? {
        val k = key(m)
        cache[k]?.let { return it }
        return lock.withLock {
            cache[k] ?: run {
                val input = simInputFor(context, m) ?: return@run null
                val r = MatchSim.run(input, RUNS) ?: return@run null
                val best = listOf("1" to r.homeWin, "X" to r.draw, "2" to r.awayWin).maxBy { it.second }
                val text = "🎲 ${best.first} · ${(best.second * 100).toInt()}%"
                if (cache.size > 600) cache.clear()
                cache[k] = text
                text
            }
        }
    }
}

@Composable
internal fun rememberSimBadge(m: Match): String? {
    val context = LocalContext.current
    var text by remember(m.id) { mutableStateOf(SimBadge.peek(m)) }
    LaunchedEffect(m.id, m.status, m.homeScore, m.awayScore) {
        text = withContext(Dispatchers.Default) { runCatching { SimBadge.compute(context, m) }.getOrNull() }
    }
    return text
}
