package com.example.tippscores.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.MatchNoteStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.domain.PresetPreview
import com.example.tippscores.domain.SeasonSim
import com.example.tippscores.domain.SlipInsights
import com.example.tippscores.domain.SlipPresets
import com.example.tippscores.domain.TagStat
import com.example.tippscores.domain.ValueTip
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val IGood = Color(0xFF16A34A)
private val IBad = Color(0xFFDC2626)

private fun iMoney(v: Double): String =
    (if (v < 0) "−" else "") + String.format(Locale.US, "%,d", abs(v).roundToInt()).replace(',', ' ') + " Ft"

// ============================================================
// Meccsjegyzet
// ============================================================

/** A láb alatti jegyzet-sor: a jegyzet szövege, vagy egy halvány „+ jegyzet” gomb. Koppintásra szerkeszthető. */
@Composable
fun LegNoteLine(
    note: String?,
    colors: AppColorScheme,
    onInfo: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.padding(start = 24.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (note.isNullOrBlank()) {
            Text(
                "＋ jegyzet",
                modifier = Modifier.clickable(onClick = onClick),
                color = colors.tertiaryText,
                fontSize = 12.sp
            )
        } else {
            Surface(
                modifier = Modifier.clickable(onClick = onClick),
                shape = skinShape(RoundedCornerShape(8.dp)),
                color = Color(0xFFFEF3C7)
            ) {
                Text(
                    "📝 $note",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    color = Color(0xFF92400E),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (onInfo != null) {
            Spacer(Modifier.width(14.dp))
            Text(
                "ⓘ elemzés",
                modifier = Modifier.clickable(onClick = onInfo),
                color = skinAccent(ThemeSettings.accent, colors),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun NoteDialog(
    title: String,
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(title) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Jegyzet", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(MatchNoteStore.MAX_LENGTH) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("pl. sérült a csatár, fáradt a csapat", fontSize = 12.sp) },
                    maxLines = 3
                )
                Text(
                    "${text.length}/${MatchNoteStore.MAX_LENGTH}",
                    modifier = Modifier.padding(top = 4.dp),
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) { Text("Mentés", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Mégse") }
        }
    )
}

// ============================================================
// Címke-statisztika
// ============================================================

@Composable
fun SlipTagStatsCard(stats: List<TagStat>, colors: AppColorScheme) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "CÍMKÉK SZERINT",
                color = colors.tertiaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Spacer(Modifier.height(6.dp))
            val maxAbs = max(1.0, stats.maxOf { abs(it.profit) })
            stats.forEach { stat ->
                val tone = if (stat.profit >= 0) IGood else IBad
                Column(modifier = Modifier.padding(vertical = 5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "#${stat.tag}",
                            color = colors.primaryText,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                        Text(
                            "  ${stat.settled} db • ${stat.winRatePercent.roundToInt()}% • ROI " +
                                (if (stat.roiPercent >= 0) "+" else "") + "${stat.roiPercent.roundToInt()}%",
                            color = colors.secondaryText,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            (if (stat.profit >= 0) "+" else "") + iMoney(stat.profit),
                            color = tone,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                    val fraction = (abs(stat.profit) / maxAbs).toFloat().coerceIn(0.04f, 1f)
                    Box(
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .fillMaxWidth()
                            .height(6.dp)
                            .background(colors.statusChipBackground, RoundedCornerShape(3.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .height(6.dp)
                                .background(tone, RoundedCornerShape(3.dp))
                        )
                    }
                }
            }
        }
    }
}

// ============================================================
// Gyors szelvény-sablonok az értékes tippekből
// ============================================================

/** A három sablon kártyái; a gombra koppintva a tippek a piszkozatra kerülnek. */
@Composable
fun PresetList(
    tips: List<ValueTip>,
    colors: AppColorScheme,
    onPick: (PresetPreview) -> Unit
) {
    val previews = remember(tips) { SlipPresets.previews(tips) }
    val accent = ThemeSettings.accent
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        previews.forEach { preview ->
            val ready = preview.tips.isNotEmpty()
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (ready) Modifier.clickable { onPick(preview) } else Modifier),
                shape = RoundedCornerShape(14.dp),
                color = if (ready) accent.copy(alpha = 0.10f) else colors.statusChipBackground
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(preview.preset.emoji, fontSize = 24.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            preview.preset.title,
                            color = colors.primaryText,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                        Text(
                            if (ready) {
                                "${preview.tips.size} tipp • szorzó " +
                                    String.format(Locale.US, "%.2f", preview.combinedOdd) +
                                    " • esély ~" + "${(preview.chance * 100).roundToInt()}%"
                            } else {
                                "Most nincs elég megfelelő tipp"
                            },
                            color = colors.secondaryText,
                            fontSize = 12.sp
                        )
                        Text(preview.preset.blurb, color = colors.tertiaryText, fontSize = 12.sp)
                    }
                    if (ready) {
                        Text("Betöltés", color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
        if (tips.isEmpty()) {
            Text(
                "Még nincs értékes tipp a mai listához: futtasd a keresést a Tippek fülön.",
                color = colors.tertiaryText,
                fontSize = 12.sp
            )
        }
    }
}

// ============================================================
// Szezonszimulátor
// ============================================================

@Composable
fun SeasonSimCard(
    slips: List<Slip>,
    bankroll: Double,
    bankrollConfigured: Boolean,
    colors: AppColorScheme
) {
    val insights = remember(slips) { SlipInsights.from(slips) }
    val hasHistory = insights.settled >= 3 && insights.avgOdd > 1.0

    // Kezdőértékek a saját előzményekből (ha van elég), különben józan alapértékek
    var winPct by remember { mutableStateOf(if (hasHistory) insights.winRatePercent.roundToInt() else 35) }
    var odd by remember { mutableStateOf(if (hasHistory) (insights.avgOdd * 4).roundToInt() / 4.0 else 2.75) }
    var stake by remember {
        mutableStateOf(
            if (insights.settled > 0) (insights.avgStake / 500).roundToInt().coerceAtLeast(1) * 500 else 1000
        )
    }
    var count by remember { mutableStateOf(50) }

    val start = if (bankroll > 0) bankroll else 100_000.0
    val result = remember(winPct, odd, stake, count, start) {
        SeasonSim.simulate(start, stake.toDouble(), odd, winPct / 100.0, count)
    }
    val breakEven = if (odd > 1.0) 100.0 / odd else 100.0
    val edgeOk = winPct > breakEven

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "🎲 SZEZONSZIMULÁTOR",
                color = colors.tertiaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Text(
                if (hasHistory) "A saját lezárt szelvényeid átlagából indul, módosíthatod."
                else "Még kevés a lezárt szelvény, ezért általános alapértékekkel indul.",
                modifier = Modifier.padding(top = 2.dp),
                color = colors.secondaryText,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(8.dp))

            StepperRow("Találati arány", "$winPct%", colors,
                onMinus = { winPct = (winPct - 5).coerceAtLeast(5) },
                onPlus = { winPct = (winPct + 5).coerceAtMost(95) })
            StepperRow("Átlag szorzó", String.format(Locale.US, "%.2f", odd), colors,
                onMinus = { odd = (odd - 0.25).coerceAtLeast(1.25) },
                onPlus = { odd = (odd + 0.25).coerceAtMost(30.0) })
            StepperRow("Tét / szelvény", iMoney(stake.toDouble()), colors,
                onMinus = { stake = (stake - 500).coerceAtLeast(500) },
                onPlus = { stake = (stake + 500).coerceAtMost(100_000) })

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Szelvények száma", color = colors.secondaryText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                listOf(25, 50, 100).forEach { n ->
                    val on = count == n
                    Surface(
                        modifier = Modifier.padding(start = 6.dp).clickable { count = n },
                        shape = RoundedCornerShape(10.dp),
                        color = if (on) ThemeSettings.accent else colors.statusChipBackground
                    ) {
                        Text(
                            "$n",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            color = if (on) Color.White else colors.primaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            FanChart(result.p10Path, result.p50Path, result.p90Path, start, colors, Modifier.fillMaxWidth().height(96.dp))
            Text(
                "Induló keret: " + iMoney(start) + if (!bankrollConfigured) " (állítsd be a Bankroll kártyán)" else "",
                modifier = Modifier.padding(top = 3.dp),
                color = colors.tertiaryText,
                fontSize = 11.sp
            )

            Spacer(Modifier.height(8.dp))
            ResultLine("Pesszimista (10%)", iMoney(result.p10), colors)
            ResultLine("Középső", iMoney(result.p50), colors, bold = true)
            ResultLine("Optimista (90%)", iMoney(result.p90), colors)
            ResultLine(
                "Esély a veszteségre",
                "${(result.lossChance * 100).roundToInt()}%",
                colors,
                valueColor = if (result.lossChance > 0.5) IBad else IGood
            )
            ResultLine(
                "Esély a keret kifogyására",
                "${(result.ruinChance * 100).roundToInt()}%",
                colors,
                valueColor = if (result.ruinChance > 0.05) IBad else null
            )

            Text(
                if (edgeOk) {
                    "A ${String.format(Locale.US, "%.2f", odd)} szorzóhoz legalább " +
                        "${String.format(Locale.US, "%.0f", breakEven)}% találat kell a nullszaldóhoz: ez teljesül."
                } else {
                    "A ${String.format(Locale.US, "%.2f", odd)} szorzóhoz legalább " +
                        "${String.format(Locale.US, "%.0f", breakEven)}% találat kell a nullszaldóhoz: ez a beállításnál nem jön ki."
                },
                modifier = Modifier.padding(top = 6.dp),
                color = if (edgeOk) IGood else IBad,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "2000 véletlen kimenetel átlaga: szemléltetés, nem előrejelzés.",
                modifier = Modifier.padding(top = 2.dp),
                color = colors.tertiaryText,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: String,
    colors: AppColorScheme,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.secondaryText, fontSize = 12.sp, modifier = Modifier.weight(1f))
        StepButton("−", colors, onMinus)
        Text(
            value,
            modifier = Modifier.width(84.dp),
            color = colors.primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        StepButton("+", colors, onPlus)
    }
}

@Composable
private fun StepButton(text: String, colors: AppColorScheme, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = colors.statusChipBackground
    ) {
        Text(
            text,
            modifier = Modifier.width(34.dp).padding(vertical = 5.dp),
            color = ThemeSettings.accent,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 15.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ResultLine(
    label: String,
    value: String,
    colors: AppColorScheme,
    valueColor: Color? = null,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = colors.secondaryText, fontSize = 12.sp)
        Text(
            value,
            color = valueColor ?: colors.primaryText,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Bold,
            fontSize = if (bold) 14.sp else 12.sp
        )
    }
}

/** Három görbe (pesszimista, középső, optimista) az induló keret vonalával. */
@Composable
private fun FanChart(
    low: List<Double>,
    mid: List<Double>,
    high: List<Double>,
    start: Double,
    colors: AppColorScheme,
    modifier: Modifier
) {
    val divider = colors.divider
    val accent = ThemeSettings.accent
    Canvas(modifier = modifier.background(colors.statusChipBackground, RoundedCornerShape(12.dp))) {
        val n = mid.size
        if (n >= 2) {
            val padX = 10.dp.toPx()
            val padY = 10.dp.toPx()
            val lo = min(low.min(), start)
            val hi = max(high.max(), start)
            val span = if (hi - lo < 1e-6) 1.0 else hi - lo
            fun px(i: Int): Float = padX + (size.width - 2 * padX) * i / (n - 1)
            fun py(v: Double): Float = padY + (size.height - 2 * padY) * (1f - ((v - lo) / span).toFloat())

            drawLine(
                color = divider,
                start = Offset(padX, py(start)),
                end = Offset(size.width - padX, py(start)),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            )

            fun line(values: List<Double>, color: Color, width: Float) {
                val path = Path().apply {
                    moveTo(px(0), py(values[0]))
                    for (i in 1 until n) lineTo(px(i), py(values[i]))
                }
                drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            line(high, IGood.copy(alpha = 0.7f), 1.5.dp.toPx())
            line(low, IBad.copy(alpha = 0.7f), 1.5.dp.toPx())
            line(mid, accent, 2.5.dp.toPx())
        }
    }
}
