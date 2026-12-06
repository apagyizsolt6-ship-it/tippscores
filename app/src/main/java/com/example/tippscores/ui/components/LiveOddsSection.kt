package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.LiveOdds
import com.example.tippscores.data.model.LiveOddsMarket
import com.example.tippscores.data.model.LiveOddsResult
import com.example.tippscores.notifications.AppForeground
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Up = Color(0xFF16A34A)
private val Down = Color(0xFFDC2626)
private val Accent: Color get() = ThemeSettings.accent

private const val POLL_MS = 8_000L
private const val MAX_LINES_PER_MARKET = 12

/**
 * "Szorzók" fül: a StatPal élő (in-play) szorzói. Amíg a fül látható és az
 * app előtérben van, 8 mp-enként frissül; a változás nyíllal (▲ nőtt, ▼ csökkent)
 * és színnel látszik.
 *
 * @param active igaz, ha a meccs még nem ért véget (csak ekkor frissítünk folyamatosan)
 */
@Composable
fun LiveOddsSection(
    matchId: String,
    active: Boolean,
    fetch: suspend (String) -> LiveOddsResult,
    onOdds: (LiveOdds?) -> Unit = {}
) {
    val colors = LocalAppColors.current

    var result by remember(matchId) { mutableStateOf<LiveOddsResult?>(null) }
    var directions by remember(matchId) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var updatedAt by remember(matchId) { mutableStateOf<Long?>(null) }
    var showAll by remember(matchId) { mutableStateOf(false) }

    LaunchedEffect(matchId, active) {
        var previous = emptyMap<String, Double>()

        while (true) {
            if (AppForeground.inForeground) {
                val fresh = try {
                    fetch(matchId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    LiveOddsResult(null, "A szorzók most nem érhetők el.")
                }

                val current = HashMap<String, Double>()
                fresh.odds?.markets.orEmpty().forEach { market ->
                    market.lines.forEach { line ->
                        line.odd?.let { current["${market.id}|${line.id}"] = it }
                    }
                }

                directions = if (previous.isEmpty()) {
                    emptyMap()
                } else {
                    val changed = HashMap<String, Int>()
                    current.forEach { (key, value) ->
                        val before = previous[key]
                        if (before != null && value > before + 0.0001) changed[key] = 1
                        else if (before != null && value < before - 0.0001) changed[key] = -1
                    }
                    changed
                }

                if (current.isNotEmpty()) previous = current

                // Átmeneti hiba esetén a korábbi (jó) adat marad látható.
                if (fresh.odds != null || result?.odds == null) {
                    result = fresh
                    onOdds(fresh.odds)
                }
                updatedAt = System.currentTimeMillis()

                if (!active) break
            }
            delay(POLL_MS)
        }
    }

    val data = result
    val odds = data?.odds

    // FIGYELEM: itt nincs korai return - a Compose (1.5.x) összeomlik tőle.
    Column {
        if (data == null) {
            OddsCard(colors) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.height(8.dp))
                    Text("Élő szorzók betöltése…", color = colors.secondaryText, fontSize = 12.sp)
                }
            }
        } else if (odds == null || odds.markets.isEmpty()) {
            OddsCard(colors) {
                Text(
                    data.error
                        ?: "Ehhez a mérkőzéshez jelenleg nincs élő szorzó. " +
                        "Élő szorzók csak futó, fogadható meccseknél érhetők el.",
                    color = colors.tertiaryText,
                    fontSize = 11.sp
                )
            }
        } else {
            OddsBody(
                odds = odds,
                active = active,
                updatedAt = updatedAt,
                directions = directions,
                showAll = showAll,
                onToggleShowAll = { showAll = !showAll },
                colors = colors
            )
        }
    }
}

@Composable
private fun OddsBody(
    odds: LiveOdds,
    active: Boolean,
    updatedAt: Long?,
    directions: Map<String, Int>,
    showAll: Boolean,
    onToggleShowAll: () -> Unit,
    colors: AppColorScheme
) {
    Column {
        // Fejléc: állapot
        OddsCard(colors) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Élő szorzók",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                val live = listOfNotNull(
                    odds.minute?.let { "$it'" },
                    odds.score
                ).joinToString("  •  ")
                if (live.isNotBlank()) {
                    Text(live, color = colors.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (odds.stopped) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "⏸ A fogadás átmenetileg szünetel.",
                    color = Down,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            val updated = updatedAt?.let {
                SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                (if (active) "Automatikus frissítés 8 mp-enként" else "A meccs véget ért") +
                    (updated?.let { " • utoljára: $it" } ?: ""),
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
        }

        val sorted = odds.markets.sortedBy { marketRank(it.name) }
        val main = sorted.filter { marketRank(it.name) < 20 }.take(8)
        val rest = sorted.filterNot { it in main }

        main.forEach { market ->
            Spacer(Modifier.height(10.dp))
            MarketCard(market, directions, colors)
        }

        if (rest.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            OddsCard(colors) {
                Text(
                    if (showAll) "▲ További piacok elrejtése"
                    else "▼ További piacok (${rest.size})",
                    color = Accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleShowAll() }
                )
            }
            if (showAll) {
                rest.forEach { market ->
                    Spacer(Modifier.height(10.dp))
                    MarketCard(market, directions, colors)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "A szorzók tájékoztató jellegűek. Fogadni csak felelősen, 18 éves kor felett!",
            color = colors.tertiaryText,
            fontSize = 9.sp
        )
    }
}

@Composable
private fun MarketCard(
    market: LiveOddsMarket,
    directions: Map<String, Int>,
    colors: AppColorScheme
) {
    OddsCard(colors) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                marketHu(market.name),
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f)
            )
            if (market.suspended) {
                Text("⏸ szünetel", color = Down, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(6.dp))

        val lines = market.lines.take(MAX_LINES_PER_MARKET)
        lines.forEachIndexed { index, line ->
            val dir = directions["${market.id}|${line.id}"] ?: 0
            val disabled = market.suspended || line.suspended || line.odd == null

            val flash = when (dir) {
                1 -> Up.copy(alpha = 0.14f)
                -1 -> Down.copy(alpha = 0.14f)
                else -> Color.Transparent
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(flash)
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    lineHu(line.name) + (line.handicap?.takeIf { it.isNotBlank() }?.let { "  $it" } ?: ""),
                    color = if (disabled) colors.tertiaryText else colors.primaryText,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )

                if (dir != 0) {
                    Text(
                        if (dir > 0) "▲" else "▼",
                        color = if (dir > 0) Up else Down,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(Modifier.width(6.dp))
                }

                Text(
                    if (line.suspended || line.odd == null) "–"
                    else String.format(Locale.US, "%.2f", line.odd),
                    color = when {
                        disabled -> colors.tertiaryText
                        dir > 0 -> Up
                        dir < 0 -> Down
                        else -> colors.primaryText
                    },
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    modifier = Modifier.width(52.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                )
            }

            if (index < lines.lastIndex) Spacer(Modifier.height(2.dp))
        }

        if (market.lines.size > MAX_LINES_PER_MARKET) {
            Spacer(Modifier.height(4.dp))
            Text(
                "… és még ${market.lines.size - MAX_LINES_PER_MARKET} opció",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun OddsCard(colors: AppColorScheme, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

// ------------------------------------------------------------
// Rendezés és magyar feliratok
// ------------------------------------------------------------

private fun isHalfOrTeamSpecific(n: String): Boolean =
    n.contains("half") || n.contains("1st") || n.contains("2nd") ||
        n.contains("team") && !n.contains("both teams")

private fun marketRank(name: String): Int {
    val n = name.lowercase()
    return when {
        (n.contains("match result") || n.contains("full time result") ||
            n.contains("fulltime result") || n == "1x2" || n.contains("match winner")) &&
            !isHalfOrTeamSpecific(n) -> 0
        n.contains("next goal") -> 1
        n.contains("double chance") && !isHalfOrTeamSpecific(n) -> 2
        n.contains("both teams") && n.contains("score") && !isHalfOrTeamSpecific(n) -> 3
        (n.contains("total goals") || n.contains("goals over") || n.contains("over/under") ||
            n.contains("goal line")) && !isHalfOrTeamSpecific(n) -> 4
        n.contains("draw no bet") && !isHalfOrTeamSpecific(n) -> 5
        n.contains("handicap") && !isHalfOrTeamSpecific(n) -> 6
        n.contains("correct score") && !isHalfOrTeamSpecific(n) -> 7
        else -> 20
    }
}

private fun marketHu(name: String): String {
    val n = name.lowercase()
    return when (marketRank(name)) {
        0 -> "Mérkőzés eredménye (1X2)"
        1 -> "Következő gól"
        2 -> "Kettős esély"
        3 -> "Mindkét csapat szerez gólt"
        4 -> "Gólok száma (több / kevesebb)"
        5 -> "Döntetlennél pénzvisszatérítés"
        6 -> "Hendikep"
        7 -> "Pontos eredmény"
        else -> name
    }
}

private fun lineHu(name: String): String =
    when (name.trim().lowercase()) {
        "home", "1" -> "Hazai"
        "away", "2" -> "Vendég"
        "draw", "x" -> "Döntetlen"
        "over" -> "Több"
        "under" -> "Kevesebb"
        "yes" -> "Igen"
        "no" -> "Nem"
        "home or draw", "1x" -> "Hazai vagy döntetlen"
        "away or draw", "x2" -> "Vendég vagy döntetlen"
        "home or away", "12" -> "Hazai vagy vendég"
        "no goal", "no goals" -> "Nem lesz gól"
        else -> name
    }
