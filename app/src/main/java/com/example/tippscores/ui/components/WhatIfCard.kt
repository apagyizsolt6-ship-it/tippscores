package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.domain.WhatIfFilter
import com.example.tippscores.domain.WhatIfResult
import com.example.tippscores.domain.WhatIfSimulator
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

private val Good = Color(0xFF16A34A)
private val Bad = Color(0xFFDC2626)

private fun sgn(v: Double): String = (if (v >= 0) "+" else "") + String.format(Locale.US, "%.1f", v)

/** "Mi lett volna, ha": csúszkákkal állítható szűrők a lezárt tippjeid naplóján. */
@Composable
fun WhatIfCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val tips = remember(version) {
        try {
            ValueTipLogStore(context).all()
        } catch (_: Exception) {
            emptyList()
        }
    }
    var minEdge by remember { mutableFloatStateOf(4f) }
    var maxOdd by remember { mutableFloatStateOf(10f) }
    var minConf by remember { mutableFloatStateOf(0f) }

    val base = remember(tips) { WhatIfSimulator.simulate(tips, WhatIfFilter()) }
    val result = remember(tips, minEdge, maxOdd, minConf) {
        WhatIfSimulator.simulate(
            tips,
            WhatIfFilter(
                minEdgePercent = minEdge.toInt(),
                maxOdd = maxOdd.toDouble(),
                minConfidence = minConf.toInt()
            )
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("🔮 Mi lett volna, ha…", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Állítsd a szűrőket, és megnézheted, mit hozott volna a lezárt tippjeiden. Kis mintán a " +
                    "legjobb beállítás könnyen szerencse: ne ahhoz igazítsd a jövőt.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))

            if (base.count + base.excluded == 0) {
                Text("Még nincs lezárt, naplózott tipp.", color = colors.secondaryText, fontSize = 11.sp)
            } else {
                Text("Minimális várható érték: ${minEdge.toInt()}%", color = colors.primaryText, fontSize = 11.sp)
                Slider(value = minEdge, onValueChange = { minEdge = it }, valueRange = 4f..20f, steps = 15)
                Text("Legnagyobb szorzó: ${String.format(Locale.US, "%.0f", maxOdd)}", color = colors.primaryText, fontSize = 11.sp)
                Slider(value = maxOdd, onValueChange = { maxOdd = it }, valueRange = 2f..10f, steps = 7)
                Text("Minimális megbízhatóság: ${minConf.toInt()}", color = colors.primaryText, fontSize = 11.sp)
                Slider(value = minConf, onValueChange = { minConf = it }, valueRange = 0f..80f, steps = 7)

                Spacer(Modifier.height(4.dp))
                ResultLine("Minden tippel", base, colors.secondaryText)
                ResultLine("Ezzel a szűrővel", result, colors.primaryText)
                if (result.excluded > base.excluded) {
                    Text(
                        "${result.excluded - base.excluded} tipp esett ki a szűrőn.",
                        modifier = Modifier.padding(top = 2.dp),
                        color = colors.tertiaryText,
                        fontSize = 10.sp
                    )
                }
                if (result.count in 1..19) {
                    Text(
                        "⚠ Csak ${result.count} tipp maradt: ennyiből nem lehet megbízható következtetést levonni.",
                        modifier = Modifier.padding(top = 2.dp),
                        color = Bad,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultLine(label: String, r: WhatIfResult, labelColor: Color) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 3.dp)) {
        Text(label + " (${r.count})", color = labelColor, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text(
            String.format(Locale.US, "%.0f", r.hitPercent) + "% • ROI " + sgn(r.roiPercent) + "%",
            color = if (r.roiPercent >= 0) Good else Bad,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp
        )
    }
}
