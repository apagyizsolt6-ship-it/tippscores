package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.PredictionLogStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.repository.StandingsRepository
import com.example.tippscores.data.util.JsonX
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.CancellationException
import java.util.Locale

private val FtWin = Color(0xFF16A34A)
private val FtDraw = Color(0xFFD97706)
private val FtLoss = Color(0xFFDC2626)

/**
 * A követett csapatok összefoglalója a Kedvencek fülön: mai meccs (vagy hogy nincs),
 * tabellahelyzet, forma és – ha van – a modell jóslata. Koppintásra megnyílik a csapatprofil.
 */
@Composable
fun FavoriteTeamsStrip(
    matches: List<Match>,
    standingsRepository: StandingsRepository?,
    onTeamClick: (String, String) -> Unit
) {
    val context = LocalContext.current
    val names = remember(matches) { ApiPreferences(context).favoriteTeamNames.toList().sorted() }

    if (names.isNotEmpty()) {
        val colors = LocalAppColors.current
        Column(modifier = Modifier.padding(top = 10.dp)) {
            Text(
                "⭐ Követett csapataim",
                modifier = Modifier.padding(horizontal = 14.dp),
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                names.forEach { name ->
                    TeamCard(name, matches, standingsRepository, onTeamClick)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun TeamCard(
    name: String,
    matches: List<Match>,
    standingsRepository: StandingsRepository?,
    onTeamClick: (String, String) -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val norm = remember(name) { JsonX.norm(name) }

    val teamMatches = matches.filter { JsonX.norm(it.homeTeam) == norm || JsonX.norm(it.awayTeam) == norm }
    val match = teamMatches.firstOrNull { it.isLive } ?: teamMatches.firstOrNull()
    val logo = match?.let { if (JsonX.norm(it.homeTeam) == norm) it.homeTeamLogo else it.awayTeamLogo }.orEmpty()
    val leagueId = match?.leagueId

    var row by remember(name, leagueId) { mutableStateOf<StandingRow?>(null) }
    LaunchedEffect(name, leagueId) {
        if (standingsRepository != null && !leagueId.isNullOrBlank()) {
            row = try {
                standingsRepository.fetchStandings(leagueId).firstOrNull { JsonX.norm(it.team) == norm }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    val prediction = remember(match?.id) {
        match?.let { m -> PredictionLogStore(context).all().firstOrNull { it.matchId == m.id } }
    }

    Surface(
        modifier = Modifier
            .width(230.dp)
            .clickable { onTeamClick(name, logo) },
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamBadge(
                    name = name,
                    logoUrl = logo,
                    size = 24.dp,
                    country = match?.leagueCountry,
                    teamId = match?.let { if (JsonX.norm(it.homeTeam) == norm) it.homeTeamId else it.awayTeamId }
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    name,
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1
                )
            }

            Spacer(Modifier.height(6.dp))

            if (match == null) {
                Text("Ma nincs meccse", color = colors.secondaryText, fontSize = 11.sp)
            } else {
                val score = if (match.homeScore != null && match.awayScore != null) {
                    "${match.homeScore}–${match.awayScore}"
                } else {
                    match.status
                }
                Text(
                    "${TeamNames.display(match.homeTeam)} – ${TeamNames.display(match.awayTeam)}",
                    color = colors.primaryText,
                    fontSize = 11.sp,
                    maxLines = 1
                )
                Text(
                    (if (match.isLive) "🔴 " else "") + score +
                        if (match.homeScore != null && !match.isLive) " • ${match.status}" else "",
                    color = if (match.isLive) FtLoss else colors.secondaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }

            row?.let { r ->
                Spacer(Modifier.height(6.dp))
                Text(
                    (r.group?.let { "$it • " } ?: "") + "${r.position}. hely • ${r.points} pont • ${r.played} meccs",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
                val form = r.form.orEmpty().takeLast(5)
                if (form.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        form.forEach { letter ->
                            val (label, color) = when (letter.uppercaseChar()) {
                                'W' -> "GY" to FtWin
                                'D' -> "D" to FtDraw
                                'L' -> "V" to FtLoss
                                else -> "?" to Color(0xFF94A3B8)
                            }
                            Surface(modifier = Modifier.size(20.dp), shape = CircleShape, color = color) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(label, color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }
            }

            if (prediction != null && match != null && !match.isLive) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Modell: H ${pct(prediction.pHome)} • D ${pct(prediction.pDraw)} • V ${pct(prediction.pAway)}",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
            }

            // Helyi adatokból (nincs API-hívás): értékes tipp és szelvény ehhez a meccshez
            val extras = remember(match?.id) {
                val lines = mutableListOf<String>()
                if (match != null && !match.isLive) {
                    try {
                        val best = com.example.tippscores.data.local.ValueTipLogStore(context).all()
                            .filter { it.matchId == match.id && it.won == null }
                            .maxByOrNull { it.edge }
                        if (best != null) {
                            lines += "💎 " + best.outcome + " @" + String.format(Locale.US, "%.2f", best.odd) +
                                " (+" + String.format(Locale.US, "%.0f", best.edge * 100) + "%)"
                        }
                        val onSlip = com.example.tippscores.data.local.SlipStore(context).slips().any { slip ->
                            slip.status == com.example.tippscores.data.local.SlipStatus.OPEN &&
                                slip.legs.any { it.matchId == match.id }
                        }
                        if (onSlip) lines += "🧾 Szerepel a nyitott szelvényeden"
                    } catch (_: Exception) {
                    }
                }
                lines
            }
            extras.forEach {
                Text(it, modifier = Modifier.padding(top = 4.dp), color = colors.secondaryText, fontSize = 10.sp)
            }
        }
    }
}

private fun pct(p: Double): String = String.format(Locale.US, "%.0f%%", p * 100)
