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
import com.example.tippscores.domain.BookmakerReport
import com.example.tippscores.domain.MonthlyReport
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

private val Good = Color(0xFF16A34A)
private val Bad = Color(0xFFDC2626)

private fun sgn(v: Double): String = (if (v >= 0) "+" else "") + String.format(Locale.US, "%.1f", v)

/** Hónapról hónapra: javul-e a módszer? */
@Composable
fun MonthlyCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val report = remember(version) {
        try {
            MonthlyReport.build(ValueTipLogStore(context).all())
        } catch (_: Exception) {
            null
        }
    }
    if (report != null && !report.isEmpty) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("📆 Havi összevetés", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    "Lezárt értékes tippek hónaponként (1 egységes tét). Havonta pár tipp még zajos, " +
                        "az irányt érdemes nézni, nem az egyes hónapokat.",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(6.dp))
                report.months.forEach { m ->
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                        Text(
                            m.label + " (${m.count})",
                            color = colors.secondaryText,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        val clv = m.clvPercent?.let { " • CLV " + sgn(it) + "%" }.orEmpty()
                        Text(
                            String.format(Locale.US, "%.0f", m.hitPercent) + "% • ROI " + sgn(m.roiPercent) + "%" + clv,
                            color = if (m.roiPercent >= 0) Good else Bad,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                val trend = report.roiTrend
                if (trend != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        (if (trend >= 0) "📈 Az utolsó hónap ROI-ja " else "📉 Az utolsó hónap ROI-ja ") +
                            sgn(trend) + " ponttal tér el az előzőtől.",
                        color = colors.primaryText,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

/** Melyik fogadóiroda adta a legjobb szorzót a tippjeidhez, és mit hoztak azok. */
@Composable
fun BookmakerCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val report = remember(version) {
        try {
            BookmakerReport.build(ValueTipLogStore(context).all())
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
            Text("🏦 Fogadóirodák", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Kinél volt a legjobb szorzó a megjelent tippeknél, és mi lett az eredmény.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))
            if (report == null || report.isEmpty) {
                Text(
                    "Még nincs elég adat: irodánként legalább 3 lezárt tipp kell. A fogadóiroda a mostantól " +
                        "naplózott tippekhez kerül mentésre.",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                report.rows.forEach { r ->
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                        Text(
                            r.name + " (${r.count})",
                            color = colors.secondaryText,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "átl. " + String.format(Locale.US, "%.2f", r.averageOdd) + " • " +
                                String.format(Locale.US, "%.0f", r.hitPercent) + "% • ROI " + sgn(r.roiPercent) + "%",
                            color = if (r.roiPercent >= 0) Good else Bad,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
