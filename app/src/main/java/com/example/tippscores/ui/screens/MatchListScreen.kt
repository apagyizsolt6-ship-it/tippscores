package com.example.tippscores.ui.screens

import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.glassBackdrop
import androidx.compose.ui.graphics.compositeOver
import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.NavigationBarItemDefaults
import com.example.tippscores.ui.components.premiumTopBar
import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.Match
import com.example.tippscores.ui.components.LeagueHeader
import com.example.tippscores.ui.components.MatchRow
import com.example.tippscores.ui.theme.LocalAppColors
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// ============================================================
// ALSÓ NAVIGÁCIÓ FÜLEI
// ============================================================

private enum class BottomTab {
    ALL, LIVE, FAVORITES, LEAGUES, SLIP, FIB, TIPS, DASH, STATS
}

/** A Meccslista fül három nézete (Összes / Kedvencek / Bajnokságok). */
private fun BottomTab.isListMode(): Boolean =
    this == BottomTab.ALL || this == BottomTab.FAVORITES || this == BottomTab.LEAGUES

/** Az alsó sáv teljes képernyős fülei (nem a meccslista tartalmával). */
private fun BottomTab.isSection(): Boolean =
    this == BottomTab.SLIP || this == BottomTab.FIB || this == BottomTab.TIPS || this == BottomTab.DASH || this == BottomTab.STATS

private fun BottomTab.sectionKey(): String = when (this) {
    BottomTab.SLIP -> MainSection.SLIP
    BottomTab.FIB -> MainSection.FIB
    BottomTab.TIPS -> MainSection.TIPS
    BottomTab.DASH -> MainSection.DASH
    BottomTab.STATS -> MainSection.STATS
    BottomTab.LIVE -> MainSection.LIVE
    else -> MainSection.LIST
}

private fun BottomTab.sectionTitle(): String = when (this) {
    BottomTab.SLIP -> "🎟 Szelvény"
    BottomTab.FIB -> "🔢 Fibonacci"
    BottomTab.TIPS -> "💎 Tippek"
    BottomTab.DASH -> "📊 Egyenleg"
    BottomTab.STATS -> "📈 Statisztika"
    else -> "⚽ Foci"
}

private fun tabForKey(key: String): BottomTab = when (key) {
    MainSection.SLIP -> BottomTab.SLIP
    MainSection.FIB -> BottomTab.FIB
    MainSection.TIPS -> BottomTab.TIPS
    MainSection.DASH -> BottomTab.DASH
    MainSection.STATS -> BottomTab.STATS
    MainSection.LIVE -> BottomTab.LIVE
    else -> BottomTab.ALL
}

private fun groupKey(match: Match): String =
    "${match.leagueCountry}|${match.leagueName}"

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MatchListScreen(
    matches: List<Match>,
    errorMessage: String?,
    isLoading: Boolean,
    statpalKey: String,
    selectedOffset: Int,
    featuredAdditions: Set<String>,
    featuredRemovals: Set<String>,
    darkMode: Boolean,
    goalNotificationsEnabled: Boolean,
    onRefresh: () -> Unit,
    onDateSelected: (Int) -> Unit,
    onSaveKeys: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleFollowTeam: (String) -> Unit,
    onToggleFeaturedLeague: (String, Boolean, Boolean) -> Unit,
    onDarkModeChange: (Boolean) -> Unit,
    onGoalNotificationsChange: (Boolean) -> Unit,
    realtimeGoalEnabled: Boolean = false,
    onRealtimeGoalChange: (Boolean) -> Unit = {},
    onMatchClick: (String) -> Unit,
    lastUpdated: String? = null,
    onLeagueClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onOpenTips: () -> Unit = {},
    onOpenCalendar: () -> Unit = {},
    standingsRepository: com.example.tippscores.data.repository.StandingsRepository? = null,
    onTeamClick: (String, String) -> Unit = { _, _ -> },
    // Igaz, ha egy másik képernyő takarja a listát (ilyenkor nem kezeli a Vissza gombot, nem frissít).
    isCovered: Boolean = false,
    // Az alsó sáv új fülei (Szelvény, Tippek, Áttekintő, Statisztika) tartalma: (fül-kulcs, fülváltás, meccs megnyitása)
    sectionContent: @Composable (String, (String) -> Unit, (String) -> Unit) -> Unit = { _, _, _ -> },
    // Más nap meccseinek betöltése (a kártyás főképernyő Befejezett fülén a tegnapi meccsekhez)
    dayLoader: (suspend (Int, Boolean) -> List<Match>)? = null
) {

    val colors = LocalAppColors.current

    var showSettingsDialog by
        remember {
            mutableStateOf(false)
        }

    var selectedTab by
        remember {
            mutableStateOf(BottomTab.ALL)
        }

    // Képről beolvasott szelvény mentése után a Szelvény fül nyílik meg
    val scanned = com.example.tippscores.ui.components.ScanSignal.saved
    LaunchedEffect(scanned) {
        if (scanned > com.example.tippscores.ui.components.ScanSignal.seenByList) {
            com.example.tippscores.ui.components.ScanSignal.seenByList = scanned
            selectedTab = BottomTab.SLIP
        }
    }

    val saveableStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    // Lista-nézet állapotok: állapot-szűrő, Élő rendezés, ugrás, szorzók és kompakt nézet
    val viewContext = androidx.compose.ui.platform.LocalContext.current
    com.example.tippscores.data.local.UiLayout.ensureLoaded(viewContext)
    com.example.tippscores.ui.theme.CardHomeSettings.ensureLoaded(viewContext)
    val newStyle = CardHomeSettings.isNew
    val newHome = newStyle && (selectedTab == BottomTab.ALL || selectedTab == BottomTab.LEAGUES)
    // Színes kinézet: saját időrendi meccslista (Hátralévő / Élő), kerek alsó sáv, Több menü
    val colorStyle = CardHomeSettings.isColor
    val colorHome = colorStyle && (selectedTab == BottomTab.ALL || selectedTab == BottomTab.LIVE)
    var colorMore by remember { mutableStateOf(false) }
    // Prémium: húzogatós tippelés és tipp-automata
    var showSwipe by remember { mutableStateOf(false) }
    var showSlot by remember { mutableStateOf(false) }
    var showRecipe by remember { mutableStateOf(false) }
    var showBomb by remember { mutableStateOf(false) }
    // Gólfigyelő: csempe-villanás és gólkommentátor
    com.example.tippscores.ui.components.GoalWatcher(matches)
    // Indító animáció kipróbálása: a beállítások bezárulnak, hogy látszódjon
    LaunchedEffect(com.example.tippscores.data.local.SplashChoice.preview) {
        if (com.example.tippscores.data.local.SplashChoice.preview >= 0) showSettingsDialog = false
    }
    androidx.activity.compose.BackHandler(enabled = colorStyle && colorMore) { colorMore = false }
    val cardHome = CardHomeSettings.isCard && !newStyle && !colorStyle && selectedTab == BottomTab.ALL
    var showTabColor by remember { mutableStateOf(false) }
    var showTabEdit by remember { mutableStateOf(false) }
    var statusFilter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(com.example.tippscores.domain.ListStatus.ALL) }
    var liveSort by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(com.example.tippscores.domain.LiveSort.LEAGUE) }
    // Élő fül: igaz = az összes élő meccs szorzója egy áttekintőben (meccslista helyett)
    var liveOddsMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var jumpTick by remember { mutableStateOf(0) }
    var marksVersion by remember { mutableStateOf(0) }
    var showOdds by remember { mutableStateOf(com.example.tippscores.data.local.ListViewPrefs.showOdds(viewContext)) }
    var compactRows by remember { mutableStateOf(com.example.tippscores.data.local.ListViewPrefs.compact(viewContext)) }
    // A kártyás és az új főképernyőn mindig vannak szorzók; a kapcsoló a klasszikus listáé
    val oddsOn = showOdds || cardHome || newHome || colorHome
    val oddsVersion = com.example.tippscores.data.repository.ListOddsService.version

    // Jelvények az alsó sávon: a szelvény-piszkozat tippjei + nyitott szelvények, és az élő meccsek száma.
    val badgeContext = androidx.compose.ui.platform.LocalContext.current
    val badges by androidx.compose.runtime.produceState(
        initialValue = 0 to 0, matches, selectedTab, isCovered, marksVersion
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            try {
                val store = com.example.tippscores.data.local.SlipStore(badgeContext)
                val labels = com.example.tippscores.data.local.FibStore(badgeContext).all().map { it.label }
                val open = store.slips().filter { it.status == com.example.tippscores.data.local.SlipStatus.OPEN }
                val fibOpen = open.count { s -> labels.any { l -> com.example.tippscores.domain.FibSeries.matches(s, l) } }
                (store.draft().size + open.size - fibOpen) to fibOpen
            } catch (_: Exception) {
                0 to 0
            }
        }
    }
    val slipBadge = badges.first
    val fibBadge = badges.second
    val liveBadge = matches.count { it.isLive }

    // A sorok jelzései: nyitott szelvényen, értékes tipp, kitűzött; és a nyitott szelvények az Élő összefoglalóhoz
    val openSlipsForList by androidx.compose.runtime.produceState(
        initialValue = emptyList<com.example.tippscores.data.local.Slip>(), matches, marksVersion
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            try {
                com.example.tippscores.data.local.SlipStore(badgeContext).slips()
                    .filter { it.status == com.example.tippscores.data.local.SlipStatus.OPEN }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    // Az elbukott tippes meccsek (pl. 1:1-re tettél, de már 2-0) kimaradnak a listából – minden stílusban
    val deadIds by androidx.compose.runtime.produceState(
        initialValue = emptySet<String>(), matches, marksVersion,
        com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.HIDE_DEAD)
    ) {
        value = if (!com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.HIDE_DEAD)) emptySet()
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            try {
                com.example.tippscores.domain.DeadLeg.hiddenIds(matches, com.example.tippscores.data.local.SlipStore(badgeContext).slips())
            } catch (_: Exception) {
                emptySet()
            }
        }
    }
    val listMatches = remember(matches, deadIds) { if (deadIds.isEmpty()) matches else matches.filter { it.id !in deadIds } }
    val marks by androidx.compose.runtime.produceState(
        initialValue = emptyMap<String, com.example.tippscores.domain.RowMarks>(), matches, openSlipsForList, marksVersion
    ) {
        val slipsNow = openSlipsForList
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            try {
                com.example.tippscores.domain.ListMarks.compute(
                    matches = matches,
                    openSlips = slipsNow,
                    valueMatchIds = com.example.tippscores.data.repository.ValueScanService.cached(matches)
                        ?.tips.orEmpty().map { it.matchId }.toSet(),
                    pinnedIds = com.example.tippscores.data.local.PinnedMatchStore(badgeContext).all().map { it.id }.toSet(),
                    history = com.example.tippscores.data.local.OddsHistoryStore.all(badgeContext),
                    allSlips = com.example.tippscores.data.local.SlipStore(badgeContext).slips()
                )
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }
    val nowCal = remember(matches) { java.util.Calendar.getInstance() }

    var collapsedLeagues by
        remember {
            mutableStateOf(setOf<String>())
        }

    var leagueFilter by
        remember {
            mutableStateOf<String?>(null)
        }

    // Mentett Meccslista-nézetek (állapotszűrő + bajnokság)
    var savedViews by remember {
        mutableStateOf(
            try {
                com.example.tippscores.data.local.ListViewStore(viewContext).all()
            } catch (_: Exception) {
                emptyList()
            }
        )
    }

    // Csak a kiemelt (★) bajnokságok látszanak; a beállítás megmarad az app újraindítása után is.
    val uiContext = androidx.compose.ui.platform.LocalContext.current
    var onlyFeatured by
        remember {
            mutableStateOf(
                uiContext.getSharedPreferences("tippscores_ui", android.content.Context.MODE_PRIVATE)
                    .getBoolean("only_featured_leagues", false)
            )
        }

    var searchQuery by
        remember {
            mutableStateOf("")
        }

    // A rendszer Vissza gombja lépésenként visszavisz az alapnézethez:
    // keresés törlése -> bajnokság-szűrő törlése -> "Összes" fül -> mai nap.
    // Az alapnézetben a Vissza gomb kilép az appból.
    BackHandler(
        enabled = !isCovered && (
            searchQuery.isNotEmpty() ||
                leagueFilter != null ||
                selectedTab != BottomTab.ALL ||
                selectedOffset != 0
            )
    ) {
        when {
            searchQuery.isNotEmpty() -> searchQuery = ""
            leagueFilter != null -> leagueFilter = null
            selectedTab != BottomTab.ALL -> selectedTab = BottomTab.ALL
            else -> onDateSelected(0)
        }
    }

    // Másik képernyőről (pl. a meccs részleteiből) kért fülváltás
    val requestedTab = com.example.tippscores.ui.screens.TabRequest.pending
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            selectedTab = tabForKey(requestedTab)
            leagueFilter = null
            com.example.tippscores.ui.screens.TabRequest.pending = null
        }
    }

    // A frissítő ciklus mindig a legfrissebb listát és takart-állapotot lássa.
    val matchesNow by androidx.compose.runtime.rememberUpdatedState(matches)
    val coveredNow by androidx.compose.runtime.rememberUpdatedState(isCovered)

    // ========================================================
    // BEÁLLÍTÁSOK
    // ========================================================

    if (showTabEdit) {
        com.example.tippscores.ui.components.TabEditDialog(
            tab = if (colorStyle && colorMore) "NAV" else if (colorHome) "COLOR" else if (selectedTab.isListMode()) "LIST" else selectedTab.name,
            onDismiss = { showTabEdit = false }
        )
    }
    if (showTabColor) {
        com.example.tippscores.ui.components.TabColorDialog(
            tabKey = if (selectedTab == BottomTab.LEAGUES) "ALL" else selectedTab.name,
            onDismiss = { showTabColor = false }
        )
    }

    if (showSettingsDialog) {
        com.example.tippscores.ui.components.SettingsPage(
            statpalKey = statpalKey,
            onSaveKey = onSaveKeys,
            goalNotificationsEnabled = goalNotificationsEnabled,
            onGoalNotificationsChange = onGoalNotificationsChange,
            realtimeGoalEnabled = realtimeGoalEnabled,
            onRealtimeGoalChange = onRealtimeGoalChange,
            showOdds = showOdds,
            onShowOdds = { showOdds = it },
            compactRows = compactRows,
            onCompactRows = { compactRows = it },
            onDismiss = { showSettingsDialog = false }
        )
    }

    // ========================================================
    // KIVÁLASZTOTT DÁTUM
    // ========================================================

    val selectedDate =
        dateForOffset(
            selectedOffset
        )

    val selectedDateText =
        SimpleDateFormat(
            "yyyy. MMMM d.",
            Locale("hu", "HU")
        ).format(
            selectedDate.time
        )

    // Ha az Élő fülre váltunk, ugorjunk a mai napra (élő meccs
    // csak ma lehet), és onnantól 30 másodpercenként frissítsünk
    // automatikusan, amíg ezen a fülön vagyunk ÉS van élő meccs.
    LaunchedEffect(selectedTab) {
        if (selectedTab == BottomTab.LIVE) {
            if (selectedOffset != 0) {
                onDateSelected(0)
            }
            while (true) {
                delay(30_000)
                // Csak akkor frissítsünk, ha valóban vannak élő meccsek
                // (és ha egy másik képernyő nem takarja a listát)
                if (!coveredNow && matchesNow.any { it.isLive }) {
                    onRefresh()
                }
            }
        }
    }

    // Napváltáskor a korábban kiválasztott bajnokság-szűrő már
    // nem biztos, hogy értelmes (más meccsek vannak aznap) - töröljük.
    LaunchedEffect(selectedOffset) {
        leagueFilter = null
    }

    // ========================================================
    // SZŰRÉS: KERESÉS -> FÜL -> BAJNOKSÁG
    // ========================================================

    val searched = remember(listMatches, searchQuery) {
        smartSearchMatches(
            matches = listMatches,
            query = searchQuery
        )
    }

    val tabFiltered =
        remember(searched, selectedTab) {
            when (selectedTab) {
                BottomTab.LIVE -> searched.filter { it.isLive }
                BottomTab.FAVORITES -> searched.filter { it.isFavorite || it.isHomeTeamFollowed || it.isAwayTeamFollowed }
                else -> searched
            }
        }

    val leagueFiltered =
        remember(tabFiltered, leagueFilter) {
            leagueFilter?.let { filterKey ->
                tabFiltered.filter { groupKey(it) == filterKey }
            } ?: tabFiltered
        }

    val baseDisplayed =
        remember(leagueFiltered, onlyFeatured, leagueFilter, searchQuery, featuredRemovals, featuredAdditions) {
            if (onlyFeatured && leagueFilter == null && searchQuery.isBlank()) {
                leagueFiltered.filter {
                    val key = groupKey(it)
                    (it.presetOrder >= 0 && key !in featuredRemovals) || key in featuredAdditions
                }
            } else {
                leagueFiltered
            }
        }

    val hiddenByFeatured = leagueFiltered.size - baseDisplayed.size

    // Állapot-szűrő (Mind / Élő / Hamarosan / Befejezett / Nálam) az Összes és a Kedvencek nézetben
    val statusFilterActive =
        (selectedTab == BottomTab.ALL || selectedTab == BottomTab.FAVORITES) &&
            statusFilter != com.example.tippscores.domain.ListStatus.ALL
    val displayedMatches =
        remember(baseDisplayed, statusFilterActive, statusFilter, marks, nowCal, selectedOffset) {
            if (statusFilterActive) {
                com.example.tippscores.domain.ListFilter.apply(baseDisplayed, statusFilter, marks, nowCal, selectedOffset == 0)
            } else {
                baseDisplayed
            }
        }
    val statusCounts =
        remember(baseDisplayed, marks, nowCal, selectedOffset) {
            com.example.tippscores.domain.ListFilter.counts(baseDisplayed, marks, nowCal, selectedOffset == 0)
        }

    val visibleGroupKeys =
        remember(displayedMatches) { displayedMatches.map { groupKey(it) }.toSet() }

    // ========================================================
    // KIEMELT BAJNOKSÁGOK: RENDEZÉS + ÁLLAPOT
    //
    // A magyar ékezetes betűk (Á, É, Ö, Ő, Ü, Ű, stb.) a sima
    // szöveges rendezésnél a végére kerülnének - a Collator ezt
    // a magyar ábécének megfelelően kezeli.
    // ========================================================

    val hunCollator =
        remember {
            Collator.getInstance(Locale("hu", "HU"))
        }

    val hunComparator =
        remember(hunCollator) {
            Comparator<String> { a, b -> hunCollator.compare(a, b) }
        }

    fun isLeagueFeatured(key: String, presetOrder: Int): Boolean =
        (presetOrder >= 0 && key !in featuredRemovals) || (key in featuredAdditions)

    // A kedvenc (kiemelt) bajnokságok tabelláinak előtöltése: így a forma-pöttyök azonnal látszanak.
    // Csak a ma látható meccsek bajnokságai, legfeljebb 10, 1 mp-es közökkel. A tartós gyorsítótár és
    // a bajnoki szünet miatt a legtöbb esetben nem jár tényleges API-hívással.
    val prefetchContext = androidx.compose.ui.platform.LocalContext.current
    val prefetchIds = remember(matches, featuredAdditions, featuredRemovals) {
        matches
            .filter { it.status.isBlank() || !com.example.tippscores.data.local.TipStore.isFinishedStatus(it.status) }
            .filter { isLeagueFeatured(groupKey(it), it.presetOrder) }
            .mapNotNull { it.leagueId?.takeIf { id -> id.isNotBlank() } }
            .filter { id -> !com.example.tippscores.data.local.LeagueBlocklist.isBlocked(prefetchContext, id) }
            .distinct()
            .take(10)
    }

    LaunchedEffect(prefetchIds.joinToString(","), standingsRepository) {
        val repo = standingsRepository ?: return@LaunchedEffect
        for (id in prefetchIds) {
            try {
                com.example.tippscores.data.local.ApiCallBreakdown.tag("Tabella előtöltés (kedvencek)") {
                    repo.fetchStandings(id)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            kotlinx.coroutines.delay(1000)
        }
    }

    fun featuredSortBucket(key: String, presetOrder: Int): Int =
        when {
            isLeagueFeatured(key, presetOrder) && presetOrder >= 0 -> presetOrder
            isLeagueFeatured(key, presetOrder) -> 100
            else -> 200
        }

    fun sortLeagueGroups(
        groups: List<Pair<String, List<Match>>>
    ): List<Pair<String, List<Match>>> =
        groups.sortedWith(
            compareBy<Pair<String, List<Match>>> { (key, list) ->
                featuredSortBucket(key, list.first().presetOrder)
            }.thenBy(hunComparator) { it.first }
        )

    // 1 / X / 2 szorzók a sorokon: először a tárolt szorzótörténetből (nincs API-hívás), utána a
    // hiányzó bajnokságok egyesével (a kiemeltek és a „nálam” lévők előre). Csak látható listánál.
    val oddsKey = remember(matches) { matches.joinToString(",") { it.id }.hashCode() }
    LaunchedEffect(oddsKey, oddsOn, isCovered, selectedTab) {
        if (oddsOn && !isCovered && (selectedTab == BottomTab.ALL || selectedTab == BottomTab.FAVORITES || newHome || colorHome)) {
            val marksNow = marks
            val ordered = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                com.example.tippscores.data.repository.ListOddsService.seed(viewContext, matches)
                matches.sortedByDescending {
                    marksNow.containsKey(it.id) || isLeagueFeatured(groupKey(it), it.presetOrder)
                }
            }
            // Először a Tippmix / TippmixPRO szorzók (ha a családi szerver be van állítva), utána a hiányzó StatPal szorzók
            com.example.tippscores.data.repository.ListOddsService.loadTippmix(viewContext, ordered)
            com.example.tippscores.data.repository.ListOddsService.load(viewContext, ordered)
        }
    }

    // A Tippmix szorzók újrapróbálása: ami az első kérésnél még nem volt kint (vagy nem párosodott), 20 percenként újra megy
    LaunchedEffect(oddsKey, oddsOn, isCovered, selectedTab) {
        if (oddsOn && !isCovered && (selectedTab == BottomTab.ALL || selectedTab == BottomTab.FAVORITES || newHome || colorHome)) {
            while (true) {
                kotlinx.coroutines.delay(21 * 60 * 1000L)
                com.example.tippscores.data.repository.ListOddsService.loadTippmix(viewContext, matches)
            }
        }
    }

    // Előző szezonok letöltése a látható bajnokságokhoz (kiemeltek előre, hívásonként néhány): a modell előzetese
    LaunchedEffect(oddsKey) {
        if (!isCovered && matches.isNotEmpty()) {
            try {
                com.example.tippscores.data.local.SeasonHistoryStore.ensureLoaded(viewContext)
                val ids = matches
                    .sortedByDescending { isLeagueFeatured(groupKey(it), it.presetOrder) }
                    .mapNotNull { it.leagueId }
                    .distinct()
                com.example.tippscores.data.repository.SeasonHistoryService.refreshIfDue(viewContext, ids, maxLeagues = 3)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    // Egy meccssor kiegészítő adatai (jelvények, szorzók, visszaszámláló)
    fun rowExtrasFor(match: Match, leagueLabel: String?): com.example.tippscores.ui.components.RowExtras =
        com.example.tippscores.ui.components.RowExtras(
            marks = marks[match.id] ?: com.example.tippscores.domain.RowMarks(),
            oddsMove = if (oddsOn && oddsVersion >= 0) {
                com.example.tippscores.data.repository.ListOddsService.move(match.id)
            } else {
                null
            },
            odds = if (oddsOn && oddsVersion >= 0) {
                com.example.tippscores.data.repository.ListOddsService.get(match.id)
            } else {
                null
            },
            edge = if (oddsOn && oddsVersion >= 0) {
                com.example.tippscores.data.repository.ListOddsService.edge(match.id)
            } else {
                null
            },
            minutesToStart = com.example.tippscores.domain.ListFilter.minutesToStart(match, nowCal, selectedOffset == 0),
            compact = compactRows,
            leagueLabel = leagueLabel
        )

    // A csapatforma-tár első beolvasása (nagy JSON) háttérszálon, hogy az első sor ne akassza a görgetést
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            try {
                com.example.tippscores.data.local.TeamFormStore.formOf(viewContext, "")
            } catch (_: Exception) {
            }
        }
    }

    // A hosszú nyomás menü műveletei: kitűzés és tipp a szelvényre a listán látott szorzóval
    val rowActions = remember(viewContext) {
        com.example.tippscores.ui.components.RowActions(
            onTogglePin = { m ->
                val pinStore = com.example.tippscores.data.local.PinnedMatchStore(viewContext)
                val nowPinned = pinStore.toggle(m.id, m.homeTeam, m.awayTeam)
                try {
                    if (nowPinned) {
                        com.example.tippscores.notifications.LiveScoreService.start(viewContext)
                    } else if (pinStore.all().isEmpty()) {
                        com.example.tippscores.notifications.LiveScoreService.stop(viewContext)
                    }
                } catch (_: Exception) {
                }
                marksVersion++
            },
            onAddLeg = { m, outcome, odd ->
                val odds = com.example.tippscores.data.repository.ListOddsService.get(m.id)
                if (odds != null) {
                    val fair = odds.fairProbabilities()
                    val p = when (outcome) {
                        "Hazai" -> fair.first
                        "Döntetlen" -> fair.second
                        else -> fair.third
                    }
                    com.example.tippscores.data.local.SlipStore(viewContext).addToDraft(
                        com.example.tippscores.data.local.SlipLeg(
                            matchId = m.id,
                            homeTeam = m.homeTeam,
                            awayTeam = m.awayTeam,
                            leagueName = m.leagueName,
                            market = "Mérkőzés kimenetele (1X2)",
                            outcome = outcome,
                            odd = odd,
                            modelProb = p,
                            marketProb = p,
                            allOdds = "Hazai=" + odds.home + ";Döntetlen=" + odds.draw + ";Vendég=" + odds.away,
                            manual = true
                        )
                    )
                    marksVersion++
                    android.widget.Toast.makeText(
                        viewContext,
                        "Szelvényre került: ${TeamNames.display(m.homeTeam)} – ${TeamNames.display(m.awayTeam)}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onAddManualLeg = { m, market, outcome, odd ->
                val p = (1.0 / odd).coerceIn(0.001, 0.999)
                val added = com.example.tippscores.data.local.SlipStore(viewContext).addToDraft(
                    com.example.tippscores.data.local.SlipLeg(
                        matchId = m.id,
                        homeTeam = m.homeTeam,
                        awayTeam = m.awayTeam,
                        leagueName = m.leagueName,
                        market = market,
                        outcome = outcome,
                        odd = odd,
                        modelProb = p,
                        marketProb = p,
                        allOdds = if (market == com.example.tippscores.domain.BetMarkets.BUILDER) null
                        else outcome + "=" + String.format(java.util.Locale.US, "%.2f", odd),
                        manual = true
                    )
                )
                if (added) marksVersion++
                android.widget.Toast.makeText(
                    viewContext,
                    if (added) "Szelvényre került (kézi szorzó): ${TeamNames.display(m.homeTeam)} – ${TeamNames.display(m.awayTeam)}"
                    else "Nem fér a szelvényre",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    // ========================================================
    // FŐ KÉPERNYŐ
    // ========================================================

    // Fülenkénti szín: az aktív fül kulcsa (Bajnokságok = Meccslista) és a háttér-árnyalat
    val tabKey = if (selectedTab == BottomTab.LEAGUES) "ALL" else selectedTab.name
    androidx.compose.runtime.SideEffect { ThemeSettings.activeTabKey = tabKey }
    val tabTint = ThemeSettings.tabColor(tabKey)
    val screenBg =
        if (tabTint == null) colors.screenBackground
        else tabTint.copy(alpha = ThemeSettings.tintAlpha(colors.isDark)).compositeOver(colors.screenBackground)

    if (showSwipe) com.example.tippscores.ui.components.SwipeDeckDialog(
        matches = matches,
        onDismiss = { showSwipe = false },
        onAdd = { m, side, odd -> rowActions.onAddLeg(m, side, odd) },
        onFavorite = onToggleFavorite
    )
    if (showSlot) com.example.tippscores.ui.components.TipSlotDialog(matches, onDismiss = { showSlot = false })
    if (showRecipe) com.example.tippscores.ui.components.SlipRecipeDialog(matches, onDismiss = { showRecipe = false })
    if (showBomb) com.example.tippscores.ui.components.BombRadarDialog(matches, onDismiss = { showBomb = false })

    Scaffold(

        modifier = if (CardHomeSettings.glassOn) Modifier.glassBackdrop(colors.isDark) else Modifier,

        // Turbó szelvényépítő: a készülő szelvény lebegő sávja a meccslistán (a színes stílusnak saját sávja van)
        floatingActionButton = {
            if (!colorStyle && !selectedTab.isSection() && com.example.tippscores.ui.components.turboOn) {
                val fabCtx = androidx.compose.ui.platform.LocalContext.current
                val turboDraft by androidx.compose.runtime.produceState(emptyList<com.example.tippscores.data.local.SlipLeg>(), com.example.tippscores.data.local.DraftSignal.version) {
                    value = try {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.tippscores.data.local.SlipStore(fabCtx).draft() }
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
                }
                if (turboDraft.isNotEmpty()) {
                    com.example.tippscores.ui.components.TurboDock(
                        turboDraft, androidx.compose.runtime.remember(turboDraft.size) { com.example.tippscores.data.local.QuickStake.last(fabCtx) },
                        Modifier.fillMaxWidth()
                    ) { selectedTab = BottomTab.SLIP }
                }
            }
        },
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.Center,

        containerColor =
            screenBg,
        // ====================================================

        topBar = {

            if (cardHome || newHome || colorHome || (colorStyle && colorMore)) {
                // a kártyás, az új és a színes főképernyő saját fejlécet rajzol
            } else if (colorStyle && selectedTab.isSection()) {
                com.example.tippscores.ui.components.ColorSectionHead(selectedTab.sectionTitle(), { showTabEdit = true }) { showSettingsDialog = true }
            } else if (newStyle && selectedTab.isSection()) {
                com.example.tippscores.ui.components.NewHead(com.example.tippscores.domain.SettingFind.title(selectedTab.sectionTitle()), "") {
                    com.example.tippscores.ui.components.HeadButton(com.example.tippscores.ui.components.LineIcon.EDIT, "Az oldal testreszabása") { showTabEdit = true }
                    com.example.tippscores.ui.components.HeadButton(com.example.tippscores.ui.components.LineIcon.TUNE, "Beállítások") { showSettingsDialog = true }
                }
            } else if (selectedTab.isSection()) {
                // A Szelvény / Tippek / Áttekintő / Statisztika fülek egyszerű fejléce
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .premiumTopBar()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedTab.sectionTitle(),
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showTabEdit = true }) {
                            Text("✎", fontSize = 20.sp, color = Color.White)
                        }
                        IconButton(onClick = { showTabColor = true }) {
                            Text("🎨", fontSize = 18.sp)
                        }
                        IconButton(onClick = { showSettingsDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Beállítások",
                                tint = Color.White
                            )
                        }
                    }
                }
            } else {

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .premiumTopBar()
            ) {

                Row(

                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = 12.dp,
                                vertical = 8.dp
                            ),

                    horizontalArrangement =
                        Arrangement.SpaceBetween,

                    verticalAlignment =
                        Alignment.CenterVertically
                ) {

                    Column {

                        Text(
                            text =
                                "⚽ Foci",

                            color =
                                Color.White,

                            fontWeight =
                                FontWeight.ExtraBold,

                            fontSize =
                                17.sp
                        )

                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.HDR_DATE)) Text(
                            text =
                                selectedDateText,

                            color =
                                Color(0xFFB9C5DF),

                            fontSize =
                                11.sp
                        )

                        if (!lastUpdated.isNullOrBlank() && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.HDR_UPDATED)) {
                            Text(
                                text = lastUpdated,
                                color = Color(0xFF8A9BB8),
                                fontSize = 10.sp
                            )
                        }
                    }

                    Row(
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {

                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.HDR_REFRESH)) IconButton(
                            onClick =
                                onRefresh
                        ) {

                            Icon(
                                imageVector =
                                    Icons.Default.Refresh,

                                contentDescription =
                                    "Frissítés",

                                tint =
                                    Color.White
                            )
                        }

                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.HDR_COLLAPSE)) IconButton(
                            onClick = {
                                collapsedLeagues =
                                    if (collapsedLeagues.isEmpty()) {
                                        visibleGroupKeys
                                    } else {
                                        emptySet()
                                    }
                            }
                        ) {

                            Text(
                                text =
                                    if (collapsedLeagues.isEmpty()) "▾" else "▸",

                                color =
                                    Color.White,

                                fontSize =
                                    20.sp,

                                fontWeight =
                                    FontWeight.Bold
                            )
                        }

                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.HDR_CALENDAR)) IconButton(onClick = onOpenCalendar) {
                            Text("📅", fontSize = 18.sp)
                        }

                        IconButton(onClick = { showTabEdit = true }) {
                            Text("✎", fontSize = 20.sp, color = Color.White)
                        }
                        IconButton(onClick = { showTabColor = true }) {
                            Text("🎨", fontSize = 18.sp)
                        }

                        IconButton(
                            onClick = {
                                showSettingsDialog =
                                    true
                            }
                        ) {

                            Icon(
                                imageVector =
                                    Icons.Default.Settings,

                                contentDescription =
                                    "Beállítások",

                                tint =
                                    Color.White
                            )
                        }
                    }
                }
            }
            }
        },

        // ====================================================
        // ALSÓ NAVIGÁCIÓ
        // ====================================================

        bottomBar = {
            if (colorStyle) {
                val layout = com.example.tippscores.data.local.UiLayout
                val items = ArrayList<com.example.tippscores.ui.components.ColorNavItem>()
                fun go(t: BottomTab) { selectedTab = t; leagueFilter = null; colorMore = false }
                items += com.example.tippscores.ui.components.ColorNavItem("⚽", "Meccsek", !colorMore && (selectedTab == BottomTab.ALL || selectedTab == BottomTab.LIVE), 0) { go(BottomTab.ALL) }
                // Legfeljebb 3 további fül az Elrendezés sorrendjében; ami nem fér ki vagy rejtett, a Több menübe kerül
                layout.ordered("nav").filter { layout.visible(it) }.mapNotNull { key ->
                    when (key) {
                        layout.NAV_SLIP -> Triple("🎟", "Szelvény", BottomTab.SLIP) to slipBadge
                        layout.NAV_TIPS -> Triple("★", "Tippek", BottomTab.TIPS) to 0
                        layout.NAV_FIB -> Triple("🔢", "Fibonacci", BottomTab.FIB) to fibBadge
                        layout.NAV_DASH -> Triple("📊", "Egyenleg", BottomTab.DASH) to 0
                        layout.NAV_STATS -> Triple("📈", "Statisztika", BottomTab.STATS) to 0
                        layout.NAV_FAV -> Triple("⭐", "Kedvencek", BottomTab.FAVORITES) to 0
                        else -> null
                    }
                }.take(3).forEach { (e, badge) ->
                    items += com.example.tippscores.ui.components.ColorNavItem(e.first, e.second, !colorMore && selectedTab == e.third, badge) { go(e.third) }
                }
                items += com.example.tippscores.ui.components.ColorNavItem("☰", "Több", colorMore, 0) { colorMore = true }
                com.example.tippscores.ui.components.ColorNavBar(items)
            } else if (newStyle) {
                val go: (BottomTab) -> Unit = {
                    selectedTab = it
                    leagueFilter = null
                }
                val entries = ArrayList<com.example.tippscores.ui.components.NavEntry>()
                fun add(icon: com.example.tippscores.ui.components.LineIcon, label: String, badge: Int, vararg tabs: BottomTab) {
                    entries += com.example.tippscores.ui.components.NavEntry(icon, label, selectedTab in tabs, badge) { go(tabs.first()) }
                }
                val layout = com.example.tippscores.data.local.UiLayout
                layout.ordered("nav").forEach { navKey ->
                    when (navKey) {
                        // A Kedvencek és az Élő ebben a stílusban a Meccsek oldal fülei
                        layout.NAV_ALL -> {
                            add(com.example.tippscores.ui.components.LineIcon.DAY, "Ma", 0, BottomTab.ALL)
                            add(com.example.tippscores.ui.components.LineIcon.LIST, "Meccsek", 0, BottomTab.LEAGUES, BottomTab.LIVE, BottomTab.FAVORITES)
                        }
                        layout.NAV_SLIP -> if (layout.visible(navKey)) add(com.example.tippscores.ui.components.LineIcon.TICKET, "Szelvény", slipBadge, BottomTab.SLIP)
                        layout.NAV_FIB -> if (layout.visible(navKey)) add(com.example.tippscores.ui.components.LineIcon.STEPS, "Fibonacci", fibBadge, BottomTab.FIB)
                        layout.NAV_TIPS -> if (layout.visible(navKey)) add(com.example.tippscores.ui.components.LineIcon.STAR, "Tippek", 0, BottomTab.TIPS)
                        layout.NAV_DASH -> if (layout.visible(navKey)) add(com.example.tippscores.ui.components.LineIcon.BARS, "Egyenleg", 0, BottomTab.DASH, BottomTab.STATS)
                        layout.NAV_STATS -> if (layout.visible(navKey) && !layout.visible(layout.NAV_DASH)) {
                            add(com.example.tippscores.ui.components.LineIcon.BARS, "Statisztika", 0, BottomTab.STATS)
                        }
                        else -> {}
                    }
                    Unit
                }
                com.example.tippscores.ui.components.NewNavBar(entries)
            } else {

            val navAccent = if (CardHomeSettings.isCard) CardHomeSettings.palette.accent else ThemeSettings.accent
            val navItemColors = NavigationBarItemDefaults.colors(
                selectedIconColor = navAccent,
                selectedTextColor = navAccent,
                indicatorColor = navAccent.copy(alpha = 0.16f),
                unselectedIconColor = colors.tertiaryText,
                unselectedTextColor = colors.tertiaryText
            )

            val floatingNav = CardHomeSettings.glassOn && CardHomeSettings.glassFloat
            val navShape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)
            NavigationBar(

                modifier = if (floatingNav) {
                    // lebegő, lekerekített üvegsáv: a szélektől és az aljától elválik, vékony fényes szegéllyel
                    Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .clip(navShape)
                        .border(
                            1.dp,
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (colors.isDark) 0.28f else 0.85f * CardHomeSettings.glassGlint + 0.1f),
                                    Color.White.copy(alpha = 0.10f)
                                )
                            ),
                            navShape
                        )
                } else Modifier.drawBehind {
                    // vékony, akcentusszínű vonal a sáv tetején
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, navAccent.copy(alpha = 0.55f), Color.Transparent)),
                        size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())
                    )
                },

                windowInsets = if (floatingNav) androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
                else androidx.compose.material3.NavigationBarDefaults.windowInsets,

                containerColor =
                    if (CardHomeSettings.isCard) colors.cardBackground
                    else ThemeSettings.tabBackground(colors.cardBackground, colors.isDark),

                tonalElevation =
                    if (CardHomeSettings.glassOn) 0.dp else 8.dp
            ) {

                // Az alsó sáv elemei a felhasználó sorrendjében (Megjelenés → Alsó sáv)
                com.example.tippscores.data.local.UiLayout.ordered("nav").forEach { navKey ->
                    when (navKey) {
                        // Meccslista (Összes / Kedvencek / Bajnokságok nézettel), mindig látszik
                        com.example.tippscores.data.local.UiLayout.NAV_ALL ->
                        NavigationBarItem(
                            selected = selectedTab.isListMode() && selectedTab != BottomTab.FAVORITES,
                            onClick = {
                                if (!selectedTab.isListMode() || selectedTab == BottomTab.FAVORITES) selectedTab = BottomTab.ALL
                                leagueFilter = null
                            },
                            icon = { Text("⚽") },
                            label = { Text("Meccslista", fontSize = 9.sp, maxLines = 1) },
                            alwaysShowLabel = true,
                            colors = navItemColors
                        )

                        com.example.tippscores.data.local.UiLayout.NAV_FAV ->
                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.NAV_FAV)) NavigationBarItem(
                            selected = selectedTab == BottomTab.FAVORITES,
                            onClick = {
                                selectedTab = BottomTab.FAVORITES
                                leagueFilter = null
                            },
                            icon = { Text("★") },
                            label = { Text("Kedvencek", fontSize = 9.sp, maxLines = 1) },
                            alwaysShowLabel = true,
                            colors = navItemColors
                        )

                        com.example.tippscores.data.local.UiLayout.NAV_LIVE ->
                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.NAV_LIVE)) NavigationBarItem(
                            selected = selectedTab == BottomTab.LIVE,
                            onClick = {
                                selectedTab = BottomTab.LIVE
                                leagueFilter = null
                            },
                            icon = {
                                if (liveBadge > 0) {
                                    BadgedBox(badge = {
                                        Badge(containerColor = ThemeSettings.liveColor) { Text(liveBadge.toString(), color = Color.White) }
                                    }) { LiveNavDot() }
                                } else {
                                    LiveNavDot()
                                }
                            },
                            label = { Text("Élő", fontSize = 9.sp, maxLines = 1) },
                            alwaysShowLabel = true,
                            colors = navItemColors
                        )

                        com.example.tippscores.data.local.UiLayout.NAV_SLIP ->
                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.NAV_SLIP)) NavigationBarItem(
                            selected = selectedTab == BottomTab.SLIP,
                            onClick = {
                                selectedTab = BottomTab.SLIP
                                leagueFilter = null
                            },
                            icon = {
                                if (slipBadge > 0) {
                                    BadgedBox(badge = { Badge { Text(slipBadge.toString()) } }) { Text("🎟") }
                                } else {
                                    Text("🎟")
                                }
                            },
                            label = { Text("Szelvény", fontSize = 9.sp, maxLines = 1) },
                            alwaysShowLabel = true,
                            colors = navItemColors
                        )

                        com.example.tippscores.data.local.UiLayout.NAV_FIB ->
                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.NAV_FIB)) NavigationBarItem(
                            selected = selectedTab == BottomTab.FIB,
                            onClick = {
                                selectedTab = BottomTab.FIB
                                leagueFilter = null
                            },
                            icon = {
                                if (fibBadge > 0) {
                                    BadgedBox(badge = { Badge { Text(fibBadge.toString()) } }) { Text("🔢") }
                                } else {
                                    Text("🔢")
                                }
                            },
                            label = { Text("Fibonacci", fontSize = 9.sp, maxLines = 1) },
                            alwaysShowLabel = true,
                            colors = navItemColors
                        )

                        com.example.tippscores.data.local.UiLayout.NAV_TIPS ->
                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.NAV_TIPS)) NavigationBarItem(
                            selected = selectedTab == BottomTab.TIPS,
                            onClick = {
                                selectedTab = BottomTab.TIPS
                                leagueFilter = null
                            },
                            icon = { Text("💎") },
                            label = { Text("Tippek", fontSize = 9.sp, maxLines = 1) },
                            alwaysShowLabel = true,
                            colors = navItemColors
                        )

                        com.example.tippscores.data.local.UiLayout.NAV_DASH ->
                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.NAV_DASH)) NavigationBarItem(
                            selected = selectedTab == BottomTab.DASH || selectedTab == BottomTab.STATS,
                            onClick = {
                                selectedTab = BottomTab.DASH
                                leagueFilter = null
                            },
                            icon = { Text("📊") },
                            label = { Text("Egyenleg", fontSize = 9.sp, maxLines = 1) },
                            alwaysShowLabel = true,
                            colors = navItemColors
                        )

                        com.example.tippscores.data.local.UiLayout.NAV_STATS ->
                        // Az Egyenleg fülön belül is elérhető, ezért csak akkor külön gomb, ha az Egyenleg el van rejtve
                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.NAV_STATS) && !com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.NAV_DASH)) NavigationBarItem(
                            selected = selectedTab == BottomTab.STATS,
                            onClick = {
                                selectedTab = BottomTab.STATS
                                leagueFilter = null
                            },
                            icon = { Text("📈") },
                            label = { Text("Statisztika", fontSize = 9.sp, maxLines = 1) },
                            alwaysShowLabel = true,
                            colors = navItemColors
                        )

                        else -> {}
                    }
                    Unit
                }
            }
            }
        }

    ) { paddingValues ->

        // Fülváltáskor minden fül megőrzi a görgetését és a kiválasztott almenüit
        saveableStateHolder.SaveableStateProvider(
            key = if (selectedTab.isSection()) selectedTab.sectionKey() else "list"
        ) {
        if (colorStyle && colorMore) {
            Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                fun open(t: BottomTab) { selectedTab = t; leagueFilter = null; colorMore = false }
                com.example.tippscores.ui.components.ColorMorePage(
                    listOf(
                        com.example.tippscores.ui.components.ColorMoreItem("⭐", "Kedvencek", "csapatok, meccsek", Color(0xFFFFB020)) { open(BottomTab.FAVORITES) },
                        com.example.tippscores.ui.components.ColorMoreItem("🏆", "Bajnokságok", "bajnokságonként", Color(0xFF1A73E8)) { open(BottomTab.LEAGUES) },
                        com.example.tippscores.ui.components.ColorMoreItem("🎟", "Szelvény", "élő, nyitott, lezárt", Color(0xFF12B76A)) { open(BottomTab.SLIP) },
                        com.example.tippscores.ui.components.ColorMoreItem("★", "Tippek", "érték-tippek, esélyesek", Color(0xFF5B3DF5)) { open(BottomTab.TIPS) },
                        com.example.tippscores.ui.components.ColorMoreItem("🔢", "Fibonacci", "sorozatok", Color(0xFFFF7A00)) { open(BottomTab.FIB) },
                        com.example.tippscores.ui.components.ColorMoreItem("💰", "Egyenleg", "mérleg, napló", Color(0xFF2A9D8F)) { open(BottomTab.DASH) },
                        com.example.tippscores.ui.components.ColorMoreItem("📈", "Statisztika", "találat, elemzések", Color(0xFF7B2CBF)) { open(BottomTab.STATS) },
                        com.example.tippscores.ui.components.ColorMoreItem("🃏", "Húzogatós", "gyors szelvényépítés", Color(0xFF12B76A)) { colorMore = false; showSwipe = true },
                        com.example.tippscores.ui.components.ColorMoreItem("🎰", "Meglepetés", "tipp-automata", Color(0xFFFF5C8A)) { colorMore = false; showSlot = true },
                        com.example.tippscores.ui.components.ColorMoreItem("💣", "Bombatipp", "nagy szorzó, jó esély", Color(0xFFE63946)) { colorMore = false; showBomb = true },
                        com.example.tippscores.ui.components.ColorMoreItem("🧩", "Recept", "szelvény kérésre", Color(0xFF2A9D8F)) { colorMore = false; showRecipe = true },
                        com.example.tippscores.ui.components.ColorMoreItem("🧠", "Mai tippek", "a tippmotor ajánlata", Color(0xFFB23CF0)) {
                            com.example.tippscores.ui.components.TipEngineRequest.open(matches)
                        },
                        com.example.tippscores.ui.components.ColorMoreItem("📷", "Beolvasás", "kamera, képek", Color(0xFFE63946)) {
                            ctx.startActivity(android.content.Intent(ctx, com.example.tippscores.ScanSlipActivity::class.java))
                        },
                        com.example.tippscores.ui.components.ColorMoreItem("⚙️", "Beállítások", "kinézet, értesítések", Color(0xFF9AA0B8)) { showSettingsDialog = true }
                    ),
                    onEdit = { showTabEdit = true }
                )
            }
        } else if (selectedTab.isSection()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                sectionContent(
                    selectedTab.sectionKey(),
                    { key ->
                        selectedTab = tabForKey(key)
                        leagueFilter = null
                    },
                    onMatchClick
                )
            }
        } else if (colorHome) {
            Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                com.example.tippscores.ui.components.ColorMatchList(
                    matches = listMatches, offset = selectedOffset, loading = isLoading, error = errorMessage,
                    onDay = onDateSelected, onMatch = onMatchClick, onEdit = { showTabEdit = true },
                    actions = rowActions,
                    extras = { m -> rowExtrasFor(m, null) },
                    onOpenSlip = { selectedTab = BottomTab.SLIP },
                    onSwipe = { showSwipe = true },
                    onSlot = { showSlot = true },
                    onRecipe = { showRecipe = true },
                    onBomb = { showBomb = true },
                    startLive = selectedTab == BottomTab.LIVE
                ) {
                    if (selectedOffset == 0 && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.COL_FORYOU)) {
                        com.example.tippscores.ui.components.ForYouStrip(matches, onOpenSlip = { selectedTab = BottomTab.SLIP }, onMatch = onMatchClick)
                    }
                }
            }
        } else if (newHome) {
            Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            if (selectedTab == BottomTab.ALL && selectedOffset == 0) com.example.tippscores.ui.components.ForYouStrip(
                matches, onOpenSlip = { selectedTab = BottomTab.SLIP }, onMatch = onMatchClick
            )
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                com.example.tippscores.ui.components.NewHomeScreen(
                    all = selectedTab == BottomTab.LEAGUES,
                    data = com.example.tippscores.ui.components.NewHomeData(
                        matches = listMatches, offset = selectedOffset, lastUpdated = lastUpdated, loading = isLoading, error = errorMessage,
                        extras = { m -> rowExtrasFor(m, null) }, actions = rowActions, leagueKey = { groupKey(it) },
                        leagueOrder = { featuredSortBucket(groupKey(it), it.presetOrder) }
                    ),
                    go = com.example.tippscores.ui.components.NewHomeActions(
                        onDay = onDateSelected, onRefresh = onRefresh, onSettings = { showSettingsDialog = true }, onMatch = onMatchClick,
                        onFavorite = onToggleFavorite, onSlip = { selectedTab = BottomTab.SLIP }, onAll = { selectedTab = BottomTab.LEAGUES },
                        onLive = { selectedTab = BottomTab.LIVE },
                        onLeague = { m ->
                            m.leagueId?.let { id -> onLeagueClick(id, m.leagueName, m.leagueCountry, m.leagueCountryFlag) }
                        }
                    ),
                    active = !isCovered
                )
            }
            }
        } else if (cardHome) {
            Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            if (selectedOffset == 0) com.example.tippscores.ui.components.ForYouStrip(
                matches, onOpenSlip = { selectedTab = BottomTab.SLIP }, onMatch = onMatchClick
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                com.example.tippscores.ui.screens.CardHomeScreen(
                    matches = listMatches,
                    selectedOffset = selectedOffset,
                    lastUpdated = lastUpdated,
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    onDateSelected = onDateSelected,
                    onRefresh = onRefresh,
                    onOpenSettings = { showSettingsDialog = true },
                    onMatchClick = onMatchClick,
                    extrasFor = { m -> rowExtrasFor(m, null) },
                    actions = rowActions,
                    onToggleFavorite = onToggleFavorite,
                    onOpenSlip = { selectedTab = BottomTab.SLIP },
                    dayLoader = dayLoader,
                    active = !isCovered
                )
            }
            }
        } else
        Column(

            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(
                        paddingValues
                    )
        ) {

            // A Kedvencek nézetben a fejlécek a lista részei: induláskor látszanak, görgetéskor elmennek,
            // és csak a tiszta meccslista marad. Más nézetben / üres állapotban fixen fent maradnak.
            val headerInList = selectedTab == BottomTab.FAVORITES &&
                !isLoading && errorMessage.isNullOrEmpty() && matches.isNotEmpty() && displayedMatches.isNotEmpty()

            val headerContent: @Composable () -> Unit = {
            com.example.tippscores.data.local.UiLayout.ordered("list").forEach { listKey ->
                androidx.compose.runtime.key(listKey) {
                    when (listKey) {
                        com.example.tippscores.data.local.UiLayout.DATE_STRIP -> {
            // =================================================
            // 15 NAPOS NAPTÁR
            // =================================================

            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.DATE_STRIP)) DateSelector(

                selectedOffset =
                    selectedOffset,

                onDateSelected =
                    onDateSelected
            )
            // „Ma neked”: az élő szelvényed, a nap meccse, a heti mérleg
            if (selectedTab == BottomTab.ALL && selectedOffset == 0) com.example.tippscores.ui.components.ForYouStrip(
                matches, onOpenSlip = { selectedTab = BottomTab.SLIP }, onMatch = onMatchClick
            )
                        }
                        com.example.tippscores.data.local.UiLayout.LIST_TABS -> {
            // A Meccslista három nézete: Összes / Kedvencek / Bajnokságok
            if (selectedTab.isListMode() && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.LIST_TABS)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    listOf(
                        BottomTab.ALL to "Összes",
                        BottomTab.FAVORITES to "★ Kedvencek",
                        BottomTab.LEAGUES to "🏆 Bajnokságok"
                    ).forEachIndexed { index, (tabValue, title) ->
                        val chosen = selectedTab == tabValue
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = if (index < 2) 6.dp else 0.dp)
                                .clickable {
                                    selectedTab = tabValue
                                    leagueFilter = null
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = if (chosen) com.example.tippscores.ui.theme.ThemeSettings.accent
                            else colors.cardBackground
                        ) {
                            Text(
                                title,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 7.dp),
                                color = if (chosen) Color.White else colors.primaryText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
                        }
                        com.example.tippscores.data.local.UiLayout.STATUS_CHIPS -> {
            // Állapot-szűrők, ugrás a következő meccsre, szorzók és kompakt nézet
            if ((selectedTab == BottomTab.ALL || selectedTab == BottomTab.FAVORITES) && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.STATUS_CHIPS)) {
                com.example.tippscores.ui.components.ListStatusChips(
                    selected = statusFilter,
                    counts = statusCounts,
                    colors = colors,
                    onSelect = { statusFilter = it },
                    onJump = if (displayedMatches.isNotEmpty()) {
                        { jumpTick++ }
                    } else {
                        null
                    },
                    showOdds = showOdds,
                    compact = compactRows,
                    onToggleOdds = {
                        showOdds = !showOdds
                        com.example.tippscores.data.local.ListViewPrefs.setShowOdds(viewContext, showOdds)
                    },
                    onToggleCompact = {
                        compactRows = !compactRows
                        com.example.tippscores.data.local.ListViewPrefs.setCompact(viewContext, compactRows)
                    }
                )
            }
                        }
                        com.example.tippscores.data.local.UiLayout.SAVED_VIEWS -> {
            if ((selectedTab == BottomTab.ALL || selectedTab == BottomTab.FAVORITES) && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.SAVED_VIEWS)) {
                com.example.tippscores.ui.components.SavedListViewsRow(
                    views = savedViews,
                    colors = colors,
                    canSave = statusFilter != com.example.tippscores.domain.ListStatus.ALL || leagueFilter != null,
                    onSaveCurrent = {
                        val leagueName = leagueFilter?.substringAfter('|')
                        val name = (statusFilter.label + (leagueName?.let { " • $it" } ?: "")).take(32)
                        val store = com.example.tippscores.data.local.ListViewStore(viewContext)
                        store.save(
                            com.example.tippscores.data.local.SavedListView(name, statusFilter.name, leagueFilter)
                        )
                        savedViews = store.all()
                    },
                    onApply = { view ->
                        selectedTab = BottomTab.ALL
                        statusFilter = try {
                            com.example.tippscores.domain.ListStatus.valueOf(view.status)
                        } catch (_: Exception) {
                            com.example.tippscores.domain.ListStatus.ALL
                        }
                        leagueFilter = view.leagueKey
                    },
                    onDelete = { view ->
                        val store = com.example.tippscores.data.local.ListViewStore(viewContext)
                        store.delete(view.name)
                        savedViews = store.all()
                    }
                )
            }
                        }
                        com.example.tippscores.data.local.UiLayout.SEARCH -> {
            // =================================================
            // CSAPATKERESŐ
            // =================================================

            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.SEARCH)) OutlinedTextField(

                value =
                    searchQuery,

                onValueChange = {
                    searchQuery = it
                },

                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = 10.dp,
                            vertical = 4.dp
                        ),

                placeholder = {
                    Text(
                        "Csapat, liga, élő meccs keresése…",
                        fontSize = 13.sp
                    )
                },

                leadingIcon = {
                    Text("🔍")
                },

                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        Text(
                            text = "✕",
                            color = colors.tertiaryText,
                            modifier =
                                Modifier.clickable {
                                    searchQuery = ""
                                }
                        )
                    }
                },

                singleLine = true,

                shape =
                    RoundedCornerShape(10.dp)
            )
                        }
                        com.example.tippscores.data.local.UiLayout.SUMMARY_CARD -> {
            // =================================================
            // DÁTUM / MECCSSZÁM KÁRTYA
            // =================================================

            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.SUMMARY_CARD)) Surface(

                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = 10.dp,
                            vertical = 4.dp
                        ),

                shape =
                    RoundedCornerShape(12.dp),

                color =
                    colors.cardBackground,

                shadowElevation =
                    1.dp
            ) {

                Row(

                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = 12.dp,
                                vertical = 8.dp
                            ),

                    verticalAlignment =
                        Alignment.CenterVertically,

                    horizontalArrangement =
                        Arrangement.SpaceBetween
                ) {

                    Row(
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {

                        // Nem használunk Material CalendarToday
                        // ikont, mert nincs benne a jelenlegi
                        // projekt ikoncsomagjában.

                        Text(
                            text =
                                "📅",

                            fontSize =
                                17.sp
                        )

                        Spacer(
                            modifier =
                                Modifier.width(7.dp)
                        )

                        Text(

                            text =
                                when {
                                    selectedTab == BottomTab.LIVE ->
                                        "Élő mérkőzések"
                                    selectedTab == BottomTab.FAVORITES ->
                                        "Kedvenc mérkőzések"
                                    selectedOffset == 0 ->
                                        "Mai mérkőzések"
                                    else ->
                                        selectedDateText
                                },

                            fontWeight =
                                FontWeight.Bold,

                            fontSize =
                                13.sp,

                            color =
                                colors.primaryText
                        )
                    }

                    Row(
                        verticalAlignment =
                            Alignment.CenterVertically,

                        horizontalArrangement =
                            Arrangement.spacedBy(6.dp)
                    ) {

                        Surface(
                            color =
                                if (onlyFeatured) Color(0xFFFEF3C7) else colors.chipBackground,

                            shape =
                                RoundedCornerShape(8.dp),

                            modifier =
                                Modifier.clickable {
                                    onlyFeatured = !onlyFeatured
                                    uiContext.getSharedPreferences(
                                        "tippscores_ui",
                                        android.content.Context.MODE_PRIVATE
                                    ).edit().putBoolean("only_featured_leagues", onlyFeatured).apply()
                                }
                        ) {
                            Text(
                                text =
                                    if (onlyFeatured) {
                                        "★ Kedvenc ligák" +
                                            (if (hiddenByFeatured > 0) " (+$hiddenByFeatured rejtve)" else "")
                                    } else {
                                        "☆ Minden liga"
                                    },

                                color =
                                    if (onlyFeatured) Color(0xFF92400E) else colors.secondaryText,

                                fontWeight =
                                    FontWeight.Bold,

                                fontSize =
                                    11.sp,

                                modifier =
                                    Modifier.padding(
                                        horizontal = 8.dp,
                                        vertical = 4.dp
                                    )
                            )
                        }

                        if (leagueFilter != null) {

                            Surface(

                                color =
                                    Color(0xFFFFFBEB),

                                shape =
                                    RoundedCornerShape(8.dp),

                                modifier =
                                    Modifier.clickable {
                                        leagueFilter = null
                                    }
                            ) {

                                Text(

                                    text =
                                        "Szűrve ✕",

                                    color =
                                        Color(0xFF92400E),

                                    fontWeight =
                                        FontWeight.Bold,

                                    fontSize =
                                        11.sp,

                                    modifier =
                                        Modifier.padding(
                                            horizontal = 8.dp,
                                            vertical = 4.dp
                                        )
                                )
                            }
                        }

                        Surface(

                            color =
                                colors.chipBackground,

                            shape =
                                RoundedCornerShape(8.dp)
                        ) {

                            Text(

                                text =
                                    "${displayedMatches.size} meccs",

                                color =
                                    Color(0xFF2563EB),

                                fontWeight =
                                    FontWeight.Bold,

                                fontSize =
                                    11.sp,

                                modifier =
                                    Modifier.padding(
                                        horizontal = 8.dp,
                                        vertical = 4.dp
                                    )
                            )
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
            }
            if (!headerInList) headerContent()

            // =================================================
            // TARTALOM
            // =================================================

            PullToRefreshArea(
                onRefresh = onRefresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {

                when {

                    // =========================================
                    // BETÖLTÉS
                    // =========================================

                    isLoading -> {
                        SkeletonLoadingList()
                    }

                    // =========================================
                    // HIBA
                    // =========================================

                    !errorMessage.isNullOrEmpty() -> {

                        Column(

                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),

                            horizontalAlignment =
                                Alignment.CenterHorizontally,

                            verticalArrangement =
                                Arrangement.Center
                        ) {

                            Text(

                                text =
                                    "⚠️ Hiba történt",

                                fontWeight =
                                    FontWeight.ExtraBold,

                                color =
                                    Color(0xFFDC2626),

                                fontSize =
                                    18.sp
                            )

                            Spacer(
                                modifier =
                                    Modifier.height(8.dp)
                            )

                            Text(

                                text =
                                    errorMessage,

                                textAlign =
                                    TextAlign.Center,

                                color =
                                    colors.secondaryText,

                                fontSize =
                                    12.sp
                            )

                            Spacer(
                                modifier =
                                    Modifier.height(16.dp)
                            )

                            Button(

                                onClick =
                                    onRefresh,

                                shape =
                                    RoundedCornerShape(10.dp),

                                colors =
                                    ButtonDefaults
                                        .buttonColors(
                                            containerColor =
                                                Color(0xFF2563EB)
                                        )
                            ) {

                                Text(
                                    "Újrapróbálás"
                                )
                            }
                        }
                    }

                    // =========================================
                    // NINCS MECCS EZEN A NAPON (API szinten üres)
                    // =========================================

                    matches.isEmpty() -> {

                        Column(

                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),

                            horizontalAlignment =
                                Alignment.CenterHorizontally,

                            verticalArrangement =
                                Arrangement.Center
                        ) {

                            Text(
                                text =
                                    "⚽",

                                fontSize =
                                    36.sp
                            )

                            Spacer(
                                modifier =
                                    Modifier.height(8.dp)
                            )

                            Text(

                                text =
                                    "Nincs mérkőzés ezen a napon.",

                                fontWeight =
                                    FontWeight.Bold,

                                color =
                                    colors.primaryText
                            )

                            Spacer(
                                modifier =
                                    Modifier.height(5.dp)
                            )

                            Text(

                                text =
                                    "Válassz másik napot a naptárban.",

                                color =
                                    colors.tertiaryText,

                                fontSize =
                                    12.sp
                            )
                        }
                    }

                    // =========================================
                    // BAJNOKSÁGOK KÖNYVTÁRA
                    // =========================================

                    selectedTab == BottomTab.LEAGUES -> {

                        if (searched.isEmpty()) {

                            Column(

                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),

                                horizontalAlignment =
                                    Alignment.CenterHorizontally,

                                verticalArrangement =
                                    Arrangement.Center
                            ) {

                                Text(
                                    text = "⚽",
                                    fontSize = 36.sp
                                )

                                Spacer(Modifier.height(8.dp))

                                Text(
                                    text =
                                        "Nincs találat erre: \"$searchQuery\".",

                                    fontWeight =
                                        FontWeight.Bold,

                                    textAlign =
                                        TextAlign.Center,

                                    color =
                                        colors.primaryText
                                )
                            }

                        } else {

                            val leagueGroups =
                                remember(searched, featuredAdditions, featuredRemovals, hunComparator) {
                                    sortLeagueGroups(
                                        searched
                                            .groupBy { groupKey(it) }
                                            .toList()
                                    )
                                }

                            LazyColumn(
                                modifier =
                                    Modifier.fillMaxSize(),

                                contentPadding =
                                    PaddingValues(
                                        top = 4.dp,
                                        bottom = 10.dp
                                    )
                            ) {

                                items(
                                    items = leagueGroups,
                                    key = { it.first }
                                ) { (key, group) ->

                                    val first = group.first()

                                    val featured =
                                        isLeagueFeatured(key, first.presetOrder)

                                    Surface(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    leagueFilter = key
                                                    selectedTab = BottomTab.ALL
                                                },

                                        color =
                                            if (featured) colors.chipBackground else colors.cardBackground
                                    ) {

                                        Column {

                                            Row(
                                                modifier =
                                                    Modifier
                                                        .fillMaxWidth()
                                                        .padding(
                                                            horizontal = 14.dp,
                                                            vertical = 10.dp
                                                        ),

                                                verticalAlignment =
                                                    Alignment.CenterVertically
                                            ) {

                                                Text(
                                                    text =
                                                        first.leagueCountryFlag.ifBlank { "🏆" },

                                                    fontSize = 16.sp
                                                )

                                                Spacer(Modifier.width(10.dp))

                                                Column(
                                                    modifier =
                                                        Modifier.weight(1f)
                                                ) {

                                                    Text(
                                                        text = first.leagueCountry,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.sp,
                                                        color = colors.secondaryText
                                                    )

                                                    Text(
                                                        text = first.leagueName,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = colors.primaryText
                                                    )
                                                }

                                                Text(
                                                    text =
                                                        if (featured) "★" else "☆",

                                                    color =
                                                        if (featured) Color(0xFFF59E0B) else colors.tertiaryText,

                                                    fontSize = 17.sp,

                                                    fontWeight = FontWeight.Bold,

                                                    modifier =
                                                        Modifier
                                                            .padding(horizontal = 8.dp)
                                                            .clickable {
                                                                onToggleFeaturedLeague(
                                                                    key,
                                                                    first.presetOrder >= 0,
                                                                    featured
                                                                )
                                                            }
                                                )

                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = colors.chipBackground
                                                ) {

                                                    Text(
                                                        text = "${group.size}",
                                                        color = Color(0xFF2563EB),
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.sp,
                                                        modifier =
                                                            Modifier.padding(
                                                                horizontal = 8.dp,
                                                                vertical = 4.dp
                                                            )
                                                    )
                                                }
                                            }

                                            HorizontalDivider(
                                                modifier =
                                                    Modifier.padding(horizontal = 10.dp),
                                                thickness = 0.5.dp,
                                                color = colors.divider
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // =========================================
                    // ADOTT FÜLÖN/SZŰRŐN NINCS TALÁLAT
                    // =========================================

                    displayedMatches.isEmpty() -> {

                        val (title, subtitle) =
                            when {
                                selectedTab == BottomTab.LIVE ->
                                    "Nincs élő mérkőzés most." to
                                        "Az élő meccsek automatikusan frissülnek. Nézz vissza később."

                                selectedTab == BottomTab.FAVORITES ->
                                    "Még nincs kedvenc mérkőzésed." to
                                        "Koppints a csillagra egy meccsnél a hozzáadáshoz."

                                searchQuery.isNotBlank() ->
                                    "Nincs találat erre: \"$searchQuery\"." to
                                        "Próbálj másik csapatnevet."

                                statusFilterActive ->
                                    "Nincs ilyen meccs: ${statusFilter.label}." to
                                        "Válts a „Mind” szűrőre, vagy másik napra."

                                else ->
                                    "Nincs mérkőzés ebben a szűrésben." to
                                        "Töröld a szűrőt, vagy válassz másik napot."
                            }

                        Column(

                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),

                            horizontalAlignment =
                                Alignment.CenterHorizontally,

                            verticalArrangement =
                                Arrangement.Center
                        ) {

                            if (selectedTab == BottomTab.FAVORITES && searchQuery.isBlank()) {
                                com.example.tippscores.ui.components.FavoriteTeamsStrip(
                                    matches = matches,
                                    standingsRepository = standingsRepository,
                                    onTeamClick = onTeamClick
                                )
                                Spacer(Modifier.height(16.dp))
                            }

                            Text(
                                text = "⚽",
                                fontSize = 36.sp
                            )

                            Spacer(Modifier.height(8.dp))

                            Text(
                                text = title,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = colors.primaryText
                            )

                            Spacer(Modifier.height(5.dp))

                            Text(
                                text = subtitle,
                                textAlign = TextAlign.Center,
                                color = colors.tertiaryText,
                                fontSize = 12.sp
                            )
                        }
                    }

                    // =========================================
                    // MECCSLISTA
                    // =========================================

                    else -> {

                        val grouped =
                            remember(displayedMatches, featuredAdditions, featuredRemovals, hunComparator) {
                                sortLeagueGroups(
                                    displayedMatches
                                        .groupBy { groupKey(it) }
                                        .toList()
                                )
                            }

                        // Fülenként saját görgetési állapot (a SaveableStateProvider őrzi)
                        val listState = androidx.compose.foundation.lazy.rememberLazyListState()

                        // Az Élő fülön a Liga-rendezés marad csoportosítva, a többi egyetlen lapos lista
                        val liveFlat =
                            selectedTab == BottomTab.LIVE && liveSort != com.example.tippscores.domain.LiveSort.LEAGUE
                        val liveList =
                            if (liveFlat) {
                                com.example.tippscores.domain.LiveOverview.sort(displayedMatches, liveSort, marks)
                            } else {
                                displayedMatches
                            }

                        // „Következő” gomb: odagörget az első élő, vagy a legközelebb kezdődő meccshez
                        LaunchedEffect(jumpTick) {
                            if (jumpTick > 0 && !liveFlat) {
                                val target = com.example.tippscores.domain.ListJump.target(
                                    displayedMatches, java.util.Calendar.getInstance(), selectedOffset == 0
                                )
                                if (target != null) {
                                    var idx = 0
                                    if (headerInList) idx += 1
                                    if (selectedTab == BottomTab.FAVORITES && searchQuery.isBlank()) idx += 1
                                    if (selectedTab == BottomTab.LIVE) idx += 1
                                    var found = -1
                                    for ((groupKeyName, group) in grouped) {
                                        idx += 1
                                        val wasCollapsed = groupKeyName in collapsedLeagues
                                        val pos = group.indexOfFirst { it.id == target.id }
                                        if (found < 0 && pos >= 0) {
                                            found = idx + pos
                                            collapsedLeagues = collapsedLeagues - groupKeyName
                                        }
                                        if (!wasCollapsed) idx += group.size
                                    }
                                    if (found >= 0) listState.animateScrollToItem(found)
                                }
                            }
                        }

                        // Kedvencek nézetben a lista a meccseknél indul (a fejlécek fölötte, görgetéssel érhetők el)
                        if (headerInList) {
                            LaunchedEffect(Unit) {
                                if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) {
                                    // 0: fejléc, (1: követett csapatok sávja), utána az első liga fejléce
                                    listState.scrollToItem(if (searchQuery.isBlank()) 2 else 1)
                                }
                            }
                        }

                        LazyColumn(

                            state = listState,

                            modifier =
                                Modifier.fillMaxSize(),

                            contentPadding =
                                PaddingValues(
                                    bottom = 10.dp
                                )
                        ) {

                            if (selectedTab == BottomTab.LIVE) {
                                item(key = "live-overview") {
                                    Column {
                                        com.example.tippscores.ui.components.MatchdayStrip(1, anyLive = matches.any { it.isLive })
                                        LivePitchesButton(matches, all = true)
                                        com.example.tippscores.data.local.UiLayout.ordered("live").forEach { liveKey ->
                                            androidx.compose.runtime.key(liveKey) {
                                                when (liveKey) {
                                                    com.example.tippscores.data.local.UiLayout.LIVE_SUMMARY -> {
                                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.LIVE_SUMMARY)) com.example.tippscores.ui.components.LiveSummaryBar(
                                            summary = com.example.tippscores.domain.LiveOverview.summary(matches),
                                            open = if (openSlipsForList.isNotEmpty()) {
                                                com.example.tippscores.ui.components.summarizeOpen(openSlipsForList, matches)
                                            } else {
                                                null
                                            },
                                            colors = colors
                                        )
                                                    }
                                                    com.example.tippscores.data.local.UiLayout.LIVE_SLIPS -> {
                                        if (openSlipsForList.isNotEmpty() && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.LIVE_SLIPS)) com.example.tippscores.ui.components.LiveSlipsBar(
                                            slips = openSlipsForList,
                                            matches = matches,
                                            colors = colors,
                                            onOpen = { selectedTab = BottomTab.SLIP; leagueFilter = null }
                                        )
                                                    }
                                                    com.example.tippscores.data.local.UiLayout.LIVE_VIEW -> {
                                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.LIVE_VIEW)) com.example.tippscores.ui.components.LiveViewChips(
                                            oddsMode = liveOddsMode,
                                            colors = colors,
                                            onChange = { liveOddsMode = it }
                                        )
                                                    }
                                                    com.example.tippscores.data.local.UiLayout.LIVE_SORT -> {
                                        if (!liveOddsMode && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.LIVE_SORT)) {
                                            com.example.tippscores.ui.components.LiveSortChips(
                                                selected = liveSort,
                                                colors = colors,
                                                onSelect = { liveSort = it }
                                            )
                                        }
                                                    }
                                                    else -> {}
                                                }
                                                Unit
                                            }
                                        }
                                    }
                                }
                                if (liveOddsMode) {
                                    item(key = "live-odds-board") {
                                        com.example.tippscores.ui.components.LiveOddsBoardView(
                                            matches = matches,
                                            colors = colors,
                                            onMatchClick = onMatchClick
                                        )
                                    }
                                }
                            }

                            if (liveFlat && !liveOddsMode) {
                                items(items = liveList, key = { "flat-" + it.id }) { match ->
                                    MatchRow(
                                        match = match,
                                        onMatchClick = onMatchClick,
                                        onToggleFavorite = onToggleFavorite,
                                        onToggleFollowTeam = onToggleFollowTeam,
                                        extras = rowExtrasFor(
                                            match,
                                            match.leagueCountry + " • " + match.leagueName
                                        ),
                                        actions = rowActions
                                    )
                                }
                            }

                            if (headerInList) {
                                item(key = "list-header") {
                                    Column { headerContent() }
                                }
                            }

                            if (selectedTab == BottomTab.FAVORITES && searchQuery.isBlank()) {
                                item {
                                    com.example.tippscores.ui.components.FavoriteTeamsStrip(
                                        matches = matches,
                                        standingsRepository = standingsRepository,
                                        onTeamClick = onTeamClick
                                    )
                                }
                            }

                            if (!liveFlat && !(selectedTab == BottomTab.LIVE && liveOddsMode)) grouped.forEach {
                                (key, matchGroup) ->

                                val leagueFeatured =
                                    isLeagueFeatured(
                                        key,
                                        matchGroup.first().presetOrder
                                    )

                                stickyHeader {

                                    LeagueHeader(

                                        country =
                                            matchGroup
                                                .first()
                                                .leagueCountry,

                                        leagueName =
                                            matchGroup
                                                .first()
                                                .leagueName,

                                        flag =
                                            matchGroup
                                                .first()
                                                .leagueCountryFlag,

                                        isCollapsed =
                                            key in collapsedLeagues,

                                        isFeatured =
                                            leagueFeatured,

                                        liveCount =
                                            matchGroup.count { it.isLive },

                                        matchIds =
                                            matchGroup.map { it.id },

                                        onToggleCollapse = {
                                            collapsedLeagues =
                                                if (key in collapsedLeagues) {
                                                    collapsedLeagues - key
                                                } else {
                                                    collapsedLeagues + key
                                                }
                                        },

                                        onToggleFeatured = {
                                            onToggleFeaturedLeague(
                                                key,
                                                matchGroup.first().presetOrder >= 0,
                                                leagueFeatured
                                            )
                                        },

                                        onOpenLeague =
                                            matchGroup
                                                .first()
                                                .leagueId
                                                ?.let { leagueId ->
                                                    {
                                                        onLeagueClick(
                                                            leagueId,
                                                            matchGroup.first().leagueName,
                                                            matchGroup.first().leagueCountry,
                                                            matchGroup.first().leagueCountryFlag
                                                        )
                                                    }
                                                }
                                    )
                                }

                                if (key !in collapsedLeagues) items(

                                    items =
                                        matchGroup,

                                    key = {
                                        it.id
                                    }

                                ) { match ->

                                    // Jobbra húzva gyors tipp a szelvényre, balra kedvenc
                                    com.example.tippscores.ui.components.SwipeToSlip(match, { onToggleFavorite(match.id) }) {
                                    MatchRow(

                                        match =
                                            match,

                                        onMatchClick =
                                            onMatchClick,

                                        onToggleFavorite =
                                            onToggleFavorite,

                                        onToggleFollowTeam =
                                            onToggleFollowTeam,

                                        extras =
                                            rowExtrasFor(match, null),

                                        actions =
                                            rowActions
                                    )
                                    }
                                }
                            }

                            // Kedvencek nézetben a lista akkor is a meccseknél indul és görgethető (a fejlécek fölötte vannak),
                            // ha csak egy-két meccs van: a lista végén egy üres, nézetmagasságú elem biztosítja a görgetési helyet
                            if (headerInList) {
                                item(key = "list-tail") {
                                    Spacer(Modifier.fillParentMaxHeight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
    }

// ============================================================
// CSONTVÁZ-EFFEKT BETÖLTÉSKOR
// ============================================================

@Composable
private fun SkeletonLoadingList() {

    val infiniteTransition =
        rememberInfiniteTransition(label = "skeleton")

    val shimmerAlpha by
        infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.85f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
            label = "skeletonAlpha"
        )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        items(6) {
            SkeletonMatchRow(shimmerAlpha)
        }
    }
}

@Composable
private fun SkeletonMatchRow(alpha: Float) {

    val colors = LocalAppColors.current
    val shimmerColor = colors.statusChipBackground.copy(alpha = alpha)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(shimmerColor)
            )

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerColor)
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerColor)
                )
            }

            Spacer(Modifier.width(10.dp))

            Box(
                modifier = Modifier
                    .size(width = 20.dp, height = 20.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(shimmerColor)
            )
        }
    }
}

// ============================================================
// HÚZD LE A FRISSÍTÉSHEZ
//
// Egyedi, gesztus-alapú megvalósítás (nem a Material3 beépített
// pull-to-refresh komponense), mert a projekt Compose verziója
// nem biztos, hogy tartalmazza azt a stabil formában - ez viszont
// csak alap Compose Foundation API-kat használ, verziófüggetlen.
//
// A húzás csak akkor "él", ha az ujj a tartalom TETEJE közelében
// indul (nem középről/aljáról) - így nem zavarja a normál görgetést.
// ============================================================

@Composable
fun PullToRefreshArea(
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val triggerPx = remember(density) { with(density) { 64.dp.toPx() } }
    val maxPullPx = remember(density) { with(density) { 96.dp.toPx() } }
    val armDistancePx = remember(density) { with(density) { 130.dp.toPx() } }

    var rawOffset by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }

    val animatedOffset by animateFloatAsState(
        targetValue = rawOffset,
        animationSpec = if (isDragging) {
            snap()
        } else {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy)
        },
        label = "pullOffset"
    )

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { start ->
                        armed = start.y < armDistancePx
                        isDragging = true
                    },
                    onDragEnd = {
                        isDragging = false
                        if (armed && rawOffset >= triggerPx) {
                            onRefresh()
                        }
                        armed = false
                        rawOffset = 0f
                    },
                    onDragCancel = {
                        isDragging = false
                        armed = false
                        rawOffset = 0f
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (armed) {
                            val next = (rawOffset + dragAmount * 0.5f)
                                .coerceIn(0f, maxPullPx)
                            if (next > 0f || rawOffset > 0f) {
                                change.consume()
                            }
                            rawOffset = next
                        }
                    }
                )
            }
    ) {

        if (animatedOffset > 1f) {

            val progress = (animatedOffset / triggerPx).coerceIn(0f, 1f)

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
                    .offset { IntOffset(0, (animatedOffset * 0.4f).roundToInt()) },
                contentAlignment = Alignment.Center
            ) {

                Surface(
                    shape = CircleShape,
                    color = Color(0xFF2563EB),
                    shadowElevation = 3.dp
                ) {
                    Box(
                        modifier = Modifier.size(30.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "↻",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.rotate(progress * 360f)
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, animatedOffset.roundToInt()) }
        ) {
            content()
        }
    }
}

// ============================================================
// 15 NAPOS DÁTUMVÁLASZTÓ
// ============================================================

@Composable
private fun DateSelector(

    selectedOffset: Int,

    onDateSelected:
        (Int) -> Unit
) {

    val colors = LocalAppColors.current

    LazyRow(

        modifier =
            Modifier
                .fillMaxWidth()
                .background(
                    ThemeSettings.tabBackground(colors.screenBackground, colors.isDark)
                )
                .padding(
                    vertical = 8.dp
                ),

        horizontalArrangement =
            Arrangement.spacedBy(6.dp),

        contentPadding =
            PaddingValues(
                horizontal = 8.dp
            )
    ) {

        // ====================================================
        // BALRA
        // ====================================================

        item {

            DateArrow(

                enabled =
                    selectedOffset > -7,

                left =
                    true,

                onClick = {

                    if (
                        selectedOffset > -7
                    ) {

                        onDateSelected(
                            selectedOffset - 1
                        )
                    }
                }
            )
        }

        // ====================================================
        // -7 ... +7
        // ====================================================

        items(
            (-7..7).toList()
        ) { offset ->

            val date =
                dateForOffset(
                    offset
                )

            val dayName =
                SimpleDateFormat(
                    "EEE",
                    Locale("hu", "HU")
                )
                    .format(
                        date.time
                    )
                    .replaceFirstChar {
                        it.uppercase(
                            Locale("hu", "HU")
                        )
                    }

            val dayNumber =
                date.get(
                    Calendar.DAY_OF_MONTH
                ).toString()

            Surface(

                modifier =
                    Modifier
                        .size(
                            width = 52.dp,
                            height = 62.dp
                        )
                        .clickableWithoutRipple {
                            onDateSelected(
                                offset
                            )
                        },

                shape =
                    RoundedCornerShape(12.dp),

                color =
                    if (
                        selectedOffset == offset
                    ) {
                        Color(0xFF2563EB)
                    } else {
                        colors.cardBackground
                    },

                shadowElevation =
                    if (
                        selectedOffset == offset
                    ) {
                        3.dp
                    } else {
                        1.dp
                    }
            ) {

                Column(

                    horizontalAlignment =
                        Alignment.CenterHorizontally,

                    verticalArrangement =
                        Arrangement.Center
                ) {

                    Text(

                        text =
                            dayName.take(2),

                        fontSize =
                            10.sp,

                        fontWeight =
                            FontWeight.Bold,

                        color =
                            if (
                                selectedOffset == offset
                            ) {
                                Color.White
                            } else {
                                colors.secondaryText
                            }
                    )

                    Text(

                        text =
                            dayNumber,

                        fontSize =
                            19.sp,

                        fontWeight =
                            FontWeight.ExtraBold,

                        color =
                            if (
                                selectedOffset == offset
                            ) {
                                Color.White
                            } else {
                                colors.primaryText
                            }
                    )

                    Text(

                        text =
                            when {

                                offset == 0 ->
                                    "MA"

                                offset < 0 ->
                                    "−${-offset}"

                                else ->
                                    "+$offset"
                            },

                        fontSize =
                            8.sp,

                        fontWeight =
                            FontWeight.Bold,

                        color =
                            if (
                                selectedOffset == offset
                            ) {
                                Color(0xFFDCEBFF)
                            } else {
                                colors.tertiaryText
                            }
                    )
                }
            }
        }

        // ====================================================
        // JOBBRA
        // ====================================================

        item {

            DateArrow(

                enabled =
                    selectedOffset < 7,

                left =
                    false,

                onClick = {

                    if (
                        selectedOffset < 7
                    ) {

                        onDateSelected(
                            selectedOffset + 1
                        )
                    }
                }
            )
        }
    }
}

// ============================================================
// NYÍL
// ============================================================

@Composable
private fun DateArrow(

    enabled: Boolean,

    left: Boolean,

    onClick: () -> Unit
) {

    val colors = LocalAppColors.current

    Surface(

        modifier =
            Modifier
                .size(
                    width = 42.dp,
                    height = 62.dp
                )
                .clickableWithoutRipple(
                    enabled =
                        enabled,

                    onClick =
                        onClick
                ),

        shape =
            RoundedCornerShape(12.dp),

        color =
            if (enabled) {
                colors.cardBackground
            } else {
                colors.statusChipBackground
            }
    ) {

        Box(
            contentAlignment =
                Alignment.Center
        ) {

            Icon(

                imageVector =
                    if (left) {
                        Icons.Default.KeyboardArrowLeft
                    } else {
                        Icons.Default.KeyboardArrowRight
                    },

                contentDescription =
                    if (left) {
                        "Előző nap"
                    } else {
                        "Következő nap"
                    },

                tint =
                    if (enabled) {
                        Color(0xFF2563EB)
                    } else {
                        colors.tertiaryText
                    }
            )
        }
    }
}

// ============================================================
// DÁTUM
// ============================================================

private fun dateForOffset(
    offset: Int
): Calendar {

    return Calendar
        .getInstance()
        .apply {

            set(
                Calendar.HOUR_OF_DAY,
                12
            )

            set(
                Calendar.MINUTE,
                0
            )

            set(
                Calendar.SECOND,
                0
            )

            set(
                Calendar.MILLISECOND,
                0
            )

            add(
                Calendar.DAY_OF_YEAR,
                offset.coerceIn(
                    -7,
                    7
                )
            )
        }
}

// ============================================================
// OKOS KERESŐ
// ============================================================

private fun normalizeSearchText(value: String): String {
    return value
        .lowercase(Locale("hu", "HU"))
        .replace('á', 'a')
        .replace('é', 'e')
        .replace('í', 'i')
        .replace('ó', 'o')
        .replace('ö', 'o')
        .replace('ő', 'o')
        .replace('ú', 'u')
        .replace('ü', 'u')
        .replace('ű', 'u')
        .replace("ß", "ss")
        .trim()
}

private fun searchAliases(value: String): Set<String> {
    val normalized = normalizeSearchText(value)
    return buildSet {
        add(normalized)
        when (normalized) {
            "angol", "anglia", "english", "england" -> {
                add("angol")
                add("anglia")
                add("english")
                add("england")
                add("premier league")
            }
            "nemet", "nemetorszag", "german", "germany" -> {
                add("nemet")
                add("nemetorszag")
                add("german")
                add("germany")
                add("bundesliga")
            }
            "olasz", "olaszorszag", "italian", "italy" -> {
                add("olasz")
                add("olaszorszag")
                add("italian")
                add("italy")
                add("serie a")
            }
            "spanyol", "spanyolorszag", "spanish", "spain" -> {
                add("spanyol")
                add("spanyolorszag")
                add("spanish")
                add("spain")
                add("la liga")
            }
            "francia", "franciaorszag", "french", "france" -> {
                add("francia")
                add("franciaorszag")
                add("french")
                add("france")
                add("ligue 1")
            }
        }
    }
}

private fun smartSearchMatches(
    matches: List<Match>,
    query: String
): List<Match> {
    val cleanQuery = normalizeSearchText(query)
    if (cleanQuery.isBlank()) return matches

    val tokens = cleanQuery
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }

    if (tokens.isEmpty()) return matches

    // Az "élő/live" különleges keresési feltétel:
    // ne szöveget keressen, hanem valóban csak élő meccseket adjon vissza.
    val liveRequested = tokens.any { it == "elo" || it == "live" }
    val textTokens = tokens.filterNot { it == "elo" || it == "live" }

    data class RankedMatch(
        val match: Match,
        val score: Int
    )

    return matches
        .mapNotNull { match ->
            if (liveRequested && !match.isLive) {
                return@mapNotNull null
            }

            val home = normalizeSearchText(match.homeTeam)
            val away = normalizeSearchText(match.awayTeam)
            val league = normalizeSearchText(match.leagueName)
            val country = normalizeSearchText(match.leagueCountry)

            var score = if (liveRequested) 50 else 0

            for (token in textTokens) {
                val aliases = searchAliases(token)

                fun fieldMatch(field: String): Boolean =
                    aliases.any { alias ->
                        alias.isNotBlank() && field.contains(alias)
                    }

                val homeExact = aliases.any { it.isNotBlank() && home == it }
                val awayExact = aliases.any { it.isNotBlank() && away == it }
                val homeStarts = aliases.any { it.isNotBlank() && home.startsWith(it) }
                val awayStarts = aliases.any { it.isNotBlank() && away.startsWith(it) }
                val homeContains = fieldMatch(home)
                val awayContains = fieldMatch(away)
                val leagueMatch = fieldMatch(league)
                val countryMatch = fieldMatch(country)

                when {
                    homeExact || awayExact -> score += 100
                    homeStarts || awayStarts -> score += 80
                    homeContains || awayContains -> score += 60
                    leagueMatch -> score += 45
                    countryMatch -> score += 40
                    else -> return@mapNotNull null
                }
            }

            RankedMatch(match, score)
        }
        .sortedWith(
            compareByDescending<RankedMatch> { it.score }
                .thenBy { normalizeSearchText(it.match.homeTeam) }
                .thenBy { normalizeSearchText(it.match.awayTeam) }
        )
        .map { it.match }
}

// ============================================================
// KATTINTÁS RIPPLE NÉLKÜL
// ============================================================

private fun Modifier.clickableWithoutRipple(

    enabled: Boolean = true,

    onClick: () -> Unit
): Modifier {

    return if (enabled) {

        this.then(
            Modifier.clickableNoRipple(
                onClick
            )
        )

    } else {

        this
    }
}

// ============================================================
// CLICKABLE NO RIPPLE
// ============================================================

private fun Modifier.clickableNoRipple(
    onClick: () -> Unit
): Modifier {

    return clickable(

        indication = null,

        interactionSource =
            androidx.compose.foundation
                .interaction
                .MutableInteractionSource(),

        onClick =
            onClick
    )
}


/** Az Élő fül jelzőpontja az élő színben (az emoji helyett, hogy kövesse a beállított színt). */
@Composable
private fun LiveNavDot() {
    Box(
        modifier = Modifier
            .size(18.dp)
            .background(ThemeSettings.liveColor, androidx.compose.foundation.shape.CircleShape)
    )
}
