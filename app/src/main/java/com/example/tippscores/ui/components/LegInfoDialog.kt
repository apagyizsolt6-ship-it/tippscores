package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.HeadToHeadMatch
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchForm
import com.example.tippscores.data.repository.MatchDetailsRepository
import com.example.tippscores.data.repository.SidelinedRepository
import com.example.tippscores.ui.theme.AppColorScheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private val LGood = Color(0xFF16A34A)
private val LBad = Color(0xFFDC2626)
private val LWarn = Color(0xFFD97706)

/** A felugró panelhez letöltött adatok: minden rész külön hibázhat, ezért mind elhagyható. */
private class LegInfo(
    val form: MatchForm?,
    val h2h: List<HeadToHeadMatch>,
    val homeAbsent: String,
    val awayAbsent: String,
    val firstOdd: Double?,
    val lastOdd: Double?
)

private suspend fun loadLegInfo(
    context: android.content.Context,
    leg: SlipLeg,
    homeTeamId: String?,
    awayTeamId: String?
): LegInfo {
    val prefs = ApiPreferences(context.applicationContext)
    val key = { prefs.statpalApiKey }

    var form: MatchForm? = null
    var h2h: List<HeadToHeadMatch> = emptyList()
    try {
        val (f, h) = MatchDetailsRepository(key).fetchFormAndH2H(homeTeamId, awayTeamId, leg.homeTeam, leg.awayTeam)
        form = f
        h2h = h
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
    }

    var homeAbsent = ""
    var awayAbsent = ""
    try {
        val match = Match(
            id = leg.matchId, leagueName = leg.leagueName, leagueCountry = "",
            homeTeam = leg.homeTeam, homeTeamLogo = "", awayTeam = leg.awayTeam, awayTeamLogo = "",
            homeScore = null, awayScore = null, status = "", isLive = false,
            tipPrediction = null, tipConfidence = null
        )
        val sidelined = SidelinedRepository(key).lookup(match)
        homeAbsent = sidelined?.home?.describe().orEmpty()
        awayAbsent = sidelined?.away?.describe().orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
    }

    val points = OddsHistoryStore.points(context, leg.matchId)
    val oddsKey = OddsHistoryStore.key(leg.market, leg.outcome)
    val withKey = points.filter { it.odds.containsKey(oddsKey) }
    return LegInfo(
        form = form,
        h2h = h2h,
        homeAbsent = homeAbsent,
        awayAbsent = awayAbsent,
        firstOdd = withKey.firstOrNull()?.odds?.get(oddsKey),
        lastOdd = withKey.lastOrNull()?.odds?.get(oddsKey)
    )
}

/** Meccs mini kártya egy szelvénylábhoz: tipp-értékelés, szorzómozgás, forma, egymás elleni és hiányzók. */
@Composable
fun LegInfoDialog(leg: SlipLeg, matches: List<Match>, colors: AppColorScheme, onDismiss: () -> Unit) {
    val context = LocalContext.current
    // A csapat-azonosítókat az aktuális meccslistából vesszük (a szelvény lába nem tárolja őket)
    val listed = remember(leg.matchId, matches) { matches.firstOrNull { it.id == leg.matchId } }
    var info by remember(leg.matchId) { mutableStateOf<LegInfo?>(null) }
    var loading by remember(leg.matchId) { mutableStateOf(true) }

    LaunchedEffect(leg.matchId) {
        info = try {
            withContext(Dispatchers.IO) {
                com.example.tippscores.data.local.ApiCallBreakdown.tag("Szelvény: láb elemzése") {
                    loadLegInfo(context, leg, listed?.homeTeamId, listed?.awayTeamId)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        loading = false
    }

    val blended = 0.7 * leg.modelProb + 0.3 * leg.marketProb
    val edge = blended * leg.odd - 1.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                if (leg.leagueName.isNotBlank()) {
                    Text(leg.leagueName, color = colors.tertiaryText, fontSize = 11.sp)
                }
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // Tipp-értékelés
                Text("Tipp", color = colors.tertiaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${leg.label} @ ${String.format(Locale.US, "%.2f", leg.odd)}",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )
                Text(
                    "Becsült esély ${(blended * 100).roundToInt()}% (piac ${(leg.marketProb * 100).roundToInt()}%) • " +
                        "várható érték ${if (edge >= 0) "+" else ""}${(edge * 100).roundToInt()}%",
                    color = if (edge >= 0) LGood else LBad,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )

                if (loading) {
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("  Forma, egymás elleni, hiányzók…", color = colors.secondaryText, fontSize = 11.sp)
                    }
                }

                val data = info
                if (data != null) {
                    // Szorzómozgás
                    val first = data.firstOdd
                    val last = data.lastOdd
                    if (first != null && last != null && first > 0.0) {
                        Spacer(Modifier.height(12.dp))
                        Text("Szorzómozgás", color = colors.tertiaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        val change = last / first - 1.0
                        Text(
                            "${String.format(Locale.US, "%.2f", first)} → ${String.format(Locale.US, "%.2f", last)} " +
                                "(${if (change >= 0) "+" else ""}${(change * 100).roundToInt()}%) a mért időszakban",
                            color = colors.primaryText,
                            fontSize = 12.sp
                        )
                        Text(
                            "A te szorzód: ${String.format(Locale.US, "%.2f", leg.odd)}" +
                                if (last > leg.odd * 1.03) " – most jobbat kapni." else if (last < leg.odd * 0.97) " – a mostani rosszabb." else "",
                            color = colors.secondaryText,
                            fontSize = 11.sp
                        )
                    }

                    if (listed == null || listed.homeTeamId.isNullOrBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "A forma és az egymás elleni adatok csak a betöltött napi listában szereplő meccsekhez érhetők el.",
                            color = colors.tertiaryText,
                            fontSize = 10.sp
                        )
                    }

                    // Forma
                    val form = data.form
                    if (form != null && !form.isEmpty) {
                        Spacer(Modifier.height(12.dp))
                        Text("Forma (utolsó 5)", color = colors.tertiaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        FormRow(leg.homeTeam, form.home.overall.take(5).map { it.result }, colors)
                        FormRow(leg.awayTeam, form.away.overall.take(5).map { it.result }, colors)
                    }

                    // Egymás elleni
                    if (data.h2h.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Egymás ellen", color = colors.tertiaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        data.h2h.take(5).forEach { m ->
                            Text(
                                "${m.date}  ${TeamNames.display(m.homeTeam)} ${m.homeScore}–${m.awayScore} ${TeamNames.display(m.awayTeam)}",
                                color = colors.secondaryText,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                    }

                    // Hiányzók
                    if (data.homeAbsent.isNotBlank() || data.awayAbsent.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Hiányzók", color = colors.tertiaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        if (data.homeAbsent.isNotBlank()) {
                            Text("${TeamNames.display(leg.homeTeam)}: ${data.homeAbsent}", color = LWarn, fontSize = 11.sp)
                        }
                        if (data.awayAbsent.isNotBlank()) {
                            Text("${TeamNames.display(leg.awayTeam)}: ${data.awayAbsent}", color = LWarn, fontSize = 11.sp)
                        }
                    }

                    val empty = data.form?.isEmpty != false && data.h2h.isEmpty() &&
                        data.homeAbsent.isBlank() && data.awayAbsent.isBlank() && data.firstOdd == null
                    if (empty) {
                        Spacer(Modifier.height(12.dp))
                        Text("Ehhez a meccshez most nincs további adat.", color = colors.tertiaryText, fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Bezár", fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun FormRow(team: String, results: List<Char>, colors: AppColorScheme) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(team, color = colors.primaryText, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            results.forEach { r ->
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .background(
                            when (r) {
                                'W' -> LGood
                                'L' -> LBad
                                else -> Color(0xFF9CA3AF)
                            },
                            RoundedCornerShape(5.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        when (r) {
                            'W' -> "Gy"
                            'L' -> "V"
                            else -> "D"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp
                    )
                }
            }
        }
        Spacer(Modifier.width(0.dp))
    }
}
