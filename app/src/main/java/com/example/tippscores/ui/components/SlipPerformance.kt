package com.example.tippscores.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStats
import com.example.tippscores.domain.SlipInsights
import com.example.tippscores.ui.theme.AppColorScheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val PerfGood = Color(0xFF16A34A)
private val PerfBad = Color(0xFFDC2626)

private fun perfMoney(v: Double): String =
    String.format(Locale.US, "%,d", abs(v).roundToInt()).replace(',', ' ') + " Ft"

private fun signedMoney(v: Double): String =
    (if (v >= 0) "+" else "−") + perfMoney(v)

/**
 * Teljesítmény-kártya a lezárt szelvényekről: eredmény, ROI, a halmozott profit görbéje,
 * hat számláló (találati arány, átlag szorzó, átlagtét, legnagyobb nyeremény / veszteség, széria)
 * és az utolsó szelvények pöttyei.
 */
@Composable
fun SlipPerformanceCard(slips: List<Slip>, stats: SlipStats, colors: AppColorScheme) {
    val insights = remember(slips) { SlipInsights.from(slips) }
    val profitable = stats.profit >= 0
    val tone = if (profitable) PerfGood else PerfBad
    val open = stats.placed - stats.settled

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "TELJESÍTMÉNY",
                        color = colors.tertiaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        signedMoney(stats.profit),
                        color = tone,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 26.sp
                    )
                    Text(
                        "${stats.settled} lezárt  •  ${stats.wins} nyert  •  $open nyitott",
                        color = colors.secondaryText,
                        fontSize = 12.sp
                    )
                }
                Surface(shape = RoundedCornerShape(50), color = tone.copy(alpha = 0.12f)) {
                    Text(
                        "ROI " + (if (stats.roiPercent >= 0) "+" else "") + "${stats.roiPercent.roundToInt()}%",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        color = tone,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            ProfitChart(
                values = insights.cumulative,
                tone = tone,
                colors = colors,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
            )
            Text(
                "Halmozott eredmény a lezárt szelvényeken",
                modifier = Modifier.padding(top = 3.dp),
                color = colors.tertiaryText,
                fontSize = 11.sp
            )

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatTile(
                    "Találati arány",
                    "${insights.winRatePercent.roundToInt()}%",
                    null,
                    colors,
                    Modifier.weight(1f)
                )
                StatTile(
                    "Átlag szorzó",
                    if (insights.avgOdd > 0) String.format(Locale.US, "%.2f", insights.avgOdd) else "–",
                    null,
                    colors,
                    Modifier.weight(1f)
                )
                StatTile(
                    "Átlagtét",
                    perfMoney(insights.avgStake),
                    null,
                    colors,
                    Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatTile(
                    "Legnagyobb nyeremény",
                    if (insights.bestWin > 0) "+" + perfMoney(insights.bestWin) else "–",
                    if (insights.bestWin > 0) PerfGood else null,
                    colors,
                    Modifier.weight(1f)
                )
                StatTile(
                    "Legnagyobb veszteség",
                    if (insights.worstLoss < 0) "−" + perfMoney(insights.worstLoss) else "–",
                    if (insights.worstLoss < 0) PerfBad else null,
                    colors,
                    Modifier.weight(1f)
                )
                StatTile(
                    "Aktuális széria",
                    when {
                        insights.currentStreak > 0 -> "🔥 ${insights.currentStreak} nyerő"
                        insights.currentStreak < 0 -> "${-insights.currentStreak} vesztes"
                        else -> "–"
                    },
                    when {
                        insights.currentStreak > 0 -> PerfGood
                        insights.currentStreak < 0 -> PerfBad
                        else -> null
                    },
                    colors,
                    Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))
            SlipResultDots(slips, colors)
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    valueColor: Color?,
    colors: AppColorScheme,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier, shape = RoundedCornerShape(12.dp), color = colors.statusChipBackground) {
        Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)) {
            Text(label, color = colors.tertiaryText, fontSize = 11.sp, maxLines = 1)
            Text(
                value,
                modifier = Modifier.padding(top = 2.dp),
                color = valueColor ?: colors.primaryText,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.sp,
                maxLines = 1
            )
        }
    }
}

/** Vonaldiagram a halmozott eredményről: nulla-vonal, kitöltés, pontok és kiemelt utolsó érték. */
@Composable
private fun ProfitChart(
    values: List<Double>,
    tone: Color,
    colors: AppColorScheme,
    modifier: Modifier
) {
    if (values.size < 3) {
        Box(
            modifier = modifier.background(colors.statusChipBackground, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "A görbe a második lezárt szelvénytől jelenik meg.",
                color = colors.tertiaryText,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
    } else {
        val dividerColor = colors.divider
        Canvas(modifier = modifier.background(colors.statusChipBackground, RoundedCornerShape(12.dp))) {
            val w = size.width
            val h = size.height
            val padX = 12.dp.toPx()
            val padY = 12.dp.toPx()
            val lo = min(values.min(), 0.0)
            val hi = max(values.max(), 0.0)
            val span = if (hi - lo < 1e-6) 1.0 else hi - lo

            fun px(i: Int): Float = padX + (w - 2 * padX) * i / (values.size - 1)
            fun py(v: Double): Float = padY + (h - 2 * padY) * (1f - ((v - lo) / span).toFloat())

            val zeroY = py(0.0)
            drawLine(
                color = dividerColor,
                start = Offset(padX, zeroY),
                end = Offset(w - padX, zeroY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            )

            val fill = Path().apply {
                moveTo(px(0), zeroY)
                for (i in values.indices) lineTo(px(i), py(values[i]))
                lineTo(px(values.size - 1), zeroY)
                close()
            }
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(listOf(tone.copy(alpha = 0.28f), tone.copy(alpha = 0.02f)))
            )

            val line = Path().apply {
                moveTo(px(0), py(values[0]))
                for (i in 1 until values.size) lineTo(px(i), py(values[i]))
            }
            drawPath(
                path = line,
                color = tone,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            if (values.size <= 14) {
                for (i in 1 until values.size - 1) {
                    drawCircle(tone, radius = 2.5.dp.toPx(), center = Offset(px(i), py(values[i])))
                }
            }
            val last = values.size - 1
            drawCircle(tone, radius = 5.dp.toPx(), center = Offset(px(last), py(values[last])))
            drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(px(last), py(values[last])))
        }
    }
}
