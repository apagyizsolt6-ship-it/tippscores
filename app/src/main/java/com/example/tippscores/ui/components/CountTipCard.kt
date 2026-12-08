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
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.CountExpectation
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class CountTipOption(val market: String, val outcome: String, val probability: Double)

/**
 * Önálló szöglet- és lapszám-tipp (nem fogadáskészítő): egy tipp a szelvényen. A fogadóirodai szorzó nincs az
 * adatforrásban, ezért a szorzót te adod meg; az esélyt a letöltött bajnoki statisztikából számolt modell adja.
 */
@Composable
fun CountTipCard(
    match: Match,
    slipStore: SlipStore,
    onAdded: () -> Unit,
    onOpenSlip: (() -> Unit)? = null
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val accent = ThemeSettings.accent

    val counts by produceState<BetMarkets.Counts?>(null, match.id) {
        value = withContext(Dispatchers.Default) { BuilderModel.realCounts(context, match) }
    }
    val c = counts ?: return
    if (c.corners == null && c.cards == null) return

    var pickedKey by remember(match.id) { mutableStateOf<String?>(null) }
    var customOdd by remember(match.id) { mutableStateOf<String?>(null) }
    var added by remember(match.id) { mutableStateOf(false) }

    fun options(market: String, kind: String, e: CountExpectation): List<CountTipOption> {
        val out = ArrayList<CountTipOption>()
        BetMarkets.countLines(e.total).forEach { line ->
            listOf(true, false).forEach { over ->
                val part = BetMarkets.countPart(kind, over, line)
                out += CountTipOption(
                    market,
                    part.substringAfter(": "),
                    BetMarkets.partProbability(part, c)
                )
            }
        }
        return out
    }

    val corner = c.corners?.let { options(BetMarkets.CORNER_MARKET, BetMarkets.CORNER, it) }.orEmpty()
    val card = c.cards?.let { options(BetMarkets.CARD_MARKET, BetMarkets.CARD, it) }.orEmpty()
    val all = corner + card
    val chosen = all.firstOrNull { it.market + "|" + it.outcome == pickedKey }
    val estimate = chosen?.let { BetMarkets.estimatedOdd(it.probability, 0.06) }
    val oddText = customOdd ?: estimate?.let { String.format(Locale.US, "%.2f", it) } ?: ""
    val odd = oddText.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.01..1000.0 }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("⚑ Szöglet és büntetőlap egyes tippként", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(
                "A % a modell becslése a letöltött bajnoki statisztikából. Fogadóirodai szorzó nincs az adatforrásban: " +
                    "írd be az irodád szorzóját. A büntetőlap: sárga 1, piros 2, sárga majd piros 3 pont.",
                color = colors.tertiaryText, fontSize = 10.sp
            )

            listOf(
                Triple("Szögletek (várható " + c.corners?.total?.let { String.format(Locale.US, "%.1f", it) } + ")", corner, c.corners),
                Triple("Büntetőlapok (várható " + c.cards?.total?.let { String.format(Locale.US, "%.1f", it) } + ")", card, c.cards)
            ).forEach { (title, list, e) ->
                if (e != null && list.isNotEmpty()) {
                    Text(title.replace('.', ','), color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        list.forEach { o ->
                            val key = o.market + "|" + o.outcome
                            val sel = key == pickedKey
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (sel) accent else colors.cardBackground,
                                border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.6f)),
                                modifier = Modifier.clickable {
                                    added = false
                                    customOdd = null
                                    pickedKey = if (sel) null else key
                                }
                            ) {
                                Text(
                                    o.outcome + "  " + String.format(Locale.US, "%.0f", o.probability * 100) + "%",
                                    color = if (sel) Color.White else colors.primaryText,
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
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
                            market = o.market,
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
