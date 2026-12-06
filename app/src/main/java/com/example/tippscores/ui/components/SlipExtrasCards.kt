package com.example.tippscores.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.PinnedMatchStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.domain.SlipComparer
import com.example.tippscores.domain.SlipSide
import com.example.tippscores.notifications.LiveScoreService
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val XGood = Color(0xFF16A34A)
private val XBad = Color(0xFFDC2626)

private fun xMoney(v: Double): String =
    String.format(Locale.US, "%,d", Math.round(v).toInt()).replace(',', ' ') + " Ft"

private fun xPct(v: Double): String = String.format(Locale.US, "%.0f", v * 100) + "%"

private fun xSigned(v: Double): String = (if (v >= 0) "+" else "") + String.format(Locale.US, "%.1f", v) + "%"

/** Élő szelvénykövetés kapcsoló: folyamatosan frissülő értesítés a nyitott szelvényekről. */
@Composable
fun SlipTrackerCard(openCount: Int, colors: AppColorScheme) {
    val context = LocalContext.current
    val prefs = remember { ApiPreferences(context) }
    var on by remember { mutableStateOf(prefs.slipTrackerOn) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("📍 Élő szelvénykövetés", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    "Folyamatosan frissülő értesítés a nyitott szelvényeidről: melyik láb jött be, melyik áll " +
                        "nyerésre vagy vesztésre, és rendszerszelvénynél hány fogadás él még. A lezárt képernyőn is " +
                        "látszik. Fogyasztja az API-keretet és az akkumulátort, amíg fut.",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
                if (on && openCount == 0) {
                    Text(
                        "Most nincs nyitott szelvény: az értesítés a következő leadáskor indul.",
                        modifier = Modifier.padding(top = 4.dp),
                        color = colors.secondaryText,
                        fontSize = 10.sp
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = on,
                onCheckedChange = { value ->
                    on = value
                    prefs.slipTrackerOn = value
                    try {
                        if (value && openCount > 0) {
                            LiveScoreService.start(context)
                        } else if (!value && PinnedMatchStore(context).all().isEmpty()) {
                            LiveScoreService.stop(context)
                        }
                    } catch (_: Exception) {
                    }
                }
            )
        }
    }
}

/** Két szelvény egymás mellett: hozam, esély, leggyengébb láb és a közös meccsek. */
@Composable
fun SlipCompareCard(slips: List<Slip>, draft: Slip?, colors: AppColorScheme) {
    val accent = ThemeSettings.accent
    val candidates = remember(slips, draft) { (listOfNotNull(draft) + slips).take(12) }
    var selA by remember { mutableStateOf<String?>(null) }
    var selB by remember { mutableStateOf<String?>(null) }

    if (candidates.size >= 2) Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("⚖ Szelvény-összehasonlítás", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(
                "Válassz ki kettőt (A és B), és egymás mellett látod a hozamot, az esélyt, a leggyengébb lábat " +
                    "és a közös meccseket.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))

            candidates.forEach { slip ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val label = if (slip.id == SlipComparer.DRAFT_ID) {
                        "Készülő szelvény • ${slip.legs.size} tipp"
                    } else {
                        "#" + slip.id.takeLast(5).uppercase() + " • " +
                            SimpleDateFormat("MM.dd. HH:mm", Locale.getDefault()).format(Date(slip.createdAt)) +
                            " • ${slip.legs.size} tipp" + (slip.system?.let { " • $it" } ?: "") +
                            when (slip.status) {
                                SlipStatus.OPEN -> ""
                                SlipStatus.WON -> " • nyert"
                                SlipStatus.LOST -> " • vesztett"
                            }
                    }
                    Text(label, modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 11.sp)
                    PickChip("A", selA == slip.id, accent, colors) {
                        selA = if (selA == slip.id) null else slip.id
                        if (selB == slip.id) selB = null
                    }
                    Spacer(Modifier.width(4.dp))
                    PickChip("B", selB == slip.id, accent, colors) {
                        selB = if (selB == slip.id) null else slip.id
                        if (selA == slip.id) selA = null
                    }
                }
            }

            val a = candidates.firstOrNull { it.id == selA }
            val b = candidates.firstOrNull { it.id == selB }
            if (a != null && b != null) {
                val result = remember(a, b) { SlipComparer.compare(a, b) }
                Spacer(Modifier.height(8.dp))
                CompareRow("", result.a.title, result.b.title, colors, header = true)
                CompareRow("Kötés", result.a.kind, result.b.kind, colors)
                CompareRow("Tét", xMoney(result.a.stake.toDouble()), xMoney(result.b.stake.toDouble()), colors)
                CompareRow("Legnagyobb nyeremény", xMoney(result.a.maxReturn), xMoney(result.b.maxReturn), colors)
                CompareRow(
                    "Várható hozam",
                    xSigned(result.a.expectedProfitPercent),
                    xSigned(result.b.expectedProfitPercent),
                    colors,
                    colorA = if (result.a.expectedProfitPercent >= 0) XGood else XBad,
                    colorB = if (result.b.expectedProfitPercent >= 0) XGood else XBad
                )
                CompareRow(
                    "Esély (${shortChance(result.a)} / ${shortChance(result.b)})",
                    xPct(result.a.chance),
                    xPct(result.b.chance),
                    colors
                )
                CompareRow(
                    "Leggyengébb láb",
                    result.a.weakest?.let { "$it (${xPct(result.a.weakestProb)})" } ?: "–",
                    result.b.weakest?.let { "$it (${xPct(result.b.weakestProb)})" } ?: "–",
                    colors
                )

                Spacer(Modifier.height(6.dp))
                result.verdict.forEach {
                    Text("• $it", modifier = Modifier.padding(top = 2.dp), color = colors.primaryText, fontSize = 10.sp)
                }
                if (result.sameTip.isNotEmpty()) {
                    Text(
                        "Közös tipp: " + result.sameTip.joinToString(", "),
                        modifier = Modifier.padding(top = 3.dp),
                        color = colors.tertiaryText,
                        fontSize = 10.sp
                    )
                }
                if (result.oppositeTip.isNotEmpty()) {
                    Text(
                        "Eltérő tipp: " + result.oppositeTip.joinToString(", "),
                        modifier = Modifier.padding(top = 2.dp),
                        color = colors.tertiaryText,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

private fun shortChance(side: SlipSide): String =
    if (side.chanceLabel.contains("nyereség")) "nyereség" else "mind bejön"

@Composable
private fun PickChip(label: String, selected: Boolean, accent: Color, colors: AppColorScheme, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = if (selected) accent else colors.statusChipBackground
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = if (selected) Color.White else colors.secondaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun CompareRow(
    label: String,
    a: String,
    b: String,
    colors: AppColorScheme,
    header: Boolean = false,
    colorA: Color? = null,
    colorB: Color? = null
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        Text(label, modifier = Modifier.weight(1.2f), color = colors.tertiaryText, fontSize = 10.sp)
        Text(
            a,
            modifier = Modifier.weight(1f),
            color = colorA ?: colors.primaryText,
            fontWeight = if (header) FontWeight.ExtraBold else FontWeight.SemiBold,
            fontSize = 10.sp,
            textAlign = TextAlign.End
        )
        Spacer(Modifier.width(8.dp))
        Text(
            b,
            modifier = Modifier.weight(1f),
            color = colorB ?: colors.primaryText,
            fontWeight = if (header) FontWeight.ExtraBold else FontWeight.SemiBold,
            fontSize = 10.sp,
            textAlign = TextAlign.End
        )
    }
}
