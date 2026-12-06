package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AdvisorLogStore
import com.example.tippscores.domain.AdvisorGroup
import com.example.tippscores.domain.AdvisorStats
import com.example.tippscores.domain.BoardPerformance
import com.example.tippscores.domain.BoardTrack
import com.example.tippscores.domain.LoggedAdvisorPick
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val ArGood = Color(0xFF16A34A)
private val ArWarn = Color(0xFFD97706)
private val ArBad = Color(0xFFDC2626)

/**
 * 🎯 Az Esélyes tippek utóelemzése a Statisztika fülön: heti találati arány, piaconkénti és
 * bajnokságonkénti pontosság, és hol volt a modell túl (vagy alul) magabiztos.
 * Csak a már naplózott, lezárt tippeket olvassa (nem hív API-t).
 */
@Composable
fun AdvisorReportCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val log by produceState(initialValue = emptyList<LoggedAdvisorPick>(), version) {
        value = withContext(Dispatchers.IO) {
            try {
                AdvisorLogStore(context).all()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    val settledCount = remember(log) { log.count { it.isSettled } }
    val weeks = remember(log) { try { AdvisorStats.weekly(log) } catch (_: Exception) { emptyList() } }
    val groups = remember(log) {
        AdvisorGroup.values().mapNotNull { g ->
            val list = log.filter { it.isSettled && it.group == g.key }
            if (list.size < 3) null else Triple(g, list.size, list)
        }
    }
    val track = remember(log) { try { BoardPerformance.of(log) } catch (_: Exception) { null } }
    val leagues = remember(log) { try { AdvisorStats.byLeague(log, minCount = 5).take(8) } catch (_: Exception) { emptyList() } }

    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("🎯 Esélyes tippek utóelemzése", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Hol pontos a modell, és hol volt túl magabiztos. A lezárt, naplózott Esélyes tippekből.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(8.dp))

            if (track != null) {
                BoardTrackBlock(track)
                Spacer(Modifier.height(12.dp))
            }
            if (settledCount < 5) {
                Text(
                    "Még kevés a lezárt tipp ($settledCount). Nyisd meg az Esélyes fület, vagy kapcsold be a reggeli értesítést: " +
                        "a tippek automatikusan naplózódnak, és a meccsek után itt jelenik meg az elemzés.",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {

            // Heti találati arány
            Text("Heti találati arány", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            weeks.forEach { w ->
                Row(modifier = Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(w.label, color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.width(44.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(colors.chipBackground)
                    ) {
                        if (w.count > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((w.hitPercent / 100.0).coerceIn(0.02, 1.0).toFloat())
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(toneFor(w.hitPercent))
                            )
                        }
                    }
                    Text(
                        if (w.count == 0) "–" else String.format(Locale.US, "%.0f%% (%d)", w.hitPercent, w.count),
                        color = colors.secondaryText,
                        fontSize = 10.sp,
                        modifier = Modifier.width(72.dp).padding(start = 6.dp)
                    )
                }
            }

            // Piaconként
            if (groups.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Piaconként", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                groups.forEach { (g, n, list) ->
                    val hits = list.count { it.result == true }
                    val avg = list.map { it.prob }.average() * 100.0
                    val hit = hits * 100.0 / n
                    GapLine(g.label, hit, avg, n, enough = n >= AdvisorStats.MIN_RELIABILITY_SAMPLES)
                }
            }

            // Bajnokságonként
            if (leagues.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Bajnokságonként (legalább 5 tipp)", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                leagues.forEach { l ->
                    GapLine(l.league.substringAfter(" • "), l.hitPercent, l.avgProb * 100.0, l.count, enough = l.count >= 10)
                }
            }

            val factors = remember(log) { try { AdvisorStats.groupFactors(log) } catch (_: Exception) { emptyMap() } }
            if (factors.any { it.value < 1.0 }) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "A lista rangsorában enyhén hátrébb kerülnek azok a piacok, ahol a modell mérten túl magabiztos volt " +
                        "(" + factors.filter { it.value < 1.0 }.keys.joinToString(", ") { k ->
                            AdvisorGroup.values().firstOrNull { it.key == k }?.label ?: k
                        } + "). Az esélyek értéke ettől nem változik.",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
            }
            }
        }
    }
}

private fun toneFor(percent: Double): Color = when {
    percent >= 65.0 -> ArGood
    percent >= 50.0 -> ArWarn
    else -> ArBad
}

@Composable
private fun GapLine(name: String, hit: Double, avgProb: Double, count: Int, enough: Boolean) {
    val colors = LocalAppColors.current
    val gap = hit - avgProb
    val tone = when {
        !enough -> colors.tertiaryText
        gap >= -3.0 -> ArGood
        gap >= -10.0 -> ArWarn
        else -> ArBad
    }
    Row(modifier = Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = colors.secondaryText, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1)
        Text(
            String.format(Locale.US, "%.0f%% (%d)", hit, count) + "  • modell " + String.format(Locale.US, "%.0f%%", avgProb),
            color = tone,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
    if (!enough) {
        // kevés minta: halvány jelzés a név alatt
        Text("kevés a minta", color = colors.tertiaryText, fontSize = 9.sp, modifier = Modifier.padding(start = 2.dp))
    }
}

/** A napi ajánlat (Top 3–5) valós teljesítménye: találat, összehasonlítás a többi tippel, hozam, utolsó tételek. */
@Composable
private fun BoardTrackBlock(t: BoardTrack) {
    val colors = LocalAppColors.current
    Text("📌 A napi ajánlat teljesítménye", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    if (t.settled == 0) {
        Text(
            "Még nincs lezárt ajánlás (${t.open} nyitott). A meccsek után itt jelenik meg a valós találati arány és a hozam.",
            color = colors.secondaryText, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp)
        )
    } else {
        GapLine("Ajánlott tippek", t.hitPercent, t.avgProb * 100.0, t.settled, enough = t.settled >= 20)
        if (t.avgLow > 0.0) {
            Text(
                "Óvatos (sáv alsó) esély átlag: " + String.format(Locale.US, "%.0f%%", t.avgLow * 100.0) +
                    if (t.hitPercent >= t.avgLow * 100.0) " – a valós találat efölött van ✓" else " – a valós találat ez alatt van ⚠",
                color = colors.tertiaryText, fontSize = 10.sp
            )
        }
        if (t.restSettled >= 5) {
            Text(
                "Összehasonlítás: a többi (≥58%) tipp azonos időszakban " +
                    String.format(Locale.US, "%.0f%% (%d)", t.restPercent, t.restSettled) +
                    if (t.hitPercent > t.restPercent) " – az ajánlott tippek jobbak" else " – nincs előny az ajánlással",
                color = colors.tertiaryText, fontSize = 10.sp
            )
        }
        val y = t.yieldPercent
        if (y != null) {
            Text(
                "Hozam: " + (if (y >= 0) "+" else "") + String.format(Locale.US, "%.1f%%", y) +
                    " a feltett tétre (" + String.format(Locale.US, "%.1f", t.profit) + " egység, " + t.oddsCount +
                    " szorzós tipp). Csak azokra számolható, ahol a kiajánláskor ismert volt a szorzó.",
                color = if (y >= 0) ArGood else ArBad, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp)
            )
        }
        if (t.settled < 20) {
            Text("Kevés a minta (${t.settled}): 20 lezárt ajánlás alatt a százalék még nagyon ingadozik.", color = colors.tertiaryText, fontSize = 9.sp)
        }
    }
    t.recent.forEach { e ->
        val icon = when (e.result) {
            true -> "✅"
            false -> "❌"
            null -> "⏳"
        }
        Text(
            "$icon ${TeamNames.fix(e.label)} – ${TeamNames.display(e.home)} (" + String.format(Locale.US, "%.0f%%", e.prob * 100.0) + ")" +
                if (e.units > 0.0) " • " + String.format(Locale.US, "%.1f", e.units) + " e." else "",
            color = colors.secondaryText, fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp)
        )
    }
}
