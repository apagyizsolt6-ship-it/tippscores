package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.FormMatch
import com.example.tippscores.data.model.HeadToHeadMatch
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchDetails
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.SportStyle
import java.util.Locale
import kotlin.math.abs

private const val PR_X12 = "Mérkőzés kimenetele (1X2)"
private val PR_GREEN = Color(0xFF16A34A)
private val PR_RED = Color(0xFFDC2626)
private val PR_GRAY = Color(0xFF94A3B8)
private val PR_AMBER = Color(0xFFF59E0B)

private fun prOdd(v: Double): String =
    if (v >= 10.0) String.format(Locale.US, "%.1f", v) else String.format(Locale.US, "%.2f", v)

private fun prAvg(list: List<FormMatch>, sel: (FormMatch) -> Int): Double? =
    if (list.isEmpty()) null else list.sumOf { sel(it) }.toDouble() / list.size

/** Egy kimenetel szorzómozgása a mentett naplóból: (első, utolsó). */
private class PrMove(val label: String, val first: Double, val last: Double) {
    val pct: Double get() = if (first > 0.0) (last - first) / first * 100.0 else 0.0
}

/**
 * Meccs-előkészítő lap: a forma, az egymás elleni meccsek, a gólprofil és a szorzómozgás egy helyen.
 * Csak az appban már meglévő adatokból épül (forma, H2H, mentett szorzónapló); becslést ad, nem garanciát.
 */
@Composable
fun MatchPrepSection(match: Match, details: MatchDetails?, loading: Boolean) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val form = details?.form
    val homeForm = form?.home?.overall.orEmpty().take(5)
    val awayForm = form?.away?.overall.orEmpty().take(5)
    val h2h = details?.headToHead.orEmpty().take(5)
    val homeName = TeamNames.display(match.homeTeam)
    val awayName = TeamNames.display(match.awayTeam)

    val moves = remember(match.id) {
        val pts = try { OddsHistoryStore.points(context, match.id) } catch (_: Exception) { emptyList() }
        listOf("Hazai", "Döntetlen", "Vendég").mapNotNull { outcome ->
            val key = OddsHistoryStore.key(PR_X12, outcome)
            val series = pts.mapNotNull { it.odds[key] }.filter { it > 1.0 }
            if (series.isEmpty()) null else PrMove(outcome, series.first(), series.last())
        }
    }

    val both = homeForm + awayForm
    val over25 = both.count { it.goalsFor + it.goalsAgainst >= 3 }
    val btts = both.count { it.goalsFor > 0 && it.goalsAgainst > 0 }

    // „Röviden”: legfeljebb 3 automatikus megállapítás
    val insights = buildList {
        if (homeForm.isNotEmpty() && awayForm.isNotEmpty()) {
            val hw = homeForm.count { it.result == 'W' }
            val aw = awayForm.count { it.result == 'W' }
            if (hw - aw >= 2) add("$homeName jobb formában: $hw győzelem az utolsó ${homeForm.size} meccsből (vendég: $aw).")
            else if (aw - hw >= 2) add("$awayName jobb formában: $aw győzelem az utolsó ${awayForm.size} meccsből (hazai: $hw).")
            else add("Hasonló forma: $hw – $aw győzelem az utolsó 5 meccsből.")
        }
        if (both.size >= 6) {
            if (over25 * 10 >= both.size * 6) add("Gólgazdag felek: a ${both.size} forma-meccsből $over25-ben legalább 3 gól esett.")
            else if (over25 * 10 <= both.size * 3) add("Gólszegény felek: a ${both.size} forma-meccsből csak $over25-ben esett legalább 3 gól.")
        }
        val big = moves.maxByOrNull { abs(it.pct) }
        if (big != null && abs(big.pct) >= 8.0) {
            if (big.pct < 0) add("${big.label} szorzója zuhan: ${prOdd(big.first)} → ${prOdd(big.last)} – a piac egyre inkább hisz benne.")
            else add("${big.label} szorzója emelkedik: ${prOdd(big.first)} → ${prOdd(big.last)} – a piac egyre kevésbé hisz benne.")
        }
    }.take(3)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {

        PrCard("Röviden") {
            if (insights.isEmpty()) {
                PrMuted(if (loading) "Adatok betöltése…" else "Ehhez a meccshez még kevés adat van a következtetésekhez.")
            } else {
                insights.forEachIndexed { i, line ->
                    if (i > 0) Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Text("•", color = CardHomeSettings.palette.accent, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp))
                        Text(line, color = colors.primaryText, fontSize = 13.sp)
                    }
                }
            }
        }

        PrCard("Forma, utolsó 5") {
            if (homeForm.isEmpty() && awayForm.isEmpty()) {
                PrMuted(if (loading) "Adatok betöltése…" else "A két csapat formája nem érhető el.")
            } else {
                PrFormRow(homeName, homeForm)
                Spacer(Modifier.height(10.dp))
                PrFormRow(awayName, awayForm)
                Spacer(Modifier.height(8.dp))
                PrMuted("A legfrissebb meccs van elöl. GY = győzelem, D = döntetlen, V = vereség.")
            }
        }

        PrCard("Egymás ellen") {
            if (h2h.isEmpty()) {
                PrMuted(if (loading) "Adatok betöltése…" else "Nincs korábbi egymás elleni meccs az adatok között.")
            } else {
                h2h.forEach { m ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            TeamNames.display(m.homeTeam) + " " + m.homeScore + " – " + m.awayScore + " " + TeamNames.display(m.awayTeam),
                            modifier = Modifier.weight(1f),
                            color = colors.primaryText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(m.date, color = colors.tertiaryText, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                val scored = h2h.mapNotNull { m ->
                    val a = m.homeScore.toIntOrNull()
                    val b = m.awayScore.toIntOrNull()
                    if (a != null && b != null) Triple(m, a, b) else null
                }
                if (scored.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    val goalAvg = scored.sumOf { it.second + it.third }.toDouble() / scored.size
                    val bothScored = scored.count { it.second > 0 && it.third > 0 }
                    val homeWins = scored.count { (m, a, b) -> prWinnerIsTeam(m, a, b, match.homeTeam) }
                    val awayWins = scored.count { (m, a, b) -> prWinnerIsTeam(m, a, b, match.awayTeam) }
                    val draws = scored.count { it.second == it.third }
                    PrMuted(
                        "Gólátlag " + String.format(Locale.US, "%.1f", goalAvg) + " • mindkét csapat gólt lőtt " + bothScored + " / " + scored.size +
                            "\n" + homeName + ": " + homeWins + " gy. • döntetlen: " + draws + " • " + awayName + ": " + awayWins + " gy."
                    )
                }
            }
        }

        PrCard("Gólprofil") {
            val homeAtt = prAvg(homeForm) { it.goalsFor }
            val homeDef = prAvg(homeForm) { it.goalsAgainst }
            val awayAtt = prAvg(awayForm) { it.goalsFor }
            val awayDef = prAvg(awayForm) { it.goalsAgainst }
            if (both.size < 4 || homeAtt == null || homeDef == null || awayAtt == null || awayDef == null) {
                PrMuted(if (loading) "Adatok betöltése…" else "A gólprofilhoz kevés a forma-adat.")
            } else {
                val xHome = (homeAtt + awayDef) / 2.0
                val xAway = (awayAtt + homeDef) / 2.0
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Becsült gólszám", color = colors.secondaryText, fontSize = 12.sp)
                    Text(String.format(Locale.US, "%.1f", xHome + xAway), color = colors.primaryText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                }
                PrMuted(homeName + " " + String.format(Locale.US, "%.1f", xHome) + " • " + awayName + " " + String.format(Locale.US, "%.1f", xAway))
                Spacer(Modifier.height(10.dp))
                PrBarRow("3+ gól a forma-meccseken", over25, both.size, PR_AMBER)
                Spacer(Modifier.height(8.dp))
                PrBarRow("Mindkét csapat lőtt gólt", btts, both.size, CardHomeSettings.palette.accent)
                Spacer(Modifier.height(8.dp))
                PrMuted("A két csapat utolsó 5-5 meccséből számolt becslés, nem garancia.")
            }
        }

        PrCard("Szorzómozgás, 1X2") {
            if (moves.isEmpty()) {
                PrMuted("Ehhez a meccshez még nincs mentett szorzó. A szorzók megnyitásakor kezd el gyűlni a napló.")
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    moves.forEach { mv ->
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = SportStyle.shape(RoundedCornerShape(10.dp)),
                            color = colors.chipBackground
                        ) {
                            Column(modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(mv.label, color = colors.secondaryText, fontSize = 11.sp)
                                Text(prOdd(mv.last), color = colors.primaryText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                val moved = abs(mv.last - mv.first) >= 0.005
                                Text(
                                    if (!moved) "nem változott" else (if (mv.last < mv.first) "▼ " else "▲ ") + prOdd(mv.first),
                                    color = when {
                                        !moved -> colors.tertiaryText
                                        mv.last < mv.first -> PR_RED
                                        else -> PR_GREEN
                                    },
                                    fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                PrMuted("A szorzó esése azt jelzi, hogy a piac egyre inkább hisz a kimenetelben.")
            }
        }
    }
}

private fun prWinnerIsTeam(m: HeadToHeadMatch, a: Int, b: Int, team: String): Boolean = when {
    a > b -> m.homeTeam.equals(team, ignoreCase = true)
    b > a -> m.awayTeam.equals(team, ignoreCase = true)
    else -> false
}

@Composable
private fun PrCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalAppColors.current
    val pal = CardHomeSettings.palette
    val sport = SportStyle.on
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (sport) 6.dp else 14.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sport) {
                    Box(Modifier.width(4.dp).height(15.dp).background(pal.accent))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    SportStyle.caps(title),
                    color = colors.primaryText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = SportStyle.fontStyle()
                )
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun PrMuted(text: String) {
    Text(text, color = LocalAppColors.current.tertiaryText, fontSize = 11.sp)
}

@Composable
private fun PrFormRow(name: String, list: List<FormMatch>) {
    val colors = LocalAppColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            modifier = Modifier.weight(1f),
            color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        list.forEachIndexed { i, fm ->
            if (i > 0) Spacer(Modifier.width(4.dp))
            val (bg, label) = when (fm.result) {
                'W' -> PR_GREEN to "GY"
                'L' -> PR_RED to "V"
                else -> PR_GRAY to "D"
            }
            Box(
                modifier = Modifier.size(width = 30.dp, height = 26.dp)
                    .clip(SportStyle.shape(RoundedCornerShape(6.dp)))
                    .background(bg),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
    if (list.isNotEmpty()) {
        val w = list.count { it.result == 'W' }
        val d = list.count { it.result == 'D' }
        val l = list.count { it.result == 'L' }
        val gf = list.sumOf { it.goalsFor }
        val ga = list.sumOf { it.goalsAgainst }
        Text(
            "$w gy. • $d d. • $l v. • lőtt $gf • kapott $ga",
            color = colors.tertiaryText, fontSize = 11.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun PrBarRow(label: String, value: Int, total: Int, color: Color) {
    val colors = LocalAppColors.current
    val frac = if (total <= 0) 0f else (value.toFloat() / total).coerceIn(0f, 1f)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = colors.primaryText, fontSize = 12.sp)
        Text("$value / $total", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(4.dp))
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(colors.chipBackground)) {
        Box(Modifier.fillMaxWidth(frac).height(6.dp).background(color))
    }
}
