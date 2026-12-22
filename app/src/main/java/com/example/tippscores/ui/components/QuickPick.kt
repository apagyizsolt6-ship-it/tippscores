package com.example.tippscores.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.LookPrefs
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ListOddsService
import com.example.tippscores.domain.BetMarkets
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** A gyors tippek lapja: bármelyik meccssorról jobbra húzva nyílik. */
object QuickPick {
    var match: Match? by mutableStateOf(null)
        private set
    internal var done: Done? by mutableStateOf(null)

    internal class Done(val text: String, val legs: Int, val odd: Double, val before: List<SlipLeg>, val at: Long)

    fun open(m: Match) {
        match = m
    }

    fun close() {
        match = null
    }

    /** Egy választható tipp: piac, kimenetel, felirat, és a szorzó, ha ismert. */
    internal class Pick(val market: String, val outcome: String, val label: String, val odd: Double?)

    private const val M1X2 = "Mérkőzés kimenetele (1X2)"

    internal fun result(m: Match): List<Pick> {
        val o = ListOddsService.get(m.id)
        return listOf(
            Pick(M1X2, "Hazai", TeamNames.display(m.homeTeam), o?.home),
            Pick(M1X2, "Döntetlen", "Döntetlen", o?.draw),
            Pick(M1X2, "Vendég", TeamNames.display(m.awayTeam), o?.away)
        )
    }

    /** A felhasználó leggyakoribb darabszámos és gólos tippjei a mentett szelvényeiből, a gólszám 2,5 mindig ott van. */
    internal fun mine(slips: List<Slip>, m: Match): List<Pick> {
        val over = ListOddsService.book(m.id)?.totals?.get("2.5")?.getOrNull(0)
        val goals = Pick(BetMarkets.LINE_PREFIX + "2,5", "Több mint 2,5", "Gól 2,5 felett", over)
        val seen = slips.flatMap { it.legs }.filter { l ->
            (l.market == BetMarkets.PART_SINGLE && BetMarkets.countOverLine(l.outcome) != null) || BetMarkets.isCountMarket(l.market) || BetMarkets.isLineMarket(l.market)
        }.groupingBy { it.market + "|" + it.outcome }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        val base = listOf(BetMarkets.PART_SINGLE + "|Les: Több mint 3,5", BetMarkets.CORNER_MARKET + "|Több mint 8,5", BetMarkets.PART_SINGLE + "|Szabálytalanság: Több mint 21,5")
        return (listOf(goals) + (seen + base).distinct().mapNotNull { k ->
            val (market, outcome) = k.split("|", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            if (BetMarkets.isLineMarket(market) && outcome == "Több mint 2,5") return@mapNotNull null
            Pick(market, outcome, label(market, outcome), null)
        }).take(5)
    }

    private fun label(market: String, outcome: String): String {
        val line = Regex("(?i)^(több|kevesebb),? mint\\s*").replace(outcome.substringAfter(": "), "")
        val what = when {
            market == BetMarkets.CORNER_MARKET -> "Szöglet"
            BetMarkets.isCardMarket(market) -> "Lap"
            BetMarkets.isLineMarket(market) -> "Gól"
            outcome.contains(": ") -> outcome.substringBefore(": ")
            else -> return outcome
        }
        val side = if (outcome.contains("Több", true)) " felett" else if (outcome.contains("Kevesebb", true)) " alatt" else ""
        return "$what $line$side"
    }

    internal fun odd(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')
}

/** Számbillentyűk a szorzóhoz: 1–9, vessző, 0, törlés. */
@Composable
internal fun OddPad(onKey: (String) -> Unit) {
    Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(",", "0", "⌫")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { k ->
                    Text(
                        k, modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0xFFEEF3F0)).clickable { onKey(k) }.padding(vertical = 12.dp),
                        color = Ink, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/** Jobbra húzva megnyílnak a gyors tippek, balra húzva kedvenc lesz a meccs. Elkezdődött meccsnél csak sima sor. */
@Composable
fun SwipeToSlip(match: Match, onFavorite: (() -> Unit)?, content: @Composable () -> Unit) {
    if (!LookPrefs.swipe || match.isLive || match.homeScore != null) {
        content()
        return
    }
    val density = LocalDensity.current
    val threshold = with(density) { 96.dp.toPx() }
    val maxPull = with(density) { 160.dp.toPx() }
    var off by remember { mutableStateOf(0f) }
    val state = rememberDraggableState { d -> off = (off + d).coerceIn(if (onFavorite == null) 0f else -maxPull, maxPull) }
    Box(
        modifier = Modifier.fillMaxWidth().draggable(
            state = state,
            orientation = Orientation.Horizontal,
            onDragStopped = {
                if (off > threshold) QuickPick.open(match) else if (off < -threshold) onFavorite?.invoke()
                animate(initialValue = off, targetValue = 0f) { v, _ -> off = v }
            }
        )
    ) {
        if (off > 1f || off < -1f) {
            Box(
                modifier = Modifier.matchParentSize().background(if (off > 0) Color(0xFFFFB020) else Color(0xFF4A6157)).padding(horizontal = 16.dp),
                contentAlignment = if (off > 0) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Text(if (off > 0) "🎟 Szelvényre" else if (match.isFavorite) "☆ Nem kedvenc" else "★ Kedvenc", color = if (off > 0) Color(0xFF0B1A14) else Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Box(modifier = Modifier.offset { IntOffset(off.roundToInt(), 0) }) { content() }
    }
}

/** A gyors tippek lapja és a „felkerült” sáv; a főképernyő legfelső rétegében. */
@Composable
fun QuickPickHost() {
    val context = LocalContext.current
    val m = QuickPick.match
    Box(modifier = Modifier.fillMaxSize()) {
        if (m != null) {
            BackHandler { QuickPick.close() }
            val store = remember { SlipStore(context) }
            val result = remember(m) { QuickPick.result(m) }
            val mine = remember(m) { QuickPick.mine(store.slips(), m) }
            var chosen by remember(m) { mutableStateOf<QuickPick.Pick?>(null) }
            var typed by remember(m) { mutableStateOf("") }
            var problem by remember(m) { mutableStateOf<String?>(null) }
            fun add(p: QuickPick.Pick, odd: Double) {
                val before = store.draft()
                if (!addTippmixLeg(context, m, p.market, p.outcome, odd)) {
                    problem = "Egy szelvényen legfeljebb 4 fogadáskészítős meccs lehet."
                    return
                }
                val now = store.draft()
                QuickPick.done = QuickPick.Done(
                    (if (p.market.contains("1X2")) p.label + (if (p.outcome == "Döntetlen") "" else " nyer") else p.label) + ", " + QuickPick.odd(odd),
                    now.size, now.fold(1.0) { a, l -> a * l.odd }, before, System.currentTimeMillis()
                )
                QuickPick.close()
            }
            Box(modifier = Modifier.fillMaxSize().background(Color(0x730B2119)).clickable { QuickPick.close() })
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                    .background(Color.White).clickable(enabled = false) { }.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 18.dp)
            ) {
                Box(modifier = Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFFD8E4DE)))
                Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
                    Text(TeamNames.display(m.homeTeam) + " – " + TeamNames.display(m.awayTeam), modifier = Modifier.weight(1f), color = Ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(m.status, color = Soft, fontSize = 14.sp)
                }
                Text("A te leggyakoribb piacaid is itt vannak", color = Soft, fontSize = 14.sp)
                Head("VÉGEREDMÉNY")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { result.forEach { p -> Chip(p, p === chosen, Modifier.weight(1f)) { if (p.odd != null) add(p, p.odd) else { chosen = p; typed = ""; problem = null } } } }
                Head("A TE PIACAID")
                mine.chunked(2).forEach { row ->
                    Row(modifier = Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { p -> Chip(p, p === chosen, Modifier.weight(1f)) { if (p.odd != null) add(p, p.odd) else { chosen = p; typed = ""; problem = null } } }
                    }
                }
                chosen?.let { p ->
                    // Ehhez a tipphez nincs letöltött szorzó: a Tippmix szorzóját kell beírni
                    Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Saját számbillentyűzet: a rendszerbillentyűzet a lap alá csúszhat
                        Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0xFFEEF3F0)).padding(horizontal = 14.dp, vertical = 8.dp)) {
                            Text("${p.label}: szorzó", color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(typed.ifEmpty { "–" }, color = Ink, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(
                            "Szelvényre", modifier = Modifier.padding(start = 8.dp).clip(Skewed(6.dp)).background(Color(0xFF0B2119)).clickable {
                                val v = typed.replace(',', '.').toDoubleOrNull()
                                if (v == null || v < 1.01 || v > 500) problem = "Írd be a szorzót, például 1,85." else add(p, v)
                            }.padding(horizontal = 18.dp, vertical = 14.dp), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold
                        )
                    }
                    OddPad { k ->
                        problem = null
                        typed = when {
                            k == "⌫" -> typed.dropLast(1)
                            k == "," -> if (typed.contains(',')) typed else (typed.ifEmpty { "1" }) + ","
                            typed.substringAfter(',', "").length >= 2 && typed.contains(',') -> typed
                            typed.length >= 6 -> typed
                            else -> typed + k
                        }
                    }
                }
                problem?.let { Text(it, modifier = Modifier.padding(top = 6.dp), color = Color(0xFFB8242C), fontSize = 14.sp) }
            }
        }
        QuickPick.done?.let { d ->
            LaunchedEffect(d) {
                delay(5_000L)
                if (QuickPick.done === d) QuickPick.done = null
            }
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 96.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color(0xFF0B2119)).padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("✓ " + d.text, modifier = Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Visszavonás", modifier = Modifier.clickable {
                        SlipStore(context).setDraft(d.before)
                        QuickPick.done = null
                    }.padding(start = 10.dp, top = 4.dp, bottom = 4.dp), color = Color(0xFFFFB020), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                }
                Row(modifier = Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Készülő szelvény: ${d.legs} tipp", modifier = Modifier.weight(1f), color = Color(0xFFDCE7E1), fontSize = 15.sp)
                    Text(QuickPick.odd(d.odd), color = Color(0xFFFFB020), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

private val Ink = Color(0xFF0B1A14)
private val Soft = Color(0xFF4A6157)

@Composable
private fun Head(t: String) = Text(t, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp), color = Soft, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)

@Composable
private fun Chip(p: QuickPick.Pick, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.height(58.dp).clip(Skewed(6.dp)).background(if (on) Color(0xFF0B2119) else Color(0xFFEDF3F0)).clickable(onClick = onClick).padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text(p.label, color = if (on) Color.White else Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(p.odd?.let { QuickPick.odd(it) } ?: "szorzó?", color = if (on) Color.White else Ink, fontSize = if (p.odd != null) 18.sp else 14.sp, fontWeight = FontWeight.ExtraBold)
    }
}
