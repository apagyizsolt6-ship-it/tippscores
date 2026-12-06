package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.repository.LeagueFixturesRepository
import com.example.tippscores.domain.LeagueSimulation
import com.example.tippscores.domain.LeagueSimulator
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val Gold = Color(0xFFD97706)
private val Green = Color(0xFF16A34A)
private val Red = Color(0xFFDC2626)

private sealed class SimState {
    object Loading : SimState()
    object NoStandings : SimState()
    object NoFixtures : SimState()
    class Ready(val result: LeagueSimulation) : SimState()
}

/**
 * Bajnokság-szimuláció: a tabella és a hátralévő program alapján sokszor
 * lejátssza a szezon hátralévő részét, és megmutatja, ki mekkora eséllyel
 * lesz bajnok, jut a top zónába vagy esik ki.
 */
@Composable
fun SimulationSection(
    leagueId: String,
    standings: List<StandingRow>?
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current

    val repository = remember {
        LeagueFixturesRepository { ApiPreferences(context).statpalApiKey }
    }

    var rerun by remember(leagueId) { mutableStateOf(0) }
    var state by remember(leagueId) { mutableStateOf<SimState>(SimState.Loading) }

    LaunchedEffect(leagueId, standings, rerun) {
        if (standings == null) {
            state = SimState.Loading
        } else if (standings.isEmpty()) {
            state = SimState.NoStandings
        } else {
            state = SimState.Loading
            val fixtures = repository.fetchRemaining(leagueId)
            val result = withContext(Dispatchers.Default) {
                LeagueSimulator.simulate(standings, fixtures)
            }
            state = if (result == null) SimState.NoFixtures else SimState.Ready(result)
        }
    }

    when (val current = state) {
        is SimState.Loading -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                    Text(
                        "  Szimuláció futtatása…",
                        color = colors.secondaryText,
                        fontSize = 12.sp
                    )
                }
            }
        }

        is SimState.NoStandings -> InfoBox("A tabella nem érhető el ehhez a bajnoksághoz, így nem lehet szimulálni.")

        is SimState.NoFixtures -> InfoBox(
            "A hátralévő mérkőzések listája nem érhető el (vagy a szezon már véget ért), " +
                "ezért nem lehet szimulálni."
        )

        is SimState.Ready -> SimulationTable(current.result) { rerun++ }
    }
}

@Composable
private fun InfoBox(text: String) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Text(
            text,
            modifier = Modifier.padding(16.dp),
            color = colors.secondaryText,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun SimulationTable(result: LeagueSimulation, onRerun: () -> Unit) {
    val colors = LocalAppColors.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                "🎲 Bajnokság-szimuláció",
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                "${result.simulations} lejátszott szezon, ${result.remainingMatches} hátralévő meccs alapján. " +
                    "A csapatok erősségét a lőtt és kapott gólok adják, hazai pálya előnnyel.",
                color = colors.secondaryText,
                fontSize = 10.sp
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeaderCell("#", 22, TextAlign.Start)
                Text(
                    "Csapat",
                    modifier = Modifier.weight(1f),
                    color = colors.tertiaryText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                HeaderCell("Pont", 36, TextAlign.End)
                HeaderCell("Bajnok", 48, TextAlign.End)
                HeaderCell("Top ${result.topZone}", 44, TextAlign.End)
                if (result.relegationZone > 0) HeaderCell("Kiesik", 46, TextAlign.End)
            }

            HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 4.dp))

            result.teams.forEachIndexed { index, team ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${index + 1}",
                        modifier = Modifier.width(22.dp),
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            team.team,
                            color = colors.primaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "most ${team.currentPosition}. (${team.currentPoints} pont), még ${team.remaining} meccs",
                            color = colors.tertiaryText,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    ValueCell("${team.averagePoints.roundToInt()}", 36, colors.primaryText, false)
                    ValueCell(percent(team.titleChance), 48, Gold, team.titleChance >= 0.5)
                    ValueCell(percent(team.topChance), 44, Green, team.topChance >= 0.5)
                    if (result.relegationZone > 0) {
                        ValueCell(percent(team.relegationChance), 46, Red, team.relegationChance >= 0.5)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                "A top zóna és a kiesés generikus (top ${result.topZone}" +
                    (if (result.relegationZone > 0) ", utolsó ${result.relegationZone}" else "") +
                    "), nem a bajnokság saját szabálya. A szimuláció becslés, nem biztos jóslat.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )

            Spacer(Modifier.height(8.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRerun),
                shape = RoundedCornerShape(10.dp),
                color = colors.chipBackground
            ) {
                Text(
                    "Újraszámolás",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 9.dp),
                    color = ThemeSettings.accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun HeaderCell(text: String, widthDp: Int, align: TextAlign) {
    val colors = LocalAppColors.current
    Text(
        text,
        modifier = Modifier.width(widthDp.dp),
        color = colors.tertiaryText,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        textAlign = align,
        maxLines = 1
    )
}

@Composable
private fun ValueCell(text: String, widthDp: Int, color: Color, strong: Boolean) {
    Text(
        text,
        modifier = Modifier.width(widthDp.dp),
        color = color,
        fontSize = 11.sp,
        fontWeight = if (strong) FontWeight.Bold else FontWeight.Medium,
        textAlign = TextAlign.End,
        maxLines = 1
    )
}

private fun percent(value: Double): String =
    when {
        value <= 0.0 -> "–"
        value < 0.005 -> "<1%"
        value > 0.995 -> "100%"
        else -> "${(value * 100).roundToInt()}%"
    }
