package com.example.tippscores.ui.components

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.domain.ExplainFactor
import com.example.tippscores.domain.ModelExplanation
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

/** "Miért ezt gondolja a modell?": az egyes adatforrások hatása a hazai / döntetlen / vendég esélyre. */
@Composable
fun ModelExplainCard(explanation: ModelExplanation, homeTeam: String, awayTeam: String) {
    val colors = LocalAppColors.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "🧠 A modell magyarázata",
                color = colors.primaryText,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(explanation.summary, color = colors.secondaryText, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))

            if (explanation.factors.isEmpty()) {
                Text(
                    "Nincs külön adatforrás, amelynek hatását mérni lehetne: a becslés az alapértelmezett " +
                        "gólátlagokra épül.",
                    color = colors.tertiaryText,
                    fontSize = 11.sp
                )
            } else {
                Text(
                    "Mennyit számít egy tényező? (százalékpont: $homeTeam / döntetlen / $awayTeam, " +
                        "azaz mennyivel változna az esély, ha ezt az adatot kihagynánk)",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(4.dp))
                explanation.factors.forEach { FactorRow(it) }
            }

            explanation.notes.forEach { note ->
                Spacer(Modifier.height(6.dp))
                Text("ℹ️ $note", color = colors.secondaryText, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun FactorRow(factor: ExplainFactor) {
    val colors = LocalAppColors.current
    Column(modifier = Modifier.padding(vertical = 5.dp)) {
        Row {
            Text(
                factor.icon + " " + factor.title,
                color = colors.primaryText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            Delta(factor.homeDelta)
            Spacer(Modifier.width(10.dp))
            Delta(factor.drawDelta)
            Spacer(Modifier.width(10.dp))
            Delta(factor.awayDelta)
        }
        Text(factor.detail, color = colors.tertiaryText, fontSize = 10.sp)
    }
}

@Composable
private fun Delta(value: Double) {
    val color = when {
        value >= 0.5 -> Color(0xFF16A34A)
        value <= -0.5 -> Color(0xFFDC2626)
        else -> LocalAppColors.current.tertiaryText
    }
    val text = (if (value >= 0.0) "+" else "") + String.format(Locale.US, "%.1f", value)
    Text(text, color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp)
}
