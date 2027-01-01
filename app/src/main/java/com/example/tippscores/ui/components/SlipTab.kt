package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.repository.ValueScanService
import com.example.tippscores.domain.SlipAssistant
import com.example.tippscores.domain.toSlipLeg
import com.example.tippscores.domain.RiskGuard
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.SlipTemplateStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.util.CardRow
import com.example.tippscores.data.util.ShareCard
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.SlipAnalyzer
import com.example.tippscores.domain.SlipChecker
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.domain.SystemBets
import com.example.tippscores.domain.SlipLive
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val Accent: Color get() = ThemeSettings.accent
private val Good = Color(0xFF16A34A)
private val Bad = Color(0xFFDC2626)
private val Pending = Color(0xFF6B7280)

/**
 * Szelvény-építő: a kiválasztott tippekből kombinált szelvény (kombinált szorzó, esély,
 * várható hozam). A leadott szelvények a meccsek végén automatikusan kiértékelődnek.
 */
@Composable
fun SlipTab(
    matches: List<Match>,
    slipVersion: Int,
    onSlipChanged: () -> Unit,
    /** A megjelenített nap a mai naphoz képest (0 = ma). */
    dayOffset: Int = 0,
    /** A főlista automatikus frissítésének állapota (frissítő sáv + húzós frissítés); null = nincs. */
    listRefresh: ListRefreshInfo? = null,
    /** Igaz: a Fibonacci fül (csak a sorozatok és a Fibonacci-szelvények); hamis: a Szelvény fül (a Fibonacci nélkül). */
    fibMode: Boolean = false
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val refreshScope = androidx.compose.runtime.rememberCoroutineScope()
    val store = remember { SlipStore(context) }
    val bankrollStore = remember { BankrollStore(context) }
    var bankrollVersion by remember { mutableStateOf(0) }

    var localVersion by remember { mutableStateOf(0) }
    // rememberSaveable: fülváltáskor megmarad a tét, a megerősítő ablak és a kiválasztott rendszer
    var stakeText by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(com.example.tippscores.data.local.QuickStake.last(context).toString())
    }
    var confirmPlace by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var selectedSystem by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    // A tervezőben összerakott (egyéni, bankáros vagy kombinált) rendszer
    var customPlan by remember { mutableStateOf<SystemBets.Plan?>(null) }
    var showPlanner by remember { mutableStateOf(false) }
    var showVariants by remember { mutableStateOf(false) }
    var showPatterns by remember { mutableStateOf(0) } // 0 zárva, 1 mintatár, 2 mentés mintának
    var historyFilter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    var expandedRaw by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    // Alapból minden szelvény zárt (csak a színes fej látszik); a fejlécre koppintva nyílik
    var foldedRaw by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var openSlipsOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var historyOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var toolsOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var historySearch by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var historyGroupMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    var openGroupsRaw by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    // Az Élő / Hamarosan csoportok összecsukása (alapból mind nyitva)
    var collapsedGroupsRaw by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var tagFilter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var deletedSlip by remember { mutableStateOf<Slip?>(null) }
    var celebrateSlip by remember { mutableStateOf<Slip?>(null) }
    var editingSlip by remember { mutableStateOf<Slip?>(null) }
    var cashOutTarget by remember { mutableStateOf<Slip?>(null) }
    var simSlip by remember { mutableStateOf<Slip?>(null) }
    var simDraft by remember { mutableStateOf(false) }
    var voidTarget by remember { mutableStateOf<Pair<Slip, SlipLeg>?>(null) }
    var resultTarget by remember { mutableStateOf<Pair<Slip, SlipLeg>?>(null) }
    var placeBookmaker by remember { mutableStateOf(com.example.tippscores.data.local.BookmakerStore.last(context)) }

    // Fibonacci-sorozatok
    val fibStore = remember { com.example.tippscores.data.local.FibStore(context) }
    var fibVersion by remember { mutableStateOf(0) }
    var fibUse by remember { mutableStateOf(true) }

    // Meccsjegyzetek (meccs-azonosító alapján)
    val noteStore = remember { com.example.tippscores.data.local.MatchNoteStore(context) }
    var noteVersion by remember { mutableStateOf(0) }
    val notes = remember(noteVersion) { noteStore.all() }
    var noteTarget by remember { mutableStateOf<SlipLeg?>(null) }
    var infoTarget by remember { mutableStateOf<SlipLeg?>(null) }

    // Az Áttekintőn előválasztott tét (egyszer) átvétele
    LaunchedEffect(Unit) {
        com.example.tippscores.data.local.QuickStake.takePending(context)?.let { stakeText = it.toString() }
    }

    // A korábbi napokról nyitva maradt, és a megerősítésre váró tippek lezárása, amíg a fül látszik
    val dayMatchesNow by androidx.compose.runtime.rememberUpdatedState(matches)
    LaunchedEffect(Unit) {
        while (true) {
            if (com.example.tippscores.data.repository.SlipCloser.run(context)) localVersion++
            kotlinx.coroutines.delay(60_000L)
            if (com.example.tippscores.data.repository.SlipFacts.collect(context, store, dayMatchesNow) && store.settleFrom(dayMatchesNow)) localVersion++
        }
    }

    // Megnyitáskor a már lezárult meccsek kiértékelése
    LaunchedEffect(matches) {
        com.example.tippscores.data.repository.SlipCloser.remember(context)
        if (store.settleFrom(matches)) localVersion++
        // Ami a végeredményből nem dönthető el (szabálytalanság, gólok sorrendje, félidők), ahhoz letölti a meccs adatait
        if (com.example.tippscores.data.repository.SlipFacts.collect(context, store, matches) && store.settleFrom(matches)) localVersion++
    }

    // Szögletre / lapra szóló nyitott tippek: az élő meccsek számait percenként frissíti (amíg a fül látszik)
    val openForCounts = remember(slipVersion, localVersion) { store.slips().filter { it.status == SlipStatus.OPEN } }
    val matchesNow by androidx.compose.runtime.rememberUpdatedState(matches)
    LaunchedEffect(openForCounts) {
        while (true) {
            com.example.tippscores.data.repository.LiveCountsService.refresh(context, openForCounts, matchesNow)
            kotlinx.coroutines.delay(30_000L)
        }
    }

    // Képről beolvasott szelvény érkezett: a lista újraolvasása
    LaunchedEffect(ScanSignal.saved) { if (ScanSignal.saved > 0) localVersion++ }

    val draft = remember(slipVersion, localVersion) { store.draft() }
    val slipsAll = remember(slipVersion, localVersion) { store.slips() }
    // Nézet: 0 = Szelvények (élő / hamarosan), 1 = Fibonacci-sorozatok, 2 = Előzmény, 3 = Eszközök.
    // A Szelvény fülön 0 / 2 / 3, a Fibonacci fülön 1 / 2 lehetséges.
    var viewMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(if (fibMode) 1 else 0) }
    LaunchedEffect(fibMode) {
        if (!fibMode && viewMode == 1) viewMode = 0
        if (fibMode && (viewMode == 0 || viewMode == 3)) viewMode = 1
    }
    // Az építő panel (alulról felcsúszó) nyitva van-e
    var builderOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // A Testreszabás szerkesztő nyitva van-e
    val styleContext = androidx.compose.ui.platform.LocalContext.current
    remember { com.example.tippscores.data.local.SlipCardStyle.load(styleContext); com.example.tippscores.data.local.SlipHeaderColor.load(styleContext); 0 }
    LaunchedEffect(draft.isEmpty()) { if (draft.isEmpty()) builderOpen = false }
    // Az Előzmény nézet megnyitásakor a lezárt szelvények listája automatikusan nyitva van
    LaunchedEffect(viewMode) { if (viewMode == 2) historyOpen = true }
    val fibConfigs = remember(fibVersion, slipVersion, localVersion) { fibStore.all() }
    // Szelvényenkénti Fibonacci-szint a kártyák fejlécéhez („1. szint”, „2. szint”…)
    androidx.compose.runtime.LaunchedEffect(fibConfigs, slipsAll) {
        val m = HashMap<String, Int>()
        fibConfigs.forEach { cfg -> m.putAll(com.example.tippscores.domain.FibSeries.levelsOf(slipsAll, cfg)) }
        FibSlipLevels.map = m
    }
    val isFibSlip = { sl: Slip -> fibConfigs.any { c -> com.example.tippscores.domain.FibSeries.matches(sl, c.label) } }
    val fibSlipCount = remember(slipsAll, fibConfigs) { slipsAll.count(isFibSlip) }
    val slips = remember(slipsAll, fibConfigs, fibMode) {
        // A Fibonacci-sorozatok szelvényei külön vannak: a Fibonacci fülön csak azok, a Szelvény fülön a többi látszik
        if (fibMode) slipsAll.filter(isFibSlip) else slipsAll.filterNot(isFibSlip)
    }
    val stats = remember(slips) {
        val settled = slips.filter { it.status != SlipStatus.OPEN }
        com.example.tippscores.data.local.SlipStats(
            placed = slips.size,
            settled = settled.size,
            wins = settled.count { it.status == SlipStatus.WON },
            staked = settled.sumOf { it.stake.toDouble() },
            returned = settled.sumOf { it.payout }
        )
    }

    fun changed() {
        localVersion++
        onSlipChanged()
    }

    // Sablonok és szelvény-másolás
    val templateStore = remember { SlipTemplateStore(context) }
    var templateVersion by remember { mutableStateOf(0) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    val templates = remember(templateVersion) { templateStore.all() }
    // Mentett, még nem feladott szelvények (később szerkeszthetők)
    val savedStore = remember { com.example.tippscores.data.local.SavedSlipStore(context) }
    var savedVersion by remember { mutableStateOf(0) }
    val savedSlips = remember(savedVersion) { savedStore.all() }

    /** A lábak közül csak a még nem kezdődött, a mai listában szereplő meccsek kerülnek a piszkozatra. */
    fun loadLegs(legs: List<SlipLeg>) {
        var added = 0
        legs.forEach { leg ->
            val m = matches.firstOrNull { it.id == leg.matchId }
            val playable = m != null && !m.isLive &&
                !com.example.tippscores.data.local.TipStore.isFinishedStatus(m.status)
            if (playable) {
                // Az érvénytelenített láb újra a rögzített szorzójával kerül a piszkozatra
                store.addToDraft(leg.copy(won = null, voided = false, odd = leg.originalOdd ?: leg.odd, originalOdd = null))
                added++
            }
        }
        infoMessage = when {
            added == 0 -> "Egyik meccs sem játszható már (elkezdődött, lejátszották, vagy nincs a mai listában)."
            added < legs.size -> "$added láb a piszkozatra került, ${legs.size - added} már nem játszható. " +
                "A szorzók az eredeti időpontiak: frissítsd őket az Értékes tippek fülön."
            else -> "$added láb a piszkozatra került. A szorzók az eredeti időpontiak: ellenőrizd őket."
        }
        changed()
    }

    val stake = stakeText.filter { it.isDigit() }.toIntOrNull() ?: 0

    // A kiválasztott rendszerszelvény (ha a tippszámhoz még érvényes) és a számítása
    val planOk = customPlan?.takeIf { p ->
        p.name == selectedSystem && draft.size in SystemBets.MIN_LEGS..SystemBets.MAX_LEGS &&
            p.bankers.all { it < draft.size } && p.sizes.all { it in 1..(draft.size - p.bankers.size) }
    }
    val activeSystem = planOk?.let { com.example.tippscores.domain.SystemType(it.name, draft.size, it.sizes, "") }
        ?: SystemBets.available(draft.size).firstOrNull { it.name == selectedSystem }
    val activeBankers = planOk?.bankers.orEmpty()
    val sysCalc = activeSystem?.let { SystemBets.calc(draft, it.sizes, stake.toDouble(), SystemBets.bankerMask(activeBankers)) }

    // A készülő szelvény fő számai (a hero kártya, a javasolt tét és a rendszerek is ezt használják)
    val combinedOdd = draft.fold(1.0) { acc, leg -> acc * leg.odd }

    // Aktív Fibonacci-sorozat: a tét és a címke automatikus
    val fibCfg = remember(fibVersion, localVersion, fibUse) { if (fibUse) fibStore.activeConfig() else null }
    val fibState = remember(fibCfg, slipsAll) { fibCfg?.let { com.example.tippscores.domain.FibSeries.replay(slipsAll, it) } }
    val fibAdvice = remember(fibCfg, fibState, combinedOdd, draft.size) {
        if (fibCfg != null && fibState != null) {
            com.example.tippscores.domain.FibSeries.advice(fibState, fibCfg, if (draft.isEmpty()) null else combinedOdd)
        } else null
    }
    // Fibonacci-fék: a plafon fölött nem ajánl tétet, csak szól
    val fibBraked = fibAdvice != null && com.example.tippscores.domain.FibBrake.over(fibAdvice.stake.toLong(), fibStore.brake())
    LaunchedEffect(fibCfg?.label, fibAdvice?.stake, fibBraked) {
        fibAdvice?.let { stakeText = if (fibBraked) "" else it.stake.toString() }
    }
    val modelJoint = draft.fold(1.0) { acc, leg -> acc * leg.modelProb }
    val marketJoint = draft.fold(1.0) { acc, leg -> acc * leg.marketProb }
    val blendedJoint = draft.fold(1.0) { acc, leg -> acc * leg.blendedProb }
    val expected = blendedJoint * combinedOdd - 1.0
    val check = SlipChecker.check(draft)
    val analysis = SlipAnalyzer.analyze(draft)

    // Okos asszisztens: észrevételek, ajánlott kiegészítések (a már lefutott keresés eredményéből), rendszerjavaslat
    val scanTips = remember(matches, slipVersion, localVersion) {
        ValueScanService.cached(matches)?.tips.orEmpty()
    }
    val assistantAdvice = remember(draft) { SlipAssistant.advise(draft, check, analysis) }
    val assistantAdditions = remember(draft, scanTips) { SlipAssistant.suggestAdditions(draft, scanTips) }
    val assistantSystemHint = remember(draft) {
        if (draft.size >= SystemBets.MIN_LEGS) SlipAssistant.systemHint(draft) else null
    }

    // Címkék, nyitott és lezárt szelvények (a címke-szűrő mindkettőre vonatkozik)
    val allTags = remember(slips) { slips.flatMap { it.tags }.distinct().sorted() }
    val tagged = slips.filter { tagFilter.isEmpty() || tagFilter in it.tags }

    // A nyitott szelvények sorrendje: előbb az élők, utána a leghamarabb kezdődők
    val openSlips = remember(slips, matches, tagFilter) {
        tagged.filter { it.status == SlipStatus.OPEN }
            .map { it to nextEvent(it, matches, dayOffset = dayOffset) }
            .sortedWith(
                compareBy({ if (it.second.liveCount > 0) 0 else 1 }, { it.second.nextMinutes ?: Int.MAX_VALUE })
            )
            .map { it.first }
    }
    val settledBase = tagged.filter { it.status != SlipStatus.OPEN }
    val settledAll = if (historySearch.isBlank()) settledBase else settledBase.filter { slipMatchesQuery(it, historySearch) }
    val settledShown = when (historyFilter) {
        1 -> settledAll.filter { it.status == SlipStatus.WON }
        2 -> settledAll.filter { it.status == SlipStatus.LOST }
        else -> settledAll
    }
    val openCountsVersion = com.example.tippscores.domain.LiveCountsCache.version
    val openSum = remember(openSlips, matches, openCountsVersion) { summarizeOpen(openSlips, matches) }
    // Élő (van játszó meccse) és hamarosan (a többi nyitott) csoport
    val openLiveIds = remember(openSlips, matches, openCountsVersion) {
        openSlips.filter { nextEvent(it, matches, dayOffset = dayOffset).liveCount > 0 }.map { it.id }.toSet()
    }
    // Ugyanaz a meccs több nyitott szelvényen
    val sharedMatches = remember(openSlips) { com.example.tippscores.domain.SlipWarn.shared(openSlips) }
        .takeIf { com.example.tippscores.ui.components.SharedWarning.on }.orEmpty()
    val openLive = openSlips.filter { it.id in openLiveIds }
    val openSoon = openSlips.filter { it.id !in openLiveIds }
    // A Szelvény fül tetejének számai: kint lévő tét és a mai (ma feladott, lezárt) szelvények eredménye
    val dayStart = remember(localVersion, slipVersion) {
        java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val outStake = slips.filter { it.status == SlipStatus.OPEN }.sumOf { it.stake.toDouble() }
    val todaySettled = slips.filter { it.status != SlipStatus.OPEN && it.createdAt >= dayStart }
    val todayNet = todaySettled.sumOf { it.profit ?: 0.0 }
    // Az előzmények időszakok szerint csoportosítva (a lista időrendben fordított, így a csoportok összefüggőek)
    val settledGroups = settledShown.sortedByDescending { it.createdAt }.groupBy { historyGroupLabel(it.createdAt, historyGroupMode) }
    val openGroups = openGroupsRaw.split("|").filter { it.isNotEmpty() }.toSet()
    val collapsedGroups = collapsedGroupsRaw.split("|").filter { it.isNotEmpty() }.toSet()

    val expandedIds = remember(expandedRaw) { expandedRaw.split(",").filter { it.isNotEmpty() }.toSet() }
    val openedIds = remember(foldedRaw) { foldedRaw.split(",").filter { it.isNotEmpty() }.toSet() }
    fun toggleFolded(id: String) {
        foldedRaw = (if (id in openedIds) openedIds - id else openedIds + id).joinToString(",")
    }
    fun toggleExpanded(id: String) {
        expandedRaw = (if (id in expandedIds) expandedIds - id else expandedIds + id).joinToString(",")
    }

    // Törlés visszavonása: 6 másodpercig látszik a sáv
    LaunchedEffect(deletedSlip) {
        if (deletedSlip != null) {
            kotlinx.coroutines.delay(6000)
            deletedSlip = null
        }
    }

    // Győztes pillanat: ha egy szelvény újonnan nyert, egyszer megünnepeljük
    LaunchedEffect(slips) {
        val prefs = context.getSharedPreferences("tippscores_slip_ui", android.content.Context.MODE_PRIVATE)
        val wonIds = slips.filter { it.status == SlipStatus.WON }.map { it.id }
        val seen = prefs.getStringSet("celebrated", null)
        if (seen == null) {
            // Első indulás: a már korábban nyert szelvényeket nem ünnepeljük újra
            prefs.edit().putStringSet("celebrated", wonIds.toSet()).apply()
        } else {
            val fresh = slips.firstOrNull { it.status == SlipStatus.WON && it.id !in seen }
            if (fresh != null) {
                celebrateSlip = fresh
                prefs.edit().putStringSet("celebrated", seen + wonIds).apply()
            }
        }
    }

    // Húzós frissítés és a sáv gombja: a lista és az élő szöglet-/lapszámok azonnali frissítése
    val refreshNow: () -> Unit = {
        listRefresh?.onRefresh?.invoke()
        refreshScope.launch {
            try {
                com.example.tippscores.data.repository.LiveCountsService.refresh(context, openForCounts, matchesNow)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.example.tippscores.data.local.AppLog.warn("SlipTab", e)
            }
        }
    }

    val builderTicket: @Composable () -> Unit = {
            SlipBuilderSurface(colors) {
                Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 20.dp, bottom = 20.dp)) {
                    SlipBuilderTitle(
                        title = "SZELVÉNY",
                        right = if (draft.isEmpty()) "üres" else "${draft.size} tipp • piszkozat",
                        colors = colors
                    )

                    if (draft.isEmpty()) {
                        EmptyDraftHint(colors)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "⚡ Gyors szelvény a mai értékes tippekből",
                            color = colors.primaryText,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        PresetList(tips = scanTips, colors = colors) { preview ->
                            preview.legs.forEach { store.addToDraft(it) }
                            infoMessage = "${preview.preset.title}: ${preview.tips.size} tipp a piszkozatra került. " +
                                "A szorzók a keresés idejéből valók, rögzítés előtt érdemes ellenőrizni."
                            changed()
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))

                        if (turboOn) {
                            TurboLegList(
                                legs = draft, matches = matches,
                                onRemove = { leg -> store.removeFromDraft(leg.matchId); changed() },
                                onReorder = { list -> store.setDraft(list); changed() }
                            ) { leg -> LegNoteLine(notes[leg.matchId], colors, onInfo = { infoTarget = leg }) { noteTarget = leg } }
                        } else draft.forEachIndexed { index, leg ->
                            SlipBuilderLegRow(index = index + 1, leg = leg, matches = matches, colors = colors, onRemove = {
                                store.removeFromDraft(leg.matchId)
                                changed()
                            })
                            LegNoteLine(notes[leg.matchId], colors, onInfo = { infoTarget = leg }) { noteTarget = leg }
                        }

                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = colors.divider)
                        Spacer(Modifier.height(8.dp))

                        // Lábankénti esély-sávok és az okos asszisztens (a fő számok a fenti hero kártyán vannak)
                        LegChanceStrip(draft, colors)

                        Spacer(Modifier.height(10.dp))

                        SlipAssistantPanel(
                            advice = assistantAdvice,
                            additions = assistantAdditions,
                            systemHint = assistantSystemHint,
                            colors = colors,
                            onRemoveLeg = { matchId ->
                                store.removeFromDraft(matchId)
                                changed()
                            },
                            onAddTip = { add ->
                                store.addToDraft(add.tip.toSlipLeg())
                                changed()
                            },
                            onTrySystem = { name -> selectedSystem = name }
                        )

                        Spacer(Modifier.height(10.dp))

                        val bankroll = remember(bankrollVersion, slipVersion, localVersion) {
                            BankrollStore.current(bankrollStore.effectiveInitial, store.slips())
                        }
                        if (bankrollStore.configured) {
                            val suggested = BankrollStore.suggestedStake(
                                bankroll, combinedOdd, blendedJoint, bankrollStore.kellyFraction
                            )
                            Text(
                                if (suggested > 0) {
                                    "💡 Javasolt tét (${if (bankrollStore.kellyFraction >= 0.5f) "fél" else "negyed"} Kelly, " +
                                        "keret ${money(bankroll)}): ${money(suggested.toDouble())}"
                                } else {
                                    "💡 A modell szerint nincs pozitív várható érték: a javasolt tét 0 Ft."
                                },
                                color = if (suggested > 0) Good else Bad,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (suggested > 0) {
                                Text(
                                    "Használd a javasoltat",
                                    modifier = Modifier
                                        .padding(top = 2.dp, bottom = 6.dp)
                                        .clickable { stakeText = suggested.toString() },
                                    color = Accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (draft.isNotEmpty() && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.PR_PATTERNS)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.weight(1f)) { SlipPill("🧱 Mintának mentem", Color(0xFFDB2777), Modifier.fillMaxWidth()) { showPatterns = 2 } }
                                Box(Modifier.weight(1f)) { SlipPill("🧱 Mintáim", Color(0xFFDB2777), Modifier.fillMaxWidth()) { showPatterns = 1 } }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        if (draft.isNotEmpty() && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.PR_VARIANTS)) {
                            SlipPill("🔀 Testvérek készítése", Color(0xFFFF5C8A), Modifier.fillMaxWidth()) { showVariants = true }
                            Spacer(Modifier.height(8.dp))
                        }
                        if (draft.size >= SystemBets.MIN_LEGS && draft.size <= SystemBets.MAX_LEGS) {
                            SlipPill("🧮 Rendszer tervezése" + (planOk?.let { " · " + it.name } ?: ""), Color(0xFF5B3DF5), Modifier.fillMaxWidth()) { showPlanner = true }
                            Spacer(Modifier.height(8.dp))
                        }
                        if (draft.size >= SystemBets.MIN_LEGS) {
                            SystemBetsCard(
                                legs = draft,
                                totalStake = stake,
                                selected = activeSystem?.name,
                                colors = colors,
                                onSelect = { selectedSystem = it; customPlan = null }
                            )
                            Spacer(Modifier.height(8.dp))
                        }

                        if (turboOn) {
                            TurboWinCard(stake = stake, odd = combinedOdd, chance = blendedJoint)
                            Spacer(Modifier.height(10.dp))
                        }
                        // Gyors tét: egy koppintással beállítható összegek
                        if (com.example.tippscores.data.local.SlipCardStyle.style >= SlipSkins.FIRST) {
                            SlipSkinStakeChips(listOf(500, 1000, 2000, 5000, 10000), stake, colors) { stakeText = it.toString() }
                        } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(500, 1000, 2000, 5000, 10000).forEach { amount ->
                                val selectedAmount = stake == amount
                                Surface(
                                    modifier = Modifier.weight(1f).clickable { stakeText = amount.toString() },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selectedAmount) Accent else colors.statusChipBackground
                                ) {
                                    Text(
                                        if (amount >= 1000) "${amount / 1000}e" else "$amount",
                                        modifier = Modifier.padding(vertical = 7.dp),
                                        color = if (selectedAmount) Color.White else colors.primaryText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                        }

                        var draftNameText by remember { mutableStateOf(store.draftName()) }
                        OutlinedTextField(
                            value = draftNameText,
                            onValueChange = {
                                draftNameText = it.take(40)
                                store.setDraftName(draftNameText)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = slipSkinFieldShape(),
                            colors = slipSkinFieldColors(colors),
                            label = { Text("Szelvény neve (nem kötelező)", fontSize = 12.sp) }
                        )
                        Spacer(Modifier.height(8.dp))

                        if (fibCfg != null && fibState != null && fibAdvice != null) {
                            SlipSkinPanel(
                                colors, RoundedCornerShape(10.dp), colors.chipBackground,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "🔢 #${fibCfg.label} · ${fibState.level}. szint",
                                            modifier = Modifier.weight(1f),
                                            color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            "Következő",
                                            modifier = Modifier.clickable { fibStore.cycleActive(); fibVersion++ }.padding(horizontal = 8.dp, vertical = 4.dp),
                                            color = slipSkinLink(colors, Accent), fontSize = 12.sp, fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "Ki",
                                            modifier = Modifier.clickable { fibUse = false }.padding(horizontal = 8.dp, vertical = 4.dp),
                                            color = colors.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        if (fibBraked) "Megállt a fék: a következő lépés ${money(fibAdvice.stake.toDouble())} lenne, a plafonod ${money(fibStore.brake().toDouble())}. Ezért most nincs ajánlott tét."
                                        else "Tét: " + money(fibAdvice.stake.toDouble()) + (if (fibAdvice.recovery) " (visszahozó)" else "") +
                                            " · a címke és a név automatikusan rákerül",
                                        color = if (fibBraked) Bad else colors.secondaryText, fontSize = if (fibBraked) 13.sp else 12.sp,
                                        fontWeight = if (fibBraked) FontWeight.Bold else FontWeight.Normal
                                    )
                                    fibAdvice.netIfWin?.let { net ->
                                        Text(
                                            "Ha nyer: " + (if (net >= 0) "+" else "−") + money(Math.abs(net)) + " a sorozat elejétől",
                                            color = if (net >= 0) Good else Bad, fontSize = 12.sp
                                        )
                                    }
                                    fibAdvice.warning?.let {
                                        Text(it, color = Bad, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    fibState.pending?.let {
                                        Text(
                                            "⏳ Ebben a sorozatban még van nyitott szelvény (${money(it.stake.toDouble())}).",
                                            color = Bad, fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        } else if (!fibUse && fibStore.active() != null) {
                            Text(
                                "🔢 Fibonacci bekapcsolása (#${fibStore.active()})",
                                modifier = Modifier.clickable { fibUse = true }.padding(bottom = 6.dp),
                                color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold
                            )
                        }

                        // Rendszerszelvénynél alapból az egy kombi tétjét adod meg (mint a tippsegédben)
                        val sysBets = activeSystem?.let { SystemBets.countBets(draft.size, it.sizes, SystemBets.bankerMask(activeBankers)) } ?: 0
                        var unitMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
                        var unitText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("20") }
                        val useUnit = sysBets > 1 && unitMode
                        LaunchedEffect(useUnit, sysBets) {
                            if (useUnit) unitText.toIntOrNull()?.let { stakeText = (it * sysBets).toString() }
                        }
                        if (sysBets > 1) {
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(12.dp)).background(colors.chipBackground).padding(3.dp)
                            ) {
                                listOf(true to "Egységtét / kombi", false to "Teljes tét").forEach { (mode, label) ->
                                    val on = unitMode == mode
                                    Text(
                                        label,
                                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                            .background(if (on) Accent else Color.Transparent)
                                            .clickable { unitMode = mode }
                                            .padding(vertical = 8.dp),
                                        color = if (on) Color.White else colors.secondaryText,
                                        fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                            if (useUnit) {
                                UnitStakeChips(unitText.toIntOrNull() ?: 0, { v ->
                                    unitText = v.toString()
                                    stakeText = (v * sysBets).toString()
                                }, colors.primaryText, Modifier.padding(bottom = 6.dp))
                            }
                        }
                        if (useUnit) {
                            OutlinedTextField(
                                value = unitText,
                                onValueChange = { t ->
                                    unitText = t.filter { c -> c.isDigit() }.take(6)
                                    stakeText = ((unitText.toIntOrNull() ?: 0) * sysBets).toString()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = slipSkinFieldShape(),
                                colors = slipSkinFieldColors(colors),
                                label = { Text("Tét kombinációnként (Ft)", fontSize = 12.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                            )
                            Text(
                                "$sysBets kombi × ${unitText.ifBlank { "0" }} Ft = ${money(stake.toDouble())} feladás",
                                modifier = Modifier.padding(top = 4.dp),
                                color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold
                            )
                        } else {
                            OutlinedTextField(
                                value = stakeText,
                                onValueChange = { stakeText = it.filter { c -> c.isDigit() }.take(7) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = slipSkinFieldShape(),
                                colors = slipSkinFieldColors(colors),
                                label = { Text("Tét (Ft)", fontSize = 12.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                            )
                        }

                        if (stake > 0) {
                            Text(
                                "Lehetséges nyeremény: ${money(stake * combinedOdd)}",
                                modifier = Modifier.padding(top = 4.dp),
                                color = colors.secondaryText,
                                fontSize = 12.sp
                            )
                        }

                        val allSlips = remember(slipVersion, localVersion) { store.slips() }
                        val dayStaked = BankrollStore.staked(allSlips, 1)
                        val weekStaked = BankrollStore.staked(allSlips, 7)
                        val dayOver = bankrollStore.dailyLimit > 0 && dayStaked + stake > bankrollStore.dailyLimit
                        val weekOver = bankrollStore.weeklyLimit > 0 && weekStaked + stake > bankrollStore.weeklyLimit
                        val overLimit = stake > 0 && (dayOver || weekOver)
                        var overrideLimit by remember(stake) { mutableStateOf(false) }

                        if (overLimit) {
                            Text(
                                "⚠ Átlépnéd a keretet: " +
                                    (if (dayOver) "napi ${money((dayStaked + stake).toDouble())} / ${money(bankrollStore.dailyLimit.toDouble())}. " else "") +
                                    (if (weekOver) "heti ${money((weekStaked + stake).toDouble())} / ${money(bankrollStore.weeklyLimit.toDouble())}." else ""),
                                modifier = Modifier.padding(top = 6.dp),
                                color = Bad,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Kockázatkezelő: figyelmeztet (nem tilt), ha a tét vagy a kitettség túl nagy
                        val riskWarnings = RiskGuard.checkDraft(
                            legs = draft,
                            stake = stake,
                            bankroll = if (bankrollStore.configured) bankroll else 0.0,
                            allSlips = allSlips
                        )
                        riskWarnings.forEach { warning ->
                            Text(
                                (if (warning.severity >= 2) "⚠ " else "ℹ️ ") + warning.text,
                                modifier = Modifier.padding(top = 4.dp),
                                color = if (warning.severity >= 2) Bad else colors.secondaryText,
                                fontSize = 12.sp,
                                fontWeight = if (warning.severity >= 2) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }

                        // Hűtőidő: súlyos kockázat vagy vesztes széria esetén a leadáshoz külön megerősítés kell
                        val coolDown = !overLimit && stake > 0 && (
                            riskWarnings.any { it.severity >= 2 } ||
                                RiskGuard.losingStreak(allSlips) >= RiskGuard.STREAK_WARN
                            )
                        val needConfirm = overLimit || coolDown

                        Text(
                            "💾 Mentés sablonként",
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .clickable {
                                    templateStore.save(
                                        "Sablon " + SimpleDateFormat("MM.dd. HH:mm", Locale.getDefault()).format(Date()) +
                                            " (${draft.size} tipp)",
                                        draft
                                    )
                                    templateVersion++
                                    infoMessage = "Sablon elmentve."
                                },
                            color = slipSkinLink(colors, Accent),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            "🕓 Mentés későbbre (nincs feladva, később módosítható)",
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .clickable {
                                    val saved = savedStore.save(
                                        draftNameText.ifBlank {
                                            "Szelvény " + SimpleDateFormat("MM.dd. HH:mm", Locale.getDefault()).format(Date())
                                        },
                                        stake,
                                        selectedSystem,
                                        draft
                                    )
                                    if (saved != null) {
                                        store.clearDraft()
                                        draftNameText = ""
                                        selectedSystem = null
                                        savedVersion++
                                        infoMessage = "Szelvény elmentve (nincs feladva). A \"Mentett szelvények\" között találod, onnan szerkesztheted."
                                        changed()
                                    }
                                },
                            color = slipSkinLink(colors, Accent),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(8.dp))

                        if (confirmPlace) {
                            // Fibonacci: rögzítés előtti ellenőrzések
                            val fibWarnings = ArrayList<String>()
                            var fibSuggest: com.example.tippscores.domain.FibConfig? = null
                            if (fibCfg != null && fibState != null && fibAdvice != null) {
                                if (com.example.tippscores.domain.FibBrake.over(stake.toLong(), fibStore.brake())) {
                                    fibWarnings.add("A tét (${money(stake.toDouble())}) a Fibonacci-fék plafonja (${money(fibStore.brake().toDouble())}) fölött van.")
                                }
                                if (!fibBraked && stake != fibAdvice.stake) {
                                    fibWarnings.add("A tét (${money(stake.toDouble())}) eltér a #${fibCfg.label} sorozat következő tétjétől (${money(fibAdvice.stake.toDouble())}).")
                                }
                                if (fibState.pending != null) {
                                    fibWarnings.add("A #${fibCfg.label} sorozatban még van nyitott szelvény (${money(fibState.pending.stake.toDouble())}).")
                                }
                                val lvCap = fibStore.maxLevel()
                                if (lvCap > 0 && fibState.level > lvCap) {
                                    fibWarnings.add("A ${fibState.level}. szint meghaladja a beállított szintkorlátot ($lvCap).")
                                }
                                val exCap = fibStore.maxExposurePct()
                                if (exCap > 0 && bankrollStore.configured) {
                                    val br = BankrollStore.current(bankrollStore.effectiveInitial, slipsAll)
                                    val out = com.example.tippscores.domain.FibSeries.risk(slipsAll, fibStore.all()).openStake + stake
                                    if (br > 0 && out > br * exCap / 100.0) {
                                        fibWarnings.add("Az együttes tét (${money(out)}) meghaladja a keret $exCap%-át (${money(br * exCap / 100.0)}).")
                                    }
                                }
                            } else if (draft.isNotEmpty()) {
                                fibSuggest = fibStore.all().firstOrNull { c ->
                                    val want = com.example.tippscores.domain.FibSeries.marketOutcome(c.market)
                                    want != null && draft.all { it.outcome == want } &&
                                        (c.maxLegs <= 0 || draft.size <= c.maxLegs)
                                }
                            }
                            AlertDialog(
                                onDismissRequest = { confirmPlace = false },
                                shape = slipSkinDialogShape(),
                                containerColor = if (com.example.tippscores.data.local.SlipCardStyle.style >= SlipSkins.FIRST) colors.cardBackground else androidx.compose.material3.AlertDialogDefaults.containerColor,
                                title = { Text("Szelvény leadása", fontWeight = FontWeight.ExtraBold, fontFamily = slipSkinFont()) },
                                text = {
                                    Column {
                                        draft.forEachIndexed { index, leg ->
                                            Text(
                                                "${index + 1}. ${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                leg.label + " @" + fmt(leg.odd),
                                                color = colors.secondaryText,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(bottom = 4.dp)
                                            )
                                        }
                                        HorizontalDivider(color = colors.divider)
                                        TicketTotals(
                                            combinedOdd = if (sysCalc != null && stake > 0) sysCalc.maxReturn / stake else combinedOdd,
                                            stake = stake,
                                            colors = colors,
                                            legCount = draft.size,
                                            possibleValue = money(sysCalc?.maxReturn ?: (stake * combinedOdd)),
                                            animateValue = true,
                                            bindingLabel = activeSystem?.let { "${it.name} (${it.betCount} fogadás)" }
                                        )
                                        fibWarnings.forEach {
                                            Text("⚠ $it", color = Bad, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                                        }
                                        fibSuggest?.let { sg ->
                                            Text(
                                                "🔢 Ez a szelvény a #${sg.label} sorozat piacára illik, de nincs hozzárendelve. Koppints ide: a sorozat tétje és címkéje átvétele.",
                                                color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(top = 6.dp).clickable {
                                                    fibStore.setActive(sg.label)
                                                    fibUse = true
                                                    fibVersion++
                                                    confirmPlace = false
                                                }
                                            )
                                        }
                                        Text(
                                            "Iroda (nem kötelező)",
                                            modifier = Modifier.padding(top = 8.dp),
                                            color = colors.secondaryText,
                                            fontSize = 12.sp
                                        )
                                        BookmakerChipRow(
                                            selected = placeBookmaker,
                                            choices = com.example.tippscores.data.local.BookmakerStore.choices(slips),
                                            colors = colors,
                                            onSelect = { placeBookmaker = it }
                                        )
                                        Text(
                                            "Ez csak a saját nyilvántartásod: az app nem köt valódi fogadást.",
                                            modifier = Modifier.padding(top = 8.dp),
                                            color = colors.tertiaryText,
                                            fontSize = 12.sp
                                        )
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        confirmPlace = false
                                        val placed = store.place(
                                            stake,
                                            activeSystem?.name,
                                            activeSystem?.sizes.orEmpty(),
                                            placeBookmaker,
                                            tags = listOfNotNull(fibCfg?.label),
                                            nameOverride = fibCfg?.let { "($stake) ${it.label}" },
                                            systemBankers = activeBankers
                                        )
                                        if (fibCfg != null) {
                                            fibVersion++
                                            if (placed != null && fibCfg.remind) {
                                                placed.legs.forEach { lg ->
                                                    matches.firstOrNull { it.id == lg.matchId }?.let { mt ->
                                                        com.example.tippscores.notifications.ReminderScheduler
                                                            .scheduleFib(context, mt, dayOffset, fibCfg.label, placed.stake)
                                                    }
                                                }
                                            }
                                        }
                                        com.example.tippscores.data.local.BookmakerStore.setLast(context, placeBookmaker)
                                        com.example.tippscores.notifications.OddsAlertChecker.ensureScheduled(context)
                                        if (placed != null && ApiPreferences(context).slipTrackerOn) {
                                            try {
                                                com.example.tippscores.notifications.LiveScoreService.start(context)
                                            } catch (_: Exception) {
                                            }
                                        }
                                        selectedSystem = null
                                        if (placed != null) TurboSave.show(placed.legs, placed.stake, placed.combinedOdd)
                                        if (placed != null) {
                                            infoMessage = "Szelvény rögzítve (#" + placed.id.takeLast(5).uppercase() +
                                                "), lehetséges nyeremény: " + money(placed.stake * placed.combinedOdd) +
                                                (if (fibCfg != null) " · a Fibonacci fülön találod" else "")
                                        }
                                        changed()
                                    }, colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                        contentColor = slipSkinLink(colors, androidx.compose.material3.MaterialTheme.colorScheme.primary)
                                    )) { Text(if (fibWarnings.isEmpty()) "Rögzítem" else "Mégis rögzítem", fontWeight = FontWeight.Bold, fontFamily = slipSkinFont()) }
                                },
                                dismissButton = {
                                    TextButton(
                                        onClick = { confirmPlace = false },
                                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                            contentColor = slipSkinLink(colors, androidx.compose.material3.MaterialTheme.colorScheme.primary)
                                        )
                                    ) { Text("Mégse", fontFamily = slipSkinFont()) }
                                }
                            )
                        }

                        val placeLabel = if (overLimit) {
                                        if (overrideLimit) "Átlépi a keretet – rögzítés mégis" else "Szelvény rögzítése (keretet átlépi)"
                                    } else if (coolDown) {
                                        if (overrideLimit) "Biztosan leadom – rögzítés" else "Szelvény rögzítése (előbb gondold át)"
                                    } else {
                                        "Szelvény rögzítése"
                                    }
                        val placeAction: () -> Unit = {
                            if (needConfirm && !overrideLimit) {
                                overrideLimit = true
                            } else {
                                confirmPlace = true
                            }
                        }
                        if (com.example.tippscores.data.local.SlipCardStyle.style >= SlipSkins.FIRST) {
                            SlipSkinActions(
                                label = placeLabel,
                                enabled = stake > 0,
                                colors = colors,
                                onClear = {
                                    store.clearDraft()
                                    changed()
                                },
                                onPlace = placeAction
                            )
                        } else {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 6.dp)
                                    .clickable {
                                        store.clearDraft()
                                        changed()
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = colors.chipBackground
                            ) {
                                Text(
                                    "Törlés",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    color = colors.secondaryText,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Surface(
                                modifier = Modifier
                                    .weight(2f)
                                    .clickable(enabled = stake > 0) {
                                        if (needConfirm && !overrideLimit) {
                                            overrideLimit = true
                                        } else {
                                            confirmPlace = true
                                        }
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = if (stake > 0) Accent else colors.chipBackground
                            ) {
                                Text(
                                    if (overLimit) {
                                        if (overrideLimit) "Átlépi a keretet – rögzítés mégis" else "Szelvény rögzítése (keretet átlépi)"
                                    } else if (coolDown) {
                                        if (overrideLimit) "Biztosan leadom – rögzítés" else "Szelvény rögzítése (előbb gondold át)"
                                    } else {
                                        "Szelvény rögzítése"
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    color = if (stake > 0) Color.White else colors.tertiaryText,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        }

                        Spacer(Modifier.height(6.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { shareSlip(context, draft, stake, null) },
                            shape = if (com.example.tippscores.data.local.SlipCardStyle.style >= SlipSkins.FIRST) slipSkinFieldShape() else RoundedCornerShape(10.dp),
                            color = colors.chipBackground
                        ) {
                            Text(
                                "📤 Megosztás képként",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp),
                                color = slipSkinLink(colors, Accent),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        Text(
                            "Ez csak követés: az app nem fogad, a szelvényt a meccsek végén kiértékeli.",
                            modifier = Modifier.padding(top = 6.dp),
                            color = colors.tertiaryText,
                            fontSize = 12.sp
                        )
                    }
                }
            }
    }

    com.example.tippscores.ui.screens.PullToRefreshArea(
        onRefresh = refreshNow,
        modifier = Modifier.fillMaxSize()
    ) {
    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, top = 14.dp, end = 14.dp, bottom = if (draft.isNotEmpty()) 96.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Frissítő sáv: csak ha van nyitott szelvény és fut az automatikus frissítés
        if (listRefresh != null && listRefresh.intervalSeconds > 0 && openSlips.isNotEmpty()) {
            item {
                val anyLive = openSlips.any { s ->
                    s.legs.any { l -> matches.firstOrNull { it.id == l.matchId }?.isLive == true }
                }
                LiveRefreshBar(
                    isLive = anyLive,
                    intervalSeconds = listRefresh.intervalSeconds,
                    updatedAt = listRefresh.updatedAt,
                    refreshing = listRefresh.refreshing,
                    onRefresh = refreshNow
                )
            }
        }
        // Felső sáv: keret, kint lévő tét, mai eredmény
        if (!fibMode || com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_STRIP)) item {
            // A Csapatszínes stílus saját összesítője ugyanezt mutatja a nyitott szelvények fölött
            val ownHeader = com.example.tippscores.data.local.SlipCardStyle.style == TEAM_SKIN && viewMode <= 1 && openSlips.isNotEmpty() &&
                com.example.tippscores.data.local.UiLayout.visible(if (fibMode) com.example.tippscores.data.local.UiLayout.FIB_OPEN else com.example.tippscores.data.local.UiLayout.SLIP_OPEN)
            if (!ownHeader) SlipTopStrip(
                bankroll = if (bankrollStore.configured) BankrollStore.current(bankrollStore.effectiveInitial, slipsAll) else null,
                outStake = outStake,
                todayNet = todayNet,
                colors = colors
            )
        }
        // Nézetváltó: Szelvények / Fibonacci / Előzmény / Eszközök
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (if (fibMode) listOf(1 to "Sorozatok", 2 to "Előzmény")
                else listOf(0 to "Szelvények", 2 to "Előzmény", 3 to "Eszközök")).forEach { (mode, label) ->
                    val on = viewMode == mode
                    Surface(
                        modifier = Modifier.weight(1f).clickable { viewMode = mode },
                        shape = RoundedCornerShape(12.dp),
                        color = if (on) Accent else colors.chipBackground
                    ) {
                        Text(
                            label,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 2.dp),
                            color = if (on) Color.White else colors.primaryText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }

        if (!fibMode && viewMode == 0) item { ScanEntry() }

        if (viewMode == 1) {
            item {
                Column {
                    FibPanel(
                        slips = slipsAll,
                        colors = colors,
                        store = fibStore,
                        matches = matches,
                        bankroll = if (bankrollStore.configured) {
                            BankrollStore.current(bankrollStore.effectiveInitial, slipsAll)
                        } else null,
                        onChanged = { fibVersion++; localVersion++ },
                        onStartNext = { label ->
                            fibStore.setActive(label)
                            fibUse = true
                            fibVersion++
                            infoMessage = "#$label aktív: tegyél egy tippet (Meccslista / Tippek), a tét és a címke automatikus. A készülő szelvény alul jelenik meg."
                        },
                        onAdded = {
                            changed()
                            infoMessage = "A meccs a szelvényre került (a tét automatikus)."
                        }
                    )
                }
            }
        }

        // ---- Készülő szelvény: csak ha van készülő tipp; az Eszközök nézetben az üres állapot (gyors szelvény) ----
        // ---- Üres szelvény (gyors szelvény) az Eszközök nézetben; a készülő tippek építője a felcsúszó panelben van ----

        // ---- Üzenet ----
        if (infoMessage != null) {
            item {
                Text(infoMessage.orEmpty(), color = colors.secondaryText, fontSize = 12.sp)
            }
        }

        val secSaved: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        // ---- Mentett, még nem feladott szelvények ----
        if (savedSlips.isNotEmpty() && viewMode == 0) {
            item {
                FoldCard("🕓 Mentett szelvények (nincs feladva)", startOpen = true, group = "slip") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.cardBackground,
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, Accent)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // A mentett lábak mostani Tippmix szorzója (a szerver gyorsítótárából; csak ha be van állítva)
                            val liveTm = remember { mutableStateOf<Map<String, com.example.tippscores.data.repository.TippmixOdds>>(emptyMap()) }
                            androidx.compose.runtime.LaunchedEffect(savedSlips) {
                                if (com.example.tippscores.data.repository.TippmixOddsService.available(context)) {
                                    liveTm.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        try {
                                            com.example.tippscores.data.repository.TippmixOddsService.getManyRaw(
                                                context,
                                                savedSlips.flatMap { it.legs }.distinctBy { it.matchId }
                                                    .map { Triple(it.matchId, it.homeTeam, it.awayTeam) }.take(40)
                                            )
                                        } catch (e: Exception) {
                                            emptyMap()
                                        }
                                    }
                                }
                            }
                            savedSlips.forEach { saved ->
                                Column {
                                    Text(saved.name, color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text(
                                        "${saved.legs.size} tipp  •  eredő szorzó ${fmt(saved.combinedOdd)}  •  tét " +
                                            (if (saved.stake > 0) money(saved.stake.toDouble()) else "nincs megadva") +
                                            (saved.system?.let { "  •  $it" } ?: ""),
                                        color = colors.secondaryText,
                                        fontSize = 12.sp
                                    )
                                    saved.legs.forEach { leg ->
                                        val m = matches.firstOrNull { it.id == leg.matchId }
                                        val started = m != null &&
                                            (m.isLive || com.example.tippscores.data.local.TipStore.isFinishedStatus(m.status))
                                        val r = liveTm.value[leg.matchId]
                                        val cur = r?.pro?.valueFor(leg.market, leg.outcome)
                                            ?: r?.tippmix?.valueFor(leg.market, leg.outcome)
                                        val ch = if (cur != null) cur / leg.odd - 1.0 else 0.0
                                        val moved = cur != null && Math.abs(ch) >= 0.06
                                        Text(
                                            TeamNames.display(leg.homeTeam) + " – " + TeamNames.display(leg.awayTeam) +
                                                ": " + leg.label + " @" + fmt(leg.odd) +
                                                (if (cur != null) "  →  most " + fmt(cur) +
                                                    (if (moved) " (" + (if (ch > 0) "+" else "") + Math.round(ch * 100) + "%)" else "") else "") +
                                                (if (started) "  ⚠ elkezdődött" else ""),
                                            color = if (started) Bad else if (moved) Accent else colors.tertiaryText,
                                            fontSize = 12.sp,
                                            fontWeight = if (started || moved) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                    Row(modifier = Modifier.padding(top = 4.dp)) {
                                        Text(
                                            "✏️ Szerkesztés",
                                            modifier = Modifier.clickable {
                                                if (draft.isNotEmpty()) {
                                                    infoMessage = "Előbb mentsd el vagy told ki a készülő szelvényt, utána tölthető vissza."
                                                } else {
                                                    store.setDraft(saved.legs)
                                                    store.setDraftName(saved.name.take(40))
                                                    if (saved.stake > 0) stakeText = saved.stake.toString()
                                                    selectedSystem = saved.system
                                                    savedStore.delete(saved.id)
                                                    savedVersion++
                                                    infoMessage = "A szelvény visszakerült a készülő szelvénybe: módosíthatod a meccseket, a szorzókat és a tétet."
                                                    changed()
                                                }
                                            },
                                            color = Accent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Text(
                                            "Törlés",
                                            modifier = Modifier.clickable {
                                                savedStore.delete(saved.id)
                                                savedVersion++
                                            },
                                            color = Bad,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        val secOpen: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        // ---- Nyitott szelvények (legfelül, kompakt kártyákkal) ----
        if (viewMode <= 1 && openSlips.isNotEmpty() && com.example.tippscores.data.local.UiLayout.visible(
                if (fibMode) com.example.tippscores.data.local.UiLayout.FIB_OPEN else com.example.tippscores.data.local.UiLayout.SLIP_OPEN
            )) {
            item {
                if (com.example.tippscores.data.local.SlipCardStyle.style == TEAM_SKIN) TeamSlipsHeader(
                    openSum.stake, openSum.best, todayNet,
                    if (bankrollStore.configured) BankrollStore.current(bankrollStore.effectiveInitial, slipsAll) else null
                )
                else OpenSlipsStrip(openSum, colors)
            }
            openLive.firstOrNull()?.let { first ->
                item(key = "slip-stage") { SlipStageButton(first, Modifier.padding(top = 4.dp, bottom = 4.dp)) }
            }
            if (!fibMode) item(key = "timeline-switch") { TimelineSwitch(colors) }
            if (!fibMode && com.example.tippscores.data.local.LookPrefs.timeline) item(key = "day-timeline") {
                DayTimeline(slipsAll, matches, colors) { m ->
                    slipsAll.firstOrNull { s -> s.status == SlipStatus.OPEN && s.legs.any { it.matchId == m.id } }?.let { SlipStageRequest.show(it.id) }
                }
            }
            if (fibMode || !com.example.tippscores.data.local.LookPrefs.timeline) {
            item(key = "card-style-picker") { SlipCardStylePicker(colors) }
            if (sharedMatches.isNotEmpty()) item(key = "shared-match") { SharedMatchRow(sharedMatches) }
            listOf(Triple("Élő", openLive, Color(0xFFD64545)), Triple("Hamarosan", openSoon, Color(0xFFE08A00))).forEach { (groupName, groupSlips, groupColor) ->
              if (groupSlips.isNotEmpty()) {
                item(key = "open-hdr-$groupName") {
                    SlipGroupHeader(
                        label = groupName,
                        count = groupSlips.size,
                        right = "kint " + com.example.tippscores.domain.FibSeries.money(groupSlips.sumOf { it.stake.toDouble() }),
                        dot = groupColor,
                        colors = colors,
                        collapsed = groupName in collapsedGroups,
                        onToggle = {
                            collapsedGroupsRaw = (if (groupName in collapsedGroups) collapsedGroups - groupName else collapsedGroups + groupName)
                                .joinToString("|")
                        }
                    )
                }
                if (groupName !in collapsedGroups) items(groupSlips, key = { "open-" + it.id }) { slip ->
                PlacedSlipCard(
                    slip = slip,
                    matches = matches,
                    colors = colors,
                    expanded = slip.id in expandedIds,
                    folded = slip.id !in openedIds,
                    onFold = { toggleFolded(slip.id) },
                    notes = notes,
                    onNote = { noteTarget = it },
                    onInfo = { infoTarget = it },
                    onToggle = { toggleExpanded(slip.id) },
                    onEdit = { editingSlip = slip },
                    onDelete = {
                        deletedSlip = slip
                        store.delete(slip.id)
                        changed()
                    },
                    onCopy = { loadLegs(slip.legs) },
                    onCashOut = { cashOutTarget = slip },
                    onSimulate = { simSlip = slip },
                    onUndoCashOut = {
                        store.setCashOut(slip.id, null)
                        changed()
                    },
                    onVoidLeg = { leg, makeVoid ->
                        if (makeVoid) {
                            voidTarget = slip to leg
                        } else {
                            store.setLegVoid(slip.id, leg.matchId, false)
                            changed()
                        }
                    },
                    onManualResult = { leg, set ->
                        if (set) {
                            resultTarget = slip to leg
                        } else {
                            store.clearLegResult(slip.id, leg)
                            changed()
                        }
                    },
                    onFixResult = { leg, won ->
                        store.setLegOutcome(slip.id, leg, won)
                        changed()
                    },
                    dayOffset = dayOffset
                )
                }
              }
            }
            }
        }
        }
        val secToday: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        // ---- Lezárt ma: összegzés, koppintásra az Előzmény nézet ----
        if (viewMode <= 1 && todaySettled.isNotEmpty() &&
            com.example.tippscores.data.local.UiLayout.visible(if (fibMode) com.example.tippscores.data.local.UiLayout.FIB_TODAY else com.example.tippscores.data.local.UiLayout.SLIP_TODAY)
        ) {
            item(key = "today-closed") {
                SlipTodayClosedRow(
                    count = todaySettled.size,
                    wins = todaySettled.count { it.status == SlipStatus.WON },
                    losses = todaySettled.count { it.status == SlipStatus.LOST },
                    colors = colors,
                    onClick = { viewMode = 2 }
                )
            }
        }
        }
        // A fő nézet szakaszai: a Szelvény fülön a felhasználó sorrendjében, a Fibonacci fülön fixen
        val mainOrder = if (fibMode) listOf(com.example.tippscores.data.local.UiLayout.SLIP_OPEN, com.example.tippscores.data.local.UiLayout.SLIP_TODAY) else com.example.tippscores.data.local.UiLayout.ordered("slipMain")
        mainOrder.forEach { mainKey ->
            when (mainKey) {
                com.example.tippscores.data.local.UiLayout.SLIP_SAVED -> secSaved()
                com.example.tippscores.data.local.UiLayout.SLIP_OPEN -> secOpen()
                com.example.tippscores.data.local.UiLayout.SLIP_TODAY -> secToday()
                else -> {}
            }
        }

        // ---- Heti nézet (összecsukható, alapból zárt): az Előzmény nézetben ----
        if (viewMode == 2) item { SlipWeekSection(slips = slips, colors = colors) }

        // ---- Eszközök nézet: a szakaszok a felhasználó sorrendjében (Testreszabás) ----
        if (viewMode == 3) {
            com.example.tippscores.data.local.UiLayout.ordered("slip").forEach { slipKey ->
                when (slipKey) {
                "slip:💰 Bankroll" -> item {
            FoldCard("💰 Bankroll", group = "slip") {
                BankrollCard(
                    store = bankrollStore,
                    slips = slipsAll,
                    version = bankrollVersion,
                    onChanged = { bankrollVersion++ }
                )
            }
        }
                com.example.tippscores.data.local.UiLayout.SLIP_QUICK -> if (draft.isEmpty()) item { builderTicket() }
                com.example.tippscores.data.local.UiLayout.SLIP_TOOLS -> if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.SLIP_TOOLS)) item {
            CollapsibleTools(
                expanded = toolsOpen,
                onToggle = { toolsOpen = !toolsOpen },
                colors = colors
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SlipTrackerCard(
                        openCount = slips.count { it.status == SlipStatus.OPEN },
                        colors = colors
                    )
                    SlipCompareCard(
                        slips = slips,
                        draft = if (draft.isNotEmpty()) {
                            Slip(
                                id = com.example.tippscores.domain.SlipComparer.DRAFT_ID,
                                createdAt = System.currentTimeMillis(),
                                stake = stake,
                                legs = draft,
                                system = activeSystem?.name,
                                systemSizes = activeSystem?.sizes.orEmpty(),
                                systemBankers = activeBankers
                            )
                        } else null,
                        colors = colors
                    )
                    SeasonSimCard(
                        slips = slips,
                        bankroll = if (bankrollStore.configured) {
                            BankrollStore.current(bankrollStore.effectiveInitial, slipsAll)
                        } else 0.0,
                        bankrollConfigured = bankrollStore.configured,
                        colors = colors
                    )
                }
            }
        }
                "slip:📊 Összesítés" -> if (stats.settled > 0) item {
                FoldCard("📊 Összesítés", group = "slip") { SlipPerformanceCard(slips = slips, stats = stats, colors = colors) }
            }
                "slip:📓 Fogadási napló" -> if (stats.settled > 0) item {
                FoldCard("📓 Fogadási napló", group = "slip") { BetJournalCard(slips = slips, colors = colors) }
            }
                "slip:🧩 Fogadáskészítő statisztika" -> if (stats.settled > 0 && slips.any { sl -> sl.legs.any { it.market == com.example.tippscores.domain.BetMarkets.BUILDER && it.won != null } }) item {
                    FoldCard("🧩 Fogadáskészítő statisztika", group = "slip") { BuilderStatsCard(slips = slips, colors = colors) }
                }
                "slip:📐 Piac-mérleg" -> if (stats.settled > 0) item {
                FoldCard("📐 Piac-mérleg", group = "slip") { MarketBalanceCard(slips = slips, colors = colors) }
            }
                "slip:📅 Profit naptár" -> if (stats.settled > 0) item {
                FoldCard("📅 Profit naptár", group = "slip") { ProfitCalendarCard(slips = slips, colors = colors) }
            }
                "slip:🏦 Fogadóirodák" -> if (stats.settled > 0) {
                    val bookmakerStats = com.example.tippscores.domain.SlipBookmakers.from(slips)
                    if (bookmakerStats.isNotEmpty()) item {
                    FoldCard("🏦 Fogadóirodák", group = "slip") {
                        SlipBookmakerCard(
                            stats = bookmakerStats,
                            missing = com.example.tippscores.domain.SlipBookmakers.missing(slips),
                            colors = colors
                        )
                    }
                }
                }
                "slip:🏷 Címkék" -> if (stats.settled > 0) {
                    val tagStats = com.example.tippscores.domain.SlipTagStats.from(slips)
                    if (tagStats.isNotEmpty()) item {
                    FoldCard("🏷 Címkék", group = "slip") { SlipTagStatsCard(stats = tagStats, colors = colors) }
                }
                }
                "slip:🏆 Ligák" -> if (stats.settled > 0) {
                    val leagueStats = com.example.tippscores.domain.LeagueRecord.from(slips)
                    if (leagueStats.any { it.units != 0.0 }) item {
                    FoldCard("🏆 Ligák", group = "slip") { LeagueRecordCard(stats = leagueStats, colors = colors) }
                }
                }
                "slip:👕 Csapatok" -> if (stats.settled > 0) {
                    val teamStats = com.example.tippscores.domain.TeamRecord.from(slips)
                    if (teamStats.any { it.units != 0.0 }) item {
                    FoldCard("👕 Csapatok", group = "slip") { TeamRecordCard(stats = teamStats, colors = colors) }
                }
                }
                "slip:🧩 Mentett fogadáskészítő-kombók" -> item {
            FoldCard("🧩 Mentett fogadáskészítő-kombók", group = "slip") {
                SavedComboCard(
                    matches = matches,
                    slipStore = store,
                    colors = colors,
                    onChanged = { changed() }
                )
            }
        }
                "slip:📌 Mentett sablonok" -> if (templates.isNotEmpty()) item {
              FoldCard("📌 Mentett sablonok", group = "slip") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("📌 Mentett sablonok", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        templates.forEach { template ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(template.name, color = colors.secondaryText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text(
                                    "Betöltés",
                                    modifier = Modifier.clickable { loadLegs(template.legs) },
                                    color = Accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    "Törlés",
                                    modifier = Modifier.clickable {
                                        templateStore.delete(template.id)
                                        templateVersion++
                                    },
                                    color = Bad,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
              }
            }
                    else -> {}
                }
                Unit
            }
        }




        // ---- Előzmények (lezárt szelvények): az Előzmény nézetben ----
        if (viewMode == 2 && (settledBase.isNotEmpty() || allTags.isNotEmpty()) && com.example.tippscores.data.local.UiLayout.visible(if (fibMode) com.example.tippscores.data.local.UiLayout.FIB_HISTORY else com.example.tippscores.data.local.UiLayout.SLIP_HISTORY)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SlipSectionHeader(
                        "📜 Előzmények", settledAll.size, null, colors,
                        open = historyOpen, onToggle = { historyOpen = !historyOpen }
                    )
                    if (historyOpen) SlipCardStylePicker(colors)
                    if (historyOpen) SlipTagFilterRow(
                        tags = allTags,
                        selected = tagFilter,
                        colors = colors,
                        onSelect = { tagFilter = it }
                    )
                    if (historyOpen && settledBase.isNotEmpty()) {
                        OutlinedTextField(
                            value = historySearch,
                            onValueChange = { historySearch = it.take(40) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Keresés (csapat, bajnokság, név, címke…)", fontSize = 12.sp) },
                            trailingIcon = {
                                if (historySearch.isNotEmpty()) {
                                    Text("✕", modifier = Modifier.clickable { historySearch = "" }.padding(12.dp), color = colors.secondaryText)
                                }
                            }
                        )
                        if (historySearch.isNotBlank()) {
                            Text(
                                "${settledAll.size} találat  •  " + signedFt(settledAll.sumOf { it.profit ?: 0.0 }),
                                color = colors.tertiaryText,
                                fontSize = 12.sp
                            )
                        }
                    }
                    if (historyOpen && settledAll.isNotEmpty()) {
                        HistoryGroupModeRow(
                            selected = historyGroupMode,
                            colors = colors,
                            onSelect = { historyGroupMode = it }
                        )
                        SlipHistoryFilterRow(
                            selected = historyFilter,
                            counts = listOf(
                                settledAll.size,
                                settledAll.count { it.status == SlipStatus.WON },
                                settledAll.count { it.status == SlipStatus.LOST }
                            ),
                            colors = colors,
                            onSelect = { historyFilter = it }
                        )
                    }
                }
            }
        }
        if (viewMode == 2 && historyOpen && com.example.tippscores.data.local.UiLayout.visible(if (fibMode) com.example.tippscores.data.local.UiLayout.FIB_HISTORY else com.example.tippscores.data.local.UiLayout.SLIP_HISTORY)) settledGroups.forEach { (groupLabel, groupSlips) ->
            item(key = "grp-$groupLabel") {
                HistoryGroupHeader(
                    label = groupLabel,
                    count = groupSlips.size,
                    profit = groupSlips.sumOf { it.profit ?: 0.0 },
                    colors = colors,
                    open = groupLabel in openGroups,
                    won = groupSlips.count { it.status == SlipStatus.WON },
                    lost = groupSlips.count { it.status == SlipStatus.LOST },
                    staked = groupSlips.sumOf { it.stake.toDouble() },
                    onToggle = {
                        openGroupsRaw = (if (groupLabel in openGroups) openGroups - groupLabel else openGroups + groupLabel)
                            .joinToString("|")
                    }
                )
            }
            if (groupLabel in openGroups) items(groupSlips, key = { "done-" + it.id }) { slip ->
                PlacedSlipCard(
                    slip = slip,
                    matches = matches,
                    colors = colors,
                    expanded = slip.id in expandedIds,
                    folded = slip.id !in openedIds,
                    onFold = { toggleFolded(slip.id) },
                    notes = notes,
                    onNote = { noteTarget = it },
                    onInfo = { infoTarget = it },
                    onToggle = { toggleExpanded(slip.id) },
                    onEdit = { editingSlip = slip },
                    onDelete = {
                        deletedSlip = slip
                        store.delete(slip.id)
                        changed()
                    },
                    onCopy = { loadLegs(slip.legs) },
                    onCashOut = { cashOutTarget = slip },
                    onSimulate = { simSlip = slip },
                    onUndoCashOut = {
                        store.setCashOut(slip.id, null)
                        changed()
                    },
                    onVoidLeg = { leg, makeVoid ->
                        if (makeVoid) {
                            voidTarget = slip to leg
                        } else {
                            store.setLegVoid(slip.id, leg.matchId, false)
                            changed()
                        }
                    },
                    onManualResult = { leg, set ->
                        if (set) {
                            resultTarget = slip to leg
                        } else {
                            store.clearLegResult(slip.id, leg)
                            changed()
                        }
                    },
                    onFixResult = { leg, won ->
                        store.setLegOutcome(slip.id, leg, won)
                        changed()
                    },
                    dayOffset = dayOffset
                )
            }
        }
    }
    if (draft.isNotEmpty()) {
        if (turboOn) TurboDock(draft, stake, Modifier.align(Alignment.BottomCenter)) { builderOpen = true }
        else SlipDraftBar(
            legCount = draft.size,
            combinedOdd = combinedOdd,
            stake = stake,
            stakeAuto = fibAdvice != null,
            seriesLabel = fibCfg?.label,
            colors = colors,
            onOpen = { builderOpen = true },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
    if (builderOpen && draft.isNotEmpty()) {
        SlipBuilderSheet(colors = colors, onDismiss = { builderOpen = false }) {
                    if (turboOn) TurboHeader(draft, combinedOdd, blendedJoint)
                    else SlipHeroCard(
                        combinedOdd = combinedOdd,
                        blendedChance = blendedJoint,
                        modelChance = modelJoint,
                        marketChance = marketJoint,
                        cautiousChance = check.cautiousChance,
                        expected = expected,
                        legCount = draft.size,
                        stake = stake
                    )
                    if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.PR_SLIPSIM)) {
                        SlipPill("🎲 Szimuláld a szelvényt", Color(0xFF7C3AED), Modifier.fillMaxWidth()) { simDraft = true }
                    }
                    if (draft.any { it.market == com.example.tippscores.domain.BetMarkets.BUILDER }) {
                        BuilderCheckCard(draft = draft, colors = colors, matches = matches, store = store, onChanged = { changed() })
                    }
                    builderTicket()
        }
    }

    // Visszavonás sáv a lista alján
    deletedSlip?.let { gone ->
        UndoBar(
            message = "Szelvény törölve",
            onUndo = {
                store.restore(gone)
                deletedSlip = null
                changed()
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    // Név és címkék szerkesztése
    editingSlip?.let { target ->
        SlipMetaDialog(
            slip = target,
            knownTags = allTags,
            colors = colors,
            onSave = { newName, newTags, newBookmaker, newColor ->
                store.setMeta(target.id, newName, newTags)
                store.setHeaderColor(target.id, newColor)
                store.setBookmaker(target.id, newBookmaker)
                if (newBookmaker.isNotBlank()) {
                    com.example.tippscores.data.local.BookmakerStore.setLast(context, newBookmaker)
                }
                editingSlip = null
                changed()
            },
            onDismiss = { editingSlip = null },
            bookmakers = com.example.tippscores.data.local.BookmakerStore.choices(slips)
        )
    }

    // Szelvény-építőkockák
    if (showPatterns > 0) {
        SlipPatternsDialog(
            matches = matches,
            fromDraft = draft,
            startSave = showPatterns == 2,
            onDismiss = { showPatterns = 0 },
            onLoaded = { name ->
                showPatterns = 0
                customPlan = null
                selectedSystem = null
                infoMessage = "🧱 A(z) „$name” minta szelvénye a szelvényépítőbe került."
                changed()
            }
        )
    }

    // Szelvény-testvérek
    if (showVariants && draft.isNotEmpty()) {
        SlipVariantsDialog(
            draft = draft,
            matches = matches,
            stake = stake,
            onDismiss = { showVariants = false },
            onApply = { v ->
                store.setDraft(v.legs)
                customPlan = null
                selectedSystem = null
                showVariants = false
                infoMessage = "${v.emoji} A(z) „${v.title}” testvér került a szelvényre."
                changed()
            },
            onSaveAll = { list ->
                var n = 0
                list.forEach { v ->
                    if (savedStore.save("${v.emoji} ${v.title} · " + SimpleDateFormat("MM.dd. HH:mm", Locale.getDefault()).format(Date()), stake, null, v.legs) != null) n++
                    Thread.sleep(3)
                }
                savedVersion++
                showVariants = false
                infoMessage = "$n testvér elmentve a „Mentett szelvények” közé (nincs feladva)."
            }
        )
    }

    // Rendszerszelvény-tervező
    if (showPlanner && draft.size >= SystemBets.MIN_LEGS) {
        val startUnit = if (activeSystem != null && stake > 0) (stake / SystemBets.countBets(draft.size, activeSystem.sizes, SystemBets.bankerMask(activeBankers)).coerceAtLeast(1)) else 200
        SystemPlannerDialog(
            legs = draft,
            initial = planOk ?: activeSystem?.let { SystemBets.Plan(it.name, it.sizes) },
            initialUnit = startUnit,
            onDismiss = { showPlanner = false },
            onApply = { plan, unit ->
                customPlan = plan
                selectedSystem = plan.name
                stakeText = (unit * SystemBets.countBets(draft.size, plan.sizes, SystemBets.bankerMask(plan.bankers))).toString()
                showPlanner = false
            }
        )
    }

    // Mentett szelvény típusának átállítása (fejléc jelvényére koppintva): kötés ↔ rendszer, egységtéttel
    SlipTypeEdit.target?.let { target ->
        val tn = target.legs.size
        @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
        val tBankers: List<Int> = (target.systemBankers as List<Int>?) ?: emptyList()
        SystemPlannerDialog(
            legs = target.legs,
            initial = if (target.isSystem) SystemBets.Plan(target.system.orEmpty(), target.systemSizes, tBankers) else SystemBets.Plan("Kötés", listOf(tn)),
            initialUnit = if (target.isSystem) target.unitStake.toInt().coerceAtLeast(1) else target.stake.coerceAtLeast(1),
            onDismiss = { SlipTypeEdit.target = null },
            onApply = { plan, unit ->
                val plainKotes = plan.bankers.isEmpty() && plan.sizes == listOf(tn)
                val bets = SystemBets.countBets(tn, plan.sizes, SystemBets.bankerMask(plan.bankers)).coerceAtLeast(1)
                val updated = if (plainKotes) {
                    target.copy(system = null, systemSizes = emptyList(), systemBankers = emptyList(), stake = unit)
                } else {
                    target.copy(system = plan.name, systemSizes = plan.sizes, systemBankers = plan.bankers, stake = unit * bets)
                }
                store.replace(updated)
                SlipTypeEdit.target = null
                localVersion++
                android.widget.Toast.makeText(context, "Átállítva: ${slipTypeTag(updated)} · ${slipTypeSub(updated)}", android.widget.Toast.LENGTH_LONG).show()
            }
        )
    }

    // Szelvény-szimuláció
    simSlip?.let { target ->
        SlipSimDialog(
            legs = target.legs,
            stake = target.stake,
            combinedOdd = target.combinedOdd,
            matches = matches,
            title = target.name ?: ("Szelvény · ${target.legs.size} láb"),
            placed = true,
            system = target.isSystem,
            onDismiss = { simSlip = null }
        )
    }
    if (simDraft && draft.isNotEmpty()) {
        SlipSimDialog(
            legs = draft,
            stake = stake,
            combinedOdd = combinedOdd,
            matches = matches,
            title = "Szelvényépítő · ${draft.size} láb",
            placed = false,
            system = sysCalc != null,
            onDismiss = { simDraft = false }
        )
    }

    // Kiszállás rögzítése
    cashOutTarget?.let { target ->
        CashOutDialog(
            slip = target,
            estimate = com.example.tippscores.domain.CashOut.estimate(target, legNowStates(target, matches)),
            colors = colors,
            onConfirm = { amount ->
                store.setCashOut(target.id, amount)
                cashOutTarget = null
                changed()
            },
            onDismiss = { cashOutTarget = null }
        )
    }

    // Kézi végeredmény
    resultTarget?.let { (resSlip, resLeg) ->
        ManualResultDialog(
            leg = resLeg,
            colors = colors,
            onConfirm = { h, a, homeCorners, awayCorners, homeCards, awayCards, htHome, htAway ->
                store.setLegResult(resSlip.id, resLeg.matchId, h, a, homeCorners, awayCorners, homeCards, awayCards, htHome, htAway)
                resultTarget = null
                changed()
            },
            onOutcome = { won ->
                store.setLegOutcome(resSlip.id, resLeg, won)
                resultTarget = null
                changed()
            },
            onDismiss = { resultTarget = null }
        )
    }

    // Érvénytelen láb megerősítése
    voidTarget?.let { (voidSlip, voidLeg) ->
        VoidLegDialog(
            leg = voidLeg,
            colors = colors,
            onConfirm = {
                store.setLegVoid(voidSlip.id, voidLeg.matchId, true)
                voidTarget = null
                changed()
            },
            onDismiss = { voidTarget = null }
        )
    }

    // Meccs mini kártya
    infoTarget?.let { leg ->
        LegInfoDialog(leg = leg, matches = matches, colors = colors, onDismiss = { infoTarget = null })
    }

    // Meccsjegyzet szerkesztése
    noteTarget?.let { leg ->
        NoteDialog(
            title = "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
            initial = notes[leg.matchId].orEmpty(),
            onSave = { text ->
                noteStore.set(leg.matchId, text)
                noteVersion++
                noteTarget = null
            },
            onDismiss = { noteTarget = null }
        )
    }

    // Győztes pillanat
    celebrateSlip?.let { won ->
        CelebrationDialog(
            slip = won,
            onShare = {
                shareSlip(context, won.legs, won.stake, "Nyertes szelvény: +" + money(won.profit ?: 0.0))
            },
            onDismiss = { celebrateSlip = null }
        )
    }
    }
    }
}

@Composable
private fun LegRow(leg: SlipLeg, colors: AppColorScheme, onRemove: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.statusChipBackground)
            .tierStripe(
                when (leg.won) {
                    true -> Good
                    false -> Bad
                    null -> Color.Transparent
                }
            )
            .padding(start = 13.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val mark = when (leg.won) {
            true -> "✓"
            false -> "✗"
            null -> "•"
        }
        Text(
            mark,
            modifier = Modifier.width(18.dp),
            color = androidx.compose.animation.animateColorAsState(
                when (leg.won) {
                    true -> Good
                    false -> Bad
                    null -> Pending
                },
                tween(300),
                label = "legMark"
            ).value,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                leg.label,
                color = colors.primaryText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            )
            Text(
                "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}" + (leg.score?.let { "  ($it)" } ?: ""),
                color = colors.tertiaryText,
                fontSize = 12.sp
            )
        }
        Text(
            fmt(leg.odd),
            color = colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
        if (onRemove != null) {
            Text(
                "✕",
                modifier = Modifier
                    .clickable(onClick = onRemove)
                    .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                color = colors.secondaryText,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun PlacedSlipCard(
    slip: Slip,
    matches: List<Match>,
    colors: AppColorScheme,
    expanded: Boolean,
    notes: Map<String, String>,
    onNote: (SlipLeg) -> Unit,
    onInfo: (SlipLeg) -> Unit,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onCashOut: () -> Unit,
    onUndoCashOut: () -> Unit,
    onSimulate: () -> Unit = {},
    onVoidLeg: (SlipLeg, Boolean) -> Unit,
    onManualResult: (SlipLeg, Boolean) -> Unit,
    onFixResult: (SlipLeg, Boolean) -> Unit = { _, _ -> },
    dayOffset: Int = 0,
    folded: Boolean = false,
    onFold: () -> Unit = {}
) {
    val status = slip.status
    // Az élő szöglet-/lapszám frissülésekor (version) a szelvény állása újraszámolódik
    val countsVersion = com.example.tippscores.domain.LiveCountsCache.version
    val states = remember(slip, matches, countsVersion) { legNowStates(slip, matches) }
    val now = remember(slip, states) { com.example.tippscores.domain.SlipNow.evaluate(slip, states) }
    val next = remember(slip, matches, dayOffset) { nextEvent(slip, matches, dayOffset = dayOffset) }
    val insight = remember(slip, matches, countsVersion) { com.example.tippscores.domain.SlipLiveInsights.compute(slip, matches) }
    val accent = androidx.compose.animation.animateColorAsState(
        moodColor(now.mood),
        tween(500),
        label = "ticketMood"
    ).value

    val detailBody: @Composable (Modifier) -> Unit = { bodyModifier ->
        Column(modifier = bodyModifier) {
                if (skinOn()) SkinSummaryBlock(slip, matches, now, next, colors)
                else SlipSummaryBlock(slip = slip, matches = matches, now = now, next = next, colors = colors)
                if (status == SlipStatus.OPEN && !slip.isCashedOut) {
                    if (insight.anyLive) SlipStageButton(slip, Modifier.padding(top = 8.dp))
                    SlipLivePanel(slip = slip, insight = insight, matches = matches, colors = colors)
                }
                com.example.tippscores.domain.WhatIf.forSlip(slip)?.let {
                    Spacer(Modifier.height(8.dp))
                    WhatIfNote(it, colors)
                }

                if (expanded) {
                    Spacer(Modifier.height(6.dp))
                    slip.legs.forEachIndexed { index, leg ->
                        if (skinOn()) {
                            Text(
                                "${index + 1}. ${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
                                modifier = Modifier.padding(top = 8.dp),
                                color = colors.primaryText,
                                fontFamily = slipSkinFont(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        } else {
                            TicketLegRow(index = index + 1, leg = leg, matches = matches, colors = colors, onRemove = null)
                        }
                        if (leg.won != null && !leg.voided) (leg.why ?: closedWhy(leg))?.let {
                            Text(
                                it, modifier = Modifier.padding(start = 24.dp, top = 4.dp, bottom = 2.dp), color = if (leg.won == true) Good else Bad,
                                fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold
                            )
                        }
                        // Kezdőcsapat-korrekció: ha a kezdők miatt változott a tipp esélye
                        if (leg.won == null) com.example.tippscores.data.local.LineupImpactStore.get(androidx.compose.ui.platform.LocalContext.current, leg.matchId, leg.market, leg.outcome)?.let { (b, a) ->
                            val big = kotlin.math.abs(a - b) >= 0.03
                            Text(
                                "Kezdők: ${Math.round(b * 100)}% → ${Math.round(a * 100)}%" + if (!big) " (nincs érdemi változás)" else "",
                                modifier = Modifier.padding(start = 24.dp, top = 2.dp, bottom = 2.dp), color = if (!big) colors.secondaryText else if (a < b) Bad else Good,
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                            )
                        }
                        LegNoteLine(notes[leg.matchId], colors, onInfo = { onInfo(leg) }) { onNote(leg) }
                        if (leg.voided) {
                            Row(
                                modifier = Modifier.padding(start = 24.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "↩ Érvénytelen láb (1,00)",
                                    color = colors.secondaryText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (!slip.isCashedOut) {
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        "Visszavonás",
                                        modifier = Modifier.clickable { onVoidLeg(leg, false) },
                                        color = skinAccent(Accent, colors),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        } else if (leg.won == null && !slip.isCashedOut) {
                            Row(
                                modifier = Modifier.padding(start = 24.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "↩ Érvénytelen a meccs?",
                                    modifier = Modifier.clickable { onVoidLeg(leg, true) },
                                    color = colors.tertiaryText,
                                    fontSize = 12.sp
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    if (com.example.tippscores.domain.BetMarkets.byHand(leg.market, leg.outcome)) "✎ Bejött vagy nem?" else "✎ Eredmény megadása",
                                    modifier = Modifier.clickable { onManualResult(leg, true) },
                                    color = skinAccent(Accent, colors),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        } else if (leg.won != null && !slip.isCashedOut) {
                            // Utólag bármelyik tipp javítható; a kézi javítás visszavonható, és akkor újra az adatból zárul
                            Row(
                                modifier = Modifier.padding(start = 24.dp, top = 4.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (leg.manualResult) "✎ Kézzel:" else "✎ Javítás:",
                                    color = colors.secondaryText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    if (leg.won == true) "✓ Bejött" else "Bejött",
                                    modifier = Modifier.clickable { if (leg.won != true || !leg.manualResult) onFixResult(leg, true) }.padding(vertical = 6.dp),
                                    color = if (leg.won == true) Good else skinAccent(Accent, colors),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    if (leg.won == false) "✗ Nem jött be" else "Nem jött be",
                                    modifier = Modifier.clickable { if (leg.won != false || !leg.manualResult) onFixResult(leg, false) }.padding(vertical = 6.dp),
                                    color = if (leg.won == false) Bad else skinAccent(Accent, colors),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (leg.manualResult) {
                                    Spacer(Modifier.width(14.dp))
                                    Text(
                                        "Automatikus",
                                        modifier = Modifier.clickable { onManualResult(leg, false) }.padding(vertical = 6.dp),
                                        color = colors.secondaryText,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        if (leg.won == null) {
                            val m = matches.firstOrNull { it.id == leg.matchId }
                            val h = m?.homeScore
                            val a = m?.awayScore
                            if (m != null && h != null && a != null && (m.isLive || com.example.tippscores.data.local.TipStore.isFinishedStatus(m.status))) {
                                val liveRec = com.example.tippscores.domain.LiveCountsCache.get(leg.matchId)
                                val st = SlipLive.state(
                                    leg.market, leg.outcome, h, a,
                                    com.example.tippscores.data.local.TipStore.isFinishedStatus(m.status),
                                    liveRec
                                )
                                val minuteNow = com.example.tippscores.domain.CountTracks.minuteOf(m.status)
                                // Gól a meccsen: a labda átrepül a sor alatt
                                val goalPulse = rememberGoalPulse(m.id, h, a)
                                if (goalPulse > 0 && com.example.tippscores.data.local.LookPrefs.goalFx) GoalBurst(
                                    goalPulse, when (st) { LegLive.WON, LegLive.WINNING -> true; LegLive.LOST, LegLive.LOSING -> false; else -> null },
                                    Modifier.fillMaxWidth().padding(start = 24.dp).height(34.dp)
                                )
                                // Darabszámnál nem „vesztésre áll”, hanem az ütem szerinti állás
                                val pace = if (m.isLive && st != LegLive.LOST) com.example.tippscores.domain.CountTracks.status(
                                    leg.market, leg.outcome, leg.homeTeam, leg.awayTeam, h, a, liveRec, minuteNow
                                ) else null
                                Text(
                                    "⚡ $h–$a (${m.status})" + ((pace?.first ?: st?.label)?.let { " • $it" } ?: ""),
                                    modifier = Modifier.padding(start = 24.dp, top = 2.dp, bottom = 2.dp),
                                    color = if (pace != null) when (pace.second) {
                                        com.example.tippscores.domain.CountTrack.State.DONE, com.example.tippscores.domain.CountTrack.State.GOOD -> Good
                                        com.example.tippscores.domain.CountTrack.State.BEHIND -> Color(0xFFB86E00)
                                        com.example.tippscores.domain.CountTrack.State.LOST -> Bad
                                        com.example.tippscores.domain.CountTrack.State.UNKNOWN -> colors.secondaryText
                                    } else when (st) {
                                        LegLive.WON, LegLive.WINNING -> Good
                                        LegLive.LOST, LegLive.LOSING -> Bad
                                        else -> colors.secondaryText
                                    },
                                    fontSize = if (pace != null) 14.sp else 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (com.example.tippscores.domain.BetMarkets.needsStats(leg.market, leg.outcome)) {
                                    CountTrackBars(com.example.tippscores.domain.CountTracks.of(leg.market, leg.outcome, leg.homeTeam, leg.awayTeam, liveRec, minuteNow), colors)
                                    // Csak az, ami a tipphez tartozik: les vagy szabálytalanság alatt nincs szöglet és lap. Az ütem a sáv alatt áll
                                    val corner = com.example.tippscores.domain.CountTracks.hasCorner(leg.market, leg.outcome)
                                    val card = com.example.tippscores.domain.CountTracks.hasCard(leg.market, leg.outcome)
                                    val extra = if (liveRec == null) "Az élő számok betöltése folyamatban…" else listOfNotNull(
                                        com.example.tippscores.domain.LiveCounts.summary(liveRec, corner, card),
                                        if (corner || card) com.example.tippscores.domain.LivePressure.describe(leg.matchId, leg.homeTeam, leg.awayTeam) else null
                                    ).joinToString("\n")
                                    if (extra.isNotEmpty()) Text(
                                        extra,
                                        modifier = Modifier.padding(start = 24.dp, bottom = 2.dp),
                                        color = colors.secondaryText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                        if (leg.won == null && status == SlipStatus.OPEN && !slip.isCashedOut) {
                            insight.legs.getOrNull(index)?.let {
                                // A számláló sávja már kiírta, hol tart és mennyi kell még
                                val counted = it.live && com.example.tippscores.domain.CountTracks.covers(leg.market, leg.outcome)
                                LegInsightLine(if (counted) it.copy(need = null) else it, colors)
                            }
                        }
                    }

                    if (!skinOn()) TicketTotals(
                        combinedOdd = slip.combinedOdd,
                        stake = slip.stake,
                        legCount = slip.legs.size,
                        bindingLabel = if (slip.isSystem) "${slip.system} (${slip.betCount} fogadás × ${money(slip.unitStake)})" else null,
                        colors = colors,
                        possibleLabel = when (status) {
                            SlipStatus.OPEN -> "Lehetséges nyeremény"
                            SlipStatus.WON -> "Nyeremény"
                            SlipStatus.LOST -> "Veszteség"
                        },
                        possibleValue = when (status) {
                            SlipStatus.OPEN -> money(slip.stake * slip.combinedOdd)
                            SlipStatus.WON -> "+" + money(slip.profit ?: 0.0)
                            SlipStatus.LOST -> "−" + money(slip.stake.toDouble())
                        }
                    )
                }

                Spacer(Modifier.height(12.dp))
                val context = LocalContext.current
                SlipPictureButton(slip.id)
                SlipActionRow(
                    colors = colors,
                    expanded = expanded,
                    onToggle = onToggle,
                    onCopy = onCopy,
                    onEdit = onEdit,
                    onShare = {
                        shareSlip(
                            context,
                            slip.legs,
                            slip.stake,
                            when (status) {
                                SlipStatus.OPEN -> "Nyitott szelvény"
                                SlipStatus.WON -> "Nyertes szelvény: +" + money(slip.profit ?: 0.0)
                                SlipStatus.LOST -> "Vesztes szelvény"
                            },
                            slip.name?.let { "🧾 $it" } ?: "🧾 Szelvényem",
                            if (status == SlipStatus.OPEN && !slip.isCashedOut) insight.chance else null
                        )
                    },
                    onDelete = onDelete
                )
                if (status == SlipStatus.OPEN && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.PR_SLIPSIM)) {
                    Spacer(Modifier.height(6.dp))
                    val simChance = if (!slip.isCashedOut) rememberSlipSimChance(slip, matches) else null
                    SlipPill(
                        if (simChance != null) "🎲 Szimulált esély: " + String.format(java.util.Locale.US, "%.1f", simChance * 100).replace('.', ',') + "% · részletek"
                        else "🎲 Szimuláld a szelvényt",
                        Color(0xFF7C3AED), Modifier.fillMaxWidth(), onSimulate
                    )
                }
                if (status == SlipStatus.OPEN) {
                    Spacer(Modifier.height(6.dp))
                    SlipPill("💰 Kiszálltam az irodánál", Color(0xFFD97706), Modifier.fillMaxWidth(), onCashOut)
                } else if (slip.isCashedOut) {
                    Spacer(Modifier.height(6.dp))
                    SlipPill("↩ Kiszállás visszavonása", Color(0xFFD97706), Modifier.fillMaxWidth(), onUndoCashOut)
                }
            }
    }
    val cardStyle = com.example.tippscores.data.local.SlipCardStyle.style
    if (cardStyle != 0) {
        SlipStyledCard(
            style = cardStyle,
            slip = slip,
            matches = matches,
            colors = colors,
            now = now,
            legStates = states,
            next = next,
            chance = if (status == SlipStatus.OPEN && !slip.isCashedOut) insight.chance else null,
            folded = folded,
            onFold = onFold,
            detail = detailBody
        )
    } else {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = TicketEdgeShape(),
        color = colors.cardBackground,
        shadowElevation = 5.dp
    ) {
        Column(modifier = Modifier.animateContentSize()) {
            // Színes jegyfej: a szelvény hangulata (jó állás / vegyes / veszélyben / vár / nyert / vesztes)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onFold() }
                    .ticketHeaderBackground(com.example.tippscores.data.local.SlipHeaderColor.resolve(slip.headerColor, accent) ?: accent)
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = if (folded) 14.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        slip.name ?: ("SZELVÉNY #" + slip.id.takeLast(5).uppercase()),
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        letterSpacing = if (slip.name == null) 1.5.sp else 0.sp,
                        maxLines = 1
                    )
                    Text(
                        SimpleDateFormat("yyyy.MM.dd. HH:mm", Locale.getDefault()).format(Date(slip.createdAt)) +
                            (if (slip.name != null) "  •  #" + slip.id.takeLast(5).uppercase() else "") +
                            (slip.bookmaker?.let { "  •  $it" } ?: "") +
                            slip.tags.joinToString("") { "  #$it" },
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                // Lezárt szelvénynél az eredmény nagyban a fejben, alatta a felirat
                Column(horizontalAlignment = Alignment.End) {
                    if (status != SlipStatus.OPEN) {
                        Text(
                            signedFt(slip.profit ?: 0.0),
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            maxLines = 1
                        )
                    }
                    Text(
                        if (slip.isCashedOut) "KISZÁLLT" else now.mood.label,
                        color = Color.White.copy(alpha = if (status == SlipStatus.OPEN) 1f else 0.85f),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (status == SlipStatus.OPEN) 12.sp else 12.sp,
                        letterSpacing = if (status == SlipStatus.OPEN) 0.sp else 1.sp
                    )
                    // a szelvény tétje (mennyiért van feladva)
                    Text(
                        "Tét: " + money(slip.stake.toDouble()),
                        color = Color.White.copy(alpha = 0.85f),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                Text(
                    if (folded) "▼" else "▲",
                    modifier = Modifier.padding(start = 10.dp),
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp
                )
            }

            if (!folded) detailBody(Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 20.dp))
        }
    }
    }
}

@Composable
private fun BankrollCard(
    store: BankrollStore,
    slips: List<Slip>,
    version: Int,
    onChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    var expanded by remember { mutableStateOf(false) }

    val bankroll = remember(version, slips) { BankrollStore.current(store.effectiveInitial, slips) }
    val dayStaked = BankrollStore.staked(slips, 1)
    val weekStaked = BankrollStore.staked(slips, 7)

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
                Column(modifier = Modifier.weight(1f)) {
                    Text("💰 Bankroll", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        if (store.configured) {
                            "Keret: ${money(bankroll)} • 24 órában feltéve: ${money(dayStaked.toDouble())}" +
                                (if (store.dailyLimit > 0) " / ${money(store.dailyLimit.toDouble())}" else "") +
                                " • 7 napban: ${money(weekStaked.toDouble())}" +
                                (if (store.weeklyLimit > 0) " / ${money(store.weeklyLimit.toDouble())}" else "")
                        } else {
                            "Állíts be keretet és limiteket a tétjavaslathoz."
                        },
                        color = colors.secondaryText,
                        fontSize = 12.sp
                    )
                }
                Text(if (expanded) "▲" else "▼", color = colors.tertiaryText, fontSize = 12.sp)
            }

            if (expanded) {
                var initial by remember(version) { mutableStateOf(store.initialBankroll.takeIf { it > 0 }?.toString().orEmpty()) }
                var daily by remember(version) { mutableStateOf(store.dailyLimit.takeIf { it > 0 }?.toString().orEmpty()) }
                var weekly by remember(version) { mutableStateOf(store.weeklyLimit.takeIf { it > 0 }?.toString().orEmpty()) }

                Spacer(Modifier.height(8.dp))
                LimitField("Induló keret (Ft)", initial) {
                    initial = it
                    store.initialBankroll = it.toIntOrNull() ?: 0
                    onChanged()
                }
                Spacer(Modifier.height(6.dp))
                LimitField("Napi tétlimit (Ft, üres = nincs)", daily) {
                    daily = it
                    store.dailyLimit = it.toIntOrNull() ?: 0
                    onChanged()
                }
                Spacer(Modifier.height(6.dp))
                LimitField("Heti tétlimit (Ft, üres = nincs)", weekly) {
                    weekly = it
                    store.weeklyLimit = it.toIntOrNull() ?: 0
                    onChanged()
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = colors.divider)
                Spacer(Modifier.height(8.dp))
                BankrollTxSection(colors = colors, onChanged = onChanged)

                Spacer(Modifier.height(10.dp))
                Text("Tétjavaslat szorzója", color = colors.secondaryText, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.25f to "Negyed Kelly (óvatos)", 0.5f to "Fél Kelly").forEach { (v, label) ->
                        Surface(
                            modifier = Modifier.clickable {
                                store.kellyFraction = v
                                onChanged()
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (store.kellyFraction == v) Accent else colors.chipBackground
                        ) {
                            Text(
                                label,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                color = if (store.kellyFraction == v) Color.White else colors.secondaryText,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                Text(
                    "A javasolt tét a modell és a piac átlagos esélyéből számolt, törtrésszel vett Kelly-tét, " +
                        "legfeljebb a keret 5%-a. Ez nem garancia, és nem pénzügyi tanács.",
                    modifier = Modifier.padding(top = 6.dp),
                    color = colors.tertiaryText,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun LimitField(label: String, value: String, onValue: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValue(it.filter { c -> c.isDigit() }.take(8)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(label, fontSize = 12.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
}

@Composable
private fun SummaryLine(
    label: String,
    value: String,
    colors: AppColorScheme,
    valueColor: Color? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 3.dp)
    ) {
        Text(label, modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 12.sp)
        Text(
            value,
            color = valueColor ?: colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

/** A régebben lezárt tippeknél a végeredményből, ahol az elég hozzá. */
private fun closedWhy(leg: SlipLeg): String? {
    if (leg.manualResult) return null
    val (h, a) = leg.score?.let { com.example.tippscores.domain.LiveModel.parseScore(it.replace('–', '-')) } ?: return null
    return com.example.tippscores.domain.CloseReason.of(leg.market, leg.outcome, leg.homeTeam, leg.awayTeam, h, a, null)?.takeIf { '?' !in it }
}

private fun fmt(value: Double): String = String.format(Locale.US, "%.2f", value)

private fun pct(value: Double): String =
    if (value < 0.01) "<1%" else "${(value * 100).roundToInt()}%"

private fun money(value: Double): String =
    String.format(Locale.US, "%,d", value.roundToInt()).replace(',', ' ') + " Ft"

/** A szelvényt képként megosztja (készülő és leadott szelvény is). */
private fun shareSlip(
    context: android.content.Context,
    legs: List<SlipLeg>,
    stake: Int,
    status: String?,
    title: String = "🧾 Szelvényem",
    /** Nyitott szelvénynél a bejövetel esélye (0–1); null = nem kerül a képre. */
    chance: Double? = null
) {
    val odd = legs.fold(1.0) { acc, leg -> acc * leg.odd }

    val rows = mutableListOf<CardRow>()
    legs.forEach { leg ->
        rows += CardRow(
            label = leg.label,
            value = fmt(leg.odd),
            accent = when (leg.won) {
                true -> android.graphics.Color.parseColor("#4ADE80")
                false -> android.graphics.Color.parseColor("#F87171")
                null -> null
            },
            sub = "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}" + (leg.score?.let { "  ($it)" } ?: "")
        )
    }
    rows += CardRow("Kombinált szorzó", fmt(odd), strong = true)
    if (chance != null) {
        rows += CardRow(
            "Szelvény esélye",
            pct(chance),
            accent = android.graphics.Color.parseColor(
                when {
                    chance >= 0.6 -> "#4ADE80"
                    chance >= 0.35 -> "#FBBF24"
                    else -> "#F87171"
                }
            ),
            sub = "Becslés a szorzókból és az élő állásból",
            strong = true
        )
    }
    if (stake > 0) {
        rows += CardRow("Tét", money(stake.toDouble()))
        rows += CardRow("Lehetséges nyeremény", money(stake * odd), strong = true)
    }

    ShareCard.share(
        context = context,
        title = title,
        subtitle = status ?: "${legs.size} tipp",
        rows = rows
    )
}
