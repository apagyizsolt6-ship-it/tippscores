package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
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
import com.example.tippscores.data.local.CalibrationLogStore
import com.example.tippscores.domain.SourceReport
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

/** A modell önértékelése: melyik adatforrás javít valójában a becslésen (a lezárt meccsek alapján). */
@Composable
fun SourceCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val report = remember(version) {
        try {
            SourceReport.build(CalibrationLogStore(context).all())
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
            Text("🔬 Melyik adat számít?", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "A lezárt meccseken összeveti a modell hibáját (Brier, kisebb a jobb) ott, ahol egy adatforrást " +
                    "felhasznált, és ahol nem. A különbség tájékoztató: a két csoport meccsei nem teljesen " +
                    "egyformák. Csak az ezen funkció bevezetése után naplózott meccsekből számol.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))

            if (report == null || report.isEmpty) {
                Text(
                    "Még kevés a lezárt meccs (forrásonként legalább 15 kell mindkét oldalon).",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                report.sources.forEach { r ->
                    val better = r.improvement > 0.0
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(
                            r.label + ": " + (if (better) "javít" else "nem javít") + " (" +
                                (if (r.improvement >= 0) "-" else "+") +
                                String.format(Locale.US, "%.3f", kotlin.math.abs(r.improvement)) + " hiba)",
                            color = if (better) Color(0xFF16A34A) else Color(0xFFDC2626),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                        Text(
                            "Vele: ${r.withCount} meccs, hiba " + String.format(Locale.US, "%.3f", r.brierWith) +
                                " • nélküle: ${r.withoutCount} meccs, hiba " +
                                String.format(Locale.US, "%.3f", r.brierWithout),
                            color = colors.secondaryText,
                            fontSize = 10.sp
                        )
                        if (r.vsMarketWith != null && r.vsMarketWithout != null) {
                            Text(
                                "Piachoz képest: vele " + signed(r.vsMarketWith) + ", nélküle " + signed(r.vsMarketWithout) +
                                    " (negatív = a modell jobb a piacnál)",
                                color = colors.tertiaryText,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
                Text(
                    "${report.settled} lezárt meccs alapján",
                    modifier = Modifier.padding(top = 4.dp),
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
        }
    }
}

private fun signed(v: Double): String = (if (v >= 0) "+" else "") + String.format(Locale.US, "%.3f", v)
