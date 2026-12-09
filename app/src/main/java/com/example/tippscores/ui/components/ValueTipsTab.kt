package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.OddsAlert
import com.example.tippscores.data.local.OddsAlertStore
import com.example.tippscores.domain.SlipSuggester
import com.example.tippscores.domain.SuggestedSlip
import com.example.tippscores.notifications.OddsAlertChecker
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.ValueFilter
import com.example.tippscores.data.local.ValueScanConfig
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.data.remote.OddsFeedStatus
import com.example.tippscores.data.local.ValueFilterStore
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ValueScanService
import com.example.tippscores.domain.ValueTier
import com.example.tippscores.domain.ValueTip
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale
import kotlin.math.roundToInt

private val Accent: Color get() = ThemeSettings.accent
private val Good = Color(0xFF16A34A)
private val Warn = Color(0xFFD97706)
private val Bad = Color(0xFFDC2626)

/**
 * Értékes tippek: a mai meccsek közül azok, ahol a modell szerinti esély
 * jóval nagyobb, mint amit a szorzó sugall.
 */
@Composable
fun ValueTipsTab(
    matches: List<Match>,
    slipVersion: Int,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val slipStore = remember { SlipStore(context) }
    val filterStore = remember { ValueFilterStore(context) }
    var filter by remember { mutableStateOf(filterStore.load()) }
    val viewStore = remember { com.example.tippscores.data.local.ValueFilterViews(context) }
    var views by remember { mutableStateOf(viewStore.all()) }

    val cacheKey = remember(matches) { matches.map { it.id }.sorted().joinToString(",") }

    var scan by remember(cacheKey) { mutableStateOf(ValueScanService.cached(matches)) }
    var loading by remember(cacheKey) { mutableStateOf(false) }
    var progressDone by remember(cacheKey) { mutableIntStateOf(0) }
    var progressTotal by remember(cacheKey) { mutableIntStateOf(0) }
    var reload by remember(cacheKey) { mutableIntStateOf(0) }
    var showSuspicious by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey, reload) {
        if (matches.isNotEmpty() && (scan == null || reload > 0)) {
            loading = true
            progressDone = 0
            progressTotal = 0
            scan = try {
                ValueScanService.run(context, matches) { done, total ->
                    progressDone = done
                    progressTotal = total
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            loading = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.TIPS_V_INFO)) item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "💎 Értékes tippek",
                        color = colors.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        "A kiválasztott nap még el nem kezdődött meccsei közül azok, ahol a modell " +
                            "szerint nagyobb az esély, mint amit a szorzók sugallnak. Az irodák " +
                            "szorzóiból konszenzus-piacot számolunk (a hibás és kiugró szorzókat " +
                            "kiszűrjük, az árrést levonjuk), a modell becslését a piac felé húzzuk, " +
                            "és minden tippre megbízhatósági pontot adunk. A legjobb jelölteknél a " +
                            "forma és az egymás elleni meccsek is bekerülnek (🔬). A gyanús " +
                            "találatokat elrejtjük. Ez nem biztos nyeremény.",
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !loading) { reload++ },
                        shape = RoundedCornerShape(10.dp),
                        color = colors.chipBackground
                    ) {
                        Text(
                            if (loading) "Keresés…" else "Keresés újra",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 9.dp),
                            color = Accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.TIPS_V_CONFIG)) item {
            ScanConfigCard(
                matches = matches,
                onChanged = { reload++ }
            )
        }

        if (loading) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                    Text(
                        if (progressTotal > 0) "  Bajnokságok lekérdezése: $progressDone / $progressTotal"
                        else "  Tabellák és szorzók lekérdezése…",
                        color = colors.secondaryText,
                        fontSize = 12.sp
                    )
                }
            }
            if (progressTotal > 0) item { TipsScanProgress(progressDone, progressTotal) }
        }

        val current = scan

        if (matches.isEmpty()) {
            item { InfoText("Nincs betöltött meccs. Válassz egy napot a meccslistán.") }
        } else if (current != null) {
            item {
                Text(
                    "${current.matchesChecked} meccs vizsgálva ${current.leaguesChecked}/" +
                        "${current.leaguesTotal} bajnokságból, ${current.enrichedMatches} meccsnél " +
                        "forma és egymás elleni adattal is" +
                        (if (current.leaguesChecked < current.leaguesTotal) {
                            " (az API-keret védelmére a legfontosabb bajnokságok)"
                        } else {
                            ""
                        }) +
                        (if (current.droppedQuotes > 0) {
                            "\n${current.droppedQuotes} hibás vagy kiugró szorzót kiszűrtünk."
                        } else {
                            ""
                        }) +
                        (if (current.matchesChecked < current.upcomingMatches) {
                            "\nNem vizsgálható: ${current.upcomingMatches - current.matchesChecked} még el nem kezdődött meccs " +
                                "(nincs tabella ${current.leaguesNoStandings} bajnokságnál, nincs szorzó " +
                                "${current.matchesNoOdds} meccsnél, nincs modell ${current.matchesNoModel} meccsnél" +
                                (if (current.leagueErrors > 0) ", hiba ${current.leagueErrors} bajnokságnál" else "") + ")."
                        } else {
                            ""
                        }),
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
            }

            OddsFeedStatus.summary()?.let { line ->
                item {
                    Text(line, color = colors.tertiaryText, fontSize = 10.sp)
                }
            }

            item {
                PresetRow(
                    filter = filter,
                    views = views,
                    onChange = {
                        filter = it
                        filterStore.save(it)
                    }
                )
            }

            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.TIPS_V_FILTER)) item {
                FilterCard(
                    filter = filter,
                    allLeagues = current.tips.map { it.leagueName }.distinct().sorted(),
                    allCountries = current.tips.map { it.country }.filter { it.isNotBlank() }.distinct().sorted(),
                    views = views,
                    onSaveView = { name ->
                        viewStore.save(name, filter)
                        views = viewStore.all()
                    },
                    onDeleteView = { name ->
                        viewStore.delete(name)
                        views = viewStore.all()
                    },
                    onChange = {
                        filter = it
                        filterStore.save(it)
                    }
                )
            }

            val shown = filter.apply(current.tips)

            item {
                TipSummary(
                    tips = current.tips,
                    shown = shown.size,
                    suspicious = current.suspicious.size
                )
            }

            if (shown.size >= 2) {
                if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.TIPS_V_SUGGEST)) item {
                    SuggestionsCard(
                        tips = shown,
                        slipVersion = slipVersion,
                        slipStore = slipStore,
                        onSlipChanged = onSlipChanged
                    )
                }
                if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.TIPS_V_WEEKEND)) item {
                    WeekendPlannerCard(
                        tips = shown,
                        slipVersion = slipVersion,
                        slipStore = slipStore,
                        onSlipChanged = onSlipChanged
                    )
                }
            }

            if (current.tips.isEmpty()) {
                item {
                    InfoText(
                        "Most nincs olyan meccs, ahol a modell megbízható értéket látna." +
                            (if (current.suspicious.isNotEmpty()) {
                                " ${current.suspicious.size} gyanús találatot elrejtettünk (valószínűleg adathiba)."
                            } else {
                                ""
                            }) +
                            " Ez teljesen normális: a szorzók többnyire pontosak."
                    )
                }
            } else if (shown.isEmpty()) {
                item {
                    InfoText(
                        "A mentett szűrőnek egy tipp sem felel meg (${current.tips.size} tipp rejtve). " +
                            "Lazíts a szűrőn a fenti kártyán."
                    )
                }
            } else {
                items(shown, key = { "${it.matchId}-${it.market}-${it.outcome}" }) { tip ->
                    ValueTipCard(
                        tip = tip,
                        slipVersion = slipVersion,
                        slipStore = slipStore,
                        onSlipChanged = onSlipChanged
                    )
                }
            }

            if (current.suspicious.isNotEmpty()) {
                item {
                    FilterChip(
                        (if (showSuspicious) "▲ Gyanús találatok elrejtése" else "▼ Gyanús találatok mutatása") +
                            " (${current.suspicious.size})",
                        showSuspicious
                    ) { showSuspicious = !showSuspicious }
                }

                if (showSuspicious) {
                    item {
                        InfoText(
                            "⚠ Ezeknél a modell és a piac nagyon eltér, vagy a szorzók megbízhatatlanok. " +
                                "Többnyire adathiba, nem valódi érték. Csak tájékoztatásul látszanak."
                        )
                    }
                    items(
                        current.suspicious,
                        key = { "s-${it.matchId}-${it.market}-${it.outcome}" }
                    ) { tip ->
                        ValueTipCard(
                            tip = tip,
                            slipVersion = slipVersion,
                            slipStore = slipStore,
                            onSlipChanged = onSlipChanged
                        )
                    }
                }
            }
        }

        item {
            HistoryCard(version = slipVersion, scanKey = scan?.matchesChecked ?: -1)
        }
    }
}

/** Bajnokságok a keresésben: automatikus (legfontosabb N) vagy kézi választás. */
@Composable
private fun ScanConfigCard(
    matches: List<Match>,
    onChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val config = remember { ValueScanConfig(context) }

    var expanded by remember { mutableStateOf(false) }
    var maxLeagues by remember { mutableIntStateOf(config.maxLeagues) }
    var selected by remember { mutableStateOf(config.selectedLeagueIds) }

    val leagues = remember(matches) {
        matches
            .filter { !it.leagueId.isNullOrBlank() }
            .groupBy { it.leagueId.orEmpty() }
            .map { (id, list) ->
                val first = list.first()
                Triple(id, "${first.leagueCountry}: ${first.leagueName}", list.size)
            }
            .sortedWith(compareByDescending<Triple<String, String, Int>> { it.third }.thenBy { it.second })
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🏆 Bajnokságok a keresésben: " +
                        if (selected.isEmpty()) (if (maxLeagues >= com.example.tippscores.data.local.ValueScanConfig.ALL_LEAGUES) "automatikus (az összes)" else "automatikus (legfeljebb $maxLeagues)") else "kézi (${selected.size})",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(if (expanded) "▲" else "▼", color = colors.tertiaryText, fontSize = 11.sp)
            }

            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Több bajnokság több API-lekérdezést jelent (bajnokságonként tabella + szorzók).",
                    color = colors.secondaryText,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(6.dp))
                Text("Legfeljebb ennyi bajnokság", color = colors.secondaryText, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(20, 40, 60, com.example.tippscores.data.local.ValueScanConfig.ALL_LEAGUES).forEach { n ->
                        FilterChip(if (n >= com.example.tippscores.data.local.ValueScanConfig.ALL_LEAGUES) "Mind" else "$n", maxLeagues == n) {
                            maxLeagues = n
                            config.maxLeagues = n
                            onChanged()
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Kézi választás (üres = automatikus)",
                        modifier = Modifier.weight(1f),
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                    if (selected.isNotEmpty()) {
                        FilterChip("Törlés", false) {
                            selected = emptySet()
                            config.selectedLeagueIds = emptySet()
                            onChanged()
                        }
                    }
                }

                leagues.forEach { (id, name, count) ->
                    Spacer(Modifier.height(4.dp))
                    FilterChip(
                        (if (id in selected) "✓ " else "") + "$name ($count)",
                        id in selected
                    ) {
                        selected = if (id in selected) selected - id else selected + id
                        config.selectedLeagueIds = selected
                        onChanged()
                    }
                }
            }
        }
    }
}

/** A korábban látott értékes tippek és a kimenetelük (a visszamérés naplójából). */
@Composable
private fun HistoryCard(version: Int, scanKey: Int) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }

    val entries = remember(version, scanKey, expanded) {
        if (expanded) {
            ValueTipLogStore(context).all().sortedByDescending { it.createdAt }.take(40)
        } else {
            emptyList()
        }
    }
    val total = remember(version, scanKey) { ValueTipLogStore(context).all().size }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🕘 Korábbi tippek ($total)",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(if (expanded) "▲" else "▼", color = colors.tertiaryText, fontSize = 11.sp)
            }

            if (expanded) {
                if (entries.isEmpty()) {
                    Text(
                        "Még nincs naplózott tipp. A keresés minden megjelent tippet elmenthet ide.",
                        modifier = Modifier.padding(top = 6.dp),
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                }
                entries.forEach { e ->
                    Spacer(Modifier.height(8.dp))
                    val icon = when (e.won) {
                        true -> "✅"
                        false -> "❌"
                        null -> "⏳"
                    }
                    Text(
                        "$icon ${TeamNames.display(e.homeTeam)} – ${TeamNames.display(e.awayTeam)}",
                        color = colors.primaryText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                    Text(
                        "${e.market}: ${e.outcome} @ ${String.format(Locale.US, "%.2f", e.odd)}" +
                            (if (e.isSettled) " • ${e.finalHome}–${e.finalAway}" else " • még nincs lezárva"),
                        color = colors.secondaryText,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.clickable { onClick() },
        shape = RoundedCornerShape(10.dp),
        color = if (selected) Accent else colors.chipBackground
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = if (selected) Color.White else colors.secondaryText,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp
        )
    }
}

/** Mentett szűrők: a reggeli értesítésre is érvényesek. */
@Composable
private fun FilterCard(
    filter: ValueFilter,
    allLeagues: List<String>,
    allCountries: List<String>,
    views: List<com.example.tippscores.data.local.SavedFilterView>,
    onSaveView: (String) -> Unit,
    onDeleteView: (String) -> Unit,
    onChange: (ValueFilter) -> Unit
) {
    val colors = LocalAppColors.current
    var expanded by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var viewName by remember { mutableStateOf("") }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🎛 Szűrők" + if (filter.isActive) " (aktív)" else "",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(if (expanded) "▲" else "▼", color = colors.tertiaryText, fontSize = 11.sp)
            }

            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Text("Piac", color = colors.secondaryText, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("1X2" to "1X2", "Gólok" to "Gólok", "BTTS" to "Mindkét csapat").forEach { (key, label) ->
                        FilterChip(label, key in filter.markets) {
                            val next = if (key in filter.markets) filter.markets - key else filter.markets + key
                            onChange(filter.copy(markets = next))
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("Legnagyobb szorzó", color = colors.secondaryText, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.0 to "Bármi", 2.0 to "≤ 2,00", 3.0 to "≤ 3,00", 5.0 to "≤ 5,00").forEach { (v, label) ->
                        FilterChip(label, filter.maxOdd == v) { onChange(filter.copy(maxOdd = v)) }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("Legalább ennyi várható érték", color = colors.secondaryText, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Alap", 6 to "6%+", 10 to "10%+", 15 to "15%+").forEach { (v, label) ->
                        FilterChip(label, filter.minEdgePct == v) { onChange(filter.copy(minEdgePct = v)) }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("Megbízhatóság", color = colors.secondaryText, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        0 to "Mind",
                        ValueTip.STRONG_MIN to "Erős ${ValueTip.STRONG_MIN}+",
                        85 to "85+"
                    ).forEach { (v, label) ->
                        FilterChip(label, filter.minConfidence == v) {
                            onChange(filter.copy(minConfidence = v))
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("Kezdés ideje", color = colors.secondaryText, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        0 to "Bármikor", 1 to "Délelőtt (6–12)", 2 to "Délután (12–18)",
                        3 to "Este (18–23)", 4 to "Éjjel (23–6)"
                    ).forEach { (v, label) ->
                        FilterChip(label, filter.timeSlot == v) { onChange(filter.copy(timeSlot = v)) }
                    }
                }

                if (allCountries.isNotEmpty() || filter.countries.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Ország", color = colors.secondaryText, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (allCountries + filter.countries).distinct().sorted().forEach { country ->
                            FilterChip(country, country in filter.countries) {
                                val next = if (country in filter.countries) filter.countries - country else filter.countries + country
                                onChange(filter.copy(countries = next))
                            }
                        }
                    }
                }

                if (allLeagues.isNotEmpty() || filter.leagues.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Bajnokság (a mostani találatokból)", color = colors.secondaryText, fontSize = 11.sp)
                    (allLeagues + filter.leagues).distinct().sorted().forEach { league ->
                        Spacer(Modifier.height(4.dp))
                        FilterChip(league, league in filter.leagues) {
                            val next = if (league in filter.leagues) filter.leagues - league else filter.leagues + league
                            onChange(filter.copy(leagues = next))
                        }
                    }
                }

                if (filter.isActive) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip("💾 Nézet mentése", false) { naming = true }
                        FilterChip("Szűrők törlése", false) { onChange(ValueFilter()) }
                    }
                }

                if (views.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Mentett nézetek törlése", color = colors.secondaryText, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        views.forEach { v -> FilterChip("🗑 ${v.name}", false) { onDeleteView(v.name) } }
                    }
                }
            }
        }
    }

    if (naming) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Nézet mentése", fontWeight = FontWeight.ExtraBold) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = viewName,
                    onValueChange = { viewName = it.take(24) },
                    singleLine = true,
                    label = { Text("Név (pl. Esti gólpiac)", fontSize = 11.sp) }
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    if (viewName.isNotBlank()) onSaveView(viewName)
                    viewName = ""
                    naming = false
                }) { Text("Mentés", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { naming = false }) { Text("Mégse") }
            }
        )
    }
}

@Composable
private fun InfoText(text: String) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Text(
            text,
            modifier = Modifier.padding(18.dp),
            color = colors.secondaryText,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
    }
}

/** Összefoglaló sor a lista tetején: hány tipp, milyen megbízhatósággal. */
@Composable
private fun TipSummary(tips: List<ValueTip>, shown: Int, suspicious: Int) {
    if (tips.isNotEmpty()) {
        val strong = tips.count { it.tier == ValueTier.STRONG }
        TipsSummaryStrip(
            total = tips.size,
            strong = strong,
            medium = tips.size - strong,
            shown = shown,
            suspicious = suspicious
        )
    }
}

@Composable
private fun ValueTipCard(
    tip: ValueTip,
    slipVersion: Int,
    slipStore: SlipStore,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val bankroll = remember { BankrollStore(context) }
    var expanded by remember(tip.matchId, tip.market, tip.outcome) { mutableStateOf(false) }

    val onSlip = remember(slipVersion, tip.matchId, tip.outcome) {
        slipStore.isInDraft(tip.matchId, tip.market, tip.outcome)
    }

    val tierColor = when (tip.tier) {
        ValueTier.STRONG -> Good
        ValueTier.MEDIUM -> Warn
        ValueTier.SUSPICIOUS -> Bad
    }

    val outcomeText = when {
        tip.market.contains("1X2") -> when (tip.outcome) {
            "Hazai" -> "${TeamNames.display(tip.homeTeam)} nyer"
            "Vendég" -> "${TeamNames.display(tip.awayTeam)} nyer"
            else -> "Döntetlen"
        }
        tip.market.contains("Gólok") -> "Gólok: ${tip.outcome}"
        else -> "Mindkét csapat szerez gólt: ${tip.outcome}"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .animateContentSize()
                .tierStripe(tierColor)
                .padding(start = 17.dp, top = 14.dp, end = 14.dp, bottom = 14.dp)
        ) {
            Text(
                "${TeamNames.display(tip.homeTeam)} – ${TeamNames.display(tip.awayTeam)}",
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Text(
                "${tip.leagueName}  •  ${tip.kickoff}" + if (tip.enriched) "  •  🔬 forma + egymás elleni" else "",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )

            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    outcomeText,
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Surface(shape = RoundedCornerShape(10.dp), color = tierColor) {
                    Text(
                        "+${(tip.edge * 100).roundToInt()}%",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            // Megbízhatósági mérő
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${tip.tier.label} megbízhatóság",
                    color = tierColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
                Spacer(Modifier.width(8.dp))
                TipsRevealBar(
                    fraction = tip.confidence.coerceIn(3, 100) / 100f,
                    color = tierColor,
                    track = colors.chipBackground,
                    key = "vt-${tip.matchId}-${tip.market}-${tip.outcome}",
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${tip.confidence}/100",
                    color = colors.secondaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                )
            }

            Spacer(Modifier.height(6.dp))

            Text(
                "Szorzó ${String.format(Locale.US, "%.2f", tip.odd)}" +
                    (tip.bookmaker?.let { " ($it)" } ?: "") +
                    "   •   medián ${String.format(Locale.US, "%.2f", tip.consensusOdd)}" +
                    " (${tip.bookmakerCount} iroda)",
                color = colors.secondaryText,
                fontSize = 11.sp
            )
            Text(
                "Esély: modell ${pct(tip.rawModelProb)} → korrigált ${pct(tip.modelProb)}" +
                    "   •   piac ${pct(tip.marketProb)}",
                color = colors.secondaryText,
                fontSize = 11.sp
            )
            tip.marketMove?.let { move ->
                val percent = (kotlin.math.abs(move) * 100).roundToInt()
                if (percent >= 2) {
                    Text(
                        if (move < 0) "📉 A szorzó $percent%-ot esett, mióta látjuk: a piac egyetért"
                        else "📈 A szorzó $percent%-ot emelkedett, mióta látjuk",
                        color = if (move < 0) Good else Warn,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp
                    )
                }
            }

            Text(
                if (expanded) "▲ Részletek elrejtése" else "▼ Miért ez a pontszám?",
                modifier = Modifier
                    .clickable { expanded = !expanded }
                    .padding(top = 6.dp, bottom = 2.dp),
                color = Accent,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            )

            if (expanded) {
                tip.reasons.forEach { reason ->
                    Text(
                        reason,
                        modifier = Modifier.padding(top = 2.dp),
                        color = if (reason.startsWith("⚠")) Warn else colors.secondaryText,
                        fontSize = 10.sp
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    "Az érték forrása: szorzó-különbség ${signedPct(tip.priceEdge)}, " +
                        "modell ${signedPct(tip.modelEdge)}.",
                    color = colors.secondaryText,
                    fontSize = 10.sp
                )
                Text(
                    "Igazságos szorzó a becsült esélyhez: ${String.format(Locale.US, "%.2f", tip.fairOdd)}",
                    color = colors.secondaryText,
                    fontSize = 10.sp
                )
                tip.absenceNote?.let { note ->
                    Text(
                        "🩹 Hiányzók – $note",
                        modifier = Modifier.padding(top = 2.dp),
                        color = if (tip.backedAbsence >= 2.5) Warn else colors.secondaryText,
                        fontSize = 10.sp
                    )
                }
                if (tip.marketGoals > 0.0) {
                    Text(
                        "Várt gólszám: modell ${String.format(Locale.US, "%.1f", tip.modelGoals)}, " +
                            "piac ${String.format(Locale.US, "%.1f", tip.marketGoals)}",
                        color = colors.secondaryText,
                        fontSize = 10.sp
                    )
                }

                val stakePercent = tip.suggestedStakePercent(bankroll.kellyFraction.toDouble())
                if (bankroll.configured && stakePercent > 0.0 && tip.tier != ValueTier.SUSPICIOUS) {
                    Text(
                        "Javasolt tét: a keret kb. ${String.format(Locale.US, "%.1f", stakePercent)}%-a " +
                            "(törtrésszel számolt Kelly, a megbízhatósággal csökkentve)",
                        modifier = Modifier.padding(top = 2.dp),
                        color = colors.primaryText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp
                    )
                }
            }

            Text(
                "A + érték a várható hozam 1 egység tétre, a korrigált (a piac felé húzott) esélyekkel számolva.",
                modifier = Modifier.padding(top = 4.dp),
                color = colors.tertiaryText,
                fontSize = 9.sp
            )

            if (tip.tier != ValueTier.SUSPICIOUS) {
                Spacer(Modifier.height(8.dp))
                StakeHint(tip)
                Spacer(Modifier.height(6.dp))
                WatchRow(tip)
                Spacer(Modifier.height(6.dp))

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bounceClickable {
                            if (onSlip) {
                                slipStore.removeFromDraft(tip.matchId)
                            } else {
                                slipStore.addToDraft(
                                    SlipLeg(
                                        matchId = tip.matchId,
                                        homeTeam = tip.homeTeam,
                                        awayTeam = tip.awayTeam,
                                        leagueName = tip.leagueName,
                                        market = tip.market,
                                        outcome = tip.outcome,
                                        odd = tip.odd,
                                        modelProb = tip.modelProb,
                                        marketProb = tip.marketProb,
                                    allOdds = tip.marketOdds
                                    )
                                )
                            }
                            onSlipChanged()
                        },
                    shape = RoundedCornerShape(10.dp),
                    color = androidx.compose.animation.animateColorAsState(
                        if (onSlip) colors.statusChipBackground else Accent,
                        androidx.compose.animation.core.tween(220),
                        label = "slipBtn"
                    ).value
                ) {
                    Text(
                        if (onSlip) "✓ Szelvényen (koppints az eltávolításhoz)" else "+ Szelvényhez",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        color = if (onSlip) colors.secondaryText else Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/** Javasolt tét a keretből: törtrészes Kelly, a kockázatkezelő 5% / 20% határaival korlátozva. */
@Composable
private fun StakeHint(tip: ValueTip) {
    val colors = LocalAppColors.current
    val context = LocalContext.current

    val text = remember(tip.key, tip.blendedProb, tip.odd) {
        try {
            val bankrollStore = com.example.tippscores.data.local.BankrollStore(context)
            if (!bankrollStore.configured) {
                "💰 Állítsd be a keretet a Szelvény fülön, és itt javasolt tétet kapsz."
            } else {
                val slips = SlipStore(context).slips()
                val bankroll = com.example.tippscores.data.local.BankrollStore.current(
                    bankrollStore.effectiveInitial, slips
                )
                var stake = com.example.tippscores.data.local.BankrollStore.suggestedStake(
                    bankroll, tip.odd, tip.blendedProb, bankrollStore.kellyFraction
                )
                // A nyitott tétek együtt se lépjék át a kockázatkezelő határát
                val open = slips.filter { it.status == com.example.tippscores.data.local.SlipStatus.OPEN }
                    .sumOf { it.stake }
                val room = ((bankroll + open) * com.example.tippscores.domain.RiskGuard.MAX_EXPOSURE_SHARE - open)
                    .toInt() / 100 * 100
                val capped = stake > room
                if (capped) stake = room.coerceAtLeast(0)

                when {
                    stake <= 0 && capped ->
                        "💰 A nyitott tétek már elérték a kockázati határt: most nem javasolt új tét."
                    stake <= 0 ->
                        "💰 Nincs pozitív várható érték a korrigált esélyekkel: tét nem javasolt."
                    else ->
                        "💰 Javasolt tét: " + stake + " Ft (a keret " +
                            String.format(java.util.Locale.US, "%.1f", stake * 100.0 / bankroll) + "%-a, " +
                            (if (bankrollStore.kellyFraction < 1f) "tört-Kelly" else "teljes Kelly") +
                            (if (capped) ", a nyitott tétek miatt korlátozva" else "") + ")"
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    if (text.isNotEmpty()) {
        Text(text, color = colors.secondaryText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun pct(value: Double): String = "${(value * 100).roundToInt()}%"

private fun signedPct(value: Double): String =
    (if (value >= 0) "+" else "") + "${(value * 100).roundToInt()}%"

/** Gyors szűrő-előbeállítások egy vízszintesen görgethető sorban. */
@Composable
private fun PresetRow(
    filter: ValueFilter,
    views: List<com.example.tippscores.data.local.SavedFilterView>,
    onChange: (ValueFilter) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilterChip("Mind", !filter.isActive) { onChange(ValueFilter()) }
        ValueFilter.PRESETS.forEach { (label, preset) ->
            FilterChip(label, filter == preset) { onChange(preset) }
        }
        views.forEach { v ->
            FilterChip("📌 ${v.name}", filter == v.filter) { onChange(v.filter) }
        }
    }
}

/** Egy koppintásos szorzófigyelés: értesítés, ha a szorzó a tippnél jobb lesz vagy elszáll az érték. */
@Composable
private fun WatchRow(tip: ValueTip) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val store = remember { OddsAlertStore(context) }
    var version by remember(tip.matchId, tip.outcome) { mutableIntStateOf(0) }

    val upTarget = kotlin.math.round(tip.odd * 1.08 * 100.0) / 100.0
    val fairFloor = if (tip.blendedProb > 0.0) {
        kotlin.math.round(1.02 / tip.blendedProb * 100.0) / 100.0
    } else {
        0.0
    }

    val existing = remember(version, tip.matchId, tip.outcome) { store.forMatch(tip.matchId) }
    val upSet = existing.any { it.outcomeLabel == tip.outcome && it.above }
    val downSet = existing.any { it.outcomeLabel == tip.outcome && !it.above }

    fun create(above: Boolean, threshold: Double) {
        store.add(
            OddsAlert(
                id = "tip-${tip.matchId}-${tip.outcome}-${if (above) "up" else "down"}",
                matchId = tip.matchId,
                leagueId = tip.leagueId,
                homeTeam = tip.homeTeam,
                awayTeam = tip.awayTeam,
                outcomeLabel = tip.outcome,
                above = above,
                threshold = threshold,
                createdAt = System.currentTimeMillis()
            )
        )
        OddsAlertChecker.ensureScheduled(context)
        version++
    }

    fun clear(above: Boolean) {
        existing.filter { it.outcomeLabel == tip.outcome && it.above == above }
            .forEach { store.remove(it.id) }
        version++
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
            if (upSet) "🔔 Figyelem ≥ ${String.format(Locale.US, "%.2f", upTarget)} ✓"
            else "🔔 Ha ≥ ${String.format(Locale.US, "%.2f", upTarget)}",
            upSet
        ) { if (upSet) clear(true) else create(true, upTarget) }

        if (fairFloor > 1.0 && fairFloor < tip.odd) {
            FilterChip(
                if (downSet) "🔔 Figyelem ≤ ${String.format(Locale.US, "%.2f", fairFloor)} ✓"
                else "🔔 Ha ≤ ${String.format(Locale.US, "%.2f", fairFloor)}",
                downSet
            ) { if (downSet) clear(false) else create(false, fairFloor) }
        }
    }
    if (upSet || downSet) {
        Text(
            "Értesítünk, ha a legjobb szorzó eléri a határt (a háttérben, ~15 percenként ellenőrizve).",
            modifier = Modifier.padding(top = 3.dp),
            color = colors.tertiaryText,
            fontSize = 9.sp
        )
    }
}

/** Automatikus szelvényjavaslatok a látható tippekből. */
@Composable
private fun SuggestionsCard(
    tips: List<ValueTip>,
    slipVersion: Int,
    slipStore: SlipStore,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val bankroll = remember { BankrollStore(context) }
    val suggestions = remember(tips) { SlipSuggester.suggest(tips) }
    var expanded by remember { mutableStateOf(false) }
    if (suggestions.isEmpty()) return

    val currentBank = remember(slipVersion) {
        if (bankroll.configured) BankrollStore.current(bankroll.effectiveInitial, slipStore.slips()) else 0.0
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🧾 Szelvényjavaslatok (${suggestions.size})",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(if (expanded) "▲" else "▼", color = colors.tertiaryText, fontSize = 11.sp)
            }
            Text(
                "Meccsenként egy tipp, hogy a lábak ne függjenek egymástól. A kötés esélye a tippek " +
                    "esélyeinek szorzata – minél több láb, annál ritkábban jön be.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )

            if (expanded) {
                suggestions.forEach { slip ->
                    Spacer(Modifier.height(10.dp))
                    SuggestionItem(slip, currentBank, bankroll, slipStore, onSlipChanged)
                }
            }
        }
    }
}

@Composable
private fun SuggestionItem(
    slip: SuggestedSlip,
    bank: Double,
    bankroll: BankrollStore,
    slipStore: SlipStore,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    val stake = if (bank > 0.0) {
        BankrollStore.suggestedStake(bank, slip.combinedOdd, slip.chance, bankroll.kellyFraction)
    } else {
        0
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.chipBackground
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(slip.name, color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(slip.description, color = colors.tertiaryText, fontSize = 10.sp)
            Spacer(Modifier.height(4.dp))
            slip.legs.forEach { tip ->
                val pick = when {
                    tip.market.contains("1X2") -> when (tip.outcome) {
                        "Hazai" -> "${TeamNames.display(tip.homeTeam)} nyer"
                        "Vendég" -> "${TeamNames.display(tip.awayTeam)} nyer"
                        else -> "Döntetlen"
                    }
                    tip.market.contains("Gólok") -> tip.outcome
                    else -> "Mindkét csapat szerez gólt: ${tip.outcome}"
                }
                Text(
                    "• ${TeamNames.display(tip.homeTeam)} – ${TeamNames.display(tip.awayTeam)}: $pick @ ${String.format(Locale.US, "%.2f", tip.odd)}",
                    color = colors.secondaryText,
                    fontSize = 10.sp
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Összszorzó ${String.format(Locale.US, "%.2f", slip.combinedOdd)}  •  esély ${pct(slip.chance)}" +
                    "  •  érték ${signedPct(slip.edge)}  •  megbízhatóság ${slip.confidence}",
                color = colors.primaryText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp
            )
            if (stake > 0) {
                Text(
                    "Javasolt tét: $stake Ft (törtrésszel számolt Kelly)",
                    color = colors.secondaryText,
                    fontSize = 10.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        slipStore.clearDraft()
                        slip.legs.forEach { tip ->
                            slipStore.addToDraft(
                                SlipLeg(
                                    matchId = tip.matchId,
                                    homeTeam = tip.homeTeam,
                                    awayTeam = tip.awayTeam,
                                    leagueName = tip.leagueName,
                                    market = tip.market,
                                    outcome = tip.outcome,
                                    odd = tip.odd,
                                    modelProb = tip.modelProb,
                                    marketProb = tip.marketProb,
                                    allOdds = tip.marketOdds
                                )
                            )
                        }
                        onSlipChanged()
                    },
                shape = RoundedCornerShape(10.dp),
                color = Accent
            ) {
                Text(
                    "Szelvényre teszem (a mostani vázlatot felülírja)",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
