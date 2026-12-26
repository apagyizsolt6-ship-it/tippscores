package com.example.tippscores.ui.components

import android.content.Context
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ManualOddsStore
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.data.local.RecentOdds
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.repository.TippmixOdds
import com.example.tippscores.data.repository.TippmixOddsService
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.CorrectScore
import com.example.tippscores.domain.TeamSkin
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Az oldal saját színei: a csapatszínek mellett semleges háttér, hogy semmi ne üsse egymást. */
private class Tone(val page: Color, val box: Color, val ink: Color, val soft: Color, val bar: Color, val pick: Color, val onPick: Color, val off: Color)

private val LIGHT = Tone(
    Color(0xFFEDF3F0), Color.White, Color(0xFF0B1A14), Color(0xFF4A6157), Color(0xFF7FA893), Color(0xFF0B2119), Color(0xFFFFC24D), Color(0xFFD8E4DE)
)
private val DARK = Tone(
    Color(0xFF06140F), Color(0xFF12301F), Color.White, Color(0xFFB4C7BC), Color(0xFF4F8A6D), Color.White, Color(0xFF0B1A14), Color(0xFF1B3F31)
)
private val BarBack = Color(0xFF0B2119)
private val Gold = Color(0xFFFFB020)
private val Round = RoundedCornerShape(8.dp)

private fun show(v: Double): String = String.format(Locale("hu", "HU"), if (v >= 100.0) "%.0f" else if (v >= 10.0) "%.1f" else "%.2f", v)

internal enum class BoardTab(val label: String) {
    MAIN("Fő"), SCORE("Végeredmény"), HALF("Félidő"), HANDICAP("Hendikep"), COUNTS("Szöglet, lap"), MORE("Több")
}

/** Mi van kiválasztva a Szorzók oldalon; az alsó sáv is ebből dolgozik. */
internal class OddsBoardState(val match: Match) {
    var book by mutableStateOf(Book.PRO)
    var tab by mutableStateOf(BoardTab.MAIN)

    /** Több tipp egyben (fogadáskészítő). */
    var multi by mutableStateOf(false)
    val picks = mutableStateListOf<BoardCell>()

    /** Kézzel beírt szorzók: kimenetel → szorzó. */
    val typed = mutableStateMapOf<String, Double>()

    /** A több tipp közös, átírt szorzója. */
    var together by mutableStateOf<Double?>(null)
    var asking by mutableStateOf<BoardCell?>(null)
    var askingTogether by mutableStateOf(false)
    var grid by mutableStateOf<Array<DoubleArray>?>(null)
    var counts by mutableStateOf<BetMarkets.Counts?>(null)
    var lambdas by mutableStateOf<BuilderLambdas?>(null)

    /** Növekszik, ha a szelvény változott. */
    var slip by mutableStateOf(0)
    var restored = false
    var board by mutableStateOf<OddsBoard?>(null)

    /** Az iroda kész szorzója a kiválasztott párosításra, ha van ilyen piaca. */
    fun ready(): BoardCell? = if (multi) board?.ready(parts, book) else null

    /** A közös szorzó kulcsa a kézzel beírtak között. */
    val togetherKey get() = BetMarkets.BUILDER + "|" + parts.sorted().joinToString(BetMarkets.PART_SEP)

    fun odd(c: BoardCell): Double? = typed[c.key] ?: c.odd(book)

    fun has(c: BoardCell) = picks.any { it.key == c.key }

    val parts get() = picks.mapNotNull { it.part }

    /** Együtt lehetséges-e a már kiválasztottakkal. */
    fun fits(c: BoardCell): Boolean {
        val part = c.part ?: return false
        if (picks.isEmpty() || has(c)) return true
        // Azonos piac másik kimenetele is kizárja magát, ezért halvány lesz
        return BetMarkets.feasible(parts + part)
    }

    fun tap(c: BoardCell) {
        if (has(c)) {
            picks.removeAll { it.key == c.key }
            together = null
            return
        }
        if (multi) {
            if (picks.size < BetMarkets.MAX_PARTS && fits(c)) {
                // A szöglet/lap összes és csapatonkénti száma összefügg, ezért nem keverhető
                val unit = c.part?.let { BetMarkets.countKindUnit(it) }
                if (unit != null) picks.removeAll { p ->
                    p.part?.let { BetMarkets.countKindUnit(it) }?.let { it.first == unit.first && it.second != unit.second } == true
                }
                picks.add(c)
                together = null
            }
        } else if (odd(c) == null) asking = c
        else {
            picks.clear()
            picks.add(c)
        }
    }

    fun switchMulti(on: Boolean) {
        multi = on
        together = null
        if (on) picks.removeAll { it.part == null }
        else if (picks.size > 1) {
            val first = picks.first()
            picks.clear()
            picks.add(first)
        }
    }

    fun chance(): Double? = grid?.let { g -> parts.takeIf { it.isNotEmpty() }?.let { BetMarkets.jointProbability(it, g, counts) } }
}

/** A meccs Szorzók füle: egy iroda-váltó, piac-fülek, és minden szorzó nyitogatás nélkül. */
@Composable
internal fun OddsBoardView(state: OddsBoardState, odds: OddsInfo?, loading: Boolean, onOpenSlip: (() -> Unit)?) {
    val match = state.match
    val context = LocalContext.current
    val tone = if (LocalAppColors.current.isDark) DARK else LIGHT
    val available = remember { TippmixOddsService.available(context) }
    var tm by remember(match.id) { mutableStateOf(TippmixOddsService.cached(match.id)) }
    var asking by remember(match.id) { mutableStateOf(false) }
    var reload by remember(match.id) { mutableStateOf(0) }
    // Lekérdeztük már a Tippmixet? Ha nem adja a meccset (null), akkor sem várunk tovább: a tábla „+” jelekkel jön
    var tried by remember(match.id) { mutableStateOf(tm != null) }
    LaunchedEffect(match.id, reload) {
        if (available && (tm == null || reload > 0)) {
            asking = true
            tm = try {
                withContext(Dispatchers.IO) { TippmixOddsService.get(context, match, force = reload > 0) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            asking = false
        }
        tried = true
    }
    val wait = available && tm == null && !tried
    // Amíg a Tippmix tölt, a StatPal szorzói nem villannak fel
    val board = remember(tm, odds, wait) { if (wait) null else OddsBoard.of(tm, odds) }
    LaunchedEffect(board) {
        val b = board
        state.board = b
        if (b != null) {
            if (b.books.isNotEmpty() && state.book !in b.books) state.book = b.books.first()
            val lam = withContext(Dispatchers.Default) {
                BuilderModel.lambdas(context, match, lambdaMarketsOf(tm, odds?.markets.orEmpty() + odds?.extraMarkets.orEmpty())) to BuilderModel.counts(context, match)
            }
            state.lambdas = lam.first
            state.counts = lam.second
            state.grid = BetMarkets.scoreGrid(lam.first.home, lam.first.away)
            val saved = withContext(Dispatchers.IO) { ManualOddsStore(context).of(match.id) }
            saved.forEach { (k, v) -> if (k !in state.typed) state.typed[k] = v }
            if (!state.restored) {
                state.restored = true
                restore(state, b, SlipStore(context).draft().firstOrNull { it.matchId == match.id })
            }
        }
    }
    val counts = state.counts
    val lam = state.lambdas
    val countSections = remember(board, counts, lam) {
        val model = if (lam != null) BetMarkets.modelMarkets(lam.home, lam.away, counts)
            .filter { marketSection(it.title).let { s -> s == "Szögletek" || s == "Büntetőlapok" } } else emptyList()
        // Amire a modellnek van sora, ott az üres „+” sorok feleslegesek
        val kinds = model.map { marketSection(it.title) }.toSet()
        val own = board?.counts.orEmpty().filter { board?.empty != true || marketSection(it.title) !in kinds }
        OddsBoard.withModel(own, model)
    }

    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tone.page).padding(horizontal = 12.dp, vertical = 10.dp)) {
        val books = board?.books.orEmpty()
        if (books.size > 1) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                books.forEach { b ->
                    val on = b == state.book
                    Text(
                        b.label,
                        modifier = Modifier.weight(1f).clip(Skewed(9.dp)).background(if (on) (if (tone === DARK) Color.White else BarBack) else tone.off)
                            .clickable { state.book = b }.padding(vertical = 12.dp),
                        color = if (on) (if (tone === DARK) BarBack else Color.White) else tone.ink, fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1
                    )
                }
            }
        }
        val tabs = BoardTab.values().filter {
            when (it) {
                BoardTab.HALF -> board?.half?.isNotEmpty() == true
                BoardTab.HANDICAP -> board?.handicap?.isNotEmpty() == true
                else -> true
            }
        }
        val tab = state.tab.takeIf { it in tabs } ?: BoardTab.MAIN
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            tabs.forEach { t ->
                val on = t == tab
                Text(
                    t.label,
                    modifier = Modifier.clickable { state.tab = t }.drawBehind {
                        if (on) drawRect(Gold, Offset(0f, size.height - 4.dp.toPx()), Size(size.width, 4.dp.toPx()))
                    }.padding(top = 12.dp, bottom = 13.dp),
                    color = if (on) tone.ink else tone.soft, fontSize = 16.sp, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (board == null || (board.empty && loading)) {
            Note("Szorzók betöltése…", tone)
        } else {
            if (board.empty && tab != BoardTab.SCORE && tab != BoardTab.COUNTS) {
                Note("Ehhez a meccshez most egyik iroda sem ad szorzót. Koppints egy „+” jelre, és írd be, amit az irodádnál látsz.", tone)
            }
            when (tab) {
                BoardTab.MAIN -> MainTab(state, board, tone)
                BoardTab.SCORE -> ScoreTab(state, board, tone)
                BoardTab.HALF -> board.half.forEach { Section(state, it, tone) }
                BoardTab.HANDICAP -> board.handicap.forEach { Section(state, it, tone) }
                BoardTab.COUNTS -> {
                    Note("Ahol nincs szorzó, ott az esélyt vagy egy „+” jelet látsz. Koppints rá, és beírhatod a szorzót.", tone)
                    countSections.forEach { Section(state, it, tone) }
                }
                BoardTab.MORE -> {
                    board.more.forEach { Section(state, it, tone) }
                    Spacer(Modifier.height(6.dp))
                    // Mentett és ajánlott kombók, ritkább részek
                    BetBuilderCard(
                        match = match, markets = odds?.markets.orEmpty() + odds?.extraMarkets.orEmpty(), slipStore = remember { SlipStore(context) },
                        onAdded = { state.slip++ }, onOpenSlip = onOpenSlip, tmOdds = tm, collapsible = true
                    )
                }
            }
        }
        SourceLine(tm, available, asking, tone) { reload++ }
    }
    Typing(state)
}

/** A szelvényen lévő tipp visszajelölése. */
private fun restore(state: OddsBoardState, board: OddsBoard, leg: SlipLeg?) {
    if (leg == null || state.picks.isNotEmpty()) return
    val scores = CorrectScore.SCORES.map { board.score(state.book, it) }
    val cells = board.all() + scores
    if (leg.market == BetMarkets.BUILDER) {
        val found = BetMarkets.parts(leg.outcome).map { p -> cells.firstOrNull { it.part == p } ?: BoardCell(BetMarkets.PART_SINGLE, p, p) }
        state.multi = true
        state.picks.addAll(found)
        // A beírt ár marad; ha nincs ilyen, de az iroda kész piacként adja, az igazi ár látszik a korábbi becslés helyett
        state.together = state.typed[state.togetherKey] ?: if (state.ready() != null) null else leg.odd
    } else {
        val c = cells.firstOrNull { it.market == leg.market && it.outcome == leg.outcome } ?: BoardCell(leg.market, leg.outcome, leg.outcome)
        val now = state.odd(c)
        if (now == null || kotlin.math.abs(now - leg.odd) > 0.005) state.typed[c.key] = leg.odd
        state.picks.add(c)
    }
}

// ================================================================ fülek

@Composable
private fun MainTab(state: OddsBoardState, board: OddsBoard, tone: Tone) {
    val match = state.match
    val context = LocalContext.current
    val (home, away) = teamColors(match)
    if (board.result.size == 3) {
        val chances = OddsBoard.chances(board.result.map { state.odd(it) })
        val move = remember(match.id) { moveText(context, match) }
        Title("Ki nyer?", move.orEmpty(), tone, first = true)
        if (chances != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                    .semantics { contentDescription = "Piaci esély: hazai ${pct(chances[0])}, döntetlen ${pct(chances[1])}, vendég ${pct(chances[2])}" },
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                listOf(Color(home), tone.bar, Color(away)).forEachIndexed { i, c ->
                    Box(Modifier.weight(chances[i].toFloat().coerceAtLeast(0.03f)).height(12.dp).clip(Skewed(2.5.dp)).background(c))
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            board.result.forEachIndexed { i, c ->
                Cell(state, c, tone, Modifier.weight(1f).height(84.dp)) { ink ->
                    Text(c.label + (chances?.let { " " + pct(it[i]) } ?: ""), color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(state.odd(c)?.let { show(it) } ?: "+", color = ink, fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black, maxLines = 1)
                    if (board.books.size > 1) Text(rival(state, c), color = ink, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
    if (board.goals.isNotEmpty()) {
        var all by remember(match.id) { mutableStateOf(false) }
        val main = board.goals.filter { it.line in setOf("1,5", "2,5", "3,5", "4,5", "5,5") }
        val shown = if (all || main.isEmpty()) board.goals else main
        Title("Hány gól lesz?", OddsBoard.tightest(board.goals, state.book)?.let { "a $it a legszorosabb" }.orEmpty(), tone)
        Pairs(state, shown, tone)
        if (shown.size < board.goals.size) {
            Text(
                "Minden gólvonal", modifier = Modifier.clickable { all = true }.padding(vertical = 11.dp), color = tone.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
        }
    }
    Title("Gólszám", "összesen a meccsen", tone)
    Cells(state, board.ranges, 4, tone, stacked = true)
    if (board.both.isNotEmpty()) {
        Title("Mindkét csapat szerez gólt", "", tone)
        Cells(state, board.both, 2, tone)
    }
    if (board.double.isNotEmpty()) {
        Title("Kétesélyes", "", tone)
        Cells(state, board.double, 3, tone)
    }
    // A pontos végeredmény táblázat itt is látszik (szorzó nélkül „+” jellel, kézzel beírható)
    ScoreTab(state, board, tone, first = false)
}

/** A pontos végeredmények táblázata: oldalt a hazai, felül a vendég góljai. Szorzó nélkül kézzel írható be. */
@Composable
private fun ScoreTab(state: OddsBoardState, board: OddsBoard, tone: Tone, first: Boolean = true) {
    val match = state.match
    val (h, a) = teamColors(match)
    val source = board.scoreSource(state.book)
    val home = TeamNames.display(match.homeTeam)
    val away = TeamNames.display(match.awayTeam)
    Title("Pontos végeredmény", source?.let { it.name + " szorzókkal" } ?: "kézi szorzóval", tone, first = first)
    Text(
        if (source == null) "Most egyik iroda sem adja ezt a piacot. Koppints egy eredményre, és írd be a szorzóját! Minél erősebb a szín, annál esélyesebb."
        else "Oldalt $home, felül $away góljai. A „+” helyekre kézzel írhatsz szorzót." + if (source.statpal) " A StatPal szorzója a Tippmixen eltérhet." else "",
        modifier = Modifier.padding(bottom = 8.dp), color = tone.soft, fontSize = 13.sp, lineHeight = 18.sp
    )
    val grid = state.grid
    fun chance(s: Pair<Int, Int>): Double = source?.odds?.get(s)?.let { 0.85 / it } ?: grid?.get(s.first)?.get(s.second) ?: 0.0
    val paper = argb(tone.box)
    fun heat(s: Pair<Int, Int>): Color {
        val k = kotlin.math.sqrt(chance(s) / 0.125).coerceIn(0.0, 1.0).toFloat()
        val team = if (s.first > s.second) h else if (s.first < s.second) a else argb(tone.bar)
        // Legfeljebb ennyire telített, hogy a szám minden csapatszínen olvasható maradjon
        var mix = if (tone === DARK) 0.08f + 0.5f * k else 0.1f + 0.6f * k
        var c = TeamSkin.mix(paper, team, mix)
        while (mix > 0.05f && TeamSkin.contrast(c, argb(tone.ink)) < 4.6) {
            mix -= 0.05f
            c = TeamSkin.mix(paper, team, mix)
        }
        return Color(c)
    }
    Row(modifier = Modifier.fillMaxWidth().padding(start = 28.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (g in 0..5) {
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$g", color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Box(Modifier.fillMaxWidth().height(4.dp).background(Color(a)))
            }
        }
    }
    for (x in 0..5) {
        Row(modifier = Modifier.fillMaxWidth().height(54.dp).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$x", modifier = Modifier.width(17.dp), color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Box(Modifier.width(4.dp).fillMaxHeight().background(Color(h)))
            Spacer(Modifier.width(7.dp))
            Row(modifier = Modifier.weight(1f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (y in 0..5) {
                    val s = x to y
                    if (s in CorrectScore.SCORES) {
                        val c = board.score(state.book, s)
                        ScoreCell(state, c, heat(s), tone, Modifier.weight(1f).fillMaxHeight())
                    } else Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    val top = CorrectScore.SCORES.sortedByDescending { chance(it) }.take(5)
    if (source != null || grid != null) {
        Title("Legesélyesebb eredmények", "", tone)
        Row(modifier = Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            top.forEach { ScoreCell(state, board.score(state.book, it), heat(it), tone, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

@Composable
private fun ScoreCell(state: OddsBoardState, c: BoardCell, back: Color, tone: Tone, modifier: Modifier) {
    Cell(state, c, tone, modifier, back) { ink ->
        Text(c.label, color = ink, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        val v = state.odd(c)
        Text(
            v?.let { if (it >= 10.0) String.format(Locale.US, "%.0f", it) else show(it) } ?: "+", color = ink, fontSize = 16.sp, lineHeight = 20.sp,
            fontWeight = FontWeight.Black, maxLines = 1
        )
    }
}

/** Egy további piac: vonalas piacnál táblázat, különben szorzógombok. */
@Composable
private fun Section(state: OddsBoardState, s: BoardSection, tone: Tone) {
    Title(s.title, "", tone)
    if (s.pairs.isNotEmpty()) Pairs(state, s.pairs, tone)
    else Cells(state, s.cells, if (s.cells.size % 3 == 0 && s.cells.all { it.label.length <= 14 }) 3 else 2, tone)
}

// ================================================================ elemek

@Composable
private fun Title(text: String, right: String, tone: Tone, first: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = if (first) 0.dp else 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, modifier = Modifier.weight(1f), color = tone.ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
        if (right.isNotEmpty()) Text(right, modifier = Modifier.padding(start = 8.dp), color = tone.soft, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun Note(text: String, tone: Tone) {
    Text(text, modifier = Modifier.padding(vertical = 6.dp), color = tone.soft, fontSize = 14.sp, lineHeight = 20.sp)
}

@Composable
private fun Pairs(state: OddsBoardState, pairs: List<BoardPair>, tone: Tone) {
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Spacer(Modifier.width(44.dp))
        listOf("Több", "Kevesebb").forEach {
            Text(it, modifier = Modifier.weight(1f), color = tone.soft, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
    pairs.forEach { p ->
        val chances = OddsBoard.chances(p, state.book)
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(p.line, modifier = Modifier.width(44.dp), color = tone.ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            listOf(p.over, p.under).forEachIndexed { i, c ->
                if (c == null) Spacer(Modifier.weight(1f))
                else {
                    val part = (chances?.get(i) ?: c.model)?.toFloat() ?: 0f
                    val bar = if (state.has(c)) (if (tone === DARK) LIGHT.bar else DARK.bar) else tone.bar
                    Cell(
                        state, c, tone, Modifier.weight(1f).height(44.dp), mark = { w, h, dp -> Triple(bar, Offset(0f, h - 4 * dp), Size(w * part, 4 * dp)) }
                    ) { ink -> Price(state, c, ink, 19) }
                }
            }
        }
    }
}

@Composable
private fun Cells(state: OddsBoardState, cells: List<BoardCell>, wide: Int, tone: Tone, stacked: Boolean = false) {
    cells.chunked(wide).forEach { line ->
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            line.forEach { c ->
                val long = stacked || c.label.length > 9
                Cell(state, c, tone, Modifier.weight(1f).height(if (long) 58.dp else 48.dp)) { ink ->
                    if (long) {
                        Text(
                            c.label, color = ink, fontSize = if (stacked) 15.sp else 13.sp, lineHeight = if (stacked) 18.sp else 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        Price(state, c, ink, 18)
                    } else Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.label, color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Spacer(Modifier.width(9.dp))
                        Price(state, c, ink, 20)
                    }
                }
            }
            repeat(wide - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Price(state: OddsBoardState, c: BoardCell, ink: Color, size: Int) {
    val v = state.odd(c)
    val from = c.borrowed(state.book)
    if (v != null && from != null && c.key !in state.typed) {
        // A választott iroda nem adja: a másiké, megjelölve
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (from == Book.PRO) "PRO" else "Tippmix", color = ink.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
            )
            Spacer(Modifier.width(5.dp))
            Text(show(v), color = ink.copy(alpha = 0.75f), fontSize = size.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    } else if (v != null) Text(show(v), color = ink, fontSize = size.sp, fontWeight = FontWeight.Black, maxLines = 1)
    else Text(
        c.model?.let { pct(it) + " esély" } ?: if (c.market == null) "–" else "+", color = ink, fontSize = if (c.model == null && c.market != null) size.sp else 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
    )
}

/** Koppintható szorzómező. Több tippnél halvány, ami a kiválasztottakkal együtt nem jöhet ki. */
@Composable
private fun Cell(
    state: OddsBoardState, c: BoardCell, tone: Tone, modifier: Modifier, back: Color = tone.box,
    mark: ((Float, Float, Float) -> Triple<Color, Offset, Size>)? = null, content: @Composable (Color) -> Unit
) {
    val context = LocalContext.current
    val on = state.has(c)
    val parts = state.parts
    val open = c.market != null && (!state.multi || on || remember(parts, c.key) { state.fits(c) })
    val ink = if (on) tone.onPick else tone.ink
    val price = state.odd(c)
    Column(
        modifier = modifier.alpha(if (open) 1f else 0.38f).clip(Round).background(if (on) tone.pick else back)
            .drawBehind { mark?.invoke(size.width, size.height, 1.dp.toPx())?.let { (color, at, box) -> drawRect(color, at, box) } }
            .clickable {
                if (open) state.tap(c)
                else Toast.makeText(
                    context,
                    when {
                        c.market == null -> "Ezt a piacot az app nem tudja kiértékelni, ezért nem tehető szelvényre."
                        c.part == null -> "Ez a piac csak egyes tippként tehető fel."
                        else -> "Ez a kiválasztott tippekkel együtt nem jöhet ki."
                    },
                    Toast.LENGTH_SHORT
                ).show()
            }
            .semantics(mergeDescendants = true) {
                contentDescription = c.label + (price?.let { ", szorzó " + show(it) } ?: ", nincs szorzó") + if (on) ", kiválasztva" else ""
            },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) { content(ink) }
}

@Composable
private fun SourceLine(tm: TippmixOdds?, available: Boolean, asking: Boolean, tone: Tone, onReload: () -> Unit) {
    if (available) {
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    asking || tm == null -> "Tippmix szorzók betöltése…"
                    tm.hasAny -> if (tm.ageSec >= 60) "A Tippmix szorzók ${tm.ageSec / 60} perce frissültek" else "A Tippmix szorzók most frissültek"
                    tm.status == "error" || tm.status == "budget" || tm.status == "pending" -> "A Tippmix most nem érhető el" + if (tm.message.isNotBlank()) " (${tm.message})" else ""
                    else -> "A Tippmix ehhez a meccshez nem ad szorzót"
                },
                modifier = Modifier.weight(1f), color = tone.soft, fontSize = 13.sp, maxLines = 2
            )
            if (!asking) Text(
                "Frissítés", modifier = Modifier.clickable(onClick = onReload).padding(horizontal = 10.dp, vertical = 11.dp), color = tone.ink, fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun pct(p: Double) = "${Math.round(p * 100)}%"

/** Mennyit ad ugyanarra a másik iroda. */
private fun rival(state: OddsBoardState, c: BoardCell): String {
    val pro = c.pro
    val tm = c.tippmix
    return when {
        c.key in state.typed -> "kézi szorzó"
        c.borrowed(state.book) != null -> if (pro != null) "csak a PRO-nál" else "csak a Tippmixnél"
        pro == null || tm == null -> ""
        state.book == Book.PRO -> "Tippmix " + show(tm)
        state.book == Book.TIPPMIX -> "PRO " + show(pro)
        pro == tm -> "mindkettőnél"
        pro > tm -> "a PRO-nál"
        else -> "a Tippmixnél"
    }
}

private fun argb(c: Color): Int {
    fun ch(v: Float) = Math.round(v * 255f).coerceIn(0, 255)
    return (0xFF shl 24) or (ch(c.red) shl 16) or (ch(c.green) shl 8) or ch(c.blue)
}

/** „Al Faisaly szorzója esik”: a legnagyobb, legalább 4%-os csökkenés az első mérés óta. */
private fun moveText(context: Context, match: Match): String? {
    val points = OddsHistoryStore.points(context, match.id)
    if (points.size < 2) return null
    val drop = listOf("Hazai" to TeamNames.display(match.homeTeam), "Döntetlen" to "A döntetlen", "Vendég" to TeamNames.display(match.awayTeam)).mapNotNull { (o, name) ->
        val all = points.mapNotNull { p -> p.odds.entries.firstOrNull { it.key.contains("1X2") && it.key.endsWith("|$o") }?.value }
        val first = all.firstOrNull() ?: return@mapNotNull null
        name to all.last() / first
    }.minByOrNull { it.second } ?: return null
    return if (drop.second <= 0.96 && drop.first.length <= 16) drop.first + " szorzója esik" else null
}

// ================================================================ kézi szorzó és az alsó sáv

/** A szorzó beírása: egy kimenetelhez, vagy a több tipp közös szorzója. */
@Composable
private fun Typing(state: OddsBoardState) {
    val cell = state.asking
    if (cell != null || state.askingTogether) {
        val context = LocalContext.current
        val start = if (cell != null) state.odd(cell) else state.together ?: state.ready()?.odd(state.book)
        var text by remember(cell, state.askingTogether) { mutableStateOf(start?.let { String.format(Locale("hu", "HU"), "%.2f", it) }.orEmpty()) }
        val value = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.01..1001.0 }
        fun close() {
            state.asking = null
            state.askingTogether = false
        }
        fun save(v: Double?) {
            if (cell != null) {
                if (v == null) state.typed.remove(cell.key) else state.typed[cell.key] = v
                ManualOddsStore(context).put(state.match.id, cell.key, v)
                if (v != null && !state.multi) {
                    state.picks.clear()
                    state.picks.add(cell)
                } else if (v == null && state.odd(cell) == null && !state.multi) state.picks.removeAll { it.key == cell.key }
            } else {
                state.together = v
                if (v == null) state.typed.remove(state.togetherKey) else state.typed[state.togetherKey] = v
                ManualOddsStore(context).put(state.match.id, state.togetherKey, v)
            }
            if (v != null) RecentOdds.add(context, v)
            close()
        }
        AlertDialog(
            onDismissRequest = { close() },
            title = { Text(if (cell != null) name(cell, state.match) else "A ${state.picks.size} tipp közös szorzója", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            text = {
                Column {
                    Text(if (cell != null) "Írd be a szorzót, ahogy az irodádnál látod." else "Írd be a Tippmix valódi Fogadáskészítő szorzóját.", fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = text, onValueChange = { text = it.take(7) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = { TextButton(enabled = value != null, onClick = { save(value) }) { Text("Rendben") } },
            dismissButton = {
                Row {
                    if ((cell != null && cell.key in state.typed) || (cell == null && state.together != null)) TextButton(onClick = { save(null) }) { Text("Törlés") }
                    TextButton(onClick = { close() }) { Text("Mégse") }
                }
            }
        )
    }
}

/** Egy kimenetel érthető neve a csapatokkal. */
private fun name(c: BoardCell, m: Match): String {
    val home = TeamNames.display(m.homeTeam)
    val away = TeamNames.display(m.awayTeam)
    return when {
        c.outcome?.startsWith("Pontos eredmény: ") == true -> "$home ${c.label} $away"
        c.part != null && c.market?.contains("1X2") != true -> BetMarkets.describePart(c.part, home, away)
        c.outcome == "Hazai" -> "$home nyer"
        c.outcome == "Vendég" -> "$away nyer"
        else -> c.outcome ?: c.label
    }
}

/** Az alsó sáv: mit választottál, mennyiért, és a szelvény. */
@Composable
internal fun OddsBoardBar(state: OddsBoardState, odds: OddsInfo?, onOpenSlip: (() -> Unit)?) {
    val context = LocalContext.current
    val match = state.match
    val store = remember { SlipStore(context) }
    val draft = remember(state.slip) { store.draft() }
    val picks = state.picks.toList()
    val many = state.multi && picks.size >= BetMarkets.MIN_PARTS
    val chance = remember(picks, state.grid) { if (state.multi) state.chance() else null }
    val ready = if (many) remember(picks, state.book, state.board) { state.ready() } else null
    val real = ready?.odd(state.book)
    val guess = if (many && real == null) chance?.takeIf { it > 0.0 }?.let { BetMarkets.estimatedOdd(it) } else null
    val single = if (!many) picks.firstOrNull() else null
    val price = if (many) state.together ?: real ?: guess else single?.let { state.odd(it) }
    val outcome = if (many) state.parts.joinToString(BetMarkets.PART_SEP) else single?.outcome
    val market = if (many) BetMarkets.BUILDER else single?.market
    val onSlip = draft.any { it.matchId == match.id && it.market == market && it.outcome == outcome && price != null && kotlin.math.abs(it.odd - price) < 0.005 }

    fun add() {
        if (price == null || market == null || outcome == null) return
        val done = if (many) {
            val lam = state.lambdas
            RecentOdds.add(context, price)
            store.addToDraft(
                SlipLeg(
                    matchId = match.id, homeTeam = match.homeTeam, awayTeam = match.awayTeam, leagueName = match.leagueName,
                    market = BetMarkets.BUILDER, outcome = outcome, odd = price,
                    modelProb = chance ?: (1.0 / price), marketProb = (1.0 / price).coerceIn(0.0, 1.0),
                    // A várható gólok (λ) az élő esély számításához
                    allOdds = lam?.let { "λh=" + String.format(Locale.US, "%.3f", it.home) + ";λa=" + String.format(Locale.US, "%.3f", it.away) },
                    manual = lam?.fromModel != true
                )
            )
        } else {
            // A StatPal szorzójánál a modell esélye is a szelvényre kerül
            val typed = single != null && single.key in state.typed
            val feed = (odds?.markets.orEmpty() + odds?.extraMarkets.orEmpty())
                .firstOrNull { m -> (if (m.partMarket) BetMarkets.PART_SINGLE else m.title) == market && m.outcomes.any { it.label == outcome } }
            val row = feed?.outcomes?.firstOrNull { it.label == outcome }
            if (!typed && single?.pro == null && single?.tippmix == null && feed != null && row != null) {
                pickPrematchOutcome(context, store, match, feed, row, false)
                true
            } else addTippmixLeg(context, match, market, outcome, price)
        }
        if (!done) Toast.makeText(context, "Egy szelvényre legfeljebb ${BetMarkets.MAX_BUILDER_LEGS} ilyen összetett meccs fér.", Toast.LENGTH_LONG).show()
        state.slip++
    }

    Column(modifier = Modifier.fillMaxWidth().background(BarBack).padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (state.multi && picks.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                picks.forEach { c ->
                    Text(
                        name(c, match) + "  ×",
                        modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFF1F4A39)).clickable { state.tap(c) }
                            .padding(horizontal = 13.dp, vertical = 9.dp)
                            .semantics { contentDescription = name(c, match) + " törlése" },
                        color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Column(
                modifier = Modifier.weight(1f).clickable(enabled = picks.isNotEmpty()) {
                    if (many) state.askingTogether = true else state.asking = single
                }
            ) {
                Text(
                    when {
                        picks.isEmpty() -> if (state.multi) "Válassz 2 vagy több tippet" else "Koppints egy szorzóra"
                        many -> "${picks.size} tipp együtt" + (chance?.let { ", esély " + pct(it) } ?: "")
                        state.multi -> "Még egy tipp kell"
                        else -> single?.let { name(it, match) }.orEmpty()
                    },
                    color = Color(0xFFC9DAD1), fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (price != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (if (many && state.together == null && real == null) "kb. " else "") + show(price), color = Gold, fontSize = 21.sp, lineHeight = 26.sp,
                            fontWeight = FontWeight.Black, maxLines = 1
                        )
                        // Melyik iroda valódi ára ez
                        val source = if (many) (if (state.together == null) ready else null) else single?.takeIf { it.key !in state.typed }
                        val shop = when {
                            source == null || (source.pro == null && source.tippmix == null) -> null
                            state.book == Book.BEST -> if ((source.pro ?: 0.0) >= (source.tippmix ?: 0.0)) "PRO" else "Tippmix"
                            else -> if ((source.borrowed(state.book) ?: state.book) == Book.PRO) "PRO" else "Tippmix"
                        }
                        if (shop != null) Text(shop, modifier = Modifier.padding(start = 7.dp), color = Color(0xFFC9DAD1), fontSize = 13.sp, maxLines = 1)
                        Text("átírás", modifier = Modifier.padding(start = 8.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            BarButton("Több tipp\negyben", if (state.multi) Color.White else Color(0xFF1F4A39), if (state.multi) BarBack else Color.White, 92, 13) { state.switchMulti(!state.multi) }
            val canAdd = price != null && !onSlip && (!state.multi || many)
            if (canAdd) BarButton("Szelvényre", Gold, Color(0xFF0B1A14), 112, 16) { add() }
            else BarButton("Szelvény (${draft.size})", if (draft.isEmpty()) Color(0xFF1F4A39) else Gold, if (draft.isEmpty()) Color.White else Color(0xFF0B1A14), 112, 15) {
                onOpenSlip?.invoke()
            }
        }
    }
}

@Composable
private fun BarButton(text: String, back: Color, ink: Color, width: Int, size: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier.width(width.dp).height(50.dp).clip(Round).background(back).clickable(onClick = onClick), contentAlignment = Alignment.Center
    ) {
        Text(text, color = ink, fontSize = size.sp, lineHeight = (size + 3).sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 2)
    }
}
