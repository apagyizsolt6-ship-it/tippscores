package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.domain.MarketBalance
import com.example.tippscores.ui.theme.AppColorScheme
import java.util.Locale

/** Saját piac-mérleg: melyik piacon vagy erős, és melyiken veszítesz. */
@Composable
fun MarketBalanceCard(slips: List<Slip>, colors: AppColorScheme) {
    val rows = remember(slips) { MarketBalance.from(slips) }
    if (rows.isEmpty()) return
    val extremes = remember(rows) { MarketBalance.extremes(rows) }
    val good = Color(0xFF16A34A)
    val bad = Color(0xFFDC2626)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("📐 Piac-mérleg", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(
                "Az eldőlt tippjeid piaconként (tippenként 1 egységes téttel; a fogadáskészítő egy tippnek számít).",
                color = colors.tertiaryText, fontSize = 10.sp
            )
            rows.forEach { r ->
                val roiColor = if (r.roiPercent >= 0) good else bad
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(r.label, modifier = Modifier.weight(1.4f), color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("${r.wins}/${r.count}", modifier = Modifier.weight(0.7f), color = colors.secondaryText, fontSize = 12.sp)
                    Text(String.format(Locale.US, "%.0f%%", r.hitPercent), modifier = Modifier.weight(0.6f), color = colors.secondaryText, fontSize = 12.sp)
                    Text("@" + String.format(Locale.US, "%.2f", r.avgOdd), modifier = Modifier.weight(0.8f), color = colors.secondaryText, fontSize = 12.sp)
                    Text(
                        String.format(Locale.US, "%+.0f%%", r.roiPercent),
                        modifier = Modifier.weight(0.7f), color = roiColor, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            if (extremes != null) {
                Text(
                    "💪 Legerősebb: ${extremes.first.label} (" + String.format(Locale.US, "%+.0f%%", extremes.first.roiPercent) +
                        ") · ⚠ Leggyengébb: ${extremes.second.label} (" + String.format(Locale.US, "%+.0f%%", extremes.second.roiPercent) + ")",
                    color = colors.secondaryText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
                )
            } else {
                Text("Legalább ${MarketBalance.MIN_FOR_HIGHLIGHT} tipp kell piaconként a legerősebb / leggyengébb kiemeléséhez.", color = colors.tertiaryText, fontSize = 10.sp)
            }
        }
    }
}
