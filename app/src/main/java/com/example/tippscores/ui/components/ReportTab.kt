package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.util.CardRow
import com.example.tippscores.data.util.ShareCard
import com.example.tippscores.domain.PeriodReport
import com.example.tippscores.domain.ReportBuilder
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val Accent: Color get() = ThemeSettings.accent
private val Good = Color(0xFF16A34A)
private val Bad = Color(0xFFDC2626)

private val PERIODS: List<Triple<String, Int?, String>> = listOf(
    Triple("Hét", 7, "Az elmúlt 7 nap"),
    Triple("Hónap", 30, "Az elmúlt 30 nap"),
    Triple("Mind", null, "Összes adat")
)

/** Heti / havi riport: tippjáték, szelvények és a modell eredménye egy helyen, megosztható képként is. */
@Composable
fun ReportTab(slipVersion: Int) {
    val colors = LocalAppColors.current
    val context = LocalContext.current

    var periodIndex by remember { mutableIntStateOf(0) }
    var editing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    // A tárak feldolgozása háttérszálon, mielőtt a kártyák megjelennek
    val warm by androidx.compose.runtime.produceState(false) {
        com.example.tippscores.data.local.StoreWarmup.run(context)
        value = true
    }

    val period = PERIODS[periodIndex]
    val reportState by androidx.compose.runtime.produceState<PeriodReport?>(
        initialValue = null, periodIndex, slipVersion
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            ReportBuilder.build(context, period.second, period.third)
        }
    }
    val report = reportState

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth()) {
                PERIODS.forEachIndexed { index, (title, _, _) ->
                    val selected = index == periodIndex
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = if (index < PERIODS.lastIndex) 6.dp else 0.dp)
                            .clickable { periodIndex = index },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) Accent else colors.cardBackground
                    ) {
                        Text(
                            title,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 9.dp),
                            color = if (selected) Color.White else colors.primaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        item { CustomizeButton(editing = editing, onToggle = { editing = !editing }) }
        if (editing) {
            item {
                TabEditorCard(
                    "✎ Kártyák sorrendje és láthatósága",
                    com.example.tippscores.data.local.UiLayout.groups.first { it.scope == "stats" }
                )
            }
        }

        if (report == null) {
            item {
                Text(
                    "Riport készítése…",
                    modifier = Modifier.padding(18.dp),
                    color = colors.secondaryText,
                    fontSize = 12.sp
                )
            }
        } else if (report.isEmpty) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
                ) {
                    Text(
                        "Ebben az időszakban még nincs adat. Adj le tippeket, rögzíts szelvényt, vagy nyisd " +
                            "meg az Értékes tippeket, hogy a modell jóslatai is gyűljenek.",
                        modifier = Modifier.padding(18.dp),
                        color = colors.secondaryText,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        val reportReady = report != null && !report.isEmpty
        // Az első négy kártya a riporttól függetlenül látszik, a többi csak adat esetén
        com.example.tippscores.data.local.UiLayout.ordered("stats").forEach { key ->
            val title = key.removePrefix("stats:")
            if (title in ALWAYS_CARDS || reportReady) {
                item(key = key) {
                    FoldCard(title, group = "stats") { StatCardBody(title, warm, slipVersion, report) }
                }
            }
        }

        if (reportReady && report != null) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { shareReport(context, report) },
                    shape = RoundedCornerShape(12.dp),
                    color = Accent
                ) {
                    Text(
                        "📤 Riport megosztása képként",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

private val ALWAYS_CARDS = setOf("🤖 Bot", "🧪 Stratégia labor", "📅 Szezon adatok", "🎯 Esélyes tippek elemzése")

/** Egy Statisztika-kártya tartalma a címe alapján (a sorrendet a Testreszabás adja). */
@Composable
private fun StatCardBody(title: String, warm: Boolean, slipVersion: Int, report: PeriodReport?) {
    when (title) {
        "🤖 Bot" -> Deferred(warm) { BotCard(slipVersion) }
        "🧪 Stratégia labor" -> Deferred(warm) { StrategyLabCard(slipVersion) }
        "📅 Szezon adatok" -> Deferred(warm) { SeasonDataCard(slipVersion) }
        "🎯 Esélyes tippek elemzése" -> Deferred(warm) { AdvisorReportCard(slipVersion) }
        "🎫 Szelvények" -> if (report != null) Deferred(warm) { SlipsCard(report) }
        "💡 Tippek" -> if (report != null) Deferred(warm) { TipsCard(report) }
        "🧠 Modell" -> if (report != null) Deferred(warm) { ModelCard(report) }
        "⏪ Visszatesztelés" -> Deferred(warm) { BacktestCard(slipVersion) }
        "📊 Teljesítmény" -> Deferred(warm) { PerformanceCard(slipVersion) }
        "🎛 Szűrőhangoló" -> Deferred(warm) { FilterTunerCard(slipVersion) }
        "🔮 Mi lett volna, ha" -> Deferred(warm) { WhatIfCard(slipVersion) }
        "📈 CLV" -> Deferred(warm) { ClvCard(slipVersion) }
        "🗓 Havi összesítő" -> Deferred(warm) { MonthlyCard(slipVersion) }
        "🏦 Fogadóirodák" -> Deferred(warm) { BookmakerCard(slipVersion) }
        "💹 Tőkegörbe" -> Deferred(warm) { EquityCard(slipVersion) }
        "⚠ Kockázat" -> Deferred(warm) { RiskCard(slipVersion) }
        "😤 Tilt-figyelő" -> Deferred(warm) { TiltCard(slipVersion) }
        "📆 Éves riport" -> Deferred(warm) { YearlyReportCard(slipVersion) }
        "🏆 Ligák pontossága" -> Deferred(warm) { LeagueAccuracyCard(slipVersion) }
        "🕘 Javaslat-előzmények" -> Deferred(warm) { SuggestionHistoryCard(slipVersion) }
        "ℹ Adatforrás" -> Deferred(warm) { SourceCard(slipVersion) }
        "🌍 Liga profilok" -> Deferred(warm) { LeagueProfilesCard(slipVersion) }
        else -> {}
    }
}

/**
 * A nehéz kártyák csak a tárak előfeldolgozása után, és a helykitöltő kirajzolása utáni képkockában épülnek fel,
 * így a görgetés közben nem egy képkockában készül el több kártya.
 */
@Composable
private fun Deferred(warm: Boolean, content: @Composable () -> Unit) {
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(warm) {
        if (warm) {
            androidx.compose.runtime.withFrameNanos { }
            ready = true
        }
    }
    if (ready) {
        content()
    } else {
        Spacer(Modifier.fillMaxWidth().height(96.dp))
    }
}

@Composable
private fun SlipsCard(report: PeriodReport) {
    val colors = LocalAppColors.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("🧾 Szelvények", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(report.label, color = colors.tertiaryText, fontSize = 10.sp)
            Spacer(Modifier.height(8.dp))

            if (report.slipsPlaced == 0) {
                Text("Ebben az időszakban nem rögzítettél szelvényt.", color = colors.secondaryText, fontSize = 12.sp)
            } else {
                Text(
                    signed(report.profit) + " Ft",
                    color = if (report.profit >= 0) Good else Bad,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp
                )
                Text(
                    "${report.slipsSettled} lezárt (${report.slipWins} nyert) • " +
                        "${report.slipsPlaced - report.slipsSettled} nyitott • ROI ${signed(report.roiPercent)}%",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )

                if (report.profitCurve.size >= 2) {
                    Spacer(Modifier.height(10.dp))
                    ProfitCurve(report.profitCurve)
                    Text(
                        "Halmozott profit a lezárt szelvényeken",
                        color = colors.tertiaryText,
                        fontSize = 9.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun TipsCard(report: PeriodReport) {
    val colors = LocalAppColors.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("🎯 Tippjáték", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))

            if (report.tipsTotal == 0) {
                Text("Ebben az időszakban nem adtál le tippet.", color = colors.secondaryText, fontSize = 12.sp)
            } else {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Stat("Pont", "${report.tipPoints}", Modifier.weight(1f))
                    Stat("Találati arány", "${report.tipHitRatePercent}%", Modifier.weight(1f))
                    Stat("Telitalálat", "${report.tipExactHits}", Modifier.weight(1f))
                }
                Text(
                    "${report.tipsTotal} tipp, ${report.tipsSettled} kiértékelve",
                    modifier = Modifier.padding(top = 6.dp),
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )

                if (report.dailyPoints.any { it.second > 0 }) {
                    Spacer(Modifier.height(10.dp))
                    DailyBars(report.dailyPoints)
                }
            }
        }
    }
}

@Composable
private fun ModelCard(report: PeriodReport) {
    val colors = LocalAppColors.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("🤖 Modell", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))

            if (report.modelSettled == 0) {
                Text("Ebben az időszakban még nincs kiértékelt jóslat.", color = colors.secondaryText, fontSize = 12.sp)
            } else {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Stat("Találati arány", "${(report.modelOutcomeAccuracy * 100).roundToInt()}%", Modifier.weight(1f))
                    Stat("Meccs", "${report.modelSettled}", Modifier.weight(1f))
                    Stat("Brier", String.format(Locale.US, "%.3f", report.modelBrier), Modifier.weight(1f))
                }
                val better = report.modelBrier < report.modelBaselineBrier
                Text(
                    if (better) "A modell jobb a találgatásnál (${String.format(Locale.US, "%.3f", report.modelBaselineBrier)})."
                    else "A modell egyelőre nem jobb a találgatásnál (${String.format(Locale.US, "%.3f", report.modelBaselineBrier)}).",
                    modifier = Modifier.padding(top = 6.dp),
                    color = if (better) Good else colors.secondaryText,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    val colors = LocalAppColors.current
    Column(modifier = modifier) {
        Text(value, color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        Text(label, color = colors.secondaryText, fontSize = 10.sp)
    }
}

@Composable
private fun ProfitCurve(curve: List<Double>) {
    val colors = LocalAppColors.current
    val lo = (curve.minOrNull() ?: 0.0).coerceAtMost(0.0)
    val hi = (curve.maxOrNull() ?: 0.0).coerceAtLeast(0.0)
    val span = max(1.0, hi - lo)
    val axis = colors.divider
    val last = curve.last()

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(90.dp)
    ) {
        fun y(v: Double): Float = (size.height - ((v - lo) / span).toFloat() * size.height)
        val zeroY = y(0.0)
        drawLine(axis, Offset(0f, zeroY), Offset(size.width, zeroY), strokeWidth = 2f)

        val path = Path()
        curve.forEachIndexed { i, v ->
            val x = if (curve.size == 1) 0f else i.toFloat() / (curve.size - 1) * size.width
            if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
        }
        drawPath(path, if (last >= 0) Good else Bad, style = Stroke(width = 5f))
    }
}

@Composable
private fun DailyBars(daily: List<Pair<String, Int>>) {
    val colors = LocalAppColors.current
    val maxValue = max(1, daily.maxOf { abs(it.second) })

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(70.dp)
    ) {
        val slot = size.width / daily.size
        daily.forEachIndexed { i, (_, value) ->
            val h = abs(value).toFloat() / maxValue * (size.height - 6f)
            drawRect(
                color = Accent,
                topLeft = Offset(i * slot + slot * 0.15f, size.height - h),
                size = Size(slot * 0.7f, max(h, 2f))
            )
        }
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(daily.first().first, modifier = Modifier.weight(1f), color = colors.tertiaryText, fontSize = 9.sp)
        Text(daily.last().first, color = colors.tertiaryText, fontSize = 9.sp)
    }
    Text("Napi tipp-pontok", color = colors.tertiaryText, fontSize = 9.sp)
}

private fun signed(value: Double): String =
    (if (value >= 0) "+" else "−") + String.format(Locale.US, "%,d", abs(value).roundToInt()).replace(',', ' ')

private fun shareReport(context: android.content.Context, report: PeriodReport) {
    val green = android.graphics.Color.parseColor("#4ADE80")
    val red = android.graphics.Color.parseColor("#F87171")

    val rows = mutableListOf<CardRow>()

    if (report.slipsPlaced > 0) {
        rows += CardRow(
            "Szelvények profitja",
            signed(report.profit) + " Ft",
            accent = if (report.profit >= 0) green else red,
            sub = "${report.slipsSettled} lezárt, ${report.slipWins} nyert • ROI ${signed(report.roiPercent)}%",
            strong = true
        )
    }
    if (report.tipsTotal > 0) {
        rows += CardRow(
            "Tippjáték",
            "${report.tipPoints} pont",
            sub = "${report.tipsSettled} kiértékelt tipp • találati arány ${report.tipHitRatePercent}% • " +
                "${report.tipExactHits} telitalálat"
        )
    }
    if (report.modelSettled > 0) {
        rows += CardRow(
            "Modell találati aránya",
            "${(report.modelOutcomeAccuracy * 100).roundToInt()}%",
            sub = "${report.modelSettled} meccs • Brier ${String.format(Locale.US, "%.3f", report.modelBrier)}"
        )
    }

    ShareCard.share(
        context = context,
        title = "📊 Tippscores riport",
        subtitle = report.label,
        rows = rows
    )
}
