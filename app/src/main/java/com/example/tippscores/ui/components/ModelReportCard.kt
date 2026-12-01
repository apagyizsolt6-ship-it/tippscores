package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ModelReport
import com.example.tippscores.data.local.PredictionLogStore
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale
import kotlin.math.roundToInt

private val Good = Color(0xFF16A34A)
private val Bad = Color(0xFFDC2626)
private val Accent = Color(0xFF2563EB)

/**
 * "Mennyire jó a modell?": a meccs előtt mentett jóslatokat veti össze a
 * tényleges eredményekkel (találati arány, Brier-pontszám, kalibráció).
 *
 * @param refreshKey változásakor újraolvassa a naplót (pl. új jóslat mentése után)
 */
@Composable
fun ModelReportCard(refreshKey: Any? = null) {
    val colors = LocalAppColors.current
    val context = LocalContext.current

    val report: ModelReport = remember(refreshKey) { PredictionLogStore(context).report() }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "🎯 Modell-ellenőrzés",
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                "A meccs előtt mentett jóslatok összevetése a valós eredménnyel.",
                color = colors.secondaryText,
                fontSize = 11.sp
            )

            Spacer(Modifier.height(10.dp))

            if (report.settled == 0) {
                Text(
                    "Még nincs lezárt meccs a naplóban." +
                        (if (report.pending > 0) " ${report.pending} jóslat vár az eredményre." else "") +
                        " Nyisd meg az Előrejelzés fület a meccsek előtt: a jóslat automatikusan " +
                        "mentődik, a meccs végén pedig kiértékelődik.",
                    color = colors.tertiaryText,
                    fontSize = 11.sp
                )
            } else {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Metric("Kimenetel", pct(report.outcomeAccuracy), Modifier.weight(1f))
                    Metric("Pontos eredmény", pct(report.exactAccuracy), Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Metric("Gólok (2,5)", pct(report.overAccuracy), Modifier.weight(1f))
                    Metric("Mindkét csapat lő", pct(report.bttsAccuracy), Modifier.weight(1f))
                }

                Spacer(Modifier.height(10.dp))

                val better = report.brier < report.baselineBrier
                Text(
                    "Brier-pontszám: ${f(report.brier)}  (találgatás: ${f(report.baselineBrier)}) – " +
                        if (better) "a modell jobb a találgatásnál" else "a modell egyelőre nem jobb a találgatásnál",
                    color = if (better) Good else Bad,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Minél alacsonyabb, annál jobb. ${report.settled} lezárt meccs alapján" +
                        (if (report.settled < 20) " (kevés meccs: az arányok még ingadozhatnak)." else "."),
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )

                if (report.buckets.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = colors.divider)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Kalibráció: ha a modell X%-ra tippelt, valóban ennyiszer nyert?",
                        color = colors.secondaryText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    report.buckets.forEach { bucket ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                bucket.label,
                                modifier = Modifier.width(78.dp),
                                color = colors.primaryText,
                                fontSize = 11.sp
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(8.dp)
                                    .background(colors.statusChipBackground, RoundedCornerShape(4.dp))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(bucket.hitRate.toFloat().coerceIn(0.02f, 1f))
                                        .height(8.dp)
                                        .background(Accent, RoundedCornerShape(4.dp))
                                )
                            }
                            Text(
                                "${pct(bucket.hitRate)} / ${pct(bucket.averageConfidence)} (${bucket.count})",
                                modifier = Modifier.padding(start = 8.dp),
                                color = colors.secondaryText,
                                fontSize = 10.sp
                            )
                        }
                    }
                    Text(
                        "Tényleges találat / a modell átlagos magabiztossága (meccsek száma)",
                        modifier = Modifier.padding(top = 4.dp),
                        color = colors.tertiaryText,
                        fontSize = 10.sp
                    )
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = colors.divider)
                Spacer(Modifier.height(8.dp))

                Text(
                    "Legutóbbi kiértékelt meccsek",
                    color = colors.secondaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )

                report.recent.forEach { entry ->
                    val hit = entry.outcomeHit == true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (hit) "✓" else "✗",
                            color = if (hit) Good else Bad,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier.width(20.dp)
                        )
                        Text(
                            "${entry.homeTeam} – ${entry.awayTeam}",
                            modifier = Modifier.weight(1f),
                            color = colors.primaryText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Text(
                            "${entry.finalHome}–${entry.finalAway}  (tipp ${entry.topHome}–${entry.topAway})",
                            color = colors.secondaryText,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier) {
    val colors = LocalAppColors.current
    Column(modifier = modifier) {
        Text(value, color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(label, color = colors.secondaryText, fontSize = 10.sp)
    }
}

private fun pct(value: Double): String = "${(value * 100).roundToInt()}%"

private fun f(value: Double): String = String.format(Locale.US, "%.3f", value)
