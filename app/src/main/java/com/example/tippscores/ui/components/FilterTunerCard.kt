package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ValueFilterStore
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.domain.FilterTuner
import com.example.tippscores.domain.TuneOption
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

/** Szűrő-önhangolás: melyik beállítás adta volna a legjobb ROI-t a lezárt tippeken. */
@Composable
fun FilterTunerCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    var appliedIndex by remember { mutableStateOf(-1) }

    val result = remember(version) {
        try {
            FilterTuner.tune(ValueTipLogStore(context).all())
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
            Text("🎚 Szűrő-önhangolás", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Végigpróbálja a minimális megbízhatóság, a minimális várható hozam és a legnagyobb szorzó " +
                    "kombinációit a lezárt tippeken. Figyelem: a múltra illesztett szűrő a jövőben " +
                    "gyengébben teljesíthet, főleg kis mintán.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))

            if (result == null || !result.enough) {
                Text(
                    "Még kevés a lezárt tipp: legalább ${FilterTuner.MIN_SETTLED} kell a javaslathoz " +
                        "(most ${result?.settled ?: 0}).",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                Text(
                    "Szűrő nélkül: ${result.baseline.count} tipp, ROI " + signed(result.baseline.roiPercent) + "%",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
                if (result.best.isEmpty()) {
                    Text(
                        "Egyik szűrő-kombinációnak sincs elég tippje a megbízható összehasonlításhoz.",
                        modifier = Modifier.padding(top = 4.dp),
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                }
                result.best.forEachIndexed { index, option ->
                    val better = option.score > result.baseline.score
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        Text(
                            describe(option),
                            color = colors.primaryText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                        Text(
                            "${option.count} tipp, " + String.format(Locale.US, "%.0f", option.hitPercent) +
                                "% bejött, ROI " + signed(option.roiPercent) + "%" +
                                (if (better) "" else " (óvatos pontszám szerint nem jobb az alapnál)"),
                            color = if (option.roiPercent >= 0) Color(0xFF16A34A) else Color(0xFFDC2626),
                            fontSize = 11.sp
                        )
                        Text(
                            if (appliedIndex == index) "✓ Átvéve az Értékes tippek szűrőjébe" else "Átveszem a szűrőbe",
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .clickable {
                                    try {
                                        val store = ValueFilterStore(context)
                                        store.save(
                                            store.load().copy(
                                                minConfidence = option.minConfidence,
                                                minEdgePct = option.minEdgePct,
                                                maxOdd = option.maxOdd
                                            )
                                        )
                                        appliedIndex = index
                                    } catch (_: Exception) {
                                    }
                                },
                            color = ThemeSettings.accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

private fun describe(o: TuneOption): String {
    val parts = mutableListOf<String>()
    if (o.minConfidence > 0) parts += "megbízhatóság ≥ ${o.minConfidence}"
    if (o.minEdgePct > 0) parts += "hozam ≥ ${o.minEdgePct}%"
    if (o.maxOdd > 0.0) parts += "szorzó ≤ " + String.format(Locale.US, "%.1f", o.maxOdd)
    return parts.joinToString(", ")
}

private fun signed(v: Double): String = (if (v >= 0) "+" else "") + String.format(Locale.US, "%.1f", v)
