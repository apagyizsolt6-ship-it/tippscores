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
import androidx.compose.runtime.mutableStateListOf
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
import com.example.tippscores.data.local.StandingsDiskCache
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.MatchPredictor
import com.example.tippscores.domain.PredictionInput
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Egy meccs várható góljai a közös esély számításához. [fromModel]: a tabellás modellből, különben a piacból illesztve. */
private class BuilderLambdas(val home: Double, val away: Double, val fromModel: Boolean)

private fun computeLambdas(
    context: android.content.Context,
    match: Match,
    markets: List<OddsMarket>
): BuilderLambdas {
    try {
        val rows = match.leagueId?.let { StandingsDiskCache.get(context, it) }
        if (rows != null) {
            val p = MatchPredictor.predict(
                PredictionInput(
                    homeTeam = match.homeTeam,
                    awayTeam = match.awayTeam,
                    homeTeamId = match.homeTeamId,
                    awayTeamId = match.awayTeamId,
                    standings = rows
                )
            )
            if (p.usedStandings) return BuilderLambdas(p.expectedHomeGoals, p.expectedAwayGoals, true)
        }
    } catch (_: Exception) {
    }
    val oneXTwo = markets.firstOrNull { it.title.contains("1X2") }
    val h = oneXTwo?.outcomes?.firstOrNull { it.label == "Hazai" }?.probability
    val d = oneXTwo?.outcomes?.firstOrNull { it.label == "Döntetlen" }?.probability
    val a = oneXTwo?.outcomes?.firstOrNull { it.label == "Vendég" }?.probability
    val over = markets.firstOrNull { it.title.startsWith("Gólok száma") }
        ?.outcomes?.firstOrNull { it.label == "Több mint 2,5" }?.probability
    if (h != null && d != null && a != null) {
        val (lh, la) = BetMarkets.fitLambdas(h, d, a, over)
        return BuilderLambdas(lh, la, false)
    }
    return BuilderLambdas(1.45, 1.15, false)
}

/**
 * Fogadáskészítő: több kimenetel ugyanarról a meccsről egyetlen szelvény-lábként.
 * A közös esélyt a gólok eloszlásából számoljuk (nem a szorzók szorzata, mert a kimenetelek összefüggnek),
 * a szorzót pedig a fogadóiroda valós ajánlata szerint kell megadni (a becslés csak kiindulás).
 */
@Composable
fun BetBuilderCard(
    match: Match,
    markets: List<OddsMarket>,
    slipStore: SlipStore,
    onAdded: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val accent = ThemeSettings.accent

    // (piac, kimenetel) párok; piaconként egy kimenetel választható
    val picked = remember(match.id) { mutableStateListOf<Pair<String, String>>() }
    var customOdd by remember(match.id) { mutableStateOf<String?>(null) }
    var added by remember(match.id) { mutableStateOf(false) }

    val lambdas by produceState<BuilderLambdas?>(null, match.id, markets) {
        value = withContext(Dispatchers.Default) { computeLambdas(context, match, markets) }
    }

    val parts = picked.map { it.second }
    val feasible = parts.size < 2 || BetMarkets.feasible(parts)
    val probability = lambdas?.let { if (parts.size >= 2 && feasible) BetMarkets.jointProbability(parts, it.home, it.away) else null }
    val estimate = probability?.let { BetMarkets.estimatedOdd(it) }
    val oddText = customOdd ?: estimate?.let { String.format(Locale.US, "%.2f", it) } ?: ""
    val odd = oddText.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.01..1000.0 }
    val canAdd = parts.size >= 2 && feasible && odd != null && probability != null

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🧩 Fogadáskészítő", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(
                "Válassz ki legalább 2 kimenetelt ebből a meccsből (piaconként egyet). Egyetlen lábként kerül a szelvényre, " +
                    "a közös esély a gólok eloszlásából számolódik.",
                color = colors.tertiaryText, fontSize = 10.sp
            )

            markets.forEach { market ->
                Text(market.title, color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    market.outcomes.forEach { o ->
                        val selected = picked.any { it.first == market.title && it.second == o.label }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) accent else colors.cardBackground,
                            border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.6f)),
                            modifier = Modifier.clickable {
                                added = false
                                customOdd = null
                                val i = picked.indexOfFirst { it.first == market.title }
                                if (i >= 0) {
                                    val wasSame = picked[i].second == o.label
                                    picked.removeAt(i)
                                    if (!wasSame && picked.size < BetMarkets.MAX_PARTS) picked.add(market.title to o.label)
                                } else if (picked.size < BetMarkets.MAX_PARTS) {
                                    picked.add(market.title to o.label)
                                }
                            }
                        ) {
                            Text(
                                o.label + "  " + String.format(Locale.US, "%.2f", o.average),
                                color = if (selected) Color.White else colors.primaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (parts.size >= 2) {
                if (!feasible) {
                    Text(
                        "Ez a kombináció nem teljesülhet egyszerre (kizárják egymást).",
                        color = Color(0xFFE53935), fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                } else if (probability != null) {
                    Text(
                        "Közös esély: " + String.format(Locale.US, "%.1f", probability * 100) + "%" +
                            if (lambdas?.fromModel == true) " (modell)" else " (a piac árazásából illesztve)",
                        color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Becsült szorzó: " + String.format(Locale.US, "%.2f", estimate ?: 0.0) +
                            ". Írd át a fogadóirodád valós fogadáskészítő-szorzójára!",
                        color = colors.tertiaryText, fontSize = 10.sp
                    )
                }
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
            }

            Button(
                enabled = canAdd,
                onClick = {
                    val p = probability ?: return@Button
                    val o = odd ?: return@Button
                    slipStore.addToDraft(
                        SlipLeg(
                            matchId = match.id,
                            homeTeam = match.homeTeam,
                            awayTeam = match.awayTeam,
                            leagueName = match.leagueName,
                            market = BetMarkets.BUILDER,
                            outcome = parts.joinToString(BetMarkets.PART_SEP),
                            odd = o,
                            modelProb = p,
                            marketProb = (1.0 / o).coerceIn(0.0, 1.0),
                            manual = lambdas?.fromModel != true
                        )
                    )
                    added = true
                    onAdded()
                }
            ) { Text(if (added) "✓ Szelvényen" else "🎟 Szelvényre (${parts.size} tipp)") }
            Spacer(Modifier.height(2.dp))
        }
    }
}
