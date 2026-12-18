package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AdvisorLogStore
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.TeamFormStore
import com.example.tippscores.data.repository.SidelinedRepository
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.AdvisorResult
import com.example.tippscores.data.repository.AdvisorService
import com.example.tippscores.data.repository.TeamStatsService
import com.example.tippscores.domain.AdvisorCombo
import com.example.tippscores.domain.AdvisorGroup
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.AdvisorStats
import com.example.tippscores.domain.BoardPerformance
import com.example.tippscores.domain.BoardTrack
import com.example.tippscores.domain.DailyBoard
import com.example.tippscores.domain.DailyBoardBuilder
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.repository.ListOddsService
import com.example.tippscores.domain.Conviction
import com.example.tippscores.domain.LeagueTier
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.LoggedAdvisorPick
import com.example.tippscores.domain.MatchAdvice
import com.example.tippscores.domain.QualityTier
import com.example.tippscores.domain.TipAdvisor
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val AdvGood = Color(0xFF16A34A)
private val AdvWarn = Color(0xFFD97706)
private val AdvBad = Color(0xFFDC2626)

private val AdvInfo = Color(0xFF2563EB)

private val MIN_PROBS = listOf(0.55, 0.60, 0.65, 0.70)
private val SORTS = listOf("Ajánlott", "Idő", "Esély")

private fun advPct(p: Double): String = String.format(Locale.US, "%.0f%%", p * 100)

private fun advOdds(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')

private fun advDecimal(v: Double): String = String.format(Locale.US, "%.1f", v).replace('.', ',')

private fun advConvictionColor(c: Conviction): Color = when (c) {
    Conviction.STRONG -> AdvGood
    Conviction.SOLID -> AdvInfo
    Conviction.LEAN -> AdvWarn
}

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

    // Csak a még nem kezdődött meccsek azonosítói: az élő frissítés ne indítsa újra a számítást
    val cacheKey = remember(matches) {
        matches.filter { !it.leagueId.isNullOrBlank() && ListFilter.isUpcoming(it) }
            .map { it.id }.sorted().joinToString(",")
    }
    val byId = remember(matches) { matches.associateBy { it.id } }
    // Az eredmény nem kulcsolt: kulcsváltáskor a régi lista látszik, amíg az új elkészül
    var result by remember { mutableStateOf(AdvisorService.lastResult) }
    var loading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }

    var scopeTop5 by rememberSaveable { mutableStateOf(false) }
    var showMinor by rememberSaveable { mutableStateOf(false) }
    var sortIndex by rememberSaveable { mutableStateOf(0) }
    var groupIndex by rememberSaveable { mutableStateOf(0) }
    var probIndex by rememberSaveable { mutableStateOf(1) }
    var goodOnly by rememberSaveable { mutableStateOf(false) }
    var favOnly by rememberSaveable { mutableStateOf(false) }
    var comboDialog by remember { mutableStateOf<AdvisorCombo?>(null) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var moreOpen by remember { mutableStateOf(setOf<String>()) }
    var slipTarget by remember { mutableStateOf<AdvisorPick?>(null) }
    var proTarget by remember { mutableStateOf<AdvisorPick?>(null) }
    // Automatikus szorzó: a mért (naplózott) legutóbbi szorzót használja; ha nincs, marad a kézi bekérés.
    val requestSlip: (AdvisorPick) -> Unit = { pick ->
        val auto = advAutoOdd(context, pick)
        if (auto != null) {
            advAddLeg(context, pick, auto)
            onSlipChanged()
            android.widget.Toast.makeText(
                context,
                "Szelvényvázlatra került @ " + String.format(Locale.US, "%.2f", auto) + " (automatikus szorzó)",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        } else {
            slipTarget = pick
        }
    }
    val requestCombo: (List<AdvisorPick>) -> Unit = { legs ->
        val autos = legs.map { advAutoOdd(context, it) }
        if (autos.isNotEmpty() && autos.all { it != null }) {
            legs.forEachIndexed { i, pick -> advAddLeg(context, pick, autos[i]!!) }
            onSlipChanged()
            android.widget.Toast.makeText(context, "A hármas a szelvényvázlatra került (automatikus szorzókkal)", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            comboDialog = AdvisorCombo(legs)
        }
    }
    var statsMessage by remember { mutableStateOf<String?>(null) }
    var statsRunning by remember { mutableStateOf(false) }

    // Bajnokságok sorrendje a szöglet-/lapadat letöltéséhez: top 5, rangosak, a többi; azon belül a meccsek száma szerint
    val orderedLeagueIds = remember(matches) {
        matches.filter { !it.leagueId.isNullOrBlank() && ListFilter.isUpcoming(it) }
            .groupBy { it.leagueId!! }
            .entries
            .sortedWith(
                compareBy<Map.Entry<String, List<Match>>> { e -> e.value.minOf { LeagueTier.of(it).ordinal } }
                    .thenByDescending { it.value.size }
            )
            .map { it.key }
    }

    LaunchedEffect(cacheKey, reload) {
        if (matches.isEmpty()) return@LaunchedEffect
        loading = true
        val logStore = AdvisorLogStore(context)
        try {
            val r = AdvisorService.run(context, matches, force = reload > 0) { done, total ->
                progress = "$done / $total bajnokság"
            }
            result = r
            withContext(Dispatchers.IO) {
                logStore.logNew(r.picks)
                logStore.logBoardFrom(r.picks, marketOdd = { p -> marketOddFor(p) })
                logStore.settle(matches)
            }
            tick++

            // A szöglet- és lapadatokat a megjelenítés után töltjük, így a lista nem várakozik rájuk.
            // Több körben, hogy a statisztika nélküli bajnokságok után a következők is sorra kerüljenek.
            var anyUpdated = false
            var pass = 0
            while (pass < 3) {
                pass++
                if (TeamStatsService.refreshIfDue(context, orderedLeagueIds, maxCalls = 10) > 0) anyUpdated = true
            }
            if (anyUpdated) {
                val r2 = AdvisorService.run(context, matches, force = true)
                result = r2
                withContext(Dispatchers.IO) {
                    logStore.logNew(r2.picks)
                    logStore.logBoardFrom(r2.picks, marketOdd = { p -> marketOddFor(p) })
                    logStore.settle(matches)
                }
                tick++
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            loading = false
        }
    }

    // A kiemelt (⭐) bajnokságok: ugyanaz a szabály, mint a meccslistán
    val favIds = remember(matches) {
        val prefs = ApiPreferences(context)
        val add = prefs.featuredLeagueAdditions
        val rem = prefs.featuredLeagueRemovals
        matches.filter {
            val k = it.leagueCountry + "|" + it.leagueName
            (it.presetOrder >= 0 && k !in rem) || k in add
        }.map { it.id }.toSet()
    }

    // A csapatforma-tár első beolvasása háttérszálon
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            try {
                TeamFormStore.formOf(context, "")
            } catch (_: Exception) {
            }
        }
    }

    // Piaconkénti rangsor-szorzó a saját mérésből (ahol a modell túl magabiztos volt)
    val factors by produceState(initialValue = emptyMap<String, Double>(), tick) {
        value = withContext(Dispatchers.IO) {
            try {
                AdvisorStats.groupFactors(AdvisorLogStore(context).all())
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }

    // Hiányzók: egyetlen kérés adja az összes közelgő meccsét (fél óráig gyorsítótárban)
    val sidelinedRepo = remember { SidelinedRepository { ApiPreferences(context).statpalApiKey } }
    val sidelined by produceState(initialValue = emptyMap<String, String>(), result) {
        val r = result
        if (r == null) {
            value = emptyMap()
        } else {
            value = withContext(Dispatchers.IO) {
                val out = HashMap<String, String>()
                try {
                    val ids = r.picks.map { it.matchId }.distinct().take(40).toSet()
                    com.example.tippscores.data.local.ApiCallBreakdown.tag("Tippajánló: hiányzók") {
                        matches.filter { it.id in ids }.forEach { m ->
                            val s = sidelinedRepo.lookup(m) ?: return@forEach
                            val h = s.home.describe(3)
                            val a = s.away.describe(3)
                            if (h.isNotEmpty() || a.isNotEmpty()) {
                                out[m.id] = listOfNotNull(
                                    h.takeIf { it.isNotEmpty() }?.let { "Hazai: $it" },
                                    a.takeIf { it.isNotEmpty() }?.let { "Vendég: $it" }
                                ).joinToString(" • ")
                            }
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                out
            }
        }
    }

    val groupFilter: AdvisorGroup? = if (groupIndex == 0) null else AdvisorGroup.values()[groupIndex - 1]

    val scoped = remember(result, scopeTop5, showMinor, favOnly, favIds) {
        result?.picks.orEmpty().filter {
            (!scopeTop5 || it.top5) && (!favOnly || it.matchId in favIds) && (showMinor || it.leagueTier != LeagueTier.MINOR)
        }
    }
    val hiddenMinor = remember(result, scopeTop5, showMinor) {
        if (showMinor) 0 else result?.picks.orEmpty().filter { it.leagueTier == LeagueTier.MINOR }.map { it.matchId }.toSet().size
    }
    val filtered = remember(scoped, groupIndex, probIndex, goodOnly) {
        scoped.filter { p ->
            (groupFilter == null || p.group == groupFilter) &&
                p.prob >= MIN_PROBS[probIndex] &&
                (!goodOnly || p.quality >= 55)
        }
    }
    // Napi ajánlat: Monte Carlo szimulációval, háttérszálon (a lista görgetését nem terheli)
    val oddsVersion = ListOddsService.version
    val board by produceState<DailyBoard?>(null, scoped, factors, oddsVersion) {
        value = withContext(Dispatchers.Default) {
            try {
                val history = com.example.tippscores.data.local.OddsHistoryStore.all(context)
                DailyBoardBuilder.build(
                    scoped, factors, { p -> marketOddFor(p) },
                    trend = { p ->
                        com.example.tippscores.domain.ProSignals.oddsTrend(history[p.matchId].orEmpty(), p.slipMarket, p.slipOutcome)
                    }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }
    val boardTrack by produceState<BoardTrack?>(null, tick) {
        value = withContext(Dispatchers.IO) {
            try {
                BoardPerformance.of(AdvisorLogStore(context).all())
            } catch (_: Exception) {
                null
            }
        }
    }
    val bankroll by produceState(0.0, slipVersion) {
        value = withContext(Dispatchers.IO) {
            try {
                val store = BankrollStore(context)
                if (store.configured) BankrollStore.current(store.effectiveInitial, SlipStore(context).slips()) else 0.0
            } catch (_: Exception) {
                0.0
            }
        }
    }
    val advices = remember(filtered, sortIndex, factors) {
        val list = TipAdvisor.advice(filtered)
        fun weighted(a: MatchAdvice): Double = a.headline.rank * (factors[a.headline.group.key] ?: 1.0)
        when (sortIndex) {
            1 -> list.sortedWith(compareBy<MatchAdvice> { it.headline.status }.thenByDescending { weighted(it) })
            2 -> list.sortedByDescending { it.headline.prob }
            else -> list.sortedByDescending { weighted(it) }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.ADV_HEADER)) item {
            AdvCard(colors) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("🎯 Esélyes tippek", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text(
                            "Szorzótól független, kalibrált esélyek. Statisztikai becslés, nem biztos kimenet.",
                            color = colors.tertiaryText,
                            fontSize = 10.sp
                        )
                    }
                    Surface(
                        modifier = Modifier.clickable { if (!loading) reload++ },
                        shape = RoundedCornerShape(50),
                        color = colors.chipBackground
                    ) {
                        Text(
                            if (loading) "…" else "🔄",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            color = colors.primaryText,
                            fontSize = 13.sp
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val r = result
                when {
                    matches.isEmpty() -> Text("Nincs meccs a kiválasztott napon.", color = colors.secondaryText, fontSize = 11.sp)
                    loading && r == null -> Text("Tippek készítése… $progress", color = colors.secondaryText, fontSize = 11.sp)
                    r == null -> Text("Nem sikerült a tippek elkészítése.", color = AdvBad, fontSize = 11.sp)
                    else -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AdvStat("${r.upcoming}", "meccs előtt", colors, Modifier.weight(1f))
                            AdvStat("${r.modelled}", "modellezve", colors, Modifier.weight(1f))
                            AdvStat("${advices.size}", "ajánlat", colors, Modifier.weight(1f))
                        }
                        if (loading) {
                            Text("Szöglet- és lapadatok frissítése…", color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
        }

        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.ADV_FILTERS)) item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AdvChip("Minden liga", !scopeTop5, colors) { scopeTop5 = false }
                    AdvChip("⭐ Top 5 liga", scopeTop5, colors) { scopeTop5 = true }
                    AdvChip("★ Kedvenceim", favOnly, colors) { favOnly = !favOnly }
                    AdvChip("Jó adat", goodOnly, colors) { goodOnly = !goodOnly }
                    AdvChip("Alsóbb ligák is", showMinor, colors) { showMinor = !showMinor }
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
                    Text("  Sorrend:", color = colors.tertiaryText, fontSize = 11.sp)
                    SORTS.forEachIndexed { i, name ->
                        AdvChip(name, sortIndex == i, colors) { sortIndex = i }
                    }
                }
            }
        }

        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.ADV_BOARD)) item {
            DailyBoardCard(
                board = if (result == null) null else board,
                bankroll = bankroll,
                track = boardTrack,
                sidelined = sidelined,
                colors = colors,
                onOpen = { proTarget = it },
                onCombo = { legs -> requestCombo(legs) }
            )
        }

        if (!loading && result != null && advices.isEmpty()) {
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

        items(advices, key = { it.matchId }) { advice ->
            val head = advice.headline
            val accent = advConvictionColor(head.conviction)
            val moreKey = head.matchId
            Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind { drawRect(accent, size = Size(4.dp.toPx(), size.height)) }
                ) {
                    Column(modifier = Modifier.padding(start = 18.dp, top = 14.dp, end = 14.dp, bottom = 14.dp)) {
                        val odd = remember(head.fullKey, tick) { advAutoOdd(context, head) }
                        val onDraft = remember(head.fullKey, slipVersion) {
                            head.slipMarket != null && SlipStore(context).isInDraft(head.matchId, head.slipMarket, head.slipOutcome.orEmpty())
                        }
                        val showHead = head.fullKey in expanded
                        TipFace(
                            match = byId[head.matchId], title = TeamNames.fix(head.label),
                            sub = "${TeamNames.display(head.home)}–${TeamNames.display(head.away)}, ${head.status}, ${head.leagueLabel}",
                            price = odd, onSlip = onDraft, onPrice = if (head.slipMarket != null) ({ requestSlip(head) }) else null, chance = head.prob,
                            why = com.example.tippscores.domain.TipWhy.line(head.reasons),
                            tag = "${head.conviction.label}, ${head.tier.label.lowercase()}, ${advOdds(head.fairOdds)} fölött éri meg",
                            tagColor = accent
                        )
                        TipMore(showHead) { expanded = if (showHead) expanded - head.fullKey else expanded + head.fullKey }
                        if (showHead) {
                            if (advice.expHome > 0.0 && advice.expAway > 0.0) {
                                Text("Várható gólok: ${advDecimal(advice.expHome)} – ${advDecimal(advice.expAway)}", color = colors.secondaryText, fontSize = 13.sp)
                            }
                            AdvForm(head.home, head.away, colors)
                            sidelined[head.matchId]?.let {
                                Text("🩹 $it", color = AdvWarn, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                            PickDetail(head, colors, { proTarget = head }) { requestSlip(head) }
                        }
                        if ((factors[head.group.key] ?: 1.0) < 0.97) {
                            Text(
                                "⚠ Ebben a piacban (${head.group.label}) a modell a saját mérésed szerint eddig a vártnál ritkábban talált.",
                                color = AdvWarn, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        if (advice.others.isNotEmpty()) {
                            val open = moreKey in moreOpen
                            Spacer(Modifier.height(10.dp))
                            Text(
                                if (open) "Kevesebb ▲" else "További tippek (${advice.others.size}) ▼",
                                modifier = Modifier.clickable { moreOpen = if (open) moreOpen - moreKey else moreOpen + moreKey },
                                color = ThemeSettings.accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                            if (open) {
                                advice.others.forEach { p ->
                                    Spacer(Modifier.height(8.dp))
                                    PickRow(p, false, p.fullKey in expanded, colors) {
                                        expanded = if (p.fullKey in expanded) expanded - p.fullKey else expanded + p.fullKey
                                    }
                                    if (p.fullKey in expanded) PickDetail(p, colors, { proTarget = p }) { requestSlip(p) }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (hiddenMinor > 0 && !loading) {
            item {
                Text(
                    "$hiddenMinor alsóbb ligás vagy utánpótlás-meccs rejtve (kevésbé megbízható adat). Az „Alsóbb ligák is” szűrővel előhozhatod.",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
            }
        }

        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.ADV_MEASURE)) item { AdvisorMeasureCard(tick, colors) }
        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.ADV_COUNT)) item {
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
                                TeamStatsService.refreshIfDue(context, orderedLeagueIds, maxCalls = 14, force = true)
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                -1
                            }
                            statsMessage = (if (n > 0) "$n bajnokságnál új adat érkezett. " else "Most nem érkezett új adat. ") +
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

    comboDialog?.let { c ->
        var odds by remember(c) { mutableStateOf(c.legs.map { pk -> advAutoOdd(context, pk)?.let { String.format(Locale.US, "%.2f", it) } ?: "" }) }
        val parsed = odds.map { it.replace(',', '.').toDoubleOrNull() }
        val ready = parsed.all { it != null && it > 1.0 }
        AlertDialog(
            onDismissRequest = { comboDialog = null },
            title = { Text("Hármas a szelvényre", fontSize = 15.sp) },
            text = {
                Column {
                    Text("Add meg az irodánál látott szorzókat mindhárom tipphez.", fontSize = 12.sp)
                    c.legs.forEachIndexed { i, p ->
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = odds[i],
                            onValueChange = { v -> odds = odds.toMutableList().also { it[i] = v } },
                            label = { Text(TeamNames.fix(p.label) + " – " + TeamNames.display(p.home), maxLines = 1, fontSize = 11.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                    }
                    if (ready) {
                        val total = parsed.fold(1.0) { acc, v -> acc * (v ?: 1.0) }
                        val edge = c.prob * total - 1.0
                        Text(
                            "Együttes szorzó: " + String.format(Locale.US, "%.2f", total) + " • a modell szerinti várható hozam: " +
                                (if (edge >= 0) "+" else "") + String.format(Locale.US, "%.0f", edge * 100) + "%",
                            color = if (edge >= 0) AdvGood else AdvBad,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val store = SlipStore(context)
                        c.legs.forEachIndexed { i, p ->
                            val odd = parsed[i] ?: return@forEachIndexed
                            store.addToDraft(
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
                        }
                        onSlipChanged()
                        android.widget.Toast.makeText(context, "A hármas a szelvényvázlatra került", android.widget.Toast.LENGTH_SHORT).show()
                        comboDialog = null
                    },
                    enabled = ready
                ) { Text("Szelvényre") }
            },
            dismissButton = { TextButton(onClick = { comboDialog = null }) { Text("Mégse") } }
        )
    }

    proTarget?.let { p ->
        ProPickDialog(
            pick = p,
            sidelined = sidelined[p.matchId],
            bankroll = bankroll,
            colors = colors,
            onDismiss = { proTarget = null },
            onSlip = {
                proTarget = null
                requestSlip(p)
            }
        )
    }

    slipTarget?.let { p ->
        var oddText by remember(p.fullKey) { mutableStateOf(advAutoOdd(context, p)?.let { String.format(Locale.US, "%.2f", it) } ?: "") }
        val odd = oddText.replace(',', '.').toDoubleOrNull()
        AlertDialog(
            onDismissRequest = { slipTarget = null },
            title = { Text("Szelvényre: ${TeamNames.fix(p.label)}", fontSize = 15.sp) },
            text = {
                Column {
                    Text(
                        "${TeamNames.display(p.home)} – ${TeamNames.display(p.away)}\nA modell esélye: ${advPct(p.prob)}. Add meg az irodánál látott szorzót.",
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

/** A két csapat utolsó meccseinek formája (a tabellalekérdezésekből gyűjtve, API-hívás nélkül). */
@Composable
private fun AdvForm(home: String, away: String, colors: AppColorScheme) {
    val context = LocalContext.current
    val hf = TeamFormStore.formOf(context, home)
    val af = TeamFormStore.formOf(context, away)
    if (hf.isEmpty() && af.isEmpty()) return
    Row(modifier = Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Forma ", color = colors.tertiaryText, fontSize = 10.sp)
        FormDotsRow(hf)
        Text("  –  ", color = colors.tertiaryText, fontSize = 10.sp)
        FormDotsRow(af)
    }
}

@Composable
private fun FormDotsRow(form: String) {
    if (form.isEmpty()) {
        Text("?", color = Color(0xFF94A3B8), fontSize = 10.sp)
        return
    }
    form.forEach { letter ->
        val color = when (letter) {
            'W' -> AdvGood
            'L' -> AdvBad
            else -> Color(0xFF94A3B8)
        }
        Box(modifier = Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(color))
        Spacer(Modifier.width(2.dp))
    }
}

@Composable
private fun AdvStat(value: String, label: String, colors: AppColorScheme, modifier: Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(12.dp), color = colors.chipBackground) {
        Column(modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp)) {
            Text(value, color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            Text(label, color = colors.tertiaryText, fontSize = 10.sp)
        }
    }
}

@Composable
private fun AdvPill(text: String, bg: Color, fg: Color) {
    Surface(shape = RoundedCornerShape(50), color = bg) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            color = fg,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun AdvBar(frac: Double, color: Color, colors: AppColorScheme, key: String = "") {
    val reveal = rememberRevealOnce(if (key.isEmpty()) "adv-anon" else key, 550)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(colors.chipBackground)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(frac.coerceIn(0.02, 1.0).toFloat())
                .fillMaxHeight()
                .revealFromStart(reveal)
                .clip(RoundedCornerShape(50))
                .background(color)
        )
    }
}

/** Egy tipp sora: név, esély, valószínűségi sáv, súly és reális szorzó. [big]: a meccs fő tippje. */
@Composable
private fun PickRow(p: AdvisorPick, big: Boolean, open: Boolean, colors: AppColorScheme, onClick: () -> Unit) {
    val tone = advConvictionColor(p.conviction)
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    TeamNames.fix(p.label),
                    color = colors.primaryText,
                    fontWeight = if (big) FontWeight.ExtraBold else FontWeight.SemiBold,
                    fontSize = if (big) 14.sp else 12.sp
                )
                Text(p.group.label, color = colors.tertiaryText, fontSize = 10.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(advPct(p.prob), color = tone, fontWeight = FontWeight.ExtraBold, fontSize = if (big) 22.sp else 15.sp)
                if (big) Text("reális szorzó ≥ " + advOdds(p.fairOdds), color = colors.tertiaryText, fontSize = 9.sp)
            }
            Text(if (open) "  ▲" else "  ▼", color = colors.tertiaryText, fontSize = 10.sp)
        }
        Spacer(Modifier.height(5.dp))
        AdvBar(p.prob, tone, colors, "ab-${p.label}-${p.group}-${(p.prob * 1000).toInt()}")
        Row(modifier = Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            AdvPill(p.conviction.stars + " " + p.conviction.label, tone.copy(alpha = 0.15f), tone)
            AdvPill(p.tier.label, advTierColor(p.tier, colors).copy(alpha = 0.15f), advTierColor(p.tier, colors))
            if (!big) Text("≥ " + advOdds(p.fairOdds), color = colors.tertiaryText, fontSize = 9.sp)
        }
    }
}

@Composable
private fun PickDetail(p: AdvisorPick, colors: AppColorScheme, onPro: () -> Unit, onSlip: () -> Unit) {
    Column(modifier = Modifier.padding(start = 4.dp, top = 6.dp)) {
        p.detail?.let { Text(it, color = colors.secondaryText, fontSize = 13.sp) }
        p.reasons.forEach { Text("• $it", color = colors.secondaryText, fontSize = 13.sp) }
        Text("Adatminőség: ${p.quality}/100 • bizalom: ${p.confidence}/100", color = colors.tertiaryText, fontSize = 13.sp)
        Text(
            "A reális szorzó " + advOdds(p.fairOdds) + ": ha az irodánál ennél magasabbat látsz, a modell szerint megéri.",
            color = colors.tertiaryText, fontSize = 13.sp
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                modifier = Modifier.bounceClickable(onClick = onPro),
                shape = RoundedCornerShape(50),
                color = colors.chipBackground
            ) {
                Text(
                    "🔬 Profi kártya",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        if (p.slipMarket != null) {
            Surface(
                modifier = Modifier.bounceClickable(onClick = onSlip),
                shape = RoundedCornerShape(50),
                color = ThemeSettings.accent
            ) {
                Text(
                    "➕ Szelvényre",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
        }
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
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))) {
        Column(modifier = Modifier.animateContentSize().padding(14.dp)) { content() }
    }
}

@Composable
private fun AdvChip(text: String, selected: Boolean, colors: AppColorScheme, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.bounceClickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = androidx.compose.animation.animateColorAsState(
            if (selected) ThemeSettings.accent else colors.cardBackground,
            androidx.compose.animation.core.tween(200),
            label = "advChip"
        ).value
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
    val log by produceState(initialValue = emptyList<LoggedAdvisorPick>(), tick) {
        value = withContext(Dispatchers.IO) {
            try {
                AdvisorLogStore(context).all()
            } catch (_: Exception) {
                emptyList()
            }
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
                "Az adatot az app napokra bontva, visszafelé tölti le (a top 5 előre), ezért néhány megnyitás alatt épül fel.",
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
        if (summary.isEmpty() || message != null) {
            TeamStatsService.recentInfo.forEach {
                Text("• $it", modifier = Modifier.padding(top = 2.dp), color = colors.tertiaryText, fontSize = 9.sp)
            }
        }
    }
}


/** A tipp piacának legutóbb mért szorzója a szorzónaplóból (null, ha a meccs ezen a piacon még nem volt mérve). */
internal fun advAutoOdd(context: android.content.Context, p: AdvisorPick): Double? {
    val market = p.slipMarket ?: return null
    val outcome = p.slipOutcome ?: return null
    val key = com.example.tippscores.data.local.OddsHistoryStore.key(market, outcome)
    return try {
        com.example.tippscores.data.local.OddsHistoryStore.points(context, p.matchId)
            .asReversed().firstNotNullOfOrNull { it.odds[key] }
            ?.takeIf { it > 1.0 }
    } catch (_: Exception) {
        null
    }
}

internal fun advAddLeg(context: android.content.Context, p: AdvisorPick, odd: Double) {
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
}
