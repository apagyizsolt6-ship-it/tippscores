package com.example.tippscores.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AdvisorLogStore
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.AdvisorResult
import com.example.tippscores.data.repository.AdvisorService
import com.example.tippscores.data.repository.TeamStatsService
import com.example.tippscores.domain.AdvisorGroup
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.AdvisorStats
import com.example.tippscores.domain.QualityTier
import com.example.tippscores.domain.TipAdvisor
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.launch
import java.util.Locale

private val AdvGood = Color(0xFF16A34A)
private val AdvWarn = Color(0xFFD97706)
private val AdvBad = Color(0xFFDC2626)

private val MIN_PROBS = listOf(0.55, 0.60, 0.65, 0.70)

private fun advPct(p: Double): String = String.format(Locale.US, "%.0f%%", p * 100)

private fun advTierColor(t: QualityTier, colors: AppColorScheme): Color = when (t) {
    QualityTier.GOOD -> AdvGood
    QualityTier.MEDIUM -> AdvWarn
    QualityTier.WEAK -> colors.tertiaryText
}

/** Esély-alapú tippek a szorzótól függetlenül: mi a legvalószínűbb, és mennyire megalapozott. */
@Composable
fun AdvisorTab(
    matches: List<Match>,
    slipVersion: Int,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val cacheKey = remember(matches) { matches.map { it.id }.sorted().joinToString(",") }
    var result by remember(cacheKey) { mutableStateOf<AdvisorResult?>(null) }
    var loading by remember(cacheKey) { mutableStateOf(false) }
    var progress by remember(cacheKey) { mutableStateOf("") }
    var reload by remember(cacheKey) { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }

    var scopeTop5 by rememberSaveable { mutableStateOf(false) }
    var groupIndex by rememberSaveable { mutableStateOf(0) }
    var probIndex by rememberSaveable { mutableStateOf(1) }
    var goodOnly by rememberSaveable { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var slipTarget by remember { mutableStateOf<AdvisorPick?>(null) }
    var statsMessage by remember { mutableStateOf<String?>(null) }
    var statsRunning by remember { mutableStateOf(false) }

    // Leagues ordered: top 5 first, then the rest by match count
    val orderedLeagueIds = remember(matches) {
        matches.filter { !it.leagueId.isNullOrBlank() }
            .groupBy { it.leagueId!! }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<Match>>> { e -> e.value.any { it.presetOrder >= 0 } }
                    .thenByDescending { it.value.size }
            )
            .map { it.key }
    }

    LaunchedEffect(cacheKey, reload) {
        if (matches.isEmpty()) return@LaunchedEffect
        loading = true
        val logStore = AdvisorLogStore(context)
        try {
            var r = AdvisorService.run(context, matches, force = reload > 0) { done, total ->
                progress = "$done / $total bajnokság"
            }
            result = r
            logStore.logNew(r.picks)
            logStore.settle(matches)
            tick++

            // A szöglet- és lapadatokat a megjelenítés után töltjük, így a lista nem várakozik rájuk
            val updated = TeamStatsService.refreshIfDue(context, orderedLeagueIds, maxLeagues = 3)
            if (updated > 0) {
                r = AdvisorService.run(context, matches, force = true)
                result = r
                logStore.logNew(r.picks)
                logStore.settle(matches)
                tick++
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            loading = false
        }
    }

    val groupFilter: AdvisorGroup? = if (groupIndex == 0) null else AdvisorGroup.values()[groupIndex - 1]

    val scoped = remember(result, scopeTop5) {
        result?.picks.orEmpty().filter { !scopeTop5 || it.top5 }
    }
    val filtered = remember(scoped, groupIndex, probIndex, goodOnly) {
        scoped.filter { p ->
            (groupFilter == null || p.group == groupFilter) &&
                p.prob >= MIN_PROBS[probIndex] &&
                (!goodOnly || p.quality >= 55)
        }
    }
    val top = remember(scoped) { TipAdvisor.top(scoped) }
    val byMatch = remember(filtered) {
        filtered.groupBy { it.matchId }.values
            .sortedWith(
                compareByDescending<List<AdvisorPick>> { l -> l.any { it.top5 } }
                    .thenByDescending { l -> l.maxOf { it.score } }
            )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            AdvCard(colors) {
                Text("🎯 Esélyes tippek", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(
                    "A szorzótól függetlenül: mi a legvalószínűbb kimenetel, és mennyire megalapozott a becslés. " +
                        "A legvalószínűbb nem mindig a megéri: a szorzót te nézd meg. Statisztikai becslés, nem biztos kimenet.",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(6.dp))
                val r = result
                when {
                    matches.isEmpty() -> Text("Nincs meccs a kiválasztott napon.", color = colors.secondaryText, fontSize = 11.sp)
                    loading && r == null -> Text("Tippek készítése… $progress", color = colors.secondaryText, fontSize = 11.sp)
                    r == null -> Text("Nem sikerült a tippek elkészítése.", color = AdvBad, fontSize = 11.sp)
                    else -> Text(
                        "${r.upcoming} még nem kezdődött meccs • ${r.modelled} meccsre van modell • ${filtered.size} tipp a szűrőkkel" +
                            if (r.leaguesSkipped > 0) " • ${r.leaguesSkipped} bajnokság kimaradt (nincs tabella vagy keret)" else "",
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.height(6.dp))
                Surface(
                    modifier = Modifier.clickable { if (!loading) reload++ },
                    shape = RoundedCornerShape(50),
                    color = colors.chipBackground
                ) {
                    Text(
                        if (loading) "Frissítés…" else "🔄 Újraszámolás",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        color = colors.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AdvChip("Minden liga", !scopeTop5, colors) { scopeTop5 = false }
                    AdvChip("⭐ Top 5 liga", scopeTop5, colors) { scopeTop5 = true }
                    AdvChip("Jó adat", goodOnly, colors) { goodOnly = !goodOnly }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AdvChip("Mind", groupIndex == 0, colors) { groupIndex = 0 }
                    AdvGroupChips(groupIndex, colors) { groupIndex = it }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Min. esély:", color = colors.tertiaryText, fontSize = 11.sp)
                    MIN_PROBS.forEachIndexed { i, p ->
                        AdvChip(advPct(p), probIndex == i, colors) { probIndex = i }
                    }
                }
            }
        }

        if (top.isNotEmpty()) {
            item {
                AdvCard(colors) {
                    Text("🏅 A nap legjobb tippjei", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "Meccsenként a legjobb, jó adatból készült, 62% feletti tipp.",
                        color = colors.tertiaryText,
                        fontSize = 10.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    top.forEach { p ->
                        Row(modifier = Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.label, color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                Text("${p.home} – ${p.away}", color = colors.tertiaryText, fontSize = 10.sp, maxLines = 1)
                            }
                            Text(advPct(p.prob), color = advTierColor(p.tier, colors), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        if (!loading && result != null && byMatch.isEmpty()) {
            item {
                AdvCard(colors) {
                    Text(
                        "Ezekkel a szűrőkkel nincs tipp. Csökkentsd a minimum esélyt, vagy kapcsold ki a „Jó adat” szűrőt.",
                        color = colors.secondaryText,
                        fontSize = 12.sp
                    )
                }
            }
        }

        items(byMatch, key = { it.first().matchId }) { list ->
            val first = list.first()
            AdvCard(colors) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (first.top5) "⭐ " else "") + first.leagueLabel,
                        modifier = Modifier.weight(1f),
                        color = colors.tertiaryText,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                    Text(first.status, color = colors.tertiaryText, fontSize = 10.sp)
                }
                Text("${first.home} – ${first.away}", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                list.sortedByDescending { it.score }.forEach { p ->
                    val open = p.fullKey in expanded
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expanded = if (open) expanded - p.fullKey else expanded + p.fullKey },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.label, color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(
                                p.group.label + " • " + p.tier.label,
                                color = advTierColor(p.tier, colors),
                                fontSize = 9.sp
                            )
                        }
                        Text(advPct(p.prob), color = advTierColor(p.tier, colors), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Text(if (open) "  ▲" else "  ▼", color = colors.tertiaryText, fontSize = 10.sp)
                    }
                    if (open) {
                        Column(modifier = Modifier.padding(start = 6.dp, top = 2.dp)) {
                            p.detail?.let { Text(it, color = colors.secondaryText, fontSize = 10.sp) }
                            p.reasons.forEach { Text("• $it", color = colors.secondaryText, fontSize = 10.sp) }
                            Text("Adatminőség: ${p.quality}/100", color = colors.tertiaryText, fontSize = 10.sp)
                            if (p.slipMarket != null) {
                                Spacer(Modifier.height(4.dp))
                                Surface(
                                    modifier = Modifier.clickable { slipTarget = p },
                                    shape = RoundedCornerShape(50),
                                    color = ThemeSettings.accent
                                ) {
                                    Text(
                                        "➕ Szelvényre",
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { AdvisorMeasureCard(tick, colors) }
        item {
            CountDataCard(
                tick = tick,
                matches = matches,
                orderedLeagueIds = orderedLeagueIds,
                running = statsRunning,
                message = statsMessage,
                colors = colors,
                onRefresh = {
                    if (!statsRunning) {
                        statsRunning = true
                        statsMessage = null
                        scope.launch {
                            val n = try {
                                TeamStatsService.refreshIfDue(context, orderedLeagueIds, maxLeagues = 5, force = true)
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                -1
                            }
                            statsMessage = (if (n > 0) "$n bajnokság frissítve. " else "Nem frissült semmi. ") +
                                TeamStatsService.lastInfo
                            statsRunning = false
                            tick++
                            reload++
                        }
                    }
                }
            )
        }
    }

    slipTarget?.let { p ->
        var oddText by remember(p.fullKey) { mutableStateOf("") }
        val odd = oddText.replace(',', '.').toDoubleOrNull()
        AlertDialog(
            onDismissRequest = { slipTarget = null },
            title = { Text("Szelvényre: ${p.label}", fontSize = 15.sp) },
            text = {
                Column {
                    Text(
                        "${p.home} – ${p.away}\nA modell esélye: ${advPct(p.prob)}. Add meg az irodánál látott szorzót.",
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = oddText,
                        onValueChange = { oddText = it },
                        label = { Text("Szorzó (pl. 1,85)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    if (odd != null && odd > 1.0) {
                        val edge = p.prob * odd - 1.0
                        Text(
                            "Ezzel a szorzóval a modell szerinti várható hozam: " +
                                (if (edge >= 0) "+" else "") + String.format(Locale.US, "%.0f", edge * 100) + "%",
                            color = if (edge >= 0) AdvGood else AdvBad,
                            fontSize = 11.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (odd != null && odd > 1.0) {
                            SlipStore(context).addToDraft(
                                SlipLeg(
                                    matchId = p.matchId,
                                    homeTeam = p.home,
                                    awayTeam = p.away,
                                    leagueName = p.leagueLabel.substringAfter(" • "),
                                    market = p.slipMarket.orEmpty(),
                                    outcome = p.slipOutcome.orEmpty(),
                                    odd = odd,
                                    modelProb = p.prob,
                                    marketProb = (1.0 / odd).coerceIn(0.01, 0.99)
                                )
                            )
                            onSlipChanged()
                            android.widget.Toast.makeText(context, "Szelvényvázlatra került", android.widget.Toast.LENGTH_SHORT).show()
                            slipTarget = null
                        }
                    },
                    enabled = odd != null && odd > 1.0
                ) { Text("Szelvényre") }
            },
            dismissButton = { TextButton(onClick = { slipTarget = null }) { Text("Mégse") } }
        )
    }
}

@Composable
private fun AdvGroupChips(selected: Int, colors: AppColorScheme, onSelect: (Int) -> Unit) {
    AdvisorGroup.values().forEachIndexed { i, g ->
        AdvChip(g.label, selected == i + 1, colors) { onSelect(i + 1) }
    }
}

@Composable
private fun AdvCard(colors: AppColorScheme, content: @Composable () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.cardBackground) {
        Column(modifier = Modifier.padding(14.dp)) { content() }
    }
}

@Composable
private fun AdvChip(text: String, selected: Boolean, colors: AppColorScheme, onClick: () -> Unit) {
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

/** Saját mérés: a lezárt tippek tényleges találati aránya valószínűségi sávonként. */
@Composable
private fun AdvisorMeasureCard(tick: Int, colors: AppColorScheme) {
    val context = LocalContext.current
    val log = remember(tick) {
        try {
            AdvisorLogStore(context).all()
        } catch (_: Exception) {
            emptyList()
        }
    }
    val (settled, hits) = remember(log) { AdvisorStats.overall(log) }
    val bands = remember(log) { AdvisorStats.bands(log) }
    val groups = remember(log) { AdvisorStats.byGroup(log) }

    AdvCard(colors) {
        Text("📊 Saját mérés", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(
            "A megjelent tippek tényleges eredménye: bejött-e annyiszor, amennyit a modell mondott.",
            color = colors.tertiaryText,
            fontSize = 10.sp
        )
        Spacer(Modifier.height(4.dp))
        if (settled == 0) {
            Text(
                "Még nincs lezárt tipp. A tippeket az app automatikusan naplózza, a meccsek után itt látod az eredményt.",
                color = colors.secondaryText,
                fontSize = 11.sp
            )
        } else {
            Text(
                "Összesen $settled lezárt tipp, ebből $hits bejött (" +
                    String.format(Locale.US, "%.0f", hits * 100.0 / settled) + "%)",
                color = colors.primaryText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            )
            bands.filter { it.count > 0 }.forEach { b ->
                val enough = b.count >= AdvisorStats.MIN_BAND_SAMPLES
                val tone = when {
                    !enough -> colors.tertiaryText
                    b.gapPoints >= -3.0 -> AdvGood
                    b.gapPoints >= -10.0 -> AdvWarn
                    else -> AdvBad
                }
                Text(
                    "${b.label}: ${b.hits}/${b.count} bejött (" + String.format(Locale.US, "%.0f", b.hitPercent) + "%), a modell " +
                        advPct(b.avgProb) + " esélyt mondott" +
                        if (!enough) " – még kevés a minta" else if (b.gapPoints < -10.0) " – ebben a sávban túl magabiztos volt" else "",
                    color = tone,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (groups.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    groups.joinToString(" • ") { "${it.group.label}: " + String.format(Locale.US, "%.0f", it.hitPercent) + "% (${it.count})" },
                    color = colors.secondaryText,
                    fontSize = 10.sp
                )
            }
        }
    }
}

/** A szöglet- és lapadatok állapota és kézi frissítése. */
@Composable
private fun CountDataCard(
    tick: Int,
    matches: List<Match>,
    orderedLeagueIds: List<String>,
    running: Boolean,
    message: String?,
    colors: AppColorScheme,
    onRefresh: () -> Unit
) {
    val summary = remember(tick) { TeamStatsService.summary() }
    val names = remember(matches) {
        matches.filter { !it.leagueId.isNullOrBlank() }.associate { it.leagueId!! to it.leagueName }
    }

    AdvCard(colors) {
        Text("📡 Szöglet- és lapadatok", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(
            "A szöglet- és lap tippek a bajnokságok lejátszott meccseinek statisztikájából számolnak. " +
                "Az adatot az app a ligákra egyenként tölti le (a top 5 előre), és minden frissítéssel bővül.",
            color = colors.tertiaryText,
            fontSize = 10.sp
        )
        Spacer(Modifier.height(4.dp))
        if (summary.isEmpty()) {
            Text(
                "Még nincs letöltött adat. A tippek megjelenése után az app elindítja a letöltést, vagy indítsd el kézzel.",
                color = colors.secondaryText,
                fontSize = 11.sp
            )
        } else {
            summary.take(6).forEach { idx ->
                Text(
                    (names[idx.league.leagueId] ?: "Bajnokság ${idx.league.leagueId}") + ": ${idx.cornerMatches} meccs szögletadat, " +
                        "${idx.cardMatches} meccs lapadat • átlag " +
                        String.format(Locale.US, "%.1f", idx.avgCorners * 2) + " szöglet és " +
                        String.format(Locale.US, "%.1f", idx.avgCards * 2) + " lap meccsenként",
                    color = colors.secondaryText,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onRefresh),
            shape = RoundedCornerShape(10.dp),
            color = ThemeSettings.accent
        ) {
            Text(
                if (running) "Letöltés…" else "🔄 Adatok frissítése most",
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
