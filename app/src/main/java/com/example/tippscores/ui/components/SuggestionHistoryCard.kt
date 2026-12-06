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
import com.example.tippscores.data.local.SuggestionLogStore
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.domain.SuggestionReport
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

/** A szelvényjavaslatok utólagos kiértékelése: melyik változat hozott többet. */
@Composable
fun SuggestionHistoryCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val results = remember(version) {
        try {
            SuggestionReport.build(SuggestionLogStore(context).all(), ValueTipLogStore(context).all())
        } catch (_: Exception) {
            emptyList()
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("🎯 Javaslatok utólag", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Mit hozott volna a három szelvényjavaslat, ha mindegyik napi első javaslatára 1 egységet " +
                    "teszel? A kiértékelés a tipp-naplóból jön, így csak a lezárt meccsek számítanak.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))

            if (results.isEmpty()) {
                Text(
                    "Még nincs javaslat a naplóban. Az értékes tippek keresése után kezd gyűlni.",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                results.forEach { r ->
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(r.name, color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        if (r.settled == 0) {
                            Text(
                                "${r.total} javaslat, még egyik sem zárult le • átlagos szorzó " +
                                    String.format(Locale.US, "%.2f", r.averageOdd),
                                color = colors.secondaryText,
                                fontSize = 10.sp
                            )
                        } else {
                            Text(
                                "${r.wins}/${r.settled} bejött (" + String.format(Locale.US, "%.0f", r.hitPercent) +
                                    "%) • ROI " + (if (r.roiPercent >= 0) "+" else "") +
                                    String.format(Locale.US, "%.0f", r.roiPercent) + "% • átlagos szorzó " +
                                    String.format(Locale.US, "%.2f", r.averageOdd),
                                color = if (r.roiPercent >= 0) Color(0xFF16A34A) else Color(0xFFDC2626),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Text(
                    "Kis mintán az eredmény erősen ingadozik: legalább 30 lezárt javaslat után érdemes következtetni.",
                    modifier = Modifier.padding(top = 4.dp),
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
        }
    }
}
