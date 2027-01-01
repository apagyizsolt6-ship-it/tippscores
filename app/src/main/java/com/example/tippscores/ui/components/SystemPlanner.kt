package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.domain.SystemBets
import com.example.tippscores.domain.SystemCalc
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val SP_GREEN = Color(0xFF12B76A)
private val SP_RED = Color(0xFFE63946)
private val SP_AMBER = Color(0xFFF59E0B)
private val LEG_COLORS = listOf(
    Color(0xFF7B2CBF), Color(0xFF2A9D8F), Color(0xFFE63946), Color(0xFF1A73E8), Color(0xFFF59E0B),
    Color(0xFF0E9F6E), Color(0xFFDB2777), Color(0xFF6D4C41), Color(0xFF0891B2), Color(0xFF65A30D)
)

private fun spMoney(v: Double): String = String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"
private fun spOdd(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')
private fun letter(i: Int): String = ('A' + i).toString()

/** A rendszer neve: ha egy névvel ellátott rendszerrel egyezik, annak a neve, egyébként a jelölés. */
fun planName(n: Int, sizes: List<Int>, bankers: List<Int>): String {
    if (bankers.isEmpty()) {
        SystemBets.NAMED.firstOrNull { it.legs == n && it.sizes.sorted() == sizes.sorted() }?.let { return it.name }
    }
    return SystemBets.label(n, sizes, bankers)
}

/**
 * Rendszerszelvény-tervező: méretek (akár több egyszerre), bankár, kész sablonok (Trixie, Yankee, Lucky…),
 * kombináció-rács, „mi van, ha” elbuktatás, találatok szerinti nyeremény és ajánlás.
 * [onApply]: a választott rendszer és a kombinációnkénti tét.
 */
@Composable
fun SystemPlannerDialog(
    legs: List<SlipLeg>,
    initial: SystemBets.Plan?,
    initialUnit: Int,
    onDismiss: () -> Unit,
    onApply: (SystemBets.Plan, Int) -> Unit
) {
    val colors = LocalAppColors.current
    val look = turboLook()
    val n = legs.size
    var sizes by remember { mutableStateOf(initial?.sizes?.toSet() ?: setOf((n - 1).coerceAtLeast(2))) }
    var bankers by remember { mutableStateOf(initial?.bankers?.toSet() ?: emptySet()) }
    var lost by remember { mutableStateOf(emptySet<Int>()) }
    var whatIf by remember { mutableStateOf(false) }
    var unit by remember { mutableIntStateOf(initialUnit.coerceAtLeast(1)) }
    val free = n - bankers.size
    // érvénytelen méretek eldobása, ha a bankárok miatt kevesebb a szabad láb
    val validSizes = sizes.filter { it in 1..free }.sorted()
    val bankerMask = SystemBets.bankerMask(bankers.toList())
    val count = SystemBets.countBets(n, validSizes, bankerMask)
    val total = unit.toDouble() * count

    val calc by produceState<SystemCalc?>(null, legs, validSizes, bankers, unit) {
        value = if (validSizes.isEmpty()) null else withContext(Dispatchers.Default) {
            runCatching { SystemBets.calc(legs, validSizes, total, bankerMask) }.getOrNull()
        }
    }
    val recs by produceState<List<Pair<String, SystemBets.Plan>>>(emptyList(), legs, unit) {
        value = withContext(Dispatchers.Default) { runCatching { SystemBets.recommend(legs, unit.toDouble()) }.getOrDefault(emptyList()) }
    }
    val odds = legs.map { it.odd }
    val bets = remember(n, validSizes, bankerMask) { if (validSizes.isEmpty()) emptyList() else SystemBets.bets(n, validSizes, bankerMask) }
    val lostMask = SystemBets.bankerMask(lost.toList())

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.96f).clip(RoundedCornerShape(22.dp)).background(colors.screenBackground)
        ) {
            // Fejléc
            Column(Modifier.fillMaxWidth().background(look.head).padding(16.dp)) {
                Text("🧮 Rendszer tervezése", color = look.onHead, fontSize = 19.sp, fontWeight = FontWeight.Black)
                Text(
                    if (validSizes.isEmpty()) "Válassz legalább egy méretet" else planName(n, validSizes, bankers.toList()) + " · $count kombináció",
                    color = look.headSoft, fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
                if (validSizes.isNotEmpty() && (bankers.isNotEmpty() || validSizes.size > 1 || SystemBets.NAMED.any { it.legs == n && it.sizes.sorted() == validSizes })) {
                    Text("= " + SystemBets.label(n, validSizes, bankers.toList()), color = look.headSoft, fontSize = 11.sp)
                }
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Mód: bankár vagy „mi van, ha”
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlanChip("🔒 Bankár jelölése", !whatIf) { whatIf = false }
                    PlanChip("❓ Mi van, ha…", whatIf) { whatIf = true }
                }
                Text(
                    if (whatIf) "Koppints egy tippre: mi lesz, ha elbukik?" else "Koppints egy tippre, hogy bankár legyen (minden kombinációba bekerül).",
                    color = colors.secondaryText, fontSize = 11.sp
                )
                // Lábak
                legs.forEachIndexed { i, leg ->
                    val isB = i in bankers
                    val isL = i in lost
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (isL) SP_RED.copy(alpha = 0.10f) else colors.cardBackground)
                            .border(if (isB) 2.dp else 0.dp, if (isB) colors.primaryText else Color.Transparent, RoundedCornerShape(14.dp))
                            .clickable {
                                if (whatIf) lost = if (isL) lost - i else lost + i
                                else bankers = when {
                                    isB -> bankers - i
                                    n - bankers.size - 1 >= 2 -> bankers + i
                                    else -> bankers
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(if (isL) SP_RED else LEG_COLORS[i % LEG_COLORS.size]), contentAlignment = Alignment.Center) {
                            Text(if (isL) "✕" else letter(i), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(
                                TeamNames.display(leg.homeTeam) + " – " + TeamNames.display(leg.awayTeam),
                                color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                textDecoration = if (isL) TextDecoration.LineThrough else null
                            )
                            Text(
                                (if (isB) "🔒 Bankár · " else "") + leg.outcome + " · esély ${(leg.blendedProb * 100).toInt()}%",
                                color = colors.secondaryText, fontSize = 11.sp, maxLines = 1
                            )
                        }
                        Text(spOdd(leg.odd), color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.Black)
                    }
                }

                // Méretek
                PlanTitle("Kombinációk mérete", "Több is választható: pl. 2/$free + 3/$free")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..free).forEach { k ->
                        val on = k in validSizes
                        PlanChip(if (k == 1) "Egyesek" else if (k == free) "Kötés $k/$free" else "$k/$free", on) {
                            sizes = if (on) sizes - k else sizes + k
                        }
                    }
                }
                // Sablonok
                PlanTitle("Sablonok", null)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val presets = ArrayList<Pair<String, Set<Int>>>()
                    if (bankers.isEmpty()) SystemBets.NAMED.filter { it.legs == n }.forEach { presets.add(Pair(it.name, it.sizes.toSet())) }
                    if (free >= 3) presets.add(Pair("🛡 Biztonsági", (2..free).toSet()))
                    if (free >= 4) presets.add(Pair("⚖️ Kiegyensúlyozott", (free - 2..free).toSet()))
                    if (free >= 3) presets.add(Pair("🎯 Teljes háló", (1..free).toSet()))
                    presets.forEach { (name, set) ->
                        PlanChip(name, set == validSizes.toSet()) { sizes = set }
                    }
                }
                if (1 in validSizes) {
                    Text(
                        "ℹ️ Egyesek is vannak benne. Ha az irodánál ez egy szelvényen nem megy, add fel külön: az egyeseket egyenként, a többit rendszerként (${SystemBets.label(n, validSizes - 1, bankers.toList())}).",
                        color = colors.secondaryText, fontSize = 11.sp, lineHeight = 15.sp
                    )
                }

                // Tét
                PlanTitle("Tét kombinációnként", null)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(10, 20, 30, 50, 100, 200, 500).forEach { v -> PlanChip("$v Ft", unit == v) { unit = v } }
                }
                // Saját egységtét: bármilyen összeg kombinációnként (pl. 25 Ft)
                var unitText by remember(unit) { mutableStateOf(unit.toString()) }
                androidx.compose.material3.OutlinedTextField(
                    value = unitText,
                    onValueChange = { t ->
                        unitText = t.filter { it.isDigit() }.take(6)
                        unitText.toIntOrNull()?.takeIf { it >= 1 }?.let { unit = it }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Saját tét kombinációnként (Ft)", fontSize = 12.sp) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                )
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.cardBackground).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("kombináció", color = colors.secondaryText, fontSize = 11.sp)
                        Text("$count", color = ThemeSettings.accent, fontSize = 26.sp, fontWeight = FontWeight.Black)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("összes tét", color = colors.secondaryText, fontSize = 11.sp)
                        Text(spMoney(total), color = colors.primaryText, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    }
                }
                if (count > 50) Text("⚠ Sok kombináció: kombinációnként kicsi lesz a tét, és az irodánál is lehet korlát.", color = SP_AMBER, fontSize = 11.sp)

                val c = calc
                if (c != null && validSizes.isNotEmpty()) {
                    // Mi van, ha…
                    if (lost.isNotEmpty()) {
                        val alive = SystemBets.aliveBets(List(n) { it in lost }, validSizes, bankerMask)
                        val rest = SystemBets.payout(odds, List(n) { it !in lost }, validSizes, unit.toDouble(), bankerMask)
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (alive == 0) SP_RED else SP_AMBER).padding(14.dp)
                        ) {
                            Text("Ha " + lost.sorted().joinToString(", ") { letter(it) } + " elbukik:", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("$alive / $count kombináció él még", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black)
                            Text("A többi bejövetelével legfeljebb " + spMoney(rest) + " (tét: " + spMoney(total) + ")", color = Color.White, fontSize = 12.sp)
                        }
                    }
                    // Nyeremény és esély
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(look.head).padding(14.dp)
                    ) {
                        Row {
                            Column(Modifier.weight(1f)) {
                                Text("Nyereség esélye", color = look.headSoft, fontSize = 12.sp)
                                Text("${(c.profitChance * 100).toInt()}%", color = look.onHead, fontSize = 26.sp, fontWeight = FontWeight.Black)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Max. nyeremény", color = look.headSoft, fontSize = 12.sp)
                                Text(spMoney(c.maxReturn), color = look.onHead, fontSize = 18.sp, fontWeight = FontWeight.Black)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(look.onHead.copy(alpha = 0.2f))) {
                            Box(Modifier.fillMaxWidth(c.profitChance.toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(look.onHead))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Várható visszatérés: " + spMoney(c.expectedReturn) + (c.breakEvenWins?.let { " · $it találattól biztosan visszajön a tét" } ?: ""),
                            color = look.headSoft, fontSize = 11.sp
                        )
                    }
                    // Találatok szerint
                    PlanTitle("Találatok szerint", "Nyeremény-tartomány és a modell szerinti esély")
                    for (h in n downTo 0) {
                        val best = c.bestReturnByWins.getOrElse(h) { 0.0 }
                        val worst = c.worstReturnByWins.getOrElse(h) { 0.0 }
                        val p = c.probByWins.getOrElse(h) { 0.0 }
                        if (best <= 0.0 && h > 0 && c.bestReturnByWins.getOrElse(h + 1) { 1.0 } <= 0.0) continue
                        val col = when { worst >= total && total > 0 -> SP_GREEN; best > 0 -> SP_AMBER; else -> SP_RED }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.cardBackground).padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(if (best <= 0.0) "$h vagy kevesebb találat" else "$h találat", color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    when { best <= 0.0 -> "0 Ft"; worst == best -> spMoney(best); else -> spMoney(worst) + " – " + spMoney(best) },
                                    color = col, fontSize = 12.sp, fontWeight = FontWeight.Black
                                )
                            }
                            val shownP = if (best <= 0.0) (0..h).sumOf { c.probByWins.getOrElse(it) { 0.0 } } else p
                            Box(Modifier.width(70.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(colors.chipBackground)) {
                                Box(Modifier.fillMaxWidth(shownP.toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(col))
                            }
                            Text(" ${(shownP * 100).toInt()}%", color = col, fontSize = 12.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
                        }
                        if (best <= 0.0) break
                    }

                    // Kombináció-rács
                    PlanTitle("Kombinációk", "$count db" + if (bets.size > 60) " · az első 60 látszik" else "")
                    bets.take(60).forEach { mask ->
                        val dead = (mask and lostMask) != 0
                        var prod = 1.0
                        for (i in 0 until n) if ((mask shr i) and 1 == 1) prod *= odds[i]
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (dead) SP_RED.copy(alpha = 0.07f) else colors.cardBackground).padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (i in 0 until n) {
                                    val inIt = (mask shr i) and 1 == 1
                                    Box(
                                        Modifier.size(16.dp).clip(CircleShape).background(
                                            when { !inIt -> colors.chipBackground; i in lost -> SP_RED; else -> LEG_COLORS[i % LEG_COLORS.size] }
                                        ),
                                        contentAlignment = Alignment.Center
                                    ) { if (inIt) Text(letter(i), color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Black) }
                                }
                            }
                            Text("×" + spOdd(prod), color = colors.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, textDecoration = if (dead) TextDecoration.LineThrough else null)
                            Text(
                                spMoney(unit * prod), color = if (dead) SP_RED else SP_GREEN, fontSize = 12.sp, fontWeight = FontWeight.Black,
                                modifier = Modifier.width(84.dp), textAlign = TextAlign.End, textDecoration = if (dead) TextDecoration.LineThrough else null
                            )
                        }
                    }
                }

                // Ajánló
                if (recs.isNotEmpty()) {
                    PlanTitle("Melyik a legjobb?", "Ugyanezekre a tippekre, $unit Ft / kombináció")
                    recs.forEach { (title, plan) ->
                        val pc = remember(plan, unit) {
                            val mask = SystemBets.bankerMask(plan.bankers)
                            SystemBets.calc(legs, plan.sizes, unit.toDouble() * SystemBets.countBets(n, plan.sizes, mask), mask)
                        }
                        val active = plan.sizes.toSet() == validSizes.toSet() && plan.bankers.toSet() == bankers
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.cardBackground)
                                .border(if (active) 2.dp else 0.dp, if (active) ThemeSettings.accent else Color.Transparent, RoundedCornerShape(14.dp))
                                .clickable { sizes = plan.sizes.toSet(); bankers = plan.bankers.toSet(); lost = emptySet() }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(title, color = colors.secondaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(planName(n, plan.sizes, plan.bankers), color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.Black)
                                Text("${pc.bets} komb. · " + spMoney(pc.totalStake) + " · max. " + spMoney(pc.maxReturn), color = colors.secondaryText, fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("nyereség", color = colors.secondaryText, fontSize = 10.sp)
                                Text("${(pc.profitChance * 100).toInt()}%", color = ThemeSettings.accent, fontSize = 20.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }
                Text(
                    "Az esélyek a modell becslései, a tippeket függetlennek veszi. Brit irodák Lucky-bónuszait nem számolja.",
                    color = colors.tertiaryText, fontSize = 10.sp, lineHeight = 14.sp
                )
            }
            // Gombok
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(23.dp)).background(colors.chipBackground).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) { Text("Mégse", color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                Box(
                    Modifier.weight(1.4f).height(46.dp).clip(RoundedCornerShape(23.dp)).background(if (validSizes.isEmpty()) colors.chipBackground else ThemeSettings.accent)
                        .clickable(enabled = validSizes.isNotEmpty()) {
                            onApply(SystemBets.Plan(planName(n, validSizes, bankers.toList()), validSizes, bankers.sorted()), unit)
                        },
                    contentAlignment = Alignment.Center
                ) { Text("Alkalmaz a szelvényre", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black) }
            }
        }
    }
}

@Composable
private fun PlanChip(text: String, on: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Text(
        text,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) ThemeSettings.accent else colors.chipBackground)
            .clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 8.dp),
        color = if (on) Color.White else colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
    )
}

@Composable
private fun PlanTitle(title: String, sub: String?) {
    val colors = LocalAppColors.current
    Column {
        Text(title, color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
        if (sub != null) Text(sub, color = colors.secondaryText, fontSize = 11.sp)
    }
}
