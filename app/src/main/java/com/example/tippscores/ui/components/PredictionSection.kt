package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.domain.ModelPrediction
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale
import kotlin.math.abs

private val ModelColor = Color(0xFF2563EB)
private val BookColor = Color(0xFF94A3B8)
private val ValueColor = Color(0xFF16A34A)

/**
 * Mérkőzés-előrejelző: az app saját (Poisson-alapú) becslése a forma, a tabella és az
 * egymás elleni eredmények alapján, összevetve a fogadóirodák szorzóiból számolt esélyekkel.
 *
 * @param prediction null = még töltődnek az adatok
 */
@Composable
fun PredictionSection(
    prediction: ModelPrediction?,
    odds: OddsInfo?,
    homeTeam: String,
    awayTeam: String,
    finished: Boolean
) {
    val colors = LocalAppColors.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {

        if (prediction == null) {
            Card(colors) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.height(8.dp))
                    Text("Előrejelzés számolása…", color = colors.secondaryText, fontSize = 12.sp)
                }
            }
        } else {
            val oneXTwo = odds?.markets?.firstOrNull { it.title.contains("1X2") }
            val goals = odds?.markets?.firstOrNull { it.title.startsWith("Gólok száma") }
            val btts = odds?.markets?.firstOrNull { it.title.startsWith("Mindkét csapat") }

            // --- Fő esélyek ---
            Card(colors) {
                Text(
                    "🔮 Mérkőzés-előrejelző",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (finished) "A meccs már lejátszódott; ez a meccs előtti adatokból számolt becslés."
                    else "Saját modell: forma, tabella és egymás elleni eredmények alapján.",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )

                Spacer(Modifier.height(12.dp))

                ChanceRow("1 • $homeTeam", prediction.homeWin, oneXTwo, 0, colors)
                ChanceRow("X • Döntetlen", prediction.draw, oneXTwo, 1, colors)
                ChanceRow("2 • $awayTeam", prediction.awayWin, oneXTwo, 2, colors)

                Spacer(Modifier.height(6.dp))
                Legend(colors)
            }

            // --- Gólok ---
            Card(colors) {
                Text("Gólok", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))

                Text(
                    "Várható gólok: ${format(prediction.expectedHomeGoals)} – ${format(prediction.expectedAwayGoals)}",
                    color = colors.primaryText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(10.dp))

                ChanceRow("2,5 gól felett", prediction.over25, goals, 0, colors)
                ChanceRow("Mindkét csapat szerez gólt", prediction.bothTeamsScore, btts, 0, colors)

                Spacer(Modifier.height(10.dp))
                Text(
                    "Legvalószínűbb eredmények",
                    color = colors.secondaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                prediction.topScores.forEach { score ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(
                            "${score.homeGoals} – ${score.awayGoals}",
                            color = colors.primaryText,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            percent(score.probability),
                            color = colors.secondaryText,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            // --- Érték-jelzések ---
            val valueBets = valueBets(prediction, oneXTwo, homeTeam, awayTeam)
            if (valueBets.isNotEmpty()) {
                Card(colors) {
                    Text(
                        "💡 Ahol a modell a szorzónál esélyesebbnek látja",
                        color = ValueColor,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    valueBets.forEach { line ->
                        Text(line, color = colors.primaryText, fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "A várható hozam elméleti szám: a modell tévedhet, és a szorzók is a piac tudását tükrözik.",
                        color = colors.tertiaryText,
                        fontSize = 9.sp
                    )
                }
            }

            // --- Megbízhatóság ---
            Card(colors) {
                Text(
                    "Megbízhatóság: ${prediction.confidenceLabel}",
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Felhasznált adatok: " +
                        check("tabella", prediction.usedStandings) + " • " +
                        check("forma", prediction.usedForm) + " • " +
                        check("pályán játszott forma", prediction.usedVenueForm) + " • " +
                        check("egymás elleni", prediction.usedHeadToHead),
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Egyszerű statisztikai becslés (Poisson-modell), nem garancia. " +
                        "Sérülések, felállás, motiváció nincs benne. Fogadni csak felelősen, 18 éves kor felett!",
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
        }
    }
}

@Composable
private fun Card(colors: AppColorScheme, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) { content() }
    }
}

/** Egy kimenet: a modell esélye, mellette a fogadóirodák szorzóiból számolt esély. */
@Composable
private fun ChanceRow(
    label: String,
    modelProbability: Double,
    market: OddsMarket?,
    outcomeIndex: Int,
    colors: AppColorScheme
) {
    val bookProbability = market?.outcomes?.getOrNull(outcomeIndex)?.probability?.takeIf { it > 0.0 }

    Column(modifier = Modifier.padding(vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                color = colors.primaryText,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
            Text(
                percent(modelProbability),
                color = ModelColor,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.sp,
                modifier = Modifier.width(44.dp),
                textAlign = TextAlign.End
            )
            if (bookProbability != null) {
                Text(
                    percent(bookProbability),
                    color = colors.secondaryText,
                    fontSize = 12.sp,
                    modifier = Modifier.width(44.dp),
                    textAlign = TextAlign.End
                )
            }
        }

        Spacer(Modifier.height(3.dp))

        Bar(modelProbability, ModelColor, colors)
        if (bookProbability != null) {
            Spacer(Modifier.height(2.dp))
            Bar(bookProbability, BookColor, colors)
        }
    }
}

@Composable
private fun Bar(value: Double, color: Color, colors: AppColorScheme) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(colors.divider)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(value.toFloat().coerceIn(0f, 1f))
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
    }
}

@Composable
private fun Legend(colors: AppColorScheme) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(ModelColor))
        Text("  modell", color = colors.tertiaryText, fontSize = 10.sp)
        Spacer(Modifier.width(14.dp))
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(BookColor))
        Text("  fogadóirodák átlaga", color = colors.tertiaryText, fontSize = 10.sp)
    }
}

/** Ahol modell-esély × legjobb szorzó legalább 5%-kal haladja meg az 1-et. */
private fun valueBets(
    prediction: ModelPrediction,
    market: OddsMarket?,
    homeTeam: String,
    awayTeam: String
): List<String> {
    if (market == null) return emptyList()

    val items = listOf(
        Triple("$homeTeam győz", prediction.homeWin, market.outcomes.getOrNull(0)),
        Triple("Döntetlen", prediction.draw, market.outcomes.getOrNull(1)),
        Triple("$awayTeam győz", prediction.awayWin, market.outcomes.getOrNull(2))
    )

    return items.mapNotNull { (name, p, outcome) ->
        val best = outcome?.best ?: return@mapNotNull null
        val value = p * best - 1.0
        if (value < 0.05) return@mapNotNull null
        "$name • modell ${percent(p)} • legjobb szorzó ${format(best)}" +
            (outcome?.bestBookmaker?.let { " ($it)" } ?: "") +
            " • elméleti hozam +${(value * 100).toInt()}%"
    }
}

private fun percent(value: Double): String = "${(value * 100).toInt()}%"

private fun format(value: Double): String = String.format(Locale.US, "%.2f", value)

private fun check(label: String, used: Boolean): String = (if (used) "✓ " else "✗ ") + label

@Suppress("unused")
private fun delta(a: Double, b: Double): Double = abs(a - b)
