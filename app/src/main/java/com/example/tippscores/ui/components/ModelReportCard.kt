package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ModelCalibrationStore
import com.example.tippscores.data.local.ModelReport
import com.example.tippscores.data.local.PredictionLogStore
import com.example.tippscores.domain.Calibration
import com.example.tippscores.domain.ModelTuner
import com.example.tippscores.domain.TuneResult
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale
import kotlin.math.roundToInt

private val Good = Color(0xFF16A34A)
private val Bad = Color(0xFFDC2626)
private val Accent: Color get() = ThemeSettings.accent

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
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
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
                            "${TeamNames.display(entry.homeTeam)} – ${TeamNames.display(entry.awayTeam)}",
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

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = colors.divider)
            Spacer(Modifier.height(10.dp))

            TuningSection(settled = report.settled)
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

/**
 * Modell-hangolás: a lezárt meccsek alapján beállítja a hazai pálya előnyt, a gólszám-skálát
 * és a döntetlen-korrekciót. Az eredmény csak jóváhagyás után lép életbe.
 */
@Composable
private fun TuningSection(settled: Int) {
    val colors = LocalAppColors.current
    val context = LocalContext.current

    var active by remember { mutableStateOf(ModelCalibrationStore.load(context)) }
    var result by remember { mutableStateOf<TuneResult?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    Text(
        "⚙️ Modell-hangolás",
        color = colors.primaryText,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp
    )

    Text(
        if (active.isNeutral) {
            "Jelenleg az alap modell fut."
        } else {
            "Hangolt modell aktív: hazai pálya ×${fx(active.homeAdj)}, gólszám ×${fx(active.goalScale)}, " +
                "döntetlen ×${fx(active.drawBoost)}."
        },
        modifier = Modifier.padding(top = 2.dp),
        color = colors.secondaryText,
        fontSize = 11.sp
    )

    Spacer(Modifier.height(8.dp))

    if (settled < ModelTuner.MIN_SAMPLES) {
        Text(
            "A hangoláshoz legalább ${ModelTuner.MIN_SAMPLES} lezárt meccs kell " +
                "(most $settled van), különben csak a véletlent tanulná meg.",
            color = colors.tertiaryText,
            fontSize = 11.sp
        )
    } else {
        ActionButton("Hangolás a lezárt meccseken") {
            val tuned = ModelTuner.tune(PredictionLogStore(context).all())
            result = tuned
            message = if (tuned == null) "Nem sikerült a hangolás." else null
        }
    }

    val tuned = result
    if (tuned != null) {
        Spacer(Modifier.height(8.dp))
        val better = tuned.improvement > 0.0005

        Text(
            "Javaslat: hazai pálya ×${fx(tuned.calibration.homeAdj)}, " +
                "gólszám ×${fx(tuned.calibration.goalScale)}, " +
                "döntetlen ×${fx(tuned.calibration.drawBoost)}",
            color = colors.primaryText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "Hibapontszám ${"%.3f".format(java.util.Locale.US, tuned.scoreBefore)} → " +
                "${"%.3f".format(java.util.Locale.US, tuned.scoreAfter)} (${tuned.samples} meccsen). " +
                if (better) {
                    "Ez a már látott meccsekre számolt javulás, élesben kisebb lehet."
                } else {
                    "Nincs érdemi javulás: az alap modell ezen az adaton jól áll."
                },
            modifier = Modifier.padding(top = 2.dp),
            color = if (better) Good else colors.secondaryText,
            fontSize = 11.sp
        )

        if (better) {
            Spacer(Modifier.height(8.dp))
            ActionButton("Alkalmaz") {
                ModelCalibrationStore.save(context, tuned.calibration)
                active = tuned.calibration
                result = null
                message = "A hangolt modell mostantól az új jóslatokra érvényes."
            }
        }
    }

    if (!active.isNeutral) {
        Spacer(Modifier.height(8.dp))
        ActionButton("Visszaállítás az alap modellre") {
            ModelCalibrationStore.reset(context)
            active = Calibration()
            message = "Visszaállítva az alap modellre."
        }
    }

    message?.let {
        Text(it, modifier = Modifier.padding(top = 6.dp), color = colors.secondaryText, fontSize = 11.sp)
    }
}

@Composable
private fun ActionButton(text: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = LocalAppColors.current.chipBackground
    ) {
        Text(
            text,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 9.dp),
            color = Accent,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

private fun fx(value: Double): String = String.format(Locale.US, "%.2f", value)
