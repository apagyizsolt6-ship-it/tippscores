package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.domain.JournalBucket
import com.example.tippscores.domain.JournalSection
import com.example.tippscores.domain.BetJournalAnalyzer
import com.example.tippscores.ui.theme.AppColorScheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val AGood = Color(0xFF16A34A)
private val ABad = Color(0xFFDC2626)

private fun aMoney(v: Double): String =
    (if (v > 0.5) "+" else if (v < -0.5) "−" else "") +
        String.format(Locale.US, "%,d", abs(v).roundToInt()).replace(',', ' ') + " Ft"

private fun aUnits(v: Double): String =
    (if (v > 0.005) "+" else if (v < -0.005) "−" else "") + String.format(Locale.US, "%.1f", abs(v)).replace('.', ',') + " egys."

private fun aPct(v: Double): String = String.format(Locale.US, "%.0f%%", v)

/** Fogadási napló: szűrhető elemzés a lezárt szelvényekről (időszak, iroda). */
@Composable
fun BetJournalCard(slips: List<Slip>, colors: AppColorScheme) {
    var period by remember { mutableStateOf<Int?>(null) }
    var bookmaker by remember { mutableStateOf<String?>(null) }
    val analysis = remember(slips, period, bookmaker) { BetJournalAnalyzer.build(slips, period, bookmaker) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("📒 Fogadási napló", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(
                "Hol nyersz és hol veszítesz: szűrhető elemzés a lezárt szelvényeidből.",
                color = colors.secondaryText,
                fontSize = 11.sp
            )

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf<Pair<String, Int?>>("7 nap" to 7, "30 nap" to 30, "90 nap" to 90, "Mind" to null).forEach { (label, days) ->
                    FilterPill(label, selected = period == days, colors = colors) { period = days }
                }
            }
            if (analysis.bookmakers.size > 1) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterPill("Minden iroda", selected = bookmaker == null, colors = colors) { bookmaker = null }
                    analysis.bookmakers.forEach { b ->
                        FilterPill(b, selected = bookmaker == b, colors = colors) { bookmaker = b }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            val t = analysis.total
            if (t.count == 0) {
                Text("Ebben a szűrésben nincs lezárt szelvény.", color = colors.secondaryText, fontSize = 12.sp)
            } else {
                val tone = if (t.profit >= 0) AGood else ABad
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("EREDMÉNY", color = colors.tertiaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(aMoney(t.profit), color = tone, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("ROI ${aPct(t.roiPercent)}", color = tone, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            "${t.count} szelvény • találat ${aPct(t.hitPercent)}",
                            color = colors.secondaryText,
                            fontSize = 11.sp
                        )
                    }
                }

                analysis.sections.forEach { section ->
                    SectionBlock(section, colors)
                }
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, colors: AppColorScheme, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color.White else colors.primaryText,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color(0xFF2563EB) else colors.chipBackground)
            .bounceClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

@Composable
private fun SectionBlock(section: JournalSection, colors: AppColorScheme) {
    Spacer(Modifier.height(14.dp))
    Text(section.title.uppercase(), color = colors.tertiaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
    val maxAbs = (section.buckets.maxOfOrNull { abs(it.roiPercent) } ?: 1.0).coerceAtLeast(20.0)
    section.buckets.forEach { b -> BucketRow(b, section.perLeg, maxAbs, colors) }
}

@Composable
private fun BucketRow(b: JournalBucket, perLeg: Boolean, maxAbs: Double, colors: AppColorScheme) {
    val tone = if (b.profit >= 0) AGood else ABad
    Column(modifier = Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(b.label, color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${b.count} ${if (perLeg) "tipp" else "szelvény"} • találat ${aPct(b.hitPercent)}",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (perLeg) aUnits(b.profit) else aMoney(b.profit),
                    color = tone,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text("ROI ${aPct(b.roiPercent)}", color = tone, fontSize = 10.sp)
            }
        }
        val frac = (abs(b.roiPercent) / maxAbs).toFloat().coerceIn(0.03f, 1f)
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(50))
                .background(colors.chipBackground)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(tone.copy(alpha = 0.8f))
            )
        }
    }
}
