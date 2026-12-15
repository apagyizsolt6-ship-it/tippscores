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
import androidx.compose.foundation.clickable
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
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.repository.AdvisorService
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.MatchPredictor
import com.example.tippscores.domain.MatchPreviewText
import com.example.tippscores.domain.ModelPrediction
import com.example.tippscores.domain.PredictionInput
import com.example.tippscores.domain.TipAdvisor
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
fun MatchPrepSection(match: Match, details: MatchDetails?, standings: List<StandingRow>?, loading: Boolean) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val form = details?.form
    val homeForm = form?.home?.overall.orEmpty().take(5)
    val awayForm = form?.away?.overall.orEmpty().take(5)
    val h2h = details?.headToHead.orEmpty().take(5)
    val homeName = TeamNames.display(match.homeTeam)
    val awayName = TeamNames.display(match.awayTeam)

    val moves = remember(match.id) {
        val pts = try { OddsHistoryStore.points(context, match.id) } catch (_: Exception) { emptyList<com.example.tippscores.data.local.OddsPoint>() }
        listOf("Hazai", "Döntetlen", "Vendég").mapNotNull { outcome ->
            val key = OddsHistoryStore.key(PR_X12, outcome)
            val series = pts.mapNotNull { it.odds[key] }.filter { it > 1.0 }
            if (series.isEmpty()) null else PrMove(outcome, series.first(), series.last())
        }
    }

    // Modell-előrejelzés (ugyanaz a számítás, mint az Előrejelzés fülön)
    val prediction: ModelPrediction? = remember(standings, details?.form, details?.headToHead, match.id) {
        standings?.takeIf { it.isNotEmpty() }?.let { rows ->
            try {
                val leagueFactors = try {
                    com.example.tippscores.data.local.CalibrationLogStore(context).leagueProfiles().lookup(match.leagueId)
                } catch (_: Exception) {
                    null
                }
                MatchPredictor.predict(
                    PredictionInput(
                        homeTeam = match.homeTeam,
                        awayTeam = match.awayTeam,
                        homeTeamId = match.homeTeamId,
                        awayTeamId = match.awayTeamId,
                        standings = rows,
                        form = details?.form,
                        headToHead = details?.headToHead.orEmpty(),
                        leagueFactors = leagueFactors
                    )
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    // Modell vs piac (1X2): a mentett szorzónapló utolsó értékeiből
    val rows3 = remember(prediction, moves) {
        if (prediction == null || moves.size < 3) emptyList<PrValueRow>()
        else {
            val inv = moves.map { 1.0 / it.last }
            val sum = inv.sum()
            val probs = listOf(prediction.homeWin, prediction.draw, prediction.awayWin)
            moves.mapIndexed { i, mv ->
                PrValueRow(mv.label, probs[i], inv[i] / sum, mv.last, probs[i] * mv.last - 1.0)
            }
        }
    }

    // A meccs tippjei: az Esélyes tippek fül eredménye, ennek híján helyben számolva
    val picks: List<AdvisorPick> = remember(match.id, prediction, standings) {
        val cached = AdvisorService.lastResult?.picks.orEmpty().filter { it.matchId == match.id }
        val list = if (cached.isNotEmpty()) cached
        else if (prediction != null && !standings.isNullOrEmpty()) {
            try {
                val played = standings.filter { it.played > 0 }.map { it.played }
                TipAdvisor.picksFor(match, prediction, if (played.isEmpty()) 10.0 else played.average(), null)
            } catch (_: Exception) {
                emptyList<AdvisorPick>()
            }
        } else emptyList<AdvisorPick>()
        list.sortedByDescending { it.rank }.take(4)
    }

    // A saját szelvényeid lábai ezen a meccsen (vázlat + leadott szelvények)
    val myLegs = remember(match.id) {
        try {
            val st = SlipStore(context)
            val out = ArrayList<Pair<String, com.example.tippscores.data.local.SlipLeg>>()
            st.draft().filter { it.matchId == match.id }.forEach { out.add("Szelvényvázlat" to it) }
            st.slips().forEach { s ->
                s.legs.filter { it.matchId == match.id }.forEach { leg ->
                    out.add((s.name ?: ("Szelvény • " + s.stake + " Ft")) to leg)
                }
            }
            out.take(6)
        } catch (_: Exception) {
            emptyList<Pair<String, com.example.tippscores.data.local.SlipLeg>>()
        }
    }

    val homeRow = remember(standings, match.id) { MatchPreviewText.findRow(standings, match.homeTeam, match.homeTeamId) }
    val awayRow = remember(standings, match.id) { MatchPreviewText.findRow(standings, match.awayTeam, match.awayTeamId) }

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
        val best = rows3.maxByOrNull { it.ev }
        if (best != null && best.ev >= 0.05) {
            add("A modell szerint a(z) ${best.label.lowercase(Locale.ROOT)} érték: " + Math.round(best.model * 100) + "% esély, szorzó " + prOdd(best.odd) + " (várható hozam +" + Math.round(best.ev * 100) + "%).")
        }
        val big = moves.maxByOrNull { abs(it.pct) }
        if (big != null && abs(big.pct) >= 8.0) {
            if (big.pct < 0) add("${big.label} szorzója zuhan: ${prOdd(big.first)} → ${prOdd(big.last)} – a piac egyre inkább hisz benne.")
            else add("${big.label} szorzója emelkedik: ${prOdd(big.first)} → ${prOdd(big.last)} – a piac egyre kevésbé hisz benne.")
        }
    }.take(4)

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

        if (myLegs.isNotEmpty()) {
            PrCard("A szelvényeden") {
                myLegs.forEachIndexed { i, (slipLabel, leg) ->
                    if (i > 0) Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(leg.outcome, color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(prLegMarket(leg.market) + " • " + slipLabel, color = colors.tertiaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(prOdd(leg.odd), color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            val (txt, col) = when (leg.won) {
                                true -> "bejött" to PR_GREEN
                                false -> "elbukott" to PR_RED
                                null -> "nyitva" to PR_AMBER
                            }
                            Text(txt, color = col, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (rows3.isNotEmpty()) {
            PrCard("Modell és piac, 1X2") {
                rows3.forEachIndexed { i, r ->
                    if (i > 0) Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.label, modifier = Modifier.weight(1f), color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "modell " + Math.round(r.model * 100) + "% • piac " + Math.round(r.market * 100) + "%",
                            color = colors.secondaryText, fontSize = 11.sp
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    PrDualBar(r.model.toFloat(), r.market.toFloat(), CardHomeSettings.palette.accent)
                    Spacer(Modifier.height(3.dp))
                    val evPct = Math.round(r.ev * 100).toInt()
                    Text(
                        "szorzó " + prOdd(r.odd) + " • reális szorzó " + prOdd(1.0 / r.model.coerceAtLeast(0.01)) + " • várható hozam " + (if (evPct > 0) "+" else "") + evPct + "%",
                        color = if (r.ev >= 0.05) PR_GREEN else if (r.ev <= -0.10) PR_RED else colors.tertiaryText,
                        fontSize = 11.sp, fontWeight = if (r.ev >= 0.05) FontWeight.Bold else FontWeight.Normal
                    )
                }
                Spacer(Modifier.height(8.dp))
                PrMuted("A felső sáv a modell, az alsó a piac esélye (a szorzók árrés nélkül). Ahol a modell magasabb, ott lehet érték, de a modell becslés, nem garancia.")
            }
        }

        if (picks.isNotEmpty()) {
            PrCard("Tippek erre a meccsre") {
                picks.forEachIndexed { i, pk ->
                    if (i > 0) Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(TeamNames.fix(pk.label), color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(pk.group.label + " • reális szorzó ≥ " + prOdd(pk.fairOdds), color = colors.tertiaryText, fontSize = 11.sp)
                        }
                        Text(Math.round(pk.prob * 100).toString() + "%", color = colors.primaryText, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    if (pk.slipMarket != null) {
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            modifier = Modifier.clickable {
                                val auto = advAutoOdd(context, pk)
                                if (auto != null) {
                                    advAddLeg(context, pk, auto)
                                    android.widget.Toast.makeText(context, "Szelvényvázlatra került @ " + prOdd(auto), android.widget.Toast.LENGTH_SHORT).show()
                                } else {
                                    android.widget.Toast.makeText(context, "Ehhez még nincs mért szorzó: add meg kézzel a Szorzók fülön.", android.widget.Toast.LENGTH_LONG).show()
                                }
                            },
                            shape = SportStyle.shape(RoundedCornerShape(50)),
                            color = CardHomeSettings.palette.selected
                        ) {
                            Text(
                                "➕ Szelvényre a szorzóval",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                color = CardHomeSettings.palette.onSelected, fontSize = 11.sp, fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                PrMuted("Az Esélyes tippek fül ajánlásai erre a meccsre. A szelvényre tétel a mért szorzót használja.")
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

        val homeVenue = form?.home?.venue.orEmpty().take(5)
        val awayVenue = form?.away?.venue.orEmpty().take(5)
        if (homeVenue.isNotEmpty() || awayVenue.isNotEmpty()) {
            PrCard("Hazai és idegenbeli forma") {
                PrFormRow(homeName + " (hazai)", homeVenue)
                Spacer(Modifier.height(10.dp))
                PrFormRow(awayName + " (idegenben)", awayVenue)
                Spacer(Modifier.height(8.dp))
                PrMuted("Az adott pályán játszott utolsó 5 meccs: a hazai csapat otthon, a vendég idegenben.")
            }
        }

        if (homeRow != null && awayRow != null) {
            PrCard("Tabella-összevetés") {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1.6f))
                    listOf("Hely", "Pont", "Meccs", "Gól").forEach {
                        Text(it, modifier = Modifier.weight(1f), color = colors.tertiaryText, fontSize = 11.sp, textAlign = TextAlign.Center)
                    }
                }
                listOf(homeName to homeRow, awayName to awayRow).forEach { (nm, r) ->
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(nm, modifier = Modifier.weight(1.6f), color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.position.toString() + ".", modifier = Modifier.weight(1f), color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        Text(r.points.toString(), modifier = Modifier.weight(1f), color = colors.primaryText, fontSize = 13.sp, textAlign = TextAlign.Center)
                        Text(r.played.toString(), modifier = Modifier.weight(1f), color = colors.primaryText, fontSize = 13.sp, textAlign = TextAlign.Center)
                        Text(r.goalsFor.toString() + "-" + r.goalsAgainst, modifier = Modifier.weight(1f), color = colors.primaryText, fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                }
                Spacer(Modifier.height(8.dp))
                val gap = abs(homeRow.position - awayRow.position)
                val ptsGap = abs(homeRow.points - awayRow.points)
                PrMuted(
                    if (gap == 0) "Azonos helyen állnak." else
                        "$gap hely és $ptsGap pont a különbség • " +
                            (if (homeRow.position < awayRow.position) homeName else awayName) + " áll előrébb."
                )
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

        val injuries = details?.injuries.orEmpty()
        val weather = details?.weather
        if (injuries.isNotEmpty() || !weather.isNullOrBlank()) {
            PrCard("Hiányzók és időjárás") {
                injuries.take(6).forEach { line ->
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 2.dp)) {
                        Text("•", color = PR_RED, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp))
                        Text(line, color = colors.primaryText, fontSize = 12.sp)
                    }
                }
                if (injuries.size > 6) PrMuted("… és még " + (injuries.size - 6) + " hiányzó")
                if (!weather.isNullOrBlank()) {
                    if (injuries.isNotEmpty()) Spacer(Modifier.height(8.dp))
                    Text("Időjárás: " + weather, color = colors.secondaryText, fontSize = 12.sp)
                }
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

private class PrValueRow(val label: String, val model: Double, val market: Double, val odd: Double, val ev: Double)

private fun prLegMarket(market: String): String = market.substringBefore(" (").ifBlank { market }

/** Két vékony sáv egymás alatt: felül a modell, alul a piac esélye. */
@Composable
private fun PrDualBar(top: Float, bottom: Float, color: Color) {
    val colors = LocalAppColors.current
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(colors.chipBackground)) {
        Box(Modifier.fillMaxWidth(top.coerceIn(0f, 1f)).height(6.dp).background(color))
    }
    Spacer(Modifier.height(3.dp))
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(colors.chipBackground)) {
        Box(Modifier.fillMaxWidth(bottom.coerceIn(0f, 1f)).height(6.dp).background(PR_GRAY))
    }
}
