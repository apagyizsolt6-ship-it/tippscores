package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.domain.ClvGroup
import com.example.tippscores.domain.ClvOutcome
import com.example.tippscores.domain.ClvReport
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

/** Zárószorzó-követés (CLV): hol van valódi előnyöd, és hol csak szerencse. */
@Composable
fun ClvCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val report = remember(version) {
        try {
            ClvReport.build(ValueTipLogStore(context).all())
        } catch (_: Exception) {
            null
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("📐 Zárószorzó-követés (CLV)", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Ha a szorzó a tipp után esik, a piac egyetértett veled. A tartósan pozitív CLV a valódi " +
                    "előny legjobb jele, még akkor is, ha a rövid távú eredmény ingadozik.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))

            if (report == null || report.isEmpty) {
                Text(
                    "Még nincs elég mérés: a tippet legalább 45 percen át, kétszer kell látnia a keresésnek.",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                Text(
                    "Átlag: " + signed(report.averagePercent) + "% (${report.samples} tipp)",
                    color = if (report.averagePercent >= 0) Color(0xFF16A34A) else Color(0xFFDC2626),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(4.dp))
                OutcomeLine(report.positive)
                OutcomeLine(report.negative)

                if (report.byMarket.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Piaconként", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    report.byMarket.forEach { GroupLine(it) }
                }
                if (report.byLeague.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Bajnokságonként", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    report.byLeague.take(6).forEach { GroupLine(it) }
                }
            }
        }
    }
}

@Composable
private fun GroupLine(group: ClvGroup) {
    val colors = LocalAppColors.current
    Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
        Text(
            group.label + " (${group.samples})",
            color = colors.secondaryText,
            fontSize = 11.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            signed(group.averagePercent) + "% • " + String.format(Locale.US, "%.0f", group.positivePercent) + "% pozitív",
            color = if (group.averagePercent >= 0) Color(0xFF16A34A) else Color(0xFFDC2626),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun OutcomeLine(o: ClvOutcome) {
    val colors = LocalAppColors.current
    // Nincs korai return: a Compose 1.5.x összeomolhat tőle
    if (o.count > 0) {
        Text(
            o.label + ": ${o.count} lezárt, " + String.format(Locale.US, "%.0f", o.hitPercent) + "% bejött, ROI " +
                signed(o.roiPercent) + "%",
            color = colors.secondaryText,
            fontSize = 11.sp
        )
    }
}

private fun signed(v: Double): String = (if (v >= 0) "+" else "") + String.format(Locale.US, "%.1f", v)
