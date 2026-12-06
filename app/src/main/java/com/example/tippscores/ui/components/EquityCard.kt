package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.domain.EquityReport
import com.example.tippscores.domain.PeriodResult
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

private val EqGood = Color(0xFF16A34A)
private val EqBad = Color(0xFFDC2626)
private val EqAccent: Color get() = ThemeSettings.accent

/** Nyereség-görbe és tétnapló: szelvények (Ft) vagy értékes tippek (egység) szerint. */
@Composable
fun EquityCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    var showTips by remember { mutableStateOf(false) }

    val slipReport = remember(version) {
        try {
            EquityReport.fromSlips(SlipStore(context).slips())
        } catch (_: Exception) {
            EquityReport.EMPTY
        }
    }
    val tipReport = remember(version) {
        try {
            EquityReport.fromTips(ValueTipLogStore(context).all())
        } catch (_: Exception) {
            EquityReport.EMPTY
        }
    }
    val report = if (showTips) tipReport else slipReport
    val unit = if (showTips) " egység" else " Ft"
    val decimals = if (showTips) 1 else 0

    fun money(value: Double): String =
        (if (value >= 0) "+" else "") + String.format(Locale.US, "%.${decimals}f", value) + unit

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "📈 Nyereség-görbe és tétnapló",
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EqChip("Szelvények", !showTips) { showTips = false }
                EqChip("Értékes tippek", showTips) { showTips = true }
            }
            Spacer(Modifier.height(8.dp))

            if (report.isEmpty) {
                Text(
                    if (showTips) {
                        "Még nincs lezárt, naplózott értékes tipp."
                    } else {
                        "Még nincs lezárt szelvény. Rögzíts szelvényt, és a meccsek végén itt a görbéje is megjelenik."
                    },
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                val lineColor = if (report.total >= 0) EqGood else EqBad
                val zeroColor = colors.tertiaryText

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                ) {
                    val values = listOf(0.0) + report.points.map { it.cumulative }
                    val lo = minOf(0.0, values.min())
                    val hi = maxOf(0.0, values.max())
                    val span = if (hi - lo < 1e-9) 1.0 else hi - lo
                    val stepX = if (values.size > 1) size.width / (values.size - 1) else size.width

                    fun y(v: Double): Float = (size.height - ((v - lo) / span * size.height)).toFloat()

                    // nulla vonal
                    drawLine(
                        color = zeroColor,
                        start = Offset(0f, y(0.0)),
                        end = Offset(size.width, y(0.0)),
                        strokeWidth = 1f
                    )
                    val path = Path()
                    values.forEachIndexed { i, v ->
                        val x = i * stepX
                        if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
                    }
                    drawPath(path, lineColor, style = Stroke(width = 4f))
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    "Összesen ${money(report.total)}  •  ROI ${String.format(Locale.US, "%.1f", report.roiPercent)}%" +
                        "  •  ${report.count} fogadás, ${report.wins} nyert",
                    color = if (report.total >= 0) EqGood else EqBad,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    "Legnagyobb visszaesés (csúcstól a mélypontig): " +
                        String.format(Locale.US, "%.${decimals}f", report.maxDrawdown) + unit,
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
                if (report.streak != 0) {
                    Text(
                        if (report.streak > 0) "Jelenleg ${report.streak} nyertes sorozat"
                        else "Jelenleg ${-report.streak} vesztes sorozat",
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                }
                report.bestDay?.let { best ->
                    Text(
                        "Legjobb nap: ${best.label} (${money(best.profit)})",
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                }
                report.worstDay?.let { worst ->
                    Text(
                        "Legrosszabb nap: ${worst.label} (${money(worst.profit)})",
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                }

                if (report.months.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Havi bontás", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                    report.months.take(6).forEach { PeriodLine(it, ::money) }
                }
                if (report.lastDays.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Utolsó napok", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                    report.lastDays.forEach { PeriodLine(it, ::money) }
                }
            }
        }
    }
}

@Composable
private fun PeriodLine(period: PeriodResult, money: (Double) -> String) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            "${period.label}  •  ${period.count} fogadás",
            color = colors.secondaryText,
            fontSize = 10.sp
        )
        Text(
            money(period.profit),
            color = if (period.profit >= 0) EqGood else EqBad,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun EqChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.clickable { onClick() },
        shape = RoundedCornerShape(10.dp),
        color = if (selected) EqAccent else colors.chipBackground
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = if (selected) Color.White else colors.secondaryText,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp
        )
    }
}
