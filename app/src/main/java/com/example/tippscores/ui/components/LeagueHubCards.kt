package com.example.tippscores.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.PredictionLogStore
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.repository.SeasonHistoryService
import com.example.tippscores.domain.HistoryPriors
import com.example.tippscores.domain.IndexedHistory
import com.example.tippscores.domain.LeagueHub
import com.example.tippscores.domain.TeamStrength
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.launch
import java.util.Locale

private val HubGood = Color(0xFF16A34A)
private val HubBad = Color(0xFFDC2626)

private fun hubPct(v: Double): String = String.format(Locale.US, "%.0f", v) + "%"
private fun hubSigned(v: Double): String = (if (v >= 0) "+" else "") + String.format(Locale.US, "%.1f", v) + "%"
private fun hubUnits(v: Double): String = (if (v >= 0) "+" else "") + String.format(Locale.US, "%.1f", v) + " egység"

/** A bajnokság „főoldala”: profil, idei és előző szezon, csapaterősség és a saját eredményeid. */
@Composable
fun LeagueHubContent(
    leagueId: String,
    leagueName: String,
    standings: List<StandingRow>?,
    leagueMatches: List<Match>
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    val history = remember(leagueId, tick) { HistoryPriors.get(leagueId) }
    val league = history?.league
    val mine = remember(leagueId, leagueName, tick) {
        try {
            LeagueHub.mine(
                leagueName,
                PredictionLogStore(context).all(),
                ValueTipLogStore(context).all(),
                SlipStore(context).slips()
            )
        } catch (_: Exception) {
            null
        }
    }
    val current = remember(standings) { LeagueHub.currentGoalsPerTeam(standings) }
    val strengths = remember(league, standings) { LeagueHub.strengths(league, standings) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {

        HubCard {
            Text("Ma ebben a bajnokságban", color = colors.secondaryText, fontSize = 10.sp)
            Text(
                if (leagueMatches.isEmpty()) "Nincs mérkőzés a kiválasztott napon"
                else "${leagueMatches.size} mérkőzés a kiválasztott napon (lásd: Mai meccsek fül)",
                color = colors.primaryText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            )
        }

        if (league == null || history == null) {
            HubCard {
                Text("📚 Nincs még szezon-adat ehhez a bajnoksághoz", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    "A profil, a csapaterősség és a hosszú távú arányok az előző szezonok meccseiből készülnek.",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (!loading) {
                                loading = true
                                note = null
                                scope.launch {
                                    val n = try {
                                        SeasonHistoryService.refreshIfDue(context, listOf(leagueId), maxLeagues = 1, force = true)
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        -1
                                    }
                                    note = if (n > 0) "Letöltve." else "Nem sikerült (kevés lezárt szezon vagy nincs API-kulcs / keret)."
                                    loading = false
                                    tick++
                                }
                            }
                        },
                    shape = RoundedCornerShape(10.dp),
                    color = ThemeSettings.accent
                ) {
                    Text(
                        if (loading) "Letöltés…" else "📥 Szezon-adat letöltése",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
                note?.let { Text(it, modifier = Modifier.padding(top = 6.dp), color = colors.secondaryText, fontSize = 10.sp) }
            }
        } else {
            val tags = LeagueHub.profileTags(league)
            HubCard {
                Text("🧭 Liga-profil", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    league.seasons.joinToString(", ") + " • ${league.matches} meccs",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(6.dp))
                if (tags.isEmpty()) {
                    Text("Átlagos bajnokság, nincs kiugró jellemzője.", color = colors.secondaryText, fontSize = 11.sp)
                } else {
                    tags.forEach { Text(it, color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp) }
                }
                Spacer(Modifier.height(6.dp))
                val homePct = (IndexedHistory(league).homeAdvantage - 1.0) * 100.0
                Row {
                    HubStat("Gól/meccs", String.format(Locale.US, "%.2f", league.avgGoalsPerTeam * 2), Modifier.weight(1f))
                    HubStat("Hazai előny", hubSigned(homePct), Modifier.weight(1f))
                    HubStat("Döntetlen", hubPct(league.drawRate * 100), Modifier.weight(1f))
                    HubStat("2,5 felett", hubPct(league.over25Rate * 100), Modifier.weight(1f))
                }
                if (current != null) {
                    Spacer(Modifier.height(6.dp))
                    val diff = current - league.avgGoalsPerTeam
                    Text(
                        "Idei szezon: " + String.format(Locale.US, "%.2f", current * 2) + " gól/meccs (előzőek: " +
                            String.format(Locale.US, "%.2f", league.avgGoalsPerTeam * 2) + ") – " +
                            when {
                                diff > 0.08 -> "idén több a gól"
                                diff < -0.08 -> "idén kevesebb a gól"
                                else -> "az átlag körül"
                            },
                        color = colors.secondaryText,
                        fontSize = 10.sp
                    )
                }
            }

            val hints = LeagueHub.marketHints(league)
            if (hints.isNotEmpty()) {
                HubCard {
                    Text("🎯 Mire érdemes figyelni", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    hints.forEach { Text("• $it", color = colors.secondaryText, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)) }
                    Text("Az arányok múltbeli átlagok, nem garanciák.", color = colors.tertiaryText, fontSize = 9.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }

            if (strengths.first.isNotEmpty()) {
                HubCard {
                    Text("💪 Csapaterősség", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("1,00 = a liga átlaga; ebből dolgozik a modell.", color = colors.tertiaryText, fontSize = 10.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("Legerősebb támadás", color = colors.secondaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    strengths.first.forEach { StrengthLine(it, it.attack, true) }
                    Spacer(Modifier.height(4.dp))
                    Text("Legjobb védelem", color = colors.secondaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    strengths.second.forEach { StrengthLine(it, it.defense, false) }
                }
            }
        }

        mine?.takeIf { it.hasAnything }?.let { m ->
            HubCard {
                Text("🧾 A saját számaid itt", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                if (m.predictions > 0) {
                    Text(
                        "Modell: ${m.predictions} lezárt jóslat" +
                            (m.hitPercent?.let { " • találat ${hubPct(it)}" } ?: " • még kevés a mintához") +
                            when (m.beatsChance) {
                                true -> " • jobb a véletlennél"
                                false -> " • nem jobb a véletlennél"
                                null -> ""
                            },
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                }
                if (m.tips > 0) {
                    MoneyLine("Értékes tippek", m.tips, m.tipWins, m.tipProfit, m.tipRoi)
                }
                if (m.legs > 0) {
                    MoneyLine("Szelvény-tippek", m.legs, m.legWins, m.legProfit, m.legRoi)
                }
                Text(
                    "Hozam 1 egységes tétekkel; ${LeagueHub.MIN_SAMPLES} lezárt tétel alatt nem mutatjuk a százalékot.",
                    color = colors.tertiaryText,
                    fontSize = 9.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun HubCard(content: @Composable () -> Unit) {
    val colors = LocalAppColors.current
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))) {
        Column(modifier = Modifier.padding(14.dp)) { content() }
    }
}

@Composable
private fun HubStat(label: String, value: String, modifier: Modifier) {
    val colors = LocalAppColors.current
    Column(modifier = modifier) {
        Text(value, color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(label, color = colors.tertiaryText, fontSize = 9.sp)
    }
}

@Composable
private fun StrengthLine(t: TeamStrength, value: Double, higherIsBetter: Boolean) {
    val colors = LocalAppColors.current
    val good = if (higherIsBetter) value > 1.0 else value < 1.0
    Row(modifier = Modifier.padding(top = 2.dp)) {
        Text(t.name, modifier = Modifier.weight(1f), color = colors.primaryText, fontSize = 11.sp, maxLines = 1)
        Text(String.format(Locale.US, "%.2f", value), color = if (good) HubGood else HubBad, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        Spacer(Modifier.width(6.dp))
        Text("${t.games} m", color = colors.tertiaryText, fontSize = 9.sp)
    }
}

@Composable
private fun MoneyLine(label: String, count: Int, wins: Int, profit: Double, roi: Double?) {
    val colors = LocalAppColors.current
    Row(modifier = Modifier.padding(top = 3.dp)) {
        Text(
            "$label: $wins/$count nyert",
            modifier = Modifier.weight(1f),
            color = colors.secondaryText,
            fontSize = 11.sp
        )
        Text(
            hubUnits(profit) + (roi?.let { " (${hubSigned(it)})" } ?: ""),
            color = if (profit >= 0) HubGood else HubBad,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
}
