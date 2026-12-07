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
import com.example.tippscores.domain.BuilderStats
import com.example.tippscores.ui.theme.AppColorScheme
import java.util.Locale

/** Fogadáskészítő-statisztika: mennyire pontos a modell a kombóknál, és melyik rész buktat a leggyakrabban. */
@Composable
fun BuilderStatsCard(slips: List<Slip>, colors: AppColorScheme) {
    val s = remember(slips) { BuilderStats.from(slips) }
    if (s.total == 0) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("🧩 Fogadáskészítő-statisztika", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(
                "${s.total} eldőlt fogadáskészítő-láb: ${s.wins} bejött (" + String.format(Locale.US, "%.0f", s.hitPercent) + "%). " +
                    "A modell átlagosan " + String.format(Locale.US, "%.0f", s.avgModelProb * 100) + "%-ot várt.",
                color = colors.primaryText, fontSize = 12.sp
            )
            Text(
                "Várt hozam a szorzók alapján (modell): " + String.format(Locale.US, "%+.0f", s.expectedRoiPercent) +
                    "% · tényleges: " + String.format(Locale.US, "%+.0f", s.actualRoiPercent) + "% (tétenként).",
                color = colors.secondaryText, fontSize = 12.sp
            )
            val gap = s.gapPoints
            if (s.total >= 5) {
                Text(
                    if (gap >= 3) "A kombók a vártnál jobban jöttek be (+" + String.format(Locale.US, "%.0f", gap) + " százalékpont)."
                    else if (gap <= -3) "A modell túl magabiztos a kombóknál (" + String.format(Locale.US, "%.0f", gap) +
                        " százalékpont): óvatosabban számolj velük."
                    else "A modell jól közelíti a kombók valódi találati arányát.",
                    color = if (gap <= -3) Color(0xFFDC2626) else colors.secondaryText,
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                )
            } else {
                Text("Kevés még az adat a következtetéshez (legalább 5 eldőlt láb kell).", color = colors.tertiaryText, fontSize = 10.sp)
            }

            if (s.byPartCount.isNotEmpty()) {
                Text("Találati arány a részek száma szerint", color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                s.byPartCount.forEach { c ->
                    Row {
                        Text(c.label, modifier = Modifier.weight(1f), color = colors.primaryText, fontSize = 12.sp)
                        Text(
                            "${c.wins}/${c.legs} · " + String.format(Locale.US, "%.0f", c.hitPercent) + "%",
                            color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (s.parts.isNotEmpty()) {
                Text("Melyik rész buktat? (az eredményből, legalább 3 lábnál)", color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                s.parts.take(6).forEach { p ->
                    Row {
                        Text(p.label, modifier = Modifier.weight(1f), color = colors.primaryText, fontSize = 12.sp)
                        Text(
                            "${p.failed}/${p.legs} elbukott · " + String.format(Locale.US, "%.0f", p.failPercent) + "%",
                            color = if (p.failPercent >= 50) Color(0xFFDC2626) else colors.primaryText,
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    "A szöglet- és lapszám a szelvény eredményéből nem látszik, ezért nem szerepel itt.",
                    color = colors.tertiaryText, fontSize = 10.sp
                )
            }
        }
    }
}
