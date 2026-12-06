package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.domain.ProSignals
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.repository.ListOddsService
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.BoardEntry
import com.example.tippscores.domain.BoardTrack
import com.example.tippscores.domain.BoardVerdict
import com.example.tippscores.domain.Conviction
import com.example.tippscores.domain.DailyBoard
import com.example.tippscores.domain.DailyBoardBuilder
import com.example.tippscores.domain.MatchSimulation
import com.example.tippscores.domain.ProText
import com.example.tippscores.domain.ScoreSim
import com.example.tippscores.domain.Staking
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val PbGood = Color(0xFF16A34A)
private val PbWarn = Color(0xFFD97706)
private val PbBad = Color(0xFFDC2626)
private val PbInfo = Color(0xFF2563EB)

private fun pbPct(p: Double): String = String.format(Locale.US, "%.0f%%", p * 100)
private fun pbOdds(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')
private fun pbUnits(v: Double): String = String.format(Locale.US, "%.1f", v).replace('.', ',')

internal fun pbTrackLine(t: BoardTrack): String {
    if (t.settled == 0) return "📈 Mérés: még nincs lezárt ajánlás (${t.open} nyitott)."
    val sb = StringBuilder("📈 Eddigi mérés: ${t.hits}/${t.settled} bejött (${pbPct(t.hitPercent / 100.0)}) • modell átlag ${pbPct(t.avgProb)}")
    val y = t.yieldPercent
    if (y != null) {
        sb.append(" • hozam ${if (y >= 0) "+" else ""}${String.format(Locale.US, "%.1f", y).replace('.', ',')}% (${t.oddsCount} szorzós tipp)")
    }
    return sb.toString()
}

private fun pbTone(c: Conviction): Color = when (c) {
    Conviction.STRONG -> PbGood
    Conviction.SOLID -> PbInfo
    Conviction.LEAN -> PbWarn
}

private fun pbVerdictColor(v: BoardVerdict): Color = when (v) {
    BoardVerdict.GO -> PbGood
    BoardVerdict.CAUTION -> PbWarn
    BoardVerdict.SKIP -> Color(0xFF6B7280)
}

/** A tipphez ismert piaci szorzó (a meccslistából): jelenleg csak az 1X2 piacra. */
internal fun marketOddFor(p: AdvisorPick): Double? {
    val o = ListOddsService.get(p.matchId) ?: return null
    return when (p.key) {
        "1X2:H" -> o.home
        "1X2:D" -> o.draw
        "1X2:A" -> o.away
        else -> null
    }
}

@Composable
private fun PbPill(text: String, tone: Color) {
    Surface(shape = RoundedCornerShape(50), color = tone.copy(alpha = 0.15f)) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            color = tone, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1
        )
    }
}

/** Az esély-sáv: az alsó és felső érték közti szakasz színezve. */
@Composable
private fun PbBandBar(low: Double, high: Double, tone: Color, colors: AppColorScheme) {
    val a = low.toFloat().coerceIn(0.001f, 1f)
    val b = (high - low).toFloat().coerceIn(0.01f, 1f)
    val c = (1f - a - b).coerceAtLeast(0.001f)
    val reveal = rememberReveal()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(50))
            .background(colors.chipBackground)
            .revealFromStart(reveal)
    ) {
        Spacer(Modifier.weight(a))
        Box(Modifier.weight(b).fillMaxHeight().background(tone.copy(alpha = 0.8f)))
        Spacer(Modifier.weight(c))
    }
}

@Composable
private fun PbBar(frac: Double, tone: Color, colors: AppColorScheme) {
    val reveal = rememberReveal()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(colors.chipBackground)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(frac.coerceIn(0.02, 1.0).toFloat())
                .fillMaxHeight()
                .revealFromStart(reveal)
                .clip(RoundedCornerShape(50))
                .background(tone)
        )
    }
}

/**
 * A nap ajánlata a lista tetején: Top 3–5 tipp, esély-sávval és tétjavaslattal, a találatok eloszlásával,
 * a napi kitettséggel és a legjobb három tippből álló kombival. Egyetlen, egyszerű kártya (nincs animáció).
 */
@Composable
fun DailyBoardCard(
    board: DailyBoard?,
    bankroll: Double,
    track: BoardTrack?,
    sidelined: Map<String, String>,
    colors: AppColorScheme,
    onOpen: (AdvisorPick) -> Unit,
    onCombo: (List<AdvisorPick>) -> Unit
) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))) {
        Column(
            modifier = Modifier
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(com.example.tippscores.ui.theme.ThemeSettings.accent.copy(alpha = 0.12f), Color.Transparent),
                        startY = 0f,
                        endY = 320f
                    )
                )
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "📌 Napi ajánlat",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp
                )
                if (board != null) PbPill(board.verdict.icon + " " + board.verdict.label, pbVerdictColor(board.verdict))
            }
            if (board == null) {
                Text("Az ajánlat számítása…", color = colors.secondaryText, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            } else {
                Text(board.verdictText, color = colors.secondaryText, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))

                board.entries.forEachIndexed { i, e ->
                    val p = e.pick
                    val tone = pbTone(p.conviction)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .bounceClickable { onOpen(p) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(24.dp).clip(RoundedCornerShape(50)).background(tone),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("${i + 1}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(TeamNames.fix(p.label), color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 2)
                                Text(
                                    (if (p.top5) "⭐ " else "") + "${TeamNames.display(p.home)} – ${TeamNames.display(p.away)} • ${p.status}",
                                    color = colors.tertiaryText, fontSize = 10.sp, maxLines = 1
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(pbPct(p.prob), color = tone, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                Text("sáv ${pbPct(e.low)}–${pbPct(e.high)}", color = colors.tertiaryText, fontSize = 9.sp)
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        PbBandBar(e.low, e.high, tone, colors)
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val st = e.stake
                            PbPill(
                                if (st.units > 0.0) "💰 ${pbUnits(st.units)} egység" else "💰 tét nélkül",
                                if (st.units > 0.0) PbGood else PbWarn
                            )
                            Text(
                                if (st.odds != null) "szorzó ${pbOdds(st.odds)} • előny ${pbPct(st.edge ?: 0.0)}"
                                else "belépő szorzó ≥ ${pbOdds(st.minOdds)}",
                                color = colors.tertiaryText, fontSize = 10.sp
                            )
                        }
                        e.trend?.takeIf { kotlin.math.abs(it) >= 0.03 }?.let { t ->
                            Text(
                                (if (t < 0) "📉 odds ${pbPct(-t)}-kal esett: a piac mellénk áll" else "📈 odds ${pbPct(t)}-kal nőtt: a piac ellenünk mozog"),
                                color = if (t < 0) PbGood else PbWarn, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        sidelined[p.matchId]?.let {
                            Text("🩹 $it", color = PbWarn, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }

                board.portfolio?.let { pf ->
                    Spacer(Modifier.height(14.dp))
                    Text("📊 A nap együtt (Monte Carlo)", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text(
                        "Várható találat: ${pbUnits(pf.expectedHits)} / ${board.entries.size} • legalább fele: ${pbPct(pf.pAtLeastHalf)} • " +
                            "mind: ${pbPct(pf.pAll)} • egy sem: ${pbPct(pf.pNone)}",
                        color = colors.secondaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp)
                    )
                    val maxP = (pf.hitDist.maxOrNull() ?: 1.0).coerceAtLeast(0.01)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        pf.hitDist.forEachIndexed { k, pk ->
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(pbPct(pk), color = colors.tertiaryText, fontSize = 8.sp)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height((26f * (pk / maxP).toFloat()).coerceAtLeast(2f).dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (k * 2 >= board.entries.size) PbGood.copy(alpha = 0.7f) else colors.chipBackground)
                                )
                                Text("$k", color = colors.tertiaryText, fontSize = 9.sp)
                            }
                        }
                    }
                    Text(
                        "Napi összes tét: ${pbUnits(pf.totalUnits)} egység" +
                            (if (bankroll > 0.0) {
                                val ft = Math.round(bankroll * pf.totalUnits * Staking.UNIT / 100.0) * 100
                                " ≈ ${String.format(Locale.US, "%,d", ft).replace(',', ' ')} Ft"
                            } else " (1 egység = a keret 1%-a; add meg a keretet a Szelvény fülön)") +
                            " • a napi keret ${pbUnits(Staking.DAILY_CAP_UNITS)} egység",
                        color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp)
                    )
                }

                if (board.combo.size >= 2) {
                    Spacer(Modifier.height(12.dp))
                    Text("🛡️ Kombi: a legbiztosabb ${board.combo.size}", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    board.combo.forEach { e ->
                        Text(
                            "• ${TeamNames.fix(e.pick.label)} – ${TeamNames.display(e.pick.home)} (${pbPct(e.pick.prob)})",
                            color = colors.secondaryText, fontSize = 10.sp, maxLines = 1
                        )
                    }
                    val comboProb = board.combo.fold(1.0) { acc, e -> acc * e.pick.prob }
                    Text(
                        "Együttes esély ${pbPct(comboProb)} • reális szorzó ${pbOdds(1.0 / comboProb.coerceAtLeast(0.001))} (csak efölött éri meg)",
                        color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp)
                    )
                    if (board.combo.all { it.pick.slipMarket != null }) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            modifier = Modifier.bounceClickable { onCombo(board.combo.map { it.pick }) },
                            shape = RoundedCornerShape(50),
                            color = ThemeSettings.accent
                        ) {
                            Text(
                                "➕ Mind a szelvényre",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp
                            )
                        }
                    }
                }

                if (track != null) {
                    Text(
                        pbTrackLine(track),
                        color = colors.secondaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp)
                    )
                }
                Text(
                    "Statisztikai becslés, nem garancia. A tét mindig az óvatos (sáv alsó) esélyből jön; veszteséget sem a modell, sem a tét nem zár ki.",
                    color = colors.tertiaryText, fontSize = 9.sp, modifier = Modifier.padding(top = 10.dp)
                )
            }
        }
    }
}

/** Egy tipp „profi kártyája”: esély-sáv, szimuláció, tét, kockázatok és szöveges elemzés. */
@Composable
fun ProPickDialog(
    pick: AdvisorPick,
    sidelined: String?,
    bankroll: Double,
    colors: AppColorScheme,
    onDismiss: () -> Unit,
    onSlip: () -> Unit
) {
    val sim by produceState<MatchSimulation?>(null, pick.fullKey) {
        value = withContext(Dispatchers.Default) {
            try {
                ScoreSim.forPick(pick)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }
    // Oddsmozgás a naplóból (háttérszálon olvassuk)
    val appContext = LocalContext.current.applicationContext
    val trend by produceState<Double?>(null, pick.fullKey) {
        value = withContext(Dispatchers.IO) {
            try {
                ProSignals.oddsTrend(OddsHistoryStore.points(appContext, pick.matchId), pick.slipMarket, pick.slipOutcome)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }
    val simBand = sim?.picks?.get(pick.key)
    val band = DailyBoardBuilder.band(pick, simBand)
    val low = band.first
    val high = band.second
    val tone = pbTone(pick.conviction)

    var oddsText by remember(pick.fullKey) {
        mutableStateOf(marketOddFor(pick)?.let { String.format(Locale.US, "%.2f", it).replace('.', ',') } ?: "")
    }
    val odds = oddsText.replace(',', '.').toDoubleOrNull()
    val stake = Staking.advise(low, pick.quality, odds)
    val risks = DailyBoardBuilder.risks(pick, low, high, sidelined, trend)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(TeamNames.fix(pick.label), fontSize = 15.sp) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("${TeamNames.display(pick.home)} – ${TeamNames.display(pick.away)} • ${pick.leagueLabel}", color = colors.tertiaryText, fontSize = 11.sp)
                Spacer(Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Esély (kalibrált)", color = colors.tertiaryText, fontSize = 10.sp)
                        Text(pbPct(pick.prob), color = tone, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Reális szorzó ${pbOdds(pick.fairOdds)}", color = colors.secondaryText, fontSize = 11.sp)
                        Text("Belépő szint ≥ ${pbOdds(stake.minOdds)}", color = PbGood, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                PbBandBar(low, high, tone, colors)
                Text(
                    "Bizonytalansági sáv: ${pbPct(low)} – ${pbPct(high)}" +
                        (if (simBand == null) " (becslés)" else " (szimulált)") +
                        " • bizalom ${pick.confidence}/100 • adat ${pick.quality}/100",
                    color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp)
                )

                Spacer(Modifier.height(12.dp))
                Text("💰 Tét", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                OutlinedTextField(
                    value = oddsText,
                    onValueChange = { oddsText = it },
                    label = { Text("Az irodánál látott szorzó (pl. 1,85)", fontSize = 11.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                val stakeText = if (odds == null || odds <= 1.0) {
                    if (stake.units > 0.0) "Szorzó nélkül: ${pbUnits(stake.units)} egység (bizalmi alapú). Írd be a szorzót a pontos Kelly-tétért."
                    else "Az óvatos esély alapján tét nem javasolt."
                } else if (stake.units <= 0.0) {
                    "Ezen a szorzón az óvatos esély mellett nincs előny (${pbPct(stake.edge ?: 0.0)}): ne tedd meg."
                } else {
                    "Előny: +${pbPct(stake.edge ?: 0.0)} • negyed Kelly: ${pbUnits(stake.units)} egység (a keret ${pbUnits(stake.units)}%-a)" +
                        (if (bankroll > 0.0) {
                            val ft = Math.round(bankroll * stake.fraction / 100.0) * 100
                            " ≈ ${String.format(Locale.US, "%,d", ft).replace(',', ' ')} Ft"
                        } else "")
                }
                Text(
                    stakeText,
                    color = if (odds != null && odds > 1.0 && stake.units <= 0.0) PbBad else colors.secondaryText,
                    fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)
                )

                val s = sim
                Spacer(Modifier.height(12.dp))
                Text("🎲 Monte Carlo szimuláció", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (s == null) {
                    Text(
                        if (pick.expHome > 0.0) "Szimuláció készül…" else "Ehhez a piachoz (szöglet / lap) nincs gólszimuláció.",
                        color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp)
                    )
                } else {
                    Text(
                        "1X2: hazai ${pbPct(s.homeWin)} • döntetlen ${pbPct(s.draw)} • vendég ${pbPct(s.awayWin)}",
                        color = colors.secondaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp)
                    )
                    Text(
                        "Gólok: 1,5 felett ${pbPct(s.over15)} • 2,5 felett ${pbPct(s.over25)} • 3,5 felett ${pbPct(s.over35)} • mindkét csapat gól ${pbPct(s.btts)}",
                        color = colors.secondaryText, fontSize = 10.sp
                    )
                    Text("Legvalószínűbb végeredmények:", color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
                    val maxS = (s.topScores.maxOfOrNull { it.prob } ?: 0.1).coerceAtLeast(0.01)
                    s.topScores.forEach { sc ->
                        Row(modifier = Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${sc.home}–${sc.away}", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.width(34.dp))
                            Box(modifier = Modifier.weight(1f)) { PbBar(sc.prob / maxS, PbInfo, colors) }
                            Text(pbPct(sc.prob), color = colors.secondaryText, fontSize = 10.sp, modifier = Modifier.padding(start = 8.dp).width(34.dp))
                        }
                    }
                    Text(
                        "${s.samples} lejátszott meccs, ${s.draws} bizonytalansági húzás (a várható gólok szórása ±${pbPct(s.sigma)}).",
                        color = colors.tertiaryText, fontSize = 9.sp, modifier = Modifier.padding(top = 6.dp)
                    )
                }

                if (risks.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("⚠ Kockázatok", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    risks.forEach { Text("• $it", color = PbWarn, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp)) }
                }

                Spacer(Modifier.height(12.dp))
                Text("🔎 Miért ezt?", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                ProText.why(pick, low, high, trend, sim).forEach {
                    Text("• $it", color = colors.secondaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                }

                Spacer(Modifier.height(12.dp))
                Text("🧠 Elemzés", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text(
                    ProText.summary(pick, low, high, stake, sim),
                    color = colors.secondaryText, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)
                )
                if (pick.reasons.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    pick.reasons
                        .filter { !it.startsWith(ProSignals.TAG_FORM) && !it.startsWith(ProSignals.TAG_ABSENCE) }
                        .forEach { Text("• $it", color = colors.tertiaryText, fontSize = 10.sp) }
                }
            }
        },
        confirmButton = {
            if (pick.slipMarket != null) TextButton(onClick = onSlip) { Text("➕ Szelvényre") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Bezár") } }
    )
}
