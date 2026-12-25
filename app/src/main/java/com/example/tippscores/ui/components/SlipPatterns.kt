package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.tippscores.data.local.KickoffClock
import com.example.tippscores.data.local.PatternBlock
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipPattern
import com.example.tippscores.data.local.SlipPatternStore
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.MatchSim
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

// =====================================================================
// Szelvény-építőkockák: mentett tippminták, amelyek a mai meccsekből
// maguktól összerakják a szelvényt.
// =====================================================================

private val P_COLORS = listOf(Color(0xFF7B2CBF), Color(0xFF2A9D8F), Color(0xFFF59E0B), Color(0xFF1A73E8), Color(0xFFE63946), Color(0xFF0E9F6E))

/** A kockákhoz választható piacok (piac, kimenetel). */
private val P_MARKETS: List<Pair<String, String>> = listOf(
    "Mérkőzés kimenetele (1X2)" to "Hazai",
    "Mérkőzés kimenetele (1X2)" to "Döntetlen",
    "Mérkőzés kimenetele (1X2)" to "Vendég",
    BetMarkets.DOUBLE_CHANCE to BetMarkets.DC_HOME,
    BetMarkets.DOUBLE_CHANCE to BetMarkets.DC_AWAY,
    BetMarkets.LINE_PREFIX + "1,5" to "Több mint 1,5",
    "Gólok száma (2,5)" to "Több mint 2,5",
    "Gólok száma (2,5)" to "Kevesebb mint 2,5",
    BetMarkets.LINE_PREFIX + "3,5" to "Több mint 3,5",
    BetMarkets.LINE_PREFIX + "3,5" to "Kevesebb mint 3,5",
    "Mindkét csapat szerez gólt" to "Igen",
    "Mindkét csapat szerez gólt" to "Nem",
    BetMarkets.BUILDER to ("Igen" + BetMarkets.PART_SEP + "Több mint 2,5")
)

private fun pOdd(v: Double) = String.format(Locale.US, "%.2f", v).replace('.', ',')
private fun pMoney(v: Double) = String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"

/** Egy tippből kocka: a liga, a piac és a szorzó/esély környéke. */
fun blockFrom(leg: SlipLeg): PatternBlock = PatternBlock(
    market = leg.market, outcome = leg.outcome,
    leagues = listOfNotNull(leg.leagueName.takeIf { it.isNotBlank() }),
    minOdd = ((leg.odd - 0.25).coerceAtLeast(1.05) * 20).toInt() / 20.0,
    maxOdd = ((leg.odd + 0.30) * 20).toInt() / 20.0,
    minProb = (((leg.blendedProb - 0.06).coerceIn(0.2, 0.9)) * 20).toInt() / 20.0
)

/** A kezdés időpontja és a kocka idősávja. */
private fun timeOk(b: PatternBlock, m: Match): Boolean {
    if (b.window == 0 && !b.weekendOnly) return true
    val at = KickoffClock.get(m.id) ?: return b.window == 0
    val cal = Calendar.getInstance().apply { timeInMillis = at }
    if (b.weekendOnly) {
        val d = cal.get(Calendar.DAY_OF_WEEK)
        if (d != Calendar.SATURDAY && d != Calendar.SUNDAY) return false
    }
    val h = cal.get(Calendar.HOUR_OF_DAY)
    return when (b.window) { 1 -> h < 12; 2 -> h in 12..17; 3 -> h >= 18; else -> true }
}

/** Egy kitöltött kocka: a talált meccs és tipp (vagy null, ha nincs illő meccs). */
class PatternFill(val block: PatternBlock, val match: Match?, val odd: Double, val prob: Double, val options: Int)

/** A minta kitöltése a mai meccsekből (háttérszálon hívandó). Kockánként a legjobb (esély × szorzó) illő meccs. */
fun fillPattern(context: Context, p: SlipPattern, matches: List<Match>, grids: HashMap<String, Array<DoubleArray>?> = HashMap()): List<PatternFill> {
    val pool = matches.filter { !it.isLive && it.homeScore == null && !TipStore.isFinishedStatus(it.status) }
    val used = HashSet<String>()
    return p.blocks.map { b ->
        val fits = pool.filter { m -> (b.leagues.isEmpty() || b.leagues.any { l -> m.leagueName.equals(l, true) }) && timeOk(b, m) }
            .mapNotNull { m ->
                val g = grids.getOrPut(m.id) { simInputFor(context, m)?.let { MatchSim.run(it, 3_000)?.grid } }
                candidates(m, g).firstOrNull { c -> c.market == b.market && c.outcome == b.outcome && c.odd in b.minOdd..b.maxOdd && c.prob >= b.minProb }?.let { m to it }
            }
        val best = fits.filter { it.first.id !in used }.maxByOrNull { it.second.prob * it.second.odd }
        if (best != null) used += best.first.id
        PatternFill(b, best?.first, best?.second?.odd ?: 0.0, best?.second?.prob ?: 0.0, fits.size)
    }
}

/** Hány szelvény készült a mintából és hány nyert. */
private fun patternStats(slips: List<com.example.tippscores.data.local.Slip>, p: SlipPattern): Pair<Int, Int> {
    val mine = slips.filter { it.name == p.slipName && it.status != SlipStatus.OPEN }
    return mine.size to mine.count { it.status == SlipStatus.WON }
}

/**
 * A minták ablaka. [fromDraft]: ha nem üres, felajánlja ennek mintaként mentését.
 * [onLoaded]: a minta szelvénye a készülő szelvényre került.
 */
@Composable
fun SlipPatternsDialog(
    matches: List<Match>,
    fromDraft: List<SlipLeg>,
    startSave: Boolean,
    onDismiss: () -> Unit,
    onLoaded: (String) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val look = turboLook()
    val store = remember { SlipPatternStore(context) }
    var ver by remember { mutableIntStateOf(0) }
    val patterns = remember(ver) { store.all() }
    // képernyő: null = mintatár; egyébként szerkesztés vagy eredmény
    var editing by remember {
        mutableStateOf(
            if (startSave && fromDraft.isNotEmpty()) SlipPattern("pat-${System.currentTimeMillis()}", "Mintám ${patterns.size + 1}", fromDraft.map { blockFrom(it) }) else null
        )
    }
    var running by remember { mutableStateOf<SlipPattern?>(null) }
    val stats by produceState(emptyMap<String, Pair<Int, Int>>(), ver) {
        value = withContext(Dispatchers.IO) { val s = SlipStore(context).slips(); store.all().associate { it.id to patternStats(s, it) } }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth(0.96f).clip(RoundedCornerShape(22.dp)).background(colors.screenBackground)) {
            Column(Modifier.fillMaxWidth().background(look.head).padding(16.dp)) {
                Text(
                    when { editing != null -> "🧱 Minta szerkesztése"; running != null -> "🧱 ${running?.name}"; else -> "🧱 Mintatár" },
                    color = look.onHead, fontSize = 19.sp, fontWeight = FontWeight.Black
                )
                Text(
                    when { editing != null -> "kockánként egy tipp szabálya"; running != null -> "a mai meccsekből összerakva"; else -> "mentett szelvény-receptjeid" },
                    color = look.headSoft, fontSize = 12.sp
                )
            }
            val e = editing
            val r = running
            if (e != null) {
                PatternEditor(e, matches, onCancel = { editing = null }, onSave = { p -> store.save(p); ver++; editing = null })
            } else if (r != null) {
                PatternResult(r, matches, onBack = { running = null }, onLoad = { legs ->
                    val s = SlipStore(context)
                    s.setDraft(legs)
                    s.setDraftName(r.slipName.take(40))
                    onLoaded(r.name)
                })
            } else {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (fromDraft.isNotEmpty()) {
                        PatButton("🧱 A mostani szelvény mentése mintának", ThemeSettings.accent) {
                            editing = SlipPattern("pat-${System.currentTimeMillis()}", "Mintám ${patterns.size + 1}", fromDraft.map { blockFrom(it) })
                        }
                    }
                    if (patterns.isEmpty()) {
                        Text("Még nincs mentett mintád. Rakj össze egy bevált szelvényt, és mentsd el mintának: utána minden nap megkeresi hozzá a mai meccseket.", color = colors.secondaryText, fontSize = 13.sp)
                    }
                    patterns.forEachIndexed { i, p ->
                        val (n, w) = stats[p.id] ?: (0 to 0)
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.cardBackground).clickable { running = p },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.width(8.dp).height(78.dp).background(P_COLORS[i % P_COLORS.size]))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text("🧱 ${p.name}", color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.Black)
                                Text(p.blocks.joinToString(" + ") { shortLabel(it.market, it.outcome) }, color = colors.secondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (n == 0) "még nem használtad" else "$n szelvény · $w nyert", color = colors.tertiaryText, fontSize = 11.sp)
                            }
                            Column(Modifier.padding(end = 12.dp), horizontalAlignment = Alignment.End) {
                                Text(if (n == 0) "–" else "${w * 100 / n}%", color = P_COLORS[i % P_COLORS.size], fontSize = 18.sp, fontWeight = FontWeight.Black)
                                Text("✎", color = colors.secondaryText, fontSize = 16.sp, modifier = Modifier.clickable { editing = p }.padding(4.dp))
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(12.dp)) { PatButton("Bezár", colors.chipBackground, colors.primaryText, onDismiss) }
            }
        }
    }
}

@Composable
private fun PatButton(text: String, bg: Color, ink: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp)).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Black) }
}

@Composable
private fun PChip(text: String, on: Boolean, color: Color = ThemeSettings.accent, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Text(
        text, modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) color else colors.chipBackground).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        color = if (on) Color.White else colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
    )
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.PatternEditor(start: SlipPattern, matches: List<Match>, onCancel: () -> Unit, onSave: (SlipPattern) -> Unit) {
    val colors = LocalAppColors.current
    var name by remember { mutableStateOf(start.name) }
    var blocks by remember { mutableStateOf(start.blocks) }
    val leagues = remember(matches, blocks) {
        (blocks.flatMap { it.leagues } + matches.groupBy { it.leagueName }.entries.sortedByDescending { it.value.size }.map { it.key }.take(16)).filter { it.isNotBlank() }.distinct()
    }
    fun upd(i: Int, f: (PatternBlock) -> PatternBlock) { blocks = blocks.toMutableList().also { it[i] = f(it[i]) } }
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(value = name, onValueChange = { name = it.take(30) }, label = { Text("A minta neve") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        blocks.forEachIndexed { i, b ->
            val col = P_COLORS[i % P_COLORS.size]
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.cardBackground).border(2.dp, col.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🧱 ${i + 1}. kocka", color = col, fontSize = 14.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                    if (blocks.size > 1) Text("🗑", fontSize = 16.sp, modifier = Modifier.clickable { blocks = blocks.toMutableList().also { it.removeAt(i) } }.padding(4.dp))
                }
                Text("Liga (üresen hagyva: bármely)", color = colors.secondaryText, fontSize = 11.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    leagues.forEach { l -> val on = l in b.leagues; PChip(l, on, col) { upd(i) { it.copy(leagues = if (on) it.leagues - l else it.leagues + l) } } }
                }
                Text("Piac", color = colors.secondaryText, fontSize = 11.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val list = if (P_MARKETS.any { it.first == b.market && it.second == b.outcome }) P_MARKETS else listOf(b.market to b.outcome) + P_MARKETS
                    list.forEach { (mk, oc) -> PChip(shortLabel(mk, oc), mk == b.market && oc == b.outcome, col) { upd(i) { it.copy(market = mk, outcome = oc) } } }
                }
                Text("Szorzó: ${pOdd(b.minOdd)} – ${pOdd(b.maxOdd)}", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Slider(value = b.minOdd.toFloat(), onValueChange = { v -> upd(i) { it.copy(minOdd = (v * 20).toInt() / 20.0, maxOdd = maxOf(it.maxOdd, (v * 20).toInt() / 20.0 + 0.05)) } }, valueRange = 1.05f..6f)
                Slider(value = b.maxOdd.toFloat(), onValueChange = { v -> upd(i) { it.copy(maxOdd = (v * 20).toInt() / 20.0, minOdd = minOf(it.minOdd, (v * 20).toInt() / 20.0 - 0.05).coerceAtLeast(1.05)) } }, valueRange = 1.1f..8f)
                Text("Legalább ennyi esély: ${(b.minProb * 100).toInt()}%", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Slider(value = b.minProb.toFloat(), onValueChange = { v -> upd(i) { it.copy(minProb = (v * 20).toInt() / 20.0) } }, valueRange = 0.1f..0.9f)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Bármikor", "Délelőtt", "Délután", "Este").forEachIndexed { w, s -> PChip(s, b.window == w, col) { upd(i) { it.copy(window = w) } } }
                    PChip("Csak hétvégén", b.weekendOnly, col) { upd(i) { it.copy(weekendOnly = !it.weekendOnly) } }
                }
            }
        }
        if (blocks.size < 10) {
            Text("+ Új kocka", color = ThemeSettings.accent, fontSize = 14.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.clickable { blocks = blocks + PatternBlock("Mérkőzés kimenetele (1X2)", "Hazai") }.padding(6.dp))
        }
    }
    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) { PatButton("Mégse", colors.chipBackground, colors.primaryText, onCancel) }
        Box(Modifier.weight(1.4f)) { PatButton("Minta mentése", ThemeSettings.accent) { if (blocks.isNotEmpty()) onSave(start.copy(name = name.trim().ifBlank { "Mintám" }, blocks = blocks)) } }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.PatternResult(p: SlipPattern, matches: List<Match>, onBack: () -> Unit, onLoad: (List<SlipLeg>) -> Unit) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val fills by produceState<List<PatternFill>?>(null, p, matches) {
        value = withContext(Dispatchers.Default) { runCatching { fillPattern(context, p, matches) }.getOrNull() }
    }
    val f = fills
    val ok = f?.filter { it.match != null }.orEmpty()
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (f == null) {
            Text("Keresés a mai meccsek között… (a meccseket a szimulátor is lejátssza)", color = colors.secondaryText, fontSize = 13.sp)
        } else {
            f.forEachIndexed { i, fill ->
                val col = P_COLORS[i % P_COLORS.size]
                val m = fill.match
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (m != null) col.copy(alpha = 0.10f) else colors.cardBackground)
                        .border(if (m != null) 2.dp else 0.dp, if (m != null) col else Color.Transparent, RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("🧱 ${i + 1} · " + shortLabel(fill.block.market, fill.block.outcome), color = col, fontSize = 12.sp, fontWeight = FontWeight.Black)
                        if (m != null) {
                            Text(TeamNames.display(m.homeTeam) + " – " + TeamNames.display(m.awayTeam), color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(m.leagueName + " · " + m.status + " · ${fill.options} illő meccs", color = colors.secondaryText, fontSize = 11.sp, maxLines = 1)
                        } else Text("Ma nincs illő meccs erre a kockára.", color = colors.secondaryText, fontSize = 12.sp)
                    }
                    if (m != null) Column(horizontalAlignment = Alignment.End) {
                        Text(pOdd(fill.odd), color = colors.primaryText, fontSize = 16.sp, fontWeight = FontWeight.Black)
                        Text("${(fill.prob * 100).toInt()}%", color = col, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (ok.isNotEmpty()) {
                val odd = ok.fold(1.0) { a, x -> a * x.odd }
                val ch = ok.fold(1.0) { a, x -> a * x.prob }
                Text("×${pOdd(odd)} · esély ${(ch * 100).toInt()}% · 1 000 Ft → ${pMoney(1000 * odd)}" + if (ok.size < f.size) " · ${f.size - ok.size} kocka üres" else "",
                    color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) { PatButton("Vissza", colors.chipBackground, colors.primaryText, onBack) }
        Box(Modifier.weight(1.4f)) {
            PatButton("Szelvényre teszem", if (ok.isNotEmpty()) ThemeSettings.accent else colors.chipBackground) {
                if (ok.isNotEmpty()) onLoad(ok.map { x ->
                    val m = x.match!!
                    SlipLeg(
                        matchId = m.id, homeTeam = m.homeTeam, awayTeam = m.awayTeam, leagueName = m.leagueName,
                        market = x.block.market, outcome = x.block.outcome, odd = x.odd, modelProb = x.prob,
                        marketProb = (1.0 / x.odd).coerceIn(0.001, 0.999), allOdds = x.block.outcome + "=" + String.format(Locale.US, "%.2f", x.odd)
                    )
                })
            }
        }
    }
}
