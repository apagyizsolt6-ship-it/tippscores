package com.example.tippscores.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.data.local.OddsPoint
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private val HomeColor = Color(0xFF2563EB)
private val DrawColor = Color(0xFF6B7280)
private val AwayColor = Color(0xFFDC2626)

/**
 * Szorzómozgás: a meccs 1X2 szorzóinak alakulása az idő függvényében. A pontokat az app
 * gyűjti a lekérdezéseknél, ezért a görbe attól kezdve látszik, hogy az app először látta a meccset.
 */
@Composable
fun OddsMovementCard(
    matchId: String,
    odds: OddsInfo?
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current

    var points by remember(matchId) {
        mutableStateOf(OddsHistoryStore.points(context, matchId))
    }

    // Új szorzó-lekérdezéskor pillanatfelvétel
    LaunchedEffect(odds) {
        if (odds != null) {
            points = OddsHistoryStore.record(context, matchId, odds)
        }
    }

    val marketTitle = odds?.markets?.firstOrNull { it.title.contains("1X2") }?.title

    if (marketTitle != null) {
        val series = listOf(
            Triple("Hazai", HomeColor, OddsHistoryStore.key(marketTitle, "Hazai")),
            Triple("Döntetlen", DrawColor, OddsHistoryStore.key(marketTitle, "Döntetlen")),
            Triple("Vendég", AwayColor, OddsHistoryStore.key(marketTitle, "Vendég"))
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    "📉 Szorzómozgás",
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    "A legjobb szorzó alakulása. Ha a szorzó esik, a piac egyre inkább hisz a kimenetelben.",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )

                Spacer(Modifier.height(8.dp))

                if (points.size < 2) {
                    Text(
                        "Még kevés a mért adat: az app minden lekérdezésnél elmenti a szorzókat, " +
                            "a görbe pár óra múlva rajzolódik ki.",
                        color = colors.tertiaryText,
                        fontSize = 11.sp
                    )
                } else {
                    val lines = series.map { (_, _, key) -> points.map { it.odds[key] } }
                    val all = lines.flatMap { line -> line.filterNotNull() }

                    if (all.isNotEmpty()) {
                        val lo = all.minOrNull() ?: 0.0
                        val hi = all.maxOrNull() ?: 0.0
                        val span = max(0.2, hi - lo)
                        val t0 = points.first().at
                        val t1 = max(points.last().at, t0 + 1)
                        val grid = colors.divider

                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                        ) {
                            drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.5f)
                            drawLine(grid, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.5f)

                            series.forEachIndexed { index, (_, color, _) ->
                                val path = Path()
                                var started = false
                                points.forEachIndexed { i, point ->
                                    val value = lines[index][i] ?: return@forEachIndexed
                                    val x = (point.at - t0).toFloat() / (t1 - t0).toFloat() * size.width
                                    val y = size.height -
                                        ((value - (lo - span * 0.08)) / (span * 1.16)).toFloat() * size.height
                                    if (!started) {
                                        path.moveTo(x, y)
                                        started = true
                                    } else {
                                        path.lineTo(x, y)
                                    }
                                }
                                drawPath(path, color, style = Stroke(width = 4f))
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                String.format(Locale.US, "%.2f", hi),
                                modifier = Modifier.weight(1f),
                                color = colors.tertiaryText,
                                fontSize = 9.sp
                            )
                            Text(
                                String.format(Locale.US, "%.2f", lo),
                                color = colors.tertiaryText,
                                fontSize = 9.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    series.forEachIndexed { index, (label, color, key) ->
                        val first = points.firstOrNull { it.odds[key] != null }?.odds?.get(key)
                        val last = points.lastOrNull { it.odds[key] != null }?.odds?.get(key)
                        if (first != null && last != null) {
                            val change = (last - first) / first * 100.0
                            Row(modifier = Modifier.padding(top = 2.dp)) {
                                Text(
                                    "● $label",
                                    modifier = Modifier.weight(1f),
                                    color = color,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                )
                                Text(
                                    String.format(Locale.US, "%.2f → %.2f", first, last) +
                                        if (abs(change) >= 0.5) {
                                            String.format(Locale.US, "  (%+.0f%%)", change)
                                        } else {
                                            "  (változatlan)"
                                        },
                                    color = colors.secondaryText,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    Text(
                        "${points.size} mérés, ${durationText(points)} alatt.",
                        modifier = Modifier.padding(top = 4.dp),
                        color = colors.tertiaryText,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

private fun durationText(points: List<OddsPoint>): String {
    val minutes = (points.last().at - points.first().at) / 60000L
    return when {
        minutes < 60 -> "$minutes perc"
        minutes < 48 * 60 -> "${minutes / 60} óra"
        else -> "${minutes / (24 * 60)} nap"
    }
}
