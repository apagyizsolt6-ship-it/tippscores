package com.example.tippscores.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.LiveOddsMatch
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.PreviewRepository
import com.example.tippscores.domain.LiveModel
import com.example.tippscores.domain.LiveOddsBoard
import com.example.tippscores.notifications.MyMatches
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BoardUp = Color(0xFFDC2626)
private val BoardDown = Color(0xFF16A34A)

private const val POLL_MS = 30_000L

/** Az Élő fül nézetváltója: meccslista vagy szorzó-áttekintő. */
@Composable
fun LiveViewChips(oddsMode: Boolean, colors: AppColorScheme, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Nézet:", color = colors.tertiaryText, fontSize = 11.sp)
        BoardChip("📋 Lista", !oddsMode, colors) { onChange(false) }
        BoardChip("📈 Élő odds", oddsMode, colors) { onChange(true) }
    }
}

@Composable
private fun BoardChip(text: String, selected: Boolean, colors: AppColorScheme, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) ThemeSettings.accent else colors.cardBackground
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            color = if (selected) Color.White else colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

/** Az összes élő meccs szorzója egy helyen; csak akkor frissül, amíg látszik és az app előtérben van. */
@Composable
fun LiveOddsBoardView(
    matches: List<Match>,
    colors: AppColorScheme,
    onMatchClick: (String) -> Unit
) {
    val context = LocalContext.current
    val repo = remember { PreviewRepository { ApiPreferences(context).statpalApiKey } }

    var rows by remember { mutableStateOf<List<LiveOddsMatch>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var updatedAt by remember { mutableStateOf(0L) }
    var moves by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var prevSnapshot by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var baseSnapshot by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }

    var market by remember { mutableStateOf(0) }
    var filter by remember { mutableStateOf(0) }

    // Csak az előtérben pollozunk
    var resumed by remember { mutableStateOf(true) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) resumed = true
            else if (event == Lifecycle.Event.ON_STOP) resumed = false
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(resumed) {
        if (!resumed) return@LaunchedEffect
        while (true) {
            if (ApiPreferences(context).statpalApiKey.isBlank()) {
                error = "Hiányzik a StatPal API-kulcs."
                loaded = true
            } else if (ApiUsageStats.overBudget(context)) {
                error = "A napi API-keret elfogyott, az élő odds nem frissül."
                loaded = true
            } else {
                val result = try {
                    ApiCallBreakdown.tag("Élő odds áttekintés") {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { repo.fetchAllLiveOdds() }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (result != null) {
                    error = result.error
                    if (result.error == null) {
                        val next = LiveOddsBoard.snapshot(result.matches)
                        moves = LiveOddsBoard.updateMoves(prevSnapshot, next, moves)
                        if (baseSnapshot.isEmpty()) baseSnapshot = next
                        else baseSnapshot = next + baseSnapshot
                        prevSnapshot = next
                        rows = result.matches
                        updatedAt = System.currentTimeMillis()
                    }
                }
                loaded = true
            }
            delay(POLL_MS)
        }
    }

    // A nálad lévő meccsek (nyitott szelvény láb) az élő sorokhoz
    val openLegs = remember(rows.size) {
        try {
            SlipStore(context).slips()
                .filter { it.status == SlipStatus.OPEN }
                .flatMap { slip -> slip.legs.filter { it.won == null } }
        } catch (_: Exception) {
            emptyList()
        }
    }
    val mine = remember(rows, openLegs) {
        rows.filter { MyMatches.legsIn(it.home + " " + it.away, openLegs).isNotEmpty() }.map { it.mainId }.toSet()
    }

    val keysFor: (String) -> List<String> = { id ->
        when (market) {
            0 -> listOf("$id|r0", "$id|r1", "$id|r2")
            1 -> listOf("$id|o", "$id|u")
            else -> listOf("$id|y", "$id|n")
        }
    }

    val shown = remember(rows, filter, market, mine, prevSnapshot) {
        val sorted = LiveOddsBoard.sort(rows, mine)
        when (filter) {
            1 -> sorted.filter { it.mainId in mine }
            2 -> sorted.filter { r ->
                keysFor(r.mainId).any { LiveOddsBoard.bigMove(baseSnapshot[it], prevSnapshot[it]) }
            }
            else -> sorted
        }
    }

    Column(modifier = Modifier.padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("1X2", "Gólok 2,5", "Mindkét csapat").forEachIndexed { i, label ->
                BoardChip(label, market == i, colors) { market = i }
            }
            Text("|", color = colors.tertiaryText, fontSize = 12.sp)
            listOf("Mind", "🎟 Nálam", "⚡ Mozgás").forEachIndexed { i, label ->
                BoardChip(label, filter == i, colors) { filter = i }
            }
        }

        val stamp = if (updatedAt > 0L) SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(updatedAt)) else "–"
        Text(
            "Frissítve: $stamp • ${POLL_MS / 1000} mp-enként, amíg ez a nézet látszik • ▼ esett (a piac egyetért), ▲ emelkedett",
            color = colors.tertiaryText,
            fontSize = 9.sp
        )

        error?.let {
            Text(it, color = BoardUp, fontSize = 11.sp)
        }

        when {
            !loaded -> Text("Élő szorzók betöltése…", color = colors.secondaryText, fontSize = 12.sp)
            shown.isEmpty() && error == null -> Text(
                when (filter) {
                    1 -> "Egyik élő meccs sincs a nyitott szelvényeiden."
                    2 -> "Még nincs jelentős (5% feletti) szorzómozgás."
                    else -> "Jelenleg nincs élő meccs szorzóval."
                },
                color = colors.secondaryText,
                fontSize = 12.sp
            )
            else -> shown.forEach { row ->
                OddsRow(
                    row = row,
                    market = market,
                    moves = moves,
                    onMine = row.mainId in mine,
                    canOpen = matches.any { it.id == row.mainId },
                    colors = colors,
                    onClick = { onMatchClick(row.mainId) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun OddsRow(
    row: LiveOddsMatch,
    market: Int,
    moves: Map<String, Int>,
    onMine: Boolean,
    canOpen: Boolean,
    colors: AppColorScheme,
    onClick: () -> Unit
) {
    val odds = row.odds
    val minute = LiveModel.parseMinute(odds.minute)
    val score = odds.score?.replace(":", " – ") ?: "–"

    val cells: List<Triple<String, Double?, String>> = when (market) {
        0 -> LiveOddsBoard.result(odds)?.let { (h, d, a) ->
            listOf(Triple("Hazai", h, "r0"), Triple("Döntetlen", d, "r1"), Triple("Vendég", a, "r2"))
        }.orEmpty()
        1 -> LiveOddsBoard.total(odds)?.let { (o, u) ->
            listOf(Triple("Több mint 2,5", o, "o"), Triple("Kevesebb mint 2,5", u, "u"))
        }.orEmpty()
        else -> LiveOddsBoard.btts(odds)?.let { (y, n) ->
            listOf(Triple("Igen", y, "y"), Triple("Nem", n, "n"))
        }.orEmpty()
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (canOpen) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (minute != null) "$minute'" else (odds.period ?: "Élő")) + if (odds.stopped) "  ⏸ szünetel" else "",
                    color = BoardUp,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
                if (onMine) Text("  🎟 Nálad", color = colors.secondaryText, fontSize = 10.sp)
                Text(
                    row.league,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp),
                    color = colors.tertiaryText,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End
                )
            }
            Text(
                "${row.home}  $score  ${row.away}",
                color = colors.primaryText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(5.dp))
            if (cells.isEmpty() || cells.all { it.second == null }) {
                Text(
                    if (odds.stopped) "A fogadás most szünetel." else "Ehhez a piachoz most nincs szorzó.",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cells.forEach { (label, odd, key) ->
                        val dir = moves["${row.mainId}|$key"] ?: 0
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = colors.screenBackground
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(label, color = colors.tertiaryText, fontSize = 9.sp, maxLines = 1)
                                Text(
                                    (odd?.let { String.format(Locale.US, "%.2f", it) } ?: "–") +
                                        when (dir) {
                                            1 -> " ▲"
                                            -1 -> " ▼"
                                            else -> ""
                                        },
                                    color = when (dir) {
                                        1 -> BoardUp
                                        -1 -> BoardDown
                                        else -> colors.primaryText
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
