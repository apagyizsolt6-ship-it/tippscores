package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class ScoreOption(val outcome: String, val probability: Double)

/**
 * Önálló pontos végeredmény-tipp (nem fogadáskészítő). Az esélyt a gólmodell adja, a szorzót te írod be.
 */
@Composable
fun ScoreTipCard(
    match: Match,
    markets: List<OddsMarket>,
    slipStore: SlipStore,
    onAdded: () -> Unit,
    onOpenSlip: (() -> Unit)? = null
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val accent = ThemeSettings.accent

    val options by produceState<List<ScoreOption>>(emptyList(), match.id, markets) {
        value = withContext(Dispatchers.Default) {
            val lam = BuilderModel.lambdas(context, match, markets)
            val grid = BetMarkets.scoreGrid(lam.home, lam.away)
            val list = ArrayList<ScoreOption>()
            for (i in 0..6) for (j in 0..6) list += ScoreOption("$i:$j", grid[i][j])
            list.sortedByDescending { it.probability }.take(12)
        }
    }
    if (options.isEmpty()) return

    var picked by remember(match.id) { mutableStateOf<String?>(null) }
    var customOdd by remember(match.id) { mutableStateOf<String?>(null) }
    var added by remember(match.id) { mutableStateOf(false) }

    val chosen = options.firstOrNull { it.outcome == picked }
    val estimate = chosen?.let { BetMarkets.estimatedOdd(it.probability, 0.12) }
    val oddText = customOdd ?: estimate?.let { String.format(Locale.US, "%.2f", it) } ?: ""
    val odd = oddText.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.01..1000.0 }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🎯 Pontos végeredmény egyes tippként", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(
                "A 12 legvalószínűbb eredmény a gólmodell szerint (hazai:vendég). Fogadóirodai szorzó nincs az adatforrásban: írd be az irodád szorzóját.",
                color = colors.tertiaryText, fontSize = 10.sp
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                options.forEach { o ->
                    val sel = o.outcome == picked
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (sel) accent else colors.cardBackground,
                        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.6f)),
                        modifier = Modifier.clickable {
                            added = false
                            customOdd = null
                            picked = if (sel) null else o.outcome
                        }
                    ) {
                        Text(
                            o.outcome + "  " + String.format(Locale.US, "%.1f", o.probability * 100) + "%",
                            color = if (sel) Color.White else colors.primaryText,
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            if (chosen != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Szorzó", color = colors.tertiaryText, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = oddText,
                        onValueChange = { customOdd = it.replace(',', '.') },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.width(110.dp)
                    )
                }
                if (odd != null) {
                    val value = chosen.probability * odd - 1.0
                    Text(
                        "Fair szorzó: " + String.format(Locale.US, "%.2f", 1.0 / chosen.probability.coerceAtLeast(0.001)) +
                            " · érték: " + (if (value >= 0) "+" else "") + String.format(Locale.US, "%.1f", value * 100) + "%",
                        color = if (value >= 0.0) Color(0xFF16A34A) else colors.tertiaryText,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Button(
                enabled = chosen != null && odd != null,
                onClick = {
                    val o = chosen ?: return@Button
                    val oddValue = odd ?: return@Button
                    slipStore.addToDraft(
                        SlipLeg(
                            matchId = match.id,
                            homeTeam = match.homeTeam,
                            awayTeam = match.awayTeam,
                            leagueName = match.leagueName,
                            market = BetMarkets.CORRECT_MARKET,
                            outcome = o.outcome,
                            odd = oddValue,
                            modelProb = o.probability,
                            marketProb = (1.0 / oddValue).coerceIn(0.0, 1.0),
                            manual = false
                        )
                    )
                    added = true
                    onAdded()
                }
            ) { Text(if (added) "✓ Szelvényen" else "🎟 Szelvényre") }
            if (added && onOpenSlip != null) {
                Spacer(Modifier.height(6.dp))
                SlipJumpChip("🎟 Szelvényem megnyitása  ➜", onOpenSlip, fill = true)
            }
        }
    }
}
