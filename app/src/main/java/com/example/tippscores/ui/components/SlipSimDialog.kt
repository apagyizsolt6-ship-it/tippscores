package com.example.tippscores.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.tippscores.data.local.SimSettings
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.MatchSim
import com.example.tippscores.domain.SlipSim
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val SS_GREEN = Color(0xFF16A34A)
private val SS_RED = Color(0xFFDC2626)
private val SS_PURPLE = Color(0xFF7C3AED)
private val SS_BLUE = Color(0xFF2563EB)
private val SS_AMBER = Color(0xFFD97706)

private fun ssPct(v: Double): String = String.format(Locale.US, "%.1f", v * 100).replace('.', ',') + "%"
private fun ssNum(n: Long): String = String.format(Locale.US, "%,d", n).replace(',', ' ')

/**
 * A szelvény egyben lejátszva: mekkora eséllyel jön be az egész kötés, lábanként mennyi az esély,
 * és mennyit ér reálisan. [placed] = már feladott szelvény (élőben az aktuális állásból számol).
 */
@Composable
fun SlipSimDialog(
    legs: List<SlipLeg>,
    stake: Int,
    combinedOdd: Double,
    matches: List<Match>,
    title: String,
    placed: Boolean,
    system: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    LaunchedEffect(Unit) { SimSettings.load(context) }
    val runs = SimSettings.runs
    var round by remember { mutableIntStateOf(0) }
    var done by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<SlipSim.Result?>(null) }
    val byId = remember(matches) { matches.associateBy { it.id } }

    val liveSig = slipLiveSig(legs, byId)
    val anyLive = legs.any { byId[it.matchId]?.isLive == true }
    val useRuns = if (placed && anyLive) minOf(runs, MatchSim.LIVE_MAX) else runs

    LaunchedEffect(useRuns, round, if (placed) liveSig else "") {
        running = true
        done = 0
        val r = withContext(Dispatchers.Default) { simulateSlip(context, legs, byId, useRuns) { done = it } }
        result = r
        running = false
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.94f)
                .background(colors.cardBackground, RoundedCornerShape(22.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("🎲 Szelvény-szimuláció", color = colors.primaryText, fontSize = 18.sp, fontWeight = FontWeight.Black)
            Text(title, color = colors.secondaryText, fontSize = 12.sp)
            if (placed && anyLive) {
                Text("🔴 Élő: minden gólnál és percváltásnál magától újraszámol (legfeljebb ${ssNum(MatchSim.LIVE_MAX.toLong())} lejátszással).", color = colors.secondaryText, fontSize = 11.sp)
            }

            // Lejátszások száma (a meccs-szimulátorral közös beállítás)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MatchSim.RUN_OPTIONS.forEach { n ->
                    val on = n == runs
                    Box(
                        Modifier.weight(1f).height(30.dp)
                            .background(if (on) ThemeSettings.accent else colors.chipBackground, RoundedCornerShape(15.dp))
                            .clickable(enabled = !running) { SimSettings.setRuns(context, n) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${n / 1000} e", color = if (on) Color.White else colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            val r = result
            // Nagy szám: az egész szelvény esélye
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(SS_PURPLE, SS_BLUE)), RoundedCornerShape(18.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(if (system) "Teljes találat esélye" else "A szelvény bejövésének esélye", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                Text(
                    if (running || r == null) "${ssNum(done.toLong())} / ${ssNum(useRuns.toLong())}" else ssPct(r.chance),
                    color = Color.White, fontSize = if (running) 22.sp else 40.sp, fontWeight = FontWeight.Black
                )
                if (!running && r != null && r.chance > 0.0) {
                    val oneIn = 1.0 / r.chance
                    Text(
                        if (oneIn < 1.05) "szinte biztos" else "kb. minden ${String.format(Locale.US, "%.1f", oneIn).replace('.', ',')}. alkalommal jönne be",
                        color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(3.dp))) {
                    val f = if (running) done.toFloat() / useRuns.coerceAtLeast(1) else (r?.chance ?: 0.0).toFloat()
                    Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White, RoundedCornerShape(3.dp)))
                }
            }

            if (r != null && !running) {
                // Összefüggés
                Row(Modifier.fillMaxWidth().background(colors.chipBackground, RoundedCornerShape(12.dp)).padding(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Ha a lábak függetlenek lennének", color = colors.secondaryText, fontSize = 11.sp)
                        Text(ssPct(r.independent), color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text("Összefüggés hatása", color = colors.secondaryText, fontSize = 11.sp)
                        val diff = (r.chance - r.independent) * 100
                        Text(
                            (if (diff >= 0) "+" else "") + String.format(Locale.US, "%.1f", diff).replace('.', ',') + " pont",
                            color = if (diff >= 0.3) SS_GREEN else if (diff <= -0.3) SS_RED else colors.primaryText,
                            fontSize = 15.sp, fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                if (r.linked) {
                    Text("🔗 Van több láb ugyanarra a meccsre: ezek együtt mozognak, a szimuláció ezt beszámítja.", color = colors.secondaryText, fontSize = 11.sp)
                }

                // Érték
                if (!system && stake > 0) {
                    val payout = stake * combinedOdd
                    val fair = payout * r.chance
                    Row(Modifier.fillMaxWidth().background(SS_AMBER.copy(alpha = 0.10f), RoundedCornerShape(12.dp)).padding(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Lehetséges nyeremény", color = colors.secondaryText, fontSize = 11.sp)
                            Text("${ssNum(payout.toLong())} Ft", color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(if (placed) "Reális értéke most" else "Várható visszatérés", color = colors.secondaryText, fontSize = 11.sp)
                            Text("${ssNum(fair.toLong())} Ft", color = if (fair >= stake) SS_GREEN else SS_AMBER, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            Text("a tét ${String.format(Locale.US, "%.0f", fair / stake * 100)}%-a", color = colors.secondaryText, fontSize = 10.sp)
                        }
                    }
                    if (placed) {
                        Text("Ha az iroda ennél jóval kevesebbet kínál kiszállásra, az nem jó üzlet. Ha többet, érdemes elgondolkodni rajta.", color = colors.secondaryText, fontSize = 11.sp)
                    }
                }

                // Lábak
                Text("Lábanként", color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                val openIdx = legs.indices.filter { r.modes[it] != SlipSim.Mode.DONE }
                val weakest = openIdx.minByOrNull { r.legChance[it] }
                legs.forEachIndexed { i, leg ->
                    val p = r.legChance[i]
                    val mode = r.modes[i]
                    val tag = when {
                        mode == SlipSim.Mode.DONE && p >= 0.5 -> "✅ bejött"
                        mode == SlipSim.Mode.DONE -> "❌ elbukott"
                        mode == SlipSim.Mode.SCORE -> "🎲 lejátszva"
                        else -> "≈ saját esély"
                    }
                    val barColor = when {
                        mode == SlipSim.Mode.DONE && p >= 0.5 -> SS_GREEN
                        mode == SlipSim.Mode.DONE -> SS_RED
                        i == weakest && openIdx.size > 1 -> SS_AMBER
                        else -> SS_PURPLE
                    }
                    Column(Modifier.padding(vertical = 3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text("${leg.outcome} · $tag" + if (i == weakest && openIdx.size > 1) " · ⚠ leggyengébb" else "", color = colors.secondaryText, fontSize = 11.sp, maxLines = 1)
                            }
                            Text(ssPct(p), color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.height(3.dp))
                        Box(Modifier.fillMaxWidth().height(7.dp).background(colors.chipBackground, RoundedCornerShape(4.dp))) {
                            Box(Modifier.fillMaxWidth(p.toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(barColor, RoundedCornerShape(4.dp)))
                        }
                    }
                }

                // Hány láb jön be
                if (legs.size >= 2) {
                    Text("Hány láb jön be?", color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    val n = legs.size
                    val maxH = r.hits.max().coerceAtLeast(0.0001)
                    for (k in n downTo maxOf(0, n - 4)) {
                        val v = r.hits[k]
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                            Text(
                                when (k) { n -> "Mind ($n)"; n - 1 -> "1 hiányzik"; else -> "${n - k} hiányzik" },
                                color = colors.primaryText, fontSize = 12.sp, modifier = Modifier.width(88.dp)
                            )
                            Box(Modifier.weight(1f).height(10.dp).background(colors.chipBackground, RoundedCornerShape(5.dp))) {
                                Box(
                                    Modifier.fillMaxWidth((v / maxH).toFloat().coerceIn(0f, 1f)).fillMaxHeight()
                                        .background(if (k == n) SS_GREEN else if (k == n - 1) SS_AMBER else colors.tertiaryText, RoundedCornerShape(5.dp))
                                )
                            }
                            Text(ssPct(v), color = colors.secondaryText, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.width(54.dp))
                        }
                    }
                    if (n >= 2 && r.hits[n - 1] > r.hits[n]) {
                        Text("Nagyobb az esélye, hogy pont egy lábon csúszik el, mint hogy bejön.", color = colors.secondaryText, fontSize = 11.sp)
                    }
                }
                Text(
                    "Az élő meccseknél az aktuális állásból számol. A „saját esély” lábak (pl. szöglet, lap, más napi meccs) a tipp esélyével, külön számítanak.",
                    color = colors.tertiaryText, fontSize = 10.sp, lineHeight = 14.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).height(42.dp).background(colors.chipBackground, RoundedCornerShape(21.dp))
                        .clickable(enabled = !running) { round++ },
                    contentAlignment = Alignment.Center
                ) { Text("↻ Újra", color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                Box(
                    Modifier.weight(1f).height(42.dp).background(ThemeSettings.accent, RoundedCornerShape(21.dp)).clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) { Text("Bezár", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** Az élő állapot ujjlenyomata: ha változik (perc, gól), újra kell számolni. */
internal fun slipLiveSig(legs: List<SlipLeg>, byId: Map<String, Match>): String =
    legs.joinToString("|") { leg -> byId[leg.matchId]?.let { "${it.status}${it.homeScore}${it.awayScore}" } ?: "-" }

/** A szelvény lejátszása: élő meccsnél az aktuális állásból, lefújt meccsnél a végeredménnyel. */
internal fun simulateSlip(
    context: android.content.Context,
    legs: List<SlipLeg>,
    byId: Map<String, Match>,
    runs: Int,
    progress: (Int) -> Unit = {}
): SlipSim.Result? {
    val inputs = HashMap<String, MatchSim.Input>()
    val simLegs = legs.map { leg ->
        val m = byId[leg.matchId]
        val finished = m != null && TipStore.isFinishedStatus(m.status)
        if (m != null && !finished && leg.won == null && !leg.voided && !inputs.containsKey(m.id)) {
            simInputFor(context, m)?.let { inputs[m.id] = it }
        }
        SlipSim.Leg(
            matchId = leg.matchId, market = leg.market, outcome = leg.outcome,
            prob = leg.modelProb.takeIf { it in 0.0..1.0 } ?: (1.0 / leg.odd.coerceAtLeast(1.01)),
            decided = if (leg.voided) true else leg.won,
            finalHome = if (finished) m?.homeScore else null,
            finalAway = if (finished) m?.awayScore else null
        )
    }
    return SlipSim.run(simLegs, inputs, { mk, oc, h, a -> SlipStore.evaluate(mk, oc, h, a) }, runs, progress = progress)
}

/** Nyitott szelvény szimulált esélye a kártyán: élőben magától frissül. null = még számol. */
@Composable
internal fun rememberSlipSimChance(slip: com.example.tippscores.data.local.Slip, matches: List<Match>): Double? {
    val context = LocalContext.current
    val byId = remember(matches) { matches.associateBy { it.id } }
    val sig = slipLiveSig(slip.legs, byId)
    var chance by remember(slip.id) { mutableStateOf<Double?>(null) }
    LaunchedEffect(slip.id, slip.legs, sig) {
        val r = withContext(Dispatchers.Default) { runCatching { simulateSlip(context, slip.legs, byId, MatchSim.LIVE_MAX) }.getOrNull() }
        if (r != null) chance = r.chance
    }
    return chance
}
