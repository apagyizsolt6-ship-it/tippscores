package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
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
import androidx.compose.foundation.clickable
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.domain.BreakdownBucket
import com.example.tippscores.domain.PerformanceBreakdown
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

/** Eredmény-elemzés: hol nyersz és hol veszítesz (a lezárt értékes tippek alapján). */
@Composable
fun PerformanceCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val sections = remember(version) {
        try {
            PerformanceBreakdown.build(ValueTipLogStore(context).all())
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
            Text("🔎 Hol nyersz, hol veszítesz?", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "A lezárt értékes tippek eredménye 1 egységes téttel, szeletekre bontva. Kis szeleteknél " +
                    "(5–10 tipp alatt) a szerencse dominál, ne hozz belőle nagy következtetést.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))

            if (sections.isEmpty()) {
                Text("Még nincs lezárt tipp a naplóban.", color = colors.secondaryText, fontSize = 11.sp)
            } else {
                val shown = if (expanded) sections else sections.take(3)
                shown.forEach { section ->
                    Text(
                        section.title,
                        modifier = Modifier.padding(top = 6.dp),
                        color = colors.primaryText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                    section.buckets.forEach { BucketLine(it) }
                }
                if (sections.size > 3) {
                    Text(
                        if (expanded) "Kevesebb ▲" else "Még ${sections.size - 3} bontás ▼",
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .clickable { expanded = !expanded },
                        color = ThemeSettings.accent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun BucketLine(b: BreakdownBucket) {
    val colors = LocalAppColors.current
    Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
        Text(
            b.label + " (${b.count})",
            color = colors.secondaryText,
            fontSize = 11.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            String.format(Locale.US, "%.0f", b.hitPercent) + "% • ROI " +
                (if (b.roiPercent >= 0) "+" else "") + String.format(Locale.US, "%.0f", b.roiPercent) + "%",
            color = if (b.roiPercent >= 0) Color(0xFF16A34A) else Color(0xFFDC2626),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
