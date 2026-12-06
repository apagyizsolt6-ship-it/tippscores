package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.FormMatch
import com.example.tippscores.data.model.MatchForm
import com.example.tippscores.data.model.TeamForm
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

private val WinColor = Color(0xFF16A34A)
private val DrawColor = Color(0xFF94A3B8)
private val LossColor = Color(0xFFDC2626)
private val Accent: Color get() = ThemeSettings.accent

/**
 * Forma és sorozat: mindkét csapat utolsó 5 meccse (összes, és az adott pályán),
 * színes GY / D / V jelzéssel, eredménnyel, valamint sorozatok és gólmutatók.
 */
@Composable
fun FormSection(
    form: MatchForm?,
    homeTeam: String,
    awayTeam: String
) {
    val colors = LocalAppColors.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (form == null || form.isEmpty) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
            ) {
                Text(
                    "A két csapat formája jelenleg nem érhető el ehhez a mérkőzéshez.",
                    modifier = Modifier.padding(16.dp),
                    color = colors.tertiaryText,
                    fontSize = 11.sp
                )
            }
        } else {
            TeamFormCard("🏠 $homeTeam", form.home, "hazai", colors)
            TeamFormCard("🚌 $awayTeam", form.away, "idegenbeli", colors)

            Text(
                "A legfrissebb meccs van elöl (balra). GY = győzelem, D = döntetlen, V = vereség. " +
                    "A \"vs\" hazai, a \"@\" idegenbeli meccset jelent.",
                color = colors.tertiaryText,
                fontSize = 9.sp
            )
        }
    }
}

@Composable
private fun TeamFormCard(
    title: String,
    form: TeamForm,
    venueWord: String,
    colors: AppColorScheme
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {

            Text(
                title,
                color = colors.primaryText,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(10.dp))

            Text("Utolsó 5 meccs", color = colors.secondaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            FormRow(form.overall, colors)

            if (form.venue.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Utolsó 5 $venueWord meccse",
                    color = colors.secondaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                FormRow(form.venue, colors)

                val venueRecord = recordText(form.venue)
                Spacer(Modifier.height(4.dp))
                Text(venueRecord, color = colors.tertiaryText, fontSize = 10.sp)
            }

            val facts = factsOf(form.overall)
            if (facts.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                facts.forEach { fact ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(Accent)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(fact, color = colors.primaryText, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun FormRow(matches: List<FormMatch>, colors: AppColorScheme) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        matches.forEach { match ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val color = when (match.result) {
                    'W' -> WinColor
                    'L' -> LossColor
                    else -> DrawColor
                }
                val letter = when (match.result) {
                    'W' -> "GY"
                    'L' -> "V"
                    else -> "D"
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(color),
                    contentAlignment = Alignment.Center
                ) {
                    Text(letter, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                }

                Spacer(Modifier.height(3.dp))

                Text(
                    "${match.goalsFor}-${match.goalsAgainst}",
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )

                Text(
                    (if (match.atHome) "vs " else "@ ") + match.opponent,
                    color = colors.tertiaryText,
                    fontSize = 8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Ha 5-nél kevesebb meccs van, az üres helyeket kitöltjük, hogy az oszlopok egyformák maradjanak.
        repeat((5 - matches.size).coerceAtLeast(0)) {
            Spacer(Modifier.weight(1f))
        }
    }
}

private fun recordText(matches: List<FormMatch>): String {
    val w = matches.count { it.result == 'W' }
    val d = matches.count { it.result == 'D' }
    val l = matches.count { it.result == 'L' }
    val gf = matches.sumOf { it.goalsFor }
    val ga = matches.sumOf { it.goalsAgainst }
    return "$w gy • $d d • $l v   |   gólkülönbség: $gf–$ga"
}

/** Sorozatok és gólmutatók az utolsó 5 meccsből (legfrissebb elöl). */
private fun factsOf(matches: List<FormMatch>): List<String> {
    if (matches.isEmpty()) return emptyList()

    val n = matches.size
    val facts = mutableListOf<String>()

    fun streak(predicate: (FormMatch) -> Boolean): Int = matches.takeWhile(predicate).size

    val winStreak = streak { it.result == 'W' }
    val unbeaten = streak { it.result != 'L' }
    val lossStreak = streak { it.result == 'L' }
    val winless = streak { it.result != 'W' }

    when {
        winStreak >= 2 -> facts += "🔥 $winStreak győzelem egymás után"
        unbeaten >= 3 -> facts += "🛡️ $unbeaten meccse veretlen"
        lossStreak >= 2 -> facts += "📉 $lossStreak vereség egymás után"
        winless >= 3 -> facts += "⚠️ $winless meccse nyeretlen"
    }

    val avgFor = matches.sumOf { it.goalsFor }.toDouble() / n
    val avgAgainst = matches.sumOf { it.goalsAgainst }.toDouble() / n
    facts += "Gól/meccs: ${format(avgFor)} lőtt • ${format(avgAgainst)} kapott"

    val scored = matches.count { it.goalsFor > 0 }
    val cleanSheets = matches.count { it.goalsAgainst == 0 }
    val over25 = matches.count { it.goalsFor + it.goalsAgainst >= 3 }
    val btts = matches.count { it.goalsFor > 0 && it.goalsAgainst > 0 }

    facts += "Gólt szerzett: $scored/$n meccsen"
    facts += "Kapott gól nélkül: $cleanSheets/$n meccsen"
    facts += "2,5 gól felett: $over25/$n • mindkét csapat szerzett gólt: $btts/$n"

    return facts
}

private fun format(value: Double): String = String.format(Locale.US, "%.1f", value)
