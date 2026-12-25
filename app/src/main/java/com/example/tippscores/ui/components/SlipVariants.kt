package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ListOddsService
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.MatchSim
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.ln

// =====================================================================
// Szelvény-testvérek: egy szelvényből biztonságosabb, merészebb,
// más piacú és értékre hangolt változatok, egymás mellett összevetve.
// =====================================================================

private val V_SAFE = Color(0xFF12B76A)
private val V_BOLD = Color(0xFFFF5C8A)
private val V_MARKET = Color(0xFF1A73E8)
private val V_VALUE = Color(0xFF7B2CBF)
private val V_ORIG = Color(0xFF141B34)

/** Egy megjátszható tipp egy meccsen: piac, kimenetel, szorzó és a szimuláció szerinti esély. */
private class VCand(val market: String, val outcome: String, val odd: Double, val prob: Double, val family: Int, val estimated: Boolean)

/** Egy testvér-szelvény. [changes]: tippenként a régi tipp felirata, ha az cserélődött (null = változatlan). */
class SlipVariant(
    val key: String,
    val emoji: String,
    val title: String,
    val color: Color,
    val legs: List<SlipLeg>,
    val probs: List<Double>,
    val changes: List<String?>,
    val estimated: List<Boolean>
) {
    val odd: Double get() = legs.fold(1.0) { a, l -> a * l.odd }
    val chance: Double get() = probs.fold(1.0) { a, p -> a * p }
}

private fun lineKey(line: String): String = line.replace('.', ',')
private fun totalMarket(line: String): String = if (line == "2.5") "Gólok száma (2,5)" else BetMarkets.LINE_PREFIX + lineKey(line)
private const val M1X2 = "Mérkőzés kimenetele (1X2)"
private const val MBTTS = "Mindkét csapat szerez gólt"

/** A meccs megjátszható tippjei a letöltött szorzókból. */
private fun candidates(m: Match, grid: Array<DoubleArray>?): List<VCand> {
    val out = ArrayList<VCand>()
    fun prob(market: String, outcome: String): Double? {
        val g = grid ?: return null
        var p = 0.0
        var ok = true
        for (h in g.indices) for (a in g[h].indices) {
            val w = SlipStore.evaluate(market, outcome, h, a)
            if (w == null) { ok = false } else if (w) p += g[h][a]
        }
        return if (ok) p.coerceIn(0.001, 0.999) else null
    }
    fun add(market: String, outcome: String, odd: Double?, family: Int, est: Boolean = false) {
        if (odd == null || odd <= 1.01) return
        val p = prob(market, outcome) ?: return
        out += VCand(market, outcome, odd, p, family, est)
    }
    ListOddsService.get(m.id)?.let { o ->
        add(M1X2, "Hazai", o.home, 0); add(M1X2, "Döntetlen", o.draw, 0); add(M1X2, "Vendég", o.away, 0)
        // Kétesélyes: az 1X2 szorzókból becsülve (a fogadóiroda szorzója ettől kicsit eltérhet)
        if (o.home > 1 && o.draw > 1 && o.away > 1) {
            add(BetMarkets.DOUBLE_CHANCE, BetMarkets.DC_HOME, 1.0 / (1.0 / o.home + 1.0 / o.draw), 0, true)
            add(BetMarkets.DOUBLE_CHANCE, BetMarkets.DC_AWAY, 1.0 / (1.0 / o.away + 1.0 / o.draw), 0, true)
            add(BetMarkets.DOUBLE_CHANCE, BetMarkets.DC_NO_DRAW, 1.0 / (1.0 / o.home + 1.0 / o.away), 0, true)
        }
    }
    ListOddsService.book(m.id)?.let { b ->
        b.totals.forEach { (line, v) ->
            add(totalMarket(line), "Több mint " + lineKey(line), v.getOrNull(0), 1)
            add(totalMarket(line), "Kevesebb mint " + lineKey(line), v.getOrNull(1), 1)
        }
        b.btts?.let { add(MBTTS, "Igen", it.getOrNull(0), 2); add(MBTTS, "Nem", it.getOrNull(1), 2) }
        b.yesOver.forEach { (line, odd) -> add(BetMarkets.BUILDER, "Igen" + BetMarkets.PART_SEP + "Több mint " + lineKey(line), odd, 2) }
    }
    return out
}

private fun familyOf(market: String): Int = when {
    market.contains("1X2") || market == BetMarkets.DOUBLE_CHANCE -> 0
    market.contains("Gól") || BetMarkets.isLineMarket(market) -> 1
    else -> 2
}

private fun shortLabel(market: String, outcome: String): String = when {
    market.contains("1X2") -> outcome
    market == BetMarkets.BUILDER -> outcome.replace(BetMarkets.PART_SEP, " és ").replace("Igen", "Mindkét csapat lő")
    market.contains("Mindkét") -> if (outcome == "Igen") "Mindkét csapat lő" else "Nem lő mindkét csapat"
    else -> outcome.replace("Több mint", "").replace("Kevesebb mint", "").trim().let {
        if (outcome.startsWith("Több")) "$it gól felett" else if (outcome.startsWith("Kevesebb")) "$it gól alatt" else outcome
    }
}

private fun legOf(base: SlipLeg, c: VCand): SlipLeg = base.copy(
    market = c.market, outcome = c.outcome, odd = c.odd, modelProb = c.prob,
    marketProb = (1.0 / c.odd).coerceIn(0.001, 0.999),
    allOdds = c.outcome + "=" + String.format(Locale.US, "%.2f", c.odd),
    won = null, score = null
)

/** A testvérek kiszámolása (háttérszálon hívandó). */
fun buildVariants(context: Context, draft: List<SlipLeg>, matches: List<Match>): Pair<SlipVariant, List<SlipVariant>> {
    val byId = matches.associateBy { it.id }
    val grids = HashMap<String, Array<DoubleArray>?>()
    fun gridOf(m: Match): Array<DoubleArray>? = grids.getOrPut(m.id) {
        simInputFor(context, m)?.let { MatchSim.run(it, 4_000)?.grid }
    }
    val cands = draft.map { leg -> byId[leg.matchId]?.takeIf { !TipStore.isFinishedStatus(it.status) }?.let { candidates(it, gridOf(it)) } ?: emptyList() }
    val baseProbs = draft.mapIndexed { i, leg ->
        cands[i].firstOrNull { it.market == leg.market && it.outcome == leg.outcome }?.prob ?: leg.blendedProb.coerceIn(0.01, 0.99)
    }
    val orig = SlipVariant("orig", "🧾", "Eredeti", V_ORIG, draft, baseProbs, draft.map { null }, draft.map { false })

    fun variant(key: String, emoji: String, title: String, color: Color, pick: (Int, SlipLeg, Double, List<VCand>) -> VCand?): SlipVariant? {
        val legs = ArrayList<SlipLeg>(); val probs = ArrayList<Double>(); val ch = ArrayList<String?>(); val est = ArrayList<Boolean>()
        draft.forEachIndexed { i, leg ->
            val c = pick(i, leg, baseProbs[i], cands[i].filterNot { it.market == leg.market && it.outcome == leg.outcome })
            if (c == null) { legs += leg; probs += baseProbs[i]; ch += null; est += false }
            else { legs += legOf(leg, c); probs += c.prob; ch += shortLabel(leg.market, leg.outcome); est += c.estimated }
        }
        return if (ch.all { it == null }) null else SlipVariant(key, emoji, title, color, legs, probs, ch, est)
    }

    val out = ArrayList<SlipVariant>()
    // 🛡 Biztonságosabb: legalább 10 ponttal nagyobb esély, ebből a legjobb várható értékű
    variant("safe", "🛡", "Biztonságosabb", V_SAFE) { _, leg, p, cs ->
        cs.filter { it.prob >= p + 0.10 && it.odd >= 1.12 && it.odd < leg.odd }.maxByOrNull { it.prob * it.odd + it.prob * 0.3 }
    }?.let { out += it }
    // 🚀 Merészebb: legalább 1,3-szoros szorzó, még értelmes eséllyel
    variant("bold", "🚀", "Merészebb", V_BOLD) { _, leg, _, cs ->
        cs.filter { it.odd >= leg.odd * 1.3 && it.prob >= 0.18 }.maxByOrNull { it.prob * it.odd }
    }?.let { out += it }
    // 🔄 Más piacok: más fogadási típus, hasonló szorzóval
    variant("market", "🔄", "Más piacok", V_MARKET) { _, leg, _, cs ->
        val fam = familyOf(leg.market)
        cs.filter { it.family != fam && it.odd in leg.odd * 0.7..leg.odd * 1.4 }.maxByOrNull { it.prob * it.odd }
    }?.let { out += it }
    // 💎 Érték: a leggyengébb tipp helyett a mai legjobb értékű tipp (másik meccsről)
    run {
        if (draft.isEmpty()) return@run
        val weakest = draft.indices.minByOrNull { baseProbs[it] * draft[it].odd } ?: return@run
        val used = draft.map { it.matchId }.toSet()
        val pool = matches.filter { it.id !in used && !it.isLive && !TipStore.isFinishedStatus(it.status) && ListOddsService.get(it.id) != null }.take(40)
        var best: Pair<Match, VCand>? = null
        for (m in pool) {
            val c = candidates(m, gridOf(m)).filter { !it.estimated && it.prob >= 0.45 && it.prob * it.odd - 1.0 >= 0.03 }.maxByOrNull { it.prob * it.odd } ?: continue
            if (best == null || c.prob * c.odd > best.second.prob * best.second.odd) best = m to c
        }
        val (m, c) = best ?: return@run
        if (c.prob * c.odd <= baseProbs[weakest] * draft[weakest].odd) return@run
        val leg = SlipLeg(
            matchId = m.id, homeTeam = m.homeTeam, awayTeam = m.awayTeam, leagueName = m.leagueName,
            market = c.market, outcome = c.outcome, odd = c.odd, modelProb = c.prob,
            marketProb = (1.0 / c.odd).coerceIn(0.001, 0.999), allOdds = c.outcome + "=" + String.format(Locale.US, "%.2f", c.odd)
        )
        val legs = draft.toMutableList(); legs[weakest] = leg
        val probs = baseProbs.toMutableList(); probs[weakest] = c.prob
        val ch = draft.map<SlipLeg, String?> { null }.toMutableList()
        ch[weakest] = TeamNames.display(draft[weakest].homeTeam) + " – " + TeamNames.display(draft[weakest].awayTeam) + ": " + shortLabel(draft[weakest].market, draft[weakest].outcome)
        out += SlipVariant("value", "💎", "Érték", V_VALUE, legs, probs, ch, draft.map { false })
    }
    return orig to out
}

private fun vMoney(v: Double): String = String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"
private fun vOdd(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')
private fun vPct(v: Double): String = "${Math.round(v * 100)}%"

/**
 * A testvérek ablaka. [onApply]: a kiválasztott változat tippjei a szelvényre;
 * [onSaveAll]: mindegyik változat mentése külön (feladás nélkül).
 */
@Composable
fun SlipVariantsDialog(
    draft: List<SlipLeg>,
    matches: List<Match>,
    stake: Int,
    onDismiss: () -> Unit,
    onApply: (SlipVariant) -> Unit,
    onSaveAll: (List<SlipVariant>) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val look = turboLook()
    val stk = if (stake > 0) stake else 1000
    val data by produceState<Pair<SlipVariant, List<SlipVariant>>?>(null, draft, matches) {
        value = withContext(Dispatchers.Default) { runCatching { buildVariants(context, draft, matches) }.getOrNull() }
    }
    var selected by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth(0.96f).clip(RoundedCornerShape(22.dp)).background(colors.screenBackground)) {
            Column(Modifier.fillMaxWidth().background(look.head).padding(16.dp)) {
                Text("🔀 Testvér-szelvények", color = look.onHead, fontSize = 19.sp, fontWeight = FontWeight.Black)
                Text("Ugyanazokból a meccsekből, más karakterrel · tét: ${vMoney(stk.toDouble())}", color = look.headSoft, fontSize = 12.sp)
            }
            val d = data
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (d == null) {
                    Text("Testvérek készítése… (a meccseket le is játssza a szimulátorral)", color = colors.secondaryText, fontSize = 13.sp)
                    return@Column
                }
                val (orig, vars) = d
                if (vars.isEmpty()) {
                    Text(
                        "Ehhez a szelvényhez most nem találtam testvért: a meccsekhez nincs elég letöltött szorzó (gólszám, mindkét csapat lő). Nyisd meg a meccslistát, hogy betöltődjenek, és próbáld újra.",
                        color = colors.secondaryText, fontSize = 13.sp
                    )
                    return@Column
                }
                (listOf(orig) + vars).forEach { v ->
                    val isSel = selected == v.key
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.cardBackground)
                            .border(if (isSel) 2.5.dp else 0.dp, if (isSel) v.color else Color.Transparent, RoundedCornerShape(18.dp))
                            .clickable { selected = v.key; open = if (open == v.key) null else v.key }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(7.dp).height(96.dp).background(v.color))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text("${v.emoji} ${v.title}", color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.Black)
                                Text(v.legs.joinToString(" · ") { shortLabel(it.market, it.outcome) }, color = colors.secondaryText, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text("×" + vOdd(v.odd), color = v.color, fontSize = 22.sp, fontWeight = FontWeight.Black)
                                    Text("  " + vMoney(stk * v.odd), color = V_SAFE, fontSize = 13.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(bottom = 3.dp))
                                }
                            }
                            Column(Modifier.padding(end = 14.dp), horizontalAlignment = Alignment.End) {
                                Text(vPct(v.chance), color = colors.primaryText, fontSize = 18.sp, fontWeight = FontWeight.Black)
                                Text("esély", color = colors.secondaryText, fontSize = 10.sp)
                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.width(70.dp).height(7.dp).clip(RoundedCornerShape(4.dp)).background(colors.chipBackground)) {
                                    Box(Modifier.fillMaxWidth((v.chance * 2).toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(v.color))
                                }
                            }
                        }
                        // Mi változott?
                        if (open == v.key && v.key != "orig") {
                            Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                v.legs.forEachIndexed { i, leg ->
                                    val old = v.changes.getOrNull(i) ?: return@forEachIndexed
                                    Column {
                                        Text(TeamNames.display(leg.homeTeam) + " – " + TeamNames.display(leg.awayTeam), color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(old, color = colors.secondaryText, fontSize = 11.sp, textDecoration = TextDecoration.LineThrough, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                            Text("  →  ", color = colors.secondaryText, fontSize = 11.sp)
                                            Text(shortLabel(leg.market, leg.outcome), color = v.color, fontSize = 11.sp, fontWeight = FontWeight.Black, maxLines = 1)
                                        }
                                        val oi = orig.legs.indexOfFirst { it.matchId == draft.getOrNull(i)?.matchId }.takeIf { it >= 0 } ?: i
                                        Text(
                                            "esély ${vPct(orig.probs.getOrElse(oi) { 0.0 })} → ${vPct(v.probs[i])} · szorzó ${vOdd(orig.legs.getOrNull(oi)?.odd ?: 0.0)} → ${vOdd(leg.odd)}" +
                                                if (v.estimated.getOrElse(i) { false }) " (≈ becsült szorzó)" else "",
                                            color = colors.tertiaryText, fontSize = 10.sp
                                        )
                                    }
                                }
                                val ratio = if (orig.chance > 0) v.chance / orig.chance else 1.0
                                Text(
                                    "Összesen: esély ${vPct(orig.chance)} → ${vPct(v.chance)}, nyeremény ${vMoney(stk * orig.odd)} → ${vMoney(stk * v.odd)}" +
                                        when { ratio >= 1.5 -> " (${String.format(Locale.US, "%.1f", ratio).replace('.', ',')}× nagyobb esély)"; ratio <= 0.67 -> " (kisebb esély, nagyobb nyeremény)"; else -> "" },
                                    color = colors.primaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Esély és nyeremény egy grafikonon
                Text("Esély vagy nyeremény?", color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                val all = listOf(orig) + vars
                val maxCh = (all.maxOf { it.chance } * 1.15).coerceIn(0.1, 1.0)
                val pays = all.map { stk * it.odd }
                val lo = ln((pays.min() * 0.7).coerceAtLeast(1.0)); val hi = ln(pays.max() * 1.4)
                val ev = orig.chance * orig.odd
                Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp)).background(colors.cardBackground).padding(14.dp)) {
                    Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
                        val w = size.width; val h = size.height
                        fun px(p: Double) = (p / maxCh * w).toFloat()
                        fun py(pay: Double) = (h - (ln(pay.coerceAtLeast(1.0)) - lo) / (hi - lo) * h).toFloat()
                        for (i in 0..4) { val x = w * i / 4f; drawLine(colors.divider, Offset(x, 0f), Offset(x, h), 1f) }
                        // az eredeti várható értéke: ugyanakkora várható visszatérés
                        var prev: Offset? = null
                        var p = 0.01
                        while (p <= maxCh) {
                            val pay = stk * ev / p
                            if (pay in Math.exp(lo)..Math.exp(hi)) { val o = Offset(px(p), py(pay)); prev?.let { drawLine(V_VALUE.copy(alpha = 0.5f), it, o, 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))) }; prev = o } else prev = null
                            p += maxCh / 60
                        }
                        all.forEach { v -> drawCircle(v.color, 11.dp.toPx(), Offset(px(v.chance), py(stk * v.odd))) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    all.forEach { v -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(CircleShape).background(v.color)); Text(" ${v.emoji}", fontSize = 11.sp) } }
                }
                Text("Jobbra: nagyobb esély · fel: nagyobb nyeremény. A szaggatott vonal az eredeti várható értéke: ami fölötte van, az jobb üzlet.", color = colors.secondaryText, fontSize = 11.sp)
                Text("Az esélyek a szimulátor becslései. A kétesélyes szorzót az 1X2 szorzókból becsüli.", color = colors.tertiaryText, fontSize = 10.sp)
            }
            val d2 = data
            if (d2 != null && d2.second.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val sel = d2.second.firstOrNull { it.key == selected }
                    Box(
                        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(if (sel != null) ThemeSettings.accent else colors.chipBackground)
                            .clickable(enabled = sel != null) { sel?.let(onApply) },
                        contentAlignment = Alignment.Center
                    ) { Text(if (sel != null) "${sel.emoji} Ezt teszem a szelvényre" else "Válassz egy testvért", color = if (sel != null) Color.White else colors.secondaryText, fontSize = 15.sp, fontWeight = FontWeight.Black) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).border(2.dp, ThemeSettings.accent, RoundedCornerShape(22.dp)).clickable { onSaveAll(d2.second) },
                            contentAlignment = Alignment.Center
                        ) { Text("Mindet elmentem külön", color = ThemeSettings.accent, fontSize = 13.sp, fontWeight = FontWeight.Black) }
                        Box(
                            Modifier.weight(0.6f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(colors.chipBackground).clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) { Text("Bezár", color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}
