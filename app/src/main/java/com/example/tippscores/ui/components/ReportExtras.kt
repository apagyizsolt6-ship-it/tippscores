package com.example.tippscores.ui.components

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.PredictionLogStore
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.util.ExportManager
import com.example.tippscores.domain.LeagueAccuracy
import com.example.tippscores.domain.TiltCheck
import com.example.tippscores.domain.YearlyReport
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlin.math.abs

private val ExtraGood = Color(0xFF16A34A)
private val ExtraBad = Color(0xFFDC2626)
private val ExtraWarn = Color(0xFFD97706)

private fun ftText(v: Double): String =
    String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"

private fun signedFtText(v: Double): String = (if (v >= 0) "+" else "") + ftText(v)

private fun extraSignedPct(v: Double): String = (if (v >= 0) "+" else "") + String.format(Locale.US, "%.1f", v) + "%"

// ============================================================
// Tilt-figyelő
// ============================================================

/** Veszteség utáni tételemelés (tilt) jelzése és a mostani széria. */
@Composable
fun TiltCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val report = remember(version) {
        try {
            TiltCheck.analyze(SlipStore(context).slips())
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
            Text("🌡 Tilt-figyelő", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Összeveti a tétjeidet a vesztes és a nyerő szelvény utáni 48 órában. A veszteség utáni " +
                    "tételemelés a leggyakoribb módja a keret elvesztésének.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))

            if (report == null) {
                Text("Nem sikerült kiértékelni.", color = colors.secondaryText, fontSize = 11.sp)
            } else {
                val streakText = when {
                    report.streak > 0 -> "${report.streak} nyerő szelvény egymás után"
                    report.streak < 0 -> "${-report.streak} vesztes szelvény egymás után"
                    else -> "nincs lezárt szelvény"
                }
                Text(
                    "Mostani széria: $streakText",
                    color = if (report.streak < 0) ExtraBad else colors.primaryText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (report.enoughData) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Átlagtét veszteség után: " + ftText(report.afterLossAvg) + " (${report.afterLossCount} szelvény)",
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                    Text(
                        "Átlagtét nyerés után: " + ftText(report.afterWinAvg) + " (${report.afterWinCount} szelvény)",
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    if (report.tilting) {
                        Text(
                            "⚠ Veszteség után átlagosan " + String.format(Locale.US, "%.1f", report.ratio) +
                                "-szeresére emeled a tétet. Érdemes szünetet tartani vesztes széria után.",
                            color = ExtraWarn,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    } else {
                        Text("✅ A tétjeid nem nőnek veszteség után.", color = ExtraGood, fontSize = 11.sp)
                    }
                } else {
                    Text(
                        "Még kevés a minta (legalább ${TiltCheck.MIN_SAMPLES}-${TiltCheck.MIN_SAMPLES} szelvény kell " +
                            "vesztes és nyerő szelvény után).",
                        modifier = Modifier.padding(top = 4.dp),
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

// ============================================================
// Éves riport
// ============================================================

private val MONTH_LETTERS = listOf("J", "F", "M", "Á", "M", "J", "J", "A", "Sz", "O", "N", "D")

/** Éves összegzés hónapokra, irodákra és bajnokságokra bontva, PDF exporttal. */
@Composable
fun YearlyReportCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val slips = remember(version) {
        try {
            SlipStore(context).slips()
        } catch (_: Exception) {
            emptyList()
        }
    }
    val years = remember(slips) { YearlyReport.years(slips) }
    var selected by remember(years) { mutableStateOf(years.firstOrNull()) }
    val report = remember(slips, selected) { selected?.let { YearlyReport.build(slips, it) } }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("📅 Éves riport", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)

            if (report == null || report.isEmpty) {
                Text(
                    "Még nincs lezárt szelvény, amelyből éves összegzés készülhetne.",
                    modifier = Modifier.padding(top = 6.dp),
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                if (years.size > 1) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        years.forEach { y ->
                            Surface(
                                modifier = Modifier.clickable { selected = y },
                                shape = RoundedCornerShape(50),
                                color = if (y == selected) ThemeSettings.accent else colors.chipBackground
                            ) {
                                Text(
                                    "$y",
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                    color = if (y == selected) Color.White else colors.primaryText,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    signedFtText(report.profit),
                    color = if (report.profit >= 0) ExtraGood else ExtraBad,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp
                )
                Text(
                    "${report.slips} szelvény • találati arány " + String.format(Locale.US, "%.0f", report.hitRatePercent) +
                        "% • ROI " + extraSignedPct(report.roiPercent) + " • tét " + ftText(report.staked),
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )

                Spacer(Modifier.height(10.dp))
                val maxAbs = report.months.maxOf { abs(it.profit) }.coerceAtLeast(1.0)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    report.months.forEachIndexed { index, month ->
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val h = if (month.slips == 0) 2.dp else (3 + 40 * abs(month.profit) / maxAbs).toInt().dp
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(h)
                                    .background(
                                        when {
                                            month.slips == 0 -> colors.divider
                                            month.profit >= 0 -> ExtraGood
                                            else -> ExtraBad
                                        },
                                        RoundedCornerShape(3.dp)
                                    )
                            )
                            Text(MONTH_LETTERS[index], color = colors.tertiaryText, fontSize = 9.sp)
                        }
                    }
                }

                report.bestMonth?.let { best ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Legjobb hónap: ${best.month}. hó (" + signedFtText(best.profit) + ")",
                        color = ExtraGood,
                        fontSize = 11.sp
                    )
                }
                report.worstMonth?.let { worst ->
                    Text(
                        "Leggyengébb hónap: ${worst.month}. hó (" + signedFtText(worst.profit) + ")",
                        color = ExtraBad,
                        fontSize = 11.sp
                    )
                }

                if (report.bookmakers.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Irodák", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    report.bookmakers.take(4).forEach { b ->
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                            Text(b.name, modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 11.sp)
                            Text(
                                signedFtText(b.profit) + " (" + extraSignedPct(b.roiPercent) + ")",
                                color = if (b.profit >= 0) ExtraGood else ExtraBad,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                if (report.leagues.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Bajnokságok (egységprofit)", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    val shown = (report.leagues.take(3) + report.leagues.takeLast(2)).distinctBy { it.league }
                    shown.forEach { l ->
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                            Text(
                                l.league + " (${l.legs} láb)",
                                modifier = Modifier.weight(1f),
                                color = colors.secondaryText,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                            Text(
                                (if (l.units >= 0) "+" else "") + String.format(Locale.US, "%.1f", l.units),
                                color = if (l.units >= 0) ExtraGood else ExtraBad,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            try {
                                ExportManager.shareYearlyPdf(context, report.year)
                            } catch (_: Exception) {
                            }
                        },
                    shape = RoundedCornerShape(10.dp),
                    color = ThemeSettings.accent
                ) {
                    Text(
                        "📄 Éves riport PDF-ben",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

// ============================================================
// Ligánkénti modell-pontosság
// ============================================================

/** Melyik bajnokságban megbízható a modell: találati arány és Brier-pontszám a lezárt jóslatokból. */
@Composable
fun LeagueAccuracyCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val rows = remember(version) {
        try {
            LeagueAccuracy.build(PredictionLogStore(context).all())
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
            Text("🎯 Modell-pontosság bajnokságonként", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Találati arány (1X2) és Brier-pontszám a lezárt jóslatokból. A Brier kisebb = jobb; " +
                    "0,667 felett a modell nem jobb a találgatásnál.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))

            if (rows.isEmpty()) {
                Text(
                    "Még nincs bajnokságonként legalább 5 lezárt jóslat.",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                rows.take(12).forEach { r ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            r.league,
                            modifier = Modifier.weight(1f),
                            color = colors.primaryText,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                        Text(
                            String.format(Locale.US, "%.0f%%", r.hitPercent) + " • " + r.samples + " db",
                            modifier = Modifier.width(92.dp),
                            color = colors.secondaryText,
                            fontSize = 10.sp,
                            textAlign = TextAlign.End
                        )
                        Text(
                            String.format(Locale.US, "%.3f", r.brier),
                            modifier = Modifier.width(48.dp),
                            color = if (r.beatsChance) ExtraGood else ExtraBad,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
        }
    }
}
