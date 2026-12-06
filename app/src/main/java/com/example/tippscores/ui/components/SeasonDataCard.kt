package com.example.tippscores.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.repository.SeasonHistoryService
import com.example.tippscores.data.repository.ValueScanService
import com.example.tippscores.domain.IndexedHistory
import com.example.tippscores.domain.LeagueHistory
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.launch
import java.util.Locale

/** A letöltött előző szezonok: ebből kap hosszú távú előzetest a modell (gólátlag, hazai előny, csapaterősség). */
@Composable
fun SeasonDataCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val leagues = remember(version, tick) { SeasonHistoryService.summary() }
    val totalMatches = leagues.sumOf { it.matches }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("📚 Szezon-adatok", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "A bajnokságok előző szezonjainak meccsei. A modell ebből kapja a liga hosszú távú gólátlagát, " +
                    "a hazai előnyt és a csapatok erősségét, így a szezon elején vagy kevés meccsnél is megalapozottabb. " +
                    "A mai meccsek bajnokságainak adatait az app automatikusan, hívásonként néhányat tölti le.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(8.dp))

            if (leagues.isEmpty()) {
                Text(
                    "Még nincs letöltött szezon-adat. Nyisd meg a Meccslistát, vagy indítsd el a frissítést.",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                Text(
                    "${leagues.size} bajnokság • $totalMatches meccs",
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
                leagues.take(6).forEach { LeagueLine(it) }
                if (leagues.size > 6) {
                    Text("… és még ${leagues.size - 6} bajnokság", color = colors.tertiaryText, fontSize = 10.sp)
                }
            }

            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (!running) {
                            running = true
                            message = null
                            scope.launch {
                                val ids = (
                                    ValueScanService.lastTips().mapNotNull { it.leagueId } +
                                        SeasonHistoryService.storedIds(context)
                                    ).distinct()
                                message = if (ids.isEmpty()) {
                                    "Nincs mit frissíteni: nyisd meg a Meccslistát vagy az Értékes tippeket."
                                } else {
                                    val n = try {
                                        SeasonHistoryService.refreshIfDue(context, ids, maxLeagues = 6)
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        -1
                                    }
                                    when {
                                        n < 0 -> "A letöltés nem sikerült."
                                        n == 0 -> "Minden ismert bajnokság adata friss (30 napnál fiatalabb)."
                                        else -> "$n bajnokság frissítve."
                                    }
                                }
                                running = false
                                tick++
                            }
                        }
                    },
                shape = RoundedCornerShape(10.dp),
                color = ThemeSettings.accent
            ) {
                Text(
                    if (running) "Letöltés…" else "🔄 Frissítés most",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
            message?.let {
                Text(it, modifier = Modifier.padding(top = 6.dp), color = colors.secondaryText, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun LeagueLine(league: LeagueHistory) {
    val colors = LocalAppColors.current
    val idx = remember(league) { IndexedHistory(league) }
    val homePct = (idx.homeAdvantage - 1.0) * 100.0
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Row {
            Text(
                league.name.ifBlank { league.leagueId },
                modifier = Modifier.weight(1f),
                color = colors.primaryText,
                fontSize = 11.sp,
                maxLines = 1
            )
            Text("${league.matches} meccs", color = colors.tertiaryText, fontSize = 10.sp)
        }
        Text(
            String.format(Locale.US, "%.2f", league.avgGoalsPerTeam) + " gól/csapat • hazai előny " +
                (if (homePct >= 0) "+" else "") + String.format(Locale.US, "%.0f", homePct) + "% • döntetlen " +
                String.format(Locale.US, "%.0f", league.drawRate * 100) + "% • 2,5 felett " +
                String.format(Locale.US, "%.0f", league.over25Rate * 100) + "% • " +
                league.seasons.joinToString(", "),
            color = colors.secondaryText,
            fontSize = 10.sp
        )
    }
}
