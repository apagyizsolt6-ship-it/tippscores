package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.HistoryNames
import com.example.tippscores.domain.MatchStatRecord
import com.example.tippscores.domain.TeamStatPriors
import com.example.tippscores.ui.theme.AppColorScheme
import java.util.Locale

/** Egy csapat egy korábbi meccsének szögletei és lapjai (a csapat saját oldaláról nézve). */
internal class TeamCountGame(val corners: Int?, val cards: Int?)

internal object TeamCountTrend {

    /** A csapat utolsó [n] ismert meccse; a dátumos rekordok előre, a dátum nélküliek (régebbi letöltés) utánuk. */
    fun lastGames(match: Match, home: Boolean, n: Int = 5): List<TeamCountGame> {
        val index = TeamStatPriors.get(match.leagueId) ?: return emptyList()
        val name = if (home) match.homeTeam else match.awayTeam
        val id = if (home) match.homeTeamId else match.awayTeamId

        fun isTeam(recId: String, recName: String) =
            (!id.isNullOrBlank() && recId == id) || (id.isNullOrBlank() && HistoryNames.same(recName, name))

        val mine = ArrayList<Pair<MatchStatRecord, Boolean>>()
        for (r in index.league.records) {
            when {
                isTeam(r.homeId, r.homeName) -> mine += r to true
                isTeam(r.awayId, r.awayName) -> mine += r to false
            }
        }
        val dated = mine.filter { it.first.playedOn != null }.sortedByDescending { it.first.playedOn }
        val undated = mine.filter { it.first.playedOn == null }.reversed()
        return (dated + undated).take(n).map { (r, asHome) ->
            TeamCountGame(
                corners = if (asHome) r.homeCorners else r.awayCorners,
                cards = if (asHome) r.homeCards else r.awayCards
            )
        }
    }
}

/** A két csapat utolsó 5 meccsének szögletei és lapjai, kis oszlopokkal. */
@Composable
fun TeamCountTrendCard(match: Match, colors: AppColorScheme) {
    val home = remember(match.id) { TeamCountTrend.lastGames(match, true) }
    val away = remember(match.id) { TeamCountTrend.lastGames(match, false) }
    if (home.isEmpty() && away.isEmpty()) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("📊 Szöglet- és laptrend (utolsó 5 meccs)", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            TrendRow(match.homeTeam, home, colors)
            TrendRow(match.awayTeam, away, colors)
        }
    }
}

@Composable
private fun TrendRow(team: String, games: List<TeamCountGame>, colors: AppColorScheme) {
    if (games.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(team, color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            MiniBars("📐", games.map { it.corners }, Color(0xFF2563EB), colors)
            MiniBars("🟨", games.map { it.cards }, Color(0xFFD97706), colors)
        }
    }
}

@Composable
private fun MiniBars(icon: String, values: List<Int?>, color: Color, colors: AppColorScheme) {
    val known = values.filterNotNull()
    if (known.isEmpty()) return
    val max = (known.maxOrNull() ?: 1).coerceAtLeast(1)
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
            Text(icon, fontSize = 12.sp, modifier = Modifier.padding(end = 2.dp))
            // Régebbi → újabb (balról jobbra)
            values.reversed().forEach { v ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (v != null) {
                        Box(
                            Modifier
                                .width(10.dp)
                                .height((4 + 20.0 * v / max).dp)
                                .background(color, RoundedCornerShape(2.dp))
                        )
                        Text("$v", color = colors.secondaryText, fontSize = 9.sp)
                    } else {
                        Text("–", color = colors.tertiaryText, fontSize = 9.sp)
                    }
                }
            }
        }
        Text(
            "átl. " + String.format(Locale.US, "%.1f", known.average()).replace('.', ','),
            color = colors.tertiaryText, fontSize = 9.sp
        )
    }
}
