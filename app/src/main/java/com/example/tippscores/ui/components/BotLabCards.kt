package com.example.tippscores.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.BotStore
import com.example.tippscores.data.local.PaperStore
import com.example.tippscores.data.local.ValueFilterStore
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.data.repository.ValueScanService
import com.example.tippscores.domain.BotEngine
import com.example.tippscores.domain.RuleResult
import com.example.tippscores.domain.SearchOutcome
import com.example.tippscores.domain.StrategyLab
import com.example.tippscores.domain.StrategyResult
import com.example.tippscores.notifications.BotRunner
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val BotGood = Color(0xFF16A34A)
private val BotBad = Color(0xFFDC2626)
private val BotWarn = Color(0xFFD97706)

private fun botFt(v: Double): String =
    String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"

private fun botSigned(v: Double, decimals: Int = 1): String =
    (if (v >= 0) "+" else "") + String.format(Locale.US, "%.${decimals}f", v)

@Composable
private fun BotChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) ThemeSettings.accent else colors.chipBackground
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            color = if (selected) Color.White else colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun BotButton(text: String, filled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (filled) ThemeSettings.accent else colors.chipBackground
    ) {
        Text(
            text,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 9.dp, horizontal = 8.dp),
            color = if (filled) Color.White else colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            textAlign = TextAlign.Center
        )
    }
}

/** A keret-görbe kis vonaldiagramja. */
@Composable
private fun CurveSpark(values: List<Double>, color: Color) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
    ) {
        if (values.size >= 2) {
            val lo = values.min()
            val hi = values.max()
            val range = (hi - lo).coerceAtLeast(1e-6)
            val path = Path()
            values.forEachIndexed { i, v ->
                val x = size.width * i / (values.size - 1)
                val y = size.height - ((v - lo) / range).toFloat() * size.height
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(width = 3f))
        }
    }
}

// ============================================================
// Bot mód
// ============================================================

/** Napi szelvényjavaslat a választott szabály szerint: papíron mindig követve, leadni csak te adod jóvá. */
@Composable
fun BotCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }

    val store = remember { BotStore(context) }
    val config = remember(version, tick) { store.config() }
    val plan = remember(version, tick) { store.plan() }
    val paper = remember(version, tick) {
        try {
            PaperStore(context).stats()
        } catch (_: Exception) {
            null
        }
    }
    val bankroll = remember(version, tick) { BotRunner.bankroll(context) }
    val bankrollMissing = config.kelly && bankroll <= 0.0

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "🤖 Bot mód",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Switch(
                    checked = config.enabled,
                    onCheckedChange = {
                        store.saveConfig(config.copy(enabled = it))
                        tick++
                    }
                )
            }
            Text(
                "Naponta egyszer, a friss értékes tippekből a szabályod szerint szelvényt javasol, és értesít. " +
                    "A javaslatot papíron mindig követi, leadni csak te adod jóvá. Nem fogad helyetted.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )

            Spacer(Modifier.height(8.dp))
            Text("Szabály: " + config.rule.describe(), color = colors.secondaryText, fontSize = 11.sp)
            Text(
                "A szabályt a Stratégia-laborból vagy az alapértékből (érték ≥ 5%) kaphatja.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Lábak:", color = colors.tertiaryText, fontSize = 11.sp)
                (1..4).forEach { n ->
                    BotChip("$n", config.legs == n) {
                        store.saveConfig(config.copy(legs = n))
                        tick++
                    }
                }
                Text("Tét:", color = colors.tertiaryText, fontSize = 11.sp)
                BotChip("Kelly", config.kelly) {
                    store.saveConfig(config.copy(kelly = true))
                    tick++
                }
                listOf(500, 1000, 2000).forEach { amount ->
                    BotChip("$amount", !config.kelly && config.flatStake == amount) {
                        store.saveConfig(config.copy(kelly = false, flatStake = amount))
                        tick++
                    }
                }
            }
            if (bankrollMissing) {
                Text(
                    "⚠ A Kelly-tét a kerethez kötött: állíts be keretet, vagy válassz fix tétet.",
                    modifier = Modifier.padding(top = 6.dp),
                    color = BotWarn,
                    fontSize = 10.sp
                )
            }

            Spacer(Modifier.height(10.dp))
            if (plan != null) {
                Text(
                    "Mai javaslat (" + plan.day + ")",
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
                plan.legs.forEach { leg ->
                    Text(
                        "• " + leg.homeTeam + " – " + leg.awayTeam + ": " + leg.label + " @" +
                            String.format(Locale.US, "%.2f", leg.odd),
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                }
                Text(
                    "Szorzó @" + String.format(Locale.US, "%.2f", plan.combinedOdd) +
                        " • esély " + String.format(Locale.US, "%.0f%%", plan.chance * 100) +
                        " • várható érték " + botSigned(plan.edge * 100, 0) + "% • tét " + botFt(plan.stake.toDouble()),
                    modifier = Modifier.padding(top = 4.dp),
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
                when (plan.status) {
                    BotEngine.STATUS_PENDING -> {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BotButton("✅ Leadom a szelvények közé", true, Modifier.weight(1f)) {
                                val slip = store.approve()
                                message = if (slip != null) "A szelvény bekerült a Szelvény fülre." else "Nem sikerült leadni."
                                tick++
                            }
                            BotButton("Elvetem", false, Modifier.weight(0.5f)) {
                                store.dismiss()
                                tick++
                            }
                        }
                    }
                    BotEngine.STATUS_APPROVED -> Text(
                        "✅ Leadva a szelvények közé.",
                        modifier = Modifier.padding(top = 4.dp),
                        color = BotGood,
                        fontSize = 11.sp
                    )
                    else -> Text(
                        "Elvetve (papíron tovább követjük).",
                        modifier = Modifier.padding(top = 4.dp),
                        color = colors.tertiaryText,
                        fontSize = 11.sp
                    )
                }
            } else {
                Text(
                    "Még nincs javaslat. A Bot a következő értékes tipp-keresés után készít egyet.",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            }

            Spacer(Modifier.height(8.dp))
            BotButton("⚡ Javaslat most (a legutóbbi keresésből)", false, Modifier.fillMaxWidth()) {
                val tips = ValueScanService.lastTips()
                message = when {
                    tips.isEmpty() -> "Nincs friss keresés: nyisd meg az Értékes tippek fület."
                    BotRunner.run(context, tips, force = true, notify = false) -> "Új javaslat készült."
                    else -> "A szabályodnak most egyetlen tipp sem felel meg (vagy nincs tét: ellenőrizd a keretet)."
                }
                tick++
            }
            message?.let {
                Text(it, modifier = Modifier.padding(top = 4.dp), color = colors.secondaryText, fontSize = 10.sp)
            }

            if (paper != null && paper.total > 0) {
                Spacer(Modifier.height(10.dp))
                Text("📝 Papír-teljesítmény", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Text(
                    "${paper.settled} lezárt szelvény, ${paper.won} nyert (" +
                        String.format(Locale.US, "%.0f", paper.hitPercent) + "%), ${paper.open} nyitott",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
                if (paper.settled > 0) {
                    Text(
                        botSigned(paper.profit, 0) + " Ft • ROI " + botSigned(paper.roiPercent) + "%",
                        color = if (paper.profit >= 0) BotGood else BotBad,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    if (paper.settled < 20) {
                        Text(
                            "Kevés a minta (20 lezárt szelvény alatt az eredmény főleg szerencse).",
                            color = colors.tertiaryText,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }
}

// ============================================================
// Stratégia-labor
// ============================================================

/** A naplózott értékes tippeken kipróbál szabályokat, és külön mutatja, mi igazolódott az „új” tippeken. */
@Composable
fun StrategyLabCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var outcome by remember(version) { mutableStateOf<SearchOutcome?>(null) }
    var running by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("🧪 Stratégia-labor", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Szabályokat próbál ki a naplózott tippjeiden (érték, szorzósáv, piac, megbízhatóság). A legjobbat " +
                    "az első 70%-on választja, és az utolsó 30%-on, vagyis a „jövőben” mutatja meg, mit hozott volna. " +
                    "A próba oszlop a mérvadó: a tanító szakasz eredménye mindig szépített.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(8.dp))

            BotButton(if (running) "Keresés…" else "🔎 Szabálykeresés indítása", true, Modifier.fillMaxWidth()) {
                if (!running) {
                    running = true
                    scope.launch {
                        val tips = ValueTipLogStore(context).all()
                        outcome = try {
                            withContext(Dispatchers.Default) { StrategyLab.search(tips) }
                        } catch (_: Exception) {
                            null
                        }
                        running = false
                    }
                }
            }

            val result = outcome
            if (result != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "${result.settled} lezárt tipp • alap (minden tipp): ROI " + botSigned(result.baseline.roiPercent) +
                        "%, ${result.baseline.bets} fogadás",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
                if (!result.enoughData) {
                    Text(
                        "Legalább ${StrategyLab.MIN_SETTLED} lezárt tipp kell a megbízható kereséshez. Nyisd meg " +
                            "gyakrabban az Értékes tippeket, és hagyd futni a háttér-ellenőrzést.",
                        modifier = Modifier.padding(top = 4.dp),
                        color = BotWarn,
                        fontSize = 11.sp
                    )
                } else if (result.results.isEmpty()) {
                    Text("Egyetlen szabály sem ad elég fogadást.", color = colors.secondaryText, fontSize = 11.sp)
                } else {
                    result.results.forEachIndexed { index, r ->
                        Spacer(Modifier.height(10.dp))
                        RuleBlock(index + 1, r) { kind ->
                            message = when (kind) {
                                0 -> {
                                    ValueFilterStore(context).save(r.rule.toFilter())
                                    "A szabály beállítva szűrőnek az Értékes tippeken."
                                }
                                else -> {
                                    val store = BotStore(context)
                                    store.saveConfig(store.config().copy(rule = r.rule))
                                    "A szabály a Bot szabálya lett."
                                }
                            }
                        }
                    }
                }
            }
            message?.let {
                Text(it, modifier = Modifier.padding(top = 8.dp), color = colors.secondaryText, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun RuleBlock(rank: Int, r: RuleResult, onAction: (Int) -> Unit) {
    val colors = LocalAppColors.current
    Column {
        Text("$rank. " + r.rule.describe(), color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        LabResultLine("Tanító", r.train, colors.secondaryText)
        val verdictColor = if (r.test.bets >= 10 && r.test.roiPercent > 0) BotGood else BotWarn
        LabResultLine("Próba", r.test, verdictColor)
        Text(
            when {
                r.test.bets < 10 -> "⚠ A próba túl kevés fogadást tartalmaz."
                r.test.roiPercent > 0 -> "✅ A próbán is nyereséges."
                else -> "⚠ A próbán nem igazolódott: valószínűleg a minta zaja."
            },
            color = verdictColor,
            fontSize = 10.sp
        )
        CurveSpark(r.all.curve, if (r.all.profit >= 0) BotGood else BotBad)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotButton("Szűrőnek", false, Modifier.weight(1f)) { onAction(0) }
            BotButton("Bot szabálya", false, Modifier.weight(1f)) { onAction(1) }
        }
    }
}

@Composable
private fun LabResultLine(label: String, r: StrategyResult, color: Color) {
    Text(
        "$label: ${r.bets} fogadás • találat " + String.format(Locale.US, "%.0f", r.hitPercent) + "% • ROI " +
            botSigned(r.roiPercent) + "% (±" + String.format(Locale.US, "%.0f", r.roiStdErrPct) + ") • visszaesés " +
            String.format(Locale.US, "%.0f", r.maxDrawdownPct) + "%",
        color = color,
        fontSize = 10.sp
    )
}
