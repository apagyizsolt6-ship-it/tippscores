package com.example.tippscores.ui.screens

import com.example.tippscores.ui.components.onDark
import com.example.tippscores.ui.components.heroBrush
import com.example.tippscores.ui.components.premiumTopBar
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.ui.theme.glassBackdrop
import com.example.tippscores.ui.theme.ThemeSettings
import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import com.example.tippscores.ui.components.LivePulseDot
import com.example.tippscores.ui.components.popScale
import com.example.tippscores.ui.components.rememberChangeFlash
import com.example.tippscores.ui.components.rememberChangePop
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.tippscores.data.model.LineupPlayer
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchDetails
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.HeadToHeadMatch
import com.example.tippscores.data.model.MatchLineup
import com.example.tippscores.data.model.PlayerProfile
import com.example.tippscores.data.repository.MatchDetailsRepository
import com.example.tippscores.data.local.Tip
import com.example.tippscores.data.model.LeaguePlayerStat
import com.example.tippscores.data.repository.TeamProfileRepository
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.repository.StandingsRepository
import com.example.tippscores.ui.components.FormSection
import com.example.tippscores.domain.MatchPredictor
import com.example.tippscores.domain.PredictionInput
import com.example.tippscores.ui.components.LiveOddsSection
import com.example.tippscores.ui.components.OddsAlertCard
import com.example.tippscores.ui.components.OddsMovementCard
import com.example.tippscores.ui.components.MatchReplayCard
import com.example.tippscores.ui.components.ModelReportCard
import com.example.tippscores.ui.components.PredictionSection
import com.example.tippscores.ui.components.PressureCard
import com.example.tippscores.ui.components.MatchStandingsSection
import com.example.tippscores.ui.components.MatchTimelineBar
import com.example.tippscores.ui.components.PrematchOddsSection
import com.example.tippscores.ui.components.StoriesSection
import com.example.tippscores.data.model.MatchPreview
import com.example.tippscores.data.repository.PreviewRepository
import com.example.tippscores.ui.components.EventTimeline
import com.example.tippscores.ui.components.LiveRefreshBar
import com.example.tippscores.ui.components.LiveStatisticsSection
import com.example.tippscores.ui.components.PreviewSection
import com.example.tippscores.ui.components.rememberHu
import com.example.tippscores.ui.components.teamBackdrop
import com.example.tippscores.ui.components.TipSection
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

/** "Rögzítés az értesítési sávba": a meccs állása folyamatosan frissül egy értesítésben. */
@Composable
private fun PinMatchButton(
    match: com.example.tippscores.data.model.Match,
    colors: com.example.tippscores.ui.theme.AppColorScheme
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = remember { com.example.tippscores.data.local.PinnedMatchStore(context) }
    var pinned by remember(match.id) { mutableStateOf(store.isPinned(match.id)) }

    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }

    if (!TipStore.isFinishedStatus(match.status)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    pinned = store.toggle(match.id, match.homeTeam, match.awayTeam)

                    if (pinned) {
                        if (android.os.Build.VERSION.SDK_INT >= 33) {
                            permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                        com.example.tippscores.notifications.LiveScoreService.start(context)
                    } else if (store.all().isEmpty()) {
                        com.example.tippscores.notifications.LiveScoreService.stop(context)
                    }
                },
            shape = RoundedCornerShape(14.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("📌", fontSize = 18.sp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        if (pinned) "Levétel az értesítési sávról"
                        else "Rögzítés az értesítési sávba",
                        color = colors.primaryText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text(
                        "Az állás és az utolsó esemény folyamatosan frissül, az app megnyitása nélkül",
                        color = colors.tertiaryText,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

// Azok a fülek, amelyek maguk töltik / jelzik az állapotukat (nem a meccs-részletek betöltését várják).
private val SELF_LOADED_TABS = setOf(3, 4, 6, 7, 8, 9, DetailTabRequest.PITCH, DetailTabRequest.INTRO, DetailTabRequest.SIM)

// Kártyás stílusban ezek a régi fülek a Felvezető, illetve a Meccs oldal alól nyílnak.
private val UNDER_INTRO = listOf(8, 9, 4, 5, 7, 3)
private val UNDER_NOW = listOf(0, 1)
private val TAB_NAMES = listOf("Statisztika", "Események", "Kezdők", "Előzetes", "Előkészítő", "Forma és egymás ellen", "Szorzók", "Történetek", "Tabella", "Előrejelzés", "Pálya", "Felvezető", "Meccs", "🎲 Szimuláció")

private fun detailsDiagnosticsText(): String {
    val t = com.example.tippscores.data.repository.DetailsDiagnostics.text()
    return if (t.isBlank()) "" else "\n\nDiagnosztika (küldd el képernyőképen):\n$t"
}

@Composable
fun MatchDetailScreen(
    match: Match?,
    details: MatchDetails?,
    detailsLoading: Boolean,
    detailsError: String?,
    detailsRepository: MatchDetailsRepository,
    onRetryDetails: () -> Unit,
    favoriteTeamNames: Set<String>,
    onBack: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleFollowTeam: (String) -> Unit,
    onTeamClick: (String, String) -> Unit,
    onCoachClick: (String, String) -> Unit = { _, _ -> },
    previewRepository: PreviewRepository? = null,
    standingsRepository: StandingsRepository? = null,
    tipStore: TipStore? = null,
    onTipsChanged: () -> Unit = {},
    teamRepository: TeamProfileRepository? = null,
    onOpenPlayerProfile: (String, String) -> Unit = { _, _ -> },
    detailsUpdatedAt: Long? = null,
    detailsRefreshing: Boolean = false,
    onRefreshNow: () -> Unit = {},
    onOpenSlip: (() -> Unit)? = null
) {
    val colors = LocalAppColors.current
    com.example.tippscores.ui.theme.CardHomeSettings.ensureLoaded(androidx.compose.ui.platform.LocalContext.current)
    val cardStyle = com.example.tippscores.ui.theme.CardHomeSettings.isCard
    // Kártyás stílusban a még el nem kezdődött meccs a Felvezetőn, az élő és a lejátszott a Meccs oldalon nyílik
    var selectedTab by remember {
        mutableIntStateOf(
            DetailTabRequest.pending
                ?: if (!cardStyle || match == null) 0
                else if (!match.isLive && !TipStore.isFinishedStatus(match.status)) DetailTabRequest.INTRO else DetailTabRequest.NOW
        )
    }
    // Másik képernyőről kért fül (pl. a lista szorzóira koppintva a Szorzók)
    val requestedDetailTab = DetailTabRequest.pending
    LaunchedEffect(requestedDetailTab) {
        if (requestedDetailTab != null) {
            selectedTab = requestedDetailTab
            DetailTabRequest.pending = null
        }
    }

    // A részletoldalról a visszagomb előbb az összefoglaló oldalra lép
    // Fülváltás: a tartalom becsúszik, a sorok lépcsőzetesen jönnek
    val tabFx = com.example.tippscores.ui.components.rememberTabFx(selectedTab)
    androidx.activity.compose.BackHandler(enabled = cardStyle && (selectedTab in UNDER_INTRO || selectedTab in UNDER_NOW)) {
        selectedTab = if (selectedTab in UNDER_NOW) DetailTabRequest.NOW else DetailTabRequest.INTRO
    }

    // A kezdőcsapat-pálya szezonstatisztikái (a bajnoki statisztikából, játékos-azonosító szerint).
    var pitchStats by remember(match?.id) {
        mutableStateOf<Map<String, LeaguePlayerStat>>(emptyMap())
    }

    LaunchedEffect(match?.id, selectedTab) {
        val leagueId = match?.leagueId
        if ((selectedTab == 2 || selectedTab == DetailTabRequest.INTRO) && teamRepository != null && !leagueId.isNullOrBlank() && pitchStats.isEmpty()) {
            pitchStats = try {
                teamRepository.fetchLeagueStats(leagueId)
                    ?.players
                    .orEmpty()
                    .filter { !it.playerId.isNullOrBlank() }
                    .associateBy { it.playerId!! }
            } catch (e: Exception) {
                emptyMap()
            }
        }
    }

    // "Előzetes" fül: sztorik, modell-tipp, szorzók, időjárás (csak megnyitáskor töltődik).
    var preview by remember(match?.id) { mutableStateOf<MatchPreview?>(null) }
    var previewLoading by remember(match?.id) { mutableStateOf(false) }

    // Gól-visszajátszás kurzora (az idővonalon is látszik)
    var replayCursor by remember(match?.id) { mutableStateOf<Float?>(null) }

    // Tabella (a meccs bajnokságáé)
    var standings by remember(match?.leagueId) { mutableStateOf<List<StandingRow>?>(null) }

    // Több csoportos bajnokságnál csak a két csapat csoportja számít
    val groupTable = remember(standings, match?.id) {
        match?.let { com.example.tippscores.domain.StandingGroups.shared(standings, it.leagueName, it.homeTeam, it.homeTeamId, it.awayTeam, it.awayTeamId) }
    }
    val modelTable = remember(standings, match?.id) {
        match?.let { m -> standings?.let { com.example.tippscores.domain.StandingGroups.forModel(it, m.leagueName, m.homeTeam, m.homeTeamId, m.awayTeam, m.awayTeamId) } }
    }

    LaunchedEffect(match?.leagueId, selectedTab) {
        if ((selectedTab == 1 || selectedTab == 4 || selectedTab == 8 || selectedTab == 9 || selectedTab == DetailTabRequest.INTRO) && match != null && standings == null) {
            standings = if (standingsRepository == null) {
                emptyList()
            } else {
                try {
                    standingsRepository.fetchStandings(match.leagueId)
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }
    }

    LaunchedEffect(match?.id, selectedTab, match?.isLive) {
        val wantsPreview =
            selectedTab == 3 || selectedTab == 7 || selectedTab == 9 ||
                ((selectedTab == 6 || selectedTab == DetailTabRequest.INTRO || selectedTab == 2) && match?.isLive == false)

        if (wantsPreview && match != null && preview == null && previewRepository != null) {
            previewLoading = true
            preview = try {
                previewRepository.fetch(match.id, match.leagueId, match.isLive)
            } catch (e: Exception) {
                null
            }
            previewLoading = false
        }
    }

    // "Tipp" fül: saját tipp + automatikus kiértékelés a végeredmény után.
    var tipVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(match?.id, match?.status, match?.homeScore, match?.awayScore) {
        if (match != null && tipStore != null && tipStore.settleFrom(listOf(match))) {
            tipVersion++
            onTipsChanged()
        }
    }

    val currentTip = remember(match?.id, tipVersion) {
        match?.let { tipStore?.get(it.id) }
    }

    // Kártyán megnyitott játékos (pálya nézetben rákoppintva).
    var selectedPlayer by remember { mutableStateOf<LineupPlayer?>(null) }
    var selectedPlayerTeam by remember { mutableStateOf("") }

    var showDetailColor by remember { mutableStateOf(false) }
    // Színes kinézet: saját fejléc és kerek fülek, a ✎ ezek elemeit kapcsolja
    val colorLook = com.example.tippscores.ui.theme.CardHomeSettings.isColor
    var showColorEdit by remember { mutableStateOf(false) }
    if (showColorEdit) com.example.tippscores.ui.components.TabEditDialog(tab = "CDETAIL", onDismiss = { showColorEdit = false })
    if (showDetailColor) {
        com.example.tippscores.ui.components.TabColorDialog(
            tabKey = "DETAIL",
            onDismiss = { showDetailColor = false }
        )
    }
    // A részletek saját színe követi az akcentet is, amíg az oldal nyitva van
    androidx.compose.runtime.DisposableEffect(Unit) {
        val previous = ThemeSettings.activeTabKey
        ThemeSettings.activeTabKey = "DETAIL"
        onDispose { ThemeSettings.activeTabKey = previous }
    }

    // A Szorzók oldal állapota közös az alsó sávval
    val oddsBoard = remember(match?.id) { match?.let { com.example.tippscores.ui.components.OddsBoardState(it) } }
    val cardPal = com.example.tippscores.ui.theme.CardHomeSettings.palette
    val glassDetail = cardStyle && com.example.tippscores.ui.theme.CardHomeSettings.glassOn
    val detailPage = if (cardStyle && (!colors.isDark || glassDetail)) cardPal.page
    else ThemeSettings.tabBackgroundFor("DETAIL", colors.screenBackground, colors.isDark)
    // Élő csapatszínek: az oldal a két csapat színébe öltözik, és követi a meccset
    val skin = com.example.tippscores.ui.components.rememberTeamSkin(
        match, match != null && TipStore.isFinishedStatus(match.status), poll = selectedTab != DetailTabRequest.PITCH
    )
    Scaffold(
        modifier = (if (glassDetail) Modifier.glassBackdrop(colors.isDark) else Modifier)
            .then(if (skin != null) Modifier.teamBackdrop(skin, detailPage, colors.isDark) else Modifier),
        containerColor = if (skin != null) Color.Transparent else detailPage,
        bottomBar = {
            if (cardStyle && match != null && !match.isLive && !TipStore.isFinishedStatus(match.status)) {
                if (selectedTab == 6 && oddsBoard != null) {
                    com.example.tippscores.ui.components.OddsBoardBar(oddsBoard, preview?.odds, onOpenSlip)
                } else if (oddsBoard != null) {
                    com.example.tippscores.ui.components.MatchIntroBar(oddsBoard, preview?.odds, onPick = { selectedTab = 6 }) {
                        com.example.tippscores.ui.components.CardDetailBottomBar(match = match, onOpenSlip = onOpenSlip)
                    }
                }
            }
        },
        topBar = {
            if (colorLook && match != null && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CD_HEAD)) {
                com.example.tippscores.ui.components.ColorMatchHead(
                    match = match,
                    finished = TipStore.isFinishedStatus(match.status),
                    onBack = onBack,
                    onToggleFavorite = onToggleFavorite,
                    onEdit = { showColorEdit = true },
                    onTeam = onTeamClick
                )
            } else if (cardStyle) {
                com.example.tippscores.ui.components.CardDetailHeader(
                    match = match,
                    finished = match != null && TipStore.isFinishedStatus(match.status),
                    onBack = onBack,
                    onToggleFavorite = onToggleFavorite,
                    onColor = { showDetailColor = true },
                    skin = skin
                )
            } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .premiumTopBar()
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "←",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(end = 14.dp)
                        .clickable(onClick = onBack)
                )
                Text(
                    text = "Mérkőzés részletei",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "🎨",
                    fontSize = 18.sp,
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .clickable { showDetailColor = true }
                )
            }
            }
        }
    ) { paddingValues ->
        if (match == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("⚽", fontSize = 36.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Ez a mérkőzés már nem érhető el.",
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = 14.dp,
                vertical = 14.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!cardStyle) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        match.leagueCountryFlag.ifBlank { "🏆" },
                        fontSize = 16.sp
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        match.leagueCountry,
                        color = colors.secondaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        "  •  ",
                        color = colors.tertiaryText,
                        fontSize = 12.sp
                    )
                    Text(
                        match.leagueName,
                        color = colors.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }

            item {
                MatchHeaderCard(
                    match = match,
                    colors = colors,
                    favoriteTeamNames = favoriteTeamNames,
                    onToggleFollowTeam = onToggleFollowTeam,
                    onTeamClick = onTeamClick
                )
            }

            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleFavorite(match.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector =
                                if (match.isFavorite) Icons.Filled.Star
                                else Icons.Outlined.Star,
                            contentDescription = "Kedvenc meccs",
                            tint =
                                if (match.isFavorite) Color(0xFFF59E0B)
                                else colors.tertiaryText
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (match.isFavorite)
                                "Eltávolítás a kedvencekből"
                            else
                                "Hozzáadás a kedvencekhez",
                            color = colors.primaryText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            }
            // Kártyás stílusban ez egy kis gombostű a fejlécben
            if (!cardStyle) {
            item {
                PinMatchButton(match = match, colors = colors)
            }
            }

            if (!cardStyle) item {
                if (details?.hasPrediction == true || details?.hasWeather == true || details?.hasInjuries == true) {
                    ExtraInfoCard(details)
                }
            }

            item {
            // Az élő pálya csak futó meccsnél fül; ha épp nyitva van a lefújáskor, nem tűnik el
            val showPitch = previewRepository != null && (match.isLive || selectedTab == DetailTabRequest.PITCH)
            if (cardStyle) {
                val upcomingNow = !match.isLive && !TipStore.isFinishedStatus(match.status)
                val simTab = !TipStore.isFinishedStatus(match.status) && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.PR_SIM)
                val base0 = if (upcomingNow) listOf(DetailTabRequest.INTRO, 6, 2) else listOf(DetailTabRequest.NOW, 6, 2, DetailTabRequest.INTRO)
                val base = if (simTab || selectedTab == DetailTabRequest.SIM) base0.take(1) + DetailTabRequest.SIM + base0.drop(1) else base0
                val order = if (showPitch) listOf(base.first(), DetailTabRequest.PITCH) + base.drop(1) else base
                val under = selectedTab in UNDER_INTRO || selectedTab in UNDER_NOW
                val parent = if (selectedTab in UNDER_NOW) DetailTabRequest.NOW else if (under) DetailTabRequest.INTRO else selectedTab
                val tone = com.example.tippscores.ui.components.PageTone.now()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (colorLook && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CD_TABS)) {
                        com.example.tippscores.ui.components.ColorTabs(order.map { TAB_NAMES[it] }, order.indexOf(parent)) { selectedTab = order[it] }
                    } else {
                        com.example.tippscores.ui.components.SlantTabs(order.map { TAB_NAMES[it] }, order.indexOf(parent), tone) { selectedTab = order[it] }
                    }
                    if (under) com.example.tippscores.ui.components.PageBack(TAB_NAMES[selectedTab], TAB_NAMES[parent]) { selectedTab = parent }
                }
            } else {
            val titles = listOf("Statisztika", "Események", "Összeállítás", "Előzetes", "Előkészítő", "Forma / H2H", "Szorzók", "Történetek", "Tabella", "Előrejelzés", "Pálya")
            val simTab = !TipStore.isFinishedStatus(match.status) && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.PR_SIM)
            val tabs = (if (showPitch) listOf(DetailTabRequest.PITCH) else emptyList()) + (if (simTab || selectedTab == DetailTabRequest.SIM) listOf(DetailTabRequest.SIM) else emptyList()) + (0..9)
            ScrollableTabRow(
                    selectedTabIndex = tabs.indexOf(selectedTab).coerceAtLeast(0),
                    containerColor = colors.cardBackground,
                    contentColor = ThemeSettings.accent,
                    edgePadding = 4.dp
                ) {
                    tabs.forEach { index ->
                        val title = if (index == DetailTabRequest.SIM) "🎲 Szimuláció" else titles[index]
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            selectedContentColor = ThemeSettings.accent,
                            unselectedContentColor = colors.secondaryText,
                            text = {
                                Text(
                                    title,
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedTab == index) FontWeight.ExtraBold else FontWeight.SemiBold
                                )
                            }
                        )
                    }
                }
            }
            }

            if (detailsLoading && selectedTab !in SELF_LOADED_TABS) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Részletes adatok betöltése…",
                                color = colors.secondaryText,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            } else if (detailsError != null && selectedTab !in SELF_LOADED_TABS) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "A részletes adatok most nem érhetők el.",
                                color = colors.primaryText,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                detailsError,
                                color = colors.tertiaryText,
                                fontSize = 10.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(10.dp))
                            IconButton(onClick = onRetryDetails) {
                                Icon(Icons.Default.Refresh, "Újrapróbálás")
                            }
                        }
                    }
                }
            } else {
                // Automatikus frissítés állapotsáv (statisztika, események, összeállítás fülön).
                if ((selectedTab <= 2 || selectedTab == DetailTabRequest.NOW) && !TipStore.isFinishedStatus(match.status)) {
                    item {
                        LiveRefreshBar(
                            isLive = match.isLive,
                            intervalSeconds = if (match.isLive) 15 else 60,
                            updatedAt = detailsUpdatedAt,
                            refreshing = detailsRefreshing,
                            onRefresh = onRefreshNow
                        )
                    }
                }

                // Hosszabbítás: kiírt percek vagy becslés a félidő végén
                if (match.isLive && com.example.tippscores.ui.components.addedTimeRelevant(match)) {
                    item(key = "addedTime") { com.example.tippscores.ui.components.AddedTimeBanner(match, details) }
                }

                with(com.example.tippscores.ui.components.TabSlideScope(this, tabFx)) { when (selectedTab) {
                    DetailTabRequest.INTRO -> {
                        item(key = "matchIntro") {
                            com.example.tippscores.ui.components.MatchIntroPage(
                                match = match, details = details, loading = detailsLoading, preview = preview, standings = groupTable,
                                players = pitchStats.values.toList(), onOpen = { selectedTab = it },
                                links = listOf(
                                    com.example.tippscores.ui.components.PageLink(8, "Tabella", "A bajnokság állása"),
                                    com.example.tippscores.ui.components.PageLink(9, "Előrejelzés", "Mit mond a modell?"),
                                    com.example.tippscores.ui.components.PageLink(4, "Előkészítő", "Szorzómozgás, tippek"),
                                    com.example.tippscores.ui.components.PageLink(5, "Forma és egymás ellen", "Minden meccs listában"),
                                    com.example.tippscores.ui.components.PageLink(7, "Történetek", "Hírek, idézetek"),
                                    com.example.tippscores.ui.components.PageLink(3, "Előzetes", "Irodák szorzói, időjárás")
                                )
                            )
                        }
                    }

                    DetailTabRequest.NOW -> {
                        item(key = "matchNow") {
                            Column {
                                com.example.tippscores.ui.components.MatchNowPage(
                                    match = match, details = details, finished = TipStore.isFinishedStatus(match.status), onOpen = { selectedTab = it },
                                    links = listOf(
                                        com.example.tippscores.ui.components.PageLink(0, "Statisztika", "Minden mutató"),
                                        com.example.tippscores.ui.components.PageLink(1, "Események", "Esélygörbe, visszajátszás")
                                    )
                                )
                            }
                        }
                    }

                    DetailTabRequest.SIM -> {
                        item(key = "matchSim") {
                            com.example.tippscores.ui.components.MatchSimPage(match = match, details = details, finished = TipStore.isFinishedStatus(match.status))
                        }
                    }

                    DetailTabRequest.PITCH -> {
                        item(key = "livePitch") {
                            if (previewRepository != null) {
                                com.example.tippscores.ui.components.LivePitchCard(
                                    match = match,
                                    fetch = { m -> previewRepository.fetchPitch(m) }
                                )
                            }
                        }
                    }

                    0 -> {
                        item {
                            if (details?.statistics.isNullOrEmpty()) {
                                StatisticsSection(
                                    details = details,
                                    homeTeam = match.homeTeam,
                                    awayTeam = match.awayTeam
                                )
                            } else {
                                LiveStatisticsSection(
                                    stats = details?.statistics.orEmpty(),
                                    homeTeam = match.homeTeam,
                                    awayTeam = match.awayTeam
                                )

                                Spacer(Modifier.height(10.dp))

                                PressureCard(
                                    matchId = match.id,
                                    status = match.status,
                                    stats = details?.statistics.orEmpty(),
                                    homeTeam = match.homeTeam,
                                    awayTeam = match.awayTeam,
                                    isLive = match.isLive
                                )
                            }
                        }
                    }

                    1 -> {
                        if (details?.events.isNullOrEmpty()) {
                            item { EmptyDetailsCard("Még nincsenek események (gól, lap, csere)." + detailsDiagnosticsText()) }
                        } else {
                            item {
                                MatchTimelineBar(
                                    events = details?.events.orEmpty(),
                                    homeTeam = match.homeTeam,
                                    awayTeam = match.awayTeam,
                                    status = match.status,
                                    isLive = match.isLive,
                                    isFinished = TipStore.isFinishedStatus(match.status),
                                    cursorMinute = replayCursor
                                )
                            }

                            item { Spacer(Modifier.height(10.dp)) }

                            item {
                                // Esélygörbe: a várható gólokat a modell adja (a tabella betöltése után)
                                val curveBase = remember(modelTable, details?.form, details?.headToHead, match.id) {
                                    modelTable?.takeIf { it.isNotEmpty() }?.let { rows ->
                                        MatchPredictor.predict(
                                            PredictionInput(
                                                homeTeam = match.homeTeam,
                                                awayTeam = match.awayTeam,
                                                homeTeamId = match.homeTeamId,
                                                awayTeamId = match.awayTeamId,
                                                standings = rows,
                                                form = details?.form,
                                                headToHead = details?.headToHead.orEmpty()
                                            )
                                        )
                                    }
                                }
                                com.example.tippscores.ui.components.WinProbCard(
                                    events = details?.events.orEmpty(),
                                    homeTeam = match.homeTeam,
                                    awayTeam = match.awayTeam,
                                    status = match.status,
                                    isLive = match.isLive,
                                    isFinished = TipStore.isFinishedStatus(match.status),
                                    expectedHome = curveBase?.expectedHomeGoals,
                                    expectedAway = curveBase?.expectedAwayGoals,
                                    cursorMinute = replayCursor
                                )
                            }

                            item { Spacer(Modifier.height(10.dp)) }

                            item {
                                MatchReplayCard(
                                    events = details?.events.orEmpty(),
                                    homeTeam = match.homeTeam,
                                    awayTeam = match.awayTeam,
                                    status = match.status,
                                    isLive = match.isLive,
                                    finalHome = match.homeScore,
                                    finalAway = match.awayScore,
                                    onCursorChange = { replayCursor = it }
                                )
                            }

                            item { Spacer(Modifier.height(10.dp)) }

                            item {
                                EventTimeline(
                                    events = details?.events.orEmpty(),
                                    homeTeam = match.homeTeam,
                                    awayTeam = match.awayTeam,
                                    matchId = match.id,
                                    isLive = match.isLive
                                )
                            }
                        }
                    }

                    2 -> {
                        val homeLineup = details?.homeLineup ?: MatchLineup()
                        val awayLineup = details?.awayLineup ?: MatchLineup()
                        val hasStarters =
                            homeLineup.startingPlayers.isNotEmpty() ||
                                awayLineup.startingPlayers.isNotEmpty()

                        if (hasStarters) {
                            // Egy közös pálya: hazai felül, vendég alul.
                            item {
                                com.example.tippscores.ui.components.LineupPage(
                                    match = match,
                                    details = details ?: com.example.tippscores.data.model.MatchDetails(),
                                    playerStats = pitchStats,
                                    news = preview?.storylines.orEmpty().map { it.text },
                                    onPlayerClick = { player, teamName ->
                                        val playerId = player.id
                                        if (!playerId.isNullOrBlank()) {
                                            // Teljes képernyős játékosprofil
                                            onOpenPlayerProfile(playerId, player.name)
                                        } else {
                                            selectedPlayer = player
                                            selectedPlayerTeam = teamName
                                        }
                                    },
                                    onCoachClick = onCoachClick
                                )
                            }
                        } else if (details?.hasLineups == true) {
                            // Csak cserepad érkezett: a régi, listás nézet.
                            item {
                                LineupSection(
                                    title = TeamNames.display(match.homeTeam),
                                    lineup = homeLineup,
                                    onPlayerClick = { player ->
                                        selectedPlayer = player
                                        selectedPlayerTeam = match.homeTeam
                                    },
                                    onCoachClick = onCoachClick
                                )
                            }
                            item {
                                LineupSection(
                                    title = TeamNames.display(match.awayTeam),
                                    lineup = awayLineup,
                                    onPlayerClick = { player ->
                                        selectedPlayer = player
                                        selectedPlayerTeam = match.awayTeam
                                    },
                                    onCoachClick = onCoachClick
                                )
                            }
                        }

                        // Kezdőcsapat-korrekció és játékvezető (ha van megerősített kezdő, illetve bírónév)
                        val extraMatch = match
                        val extraDetails = details
                        if (extraMatch != null && extraDetails != null) {
                            if (hasStarters) item { com.example.tippscores.ui.components.LineupImpactCard(extraMatch, extraDetails, pitchStats) }
                            if (extraDetails.referee != null) item { com.example.tippscores.ui.components.RefereeCard(extraMatch, extraDetails) }
                        }
                        if (details?.hasLineups != true) {
                            item {
                                EmptyDetailsCard("A kezdőcsapat és a cserepad ehhez a mérkőzéshez jelenleg nem érhető el.")
                            }
                        }
                    }

                    3 -> {
                        item {
                            PreviewSection(
                                preview = preview,
                                loading = previewLoading,
                                injuries = details?.injuries.orEmpty()
                            )
                        }
                    }

                    4 -> {
                        item {
                            com.example.tippscores.ui.components.MatchPrepSection(
                                match = match,
                                details = details,
                                standings = groupTable,
                                loading = detailsLoading
                            )
                        }
                    }

                    5 -> {
                        item {
                            FormSection(
                                form = details?.form,
                                homeTeam = match.homeTeam,
                                awayTeam = match.awayTeam
                            )
                        }

                        item { Spacer(Modifier.height(10.dp)) }

                        item {
                            HeadToHeadSection(
                                matches = details?.headToHead.orEmpty(),
                                homeTeam = match.homeTeam,
                                awayTeam = match.awayTeam
                            )
                        }
                    }

                    6 -> {
                        item {
                            if (match.isLive && previewRepository != null) {
                                // Élő meccs: élő (in-play) szorzók + élő értékkereső
                                var liveOddsNow by remember(match.id) {
                                    mutableStateOf<com.example.tippscores.data.model.LiveOdds?>(null)
                                }
                                val liveBase = remember(modelTable, details?.form, details?.headToHead, match.id) {
                                    modelTable?.let { rows ->
                                        MatchPredictor.predict(
                                            PredictionInput(
                                                homeTeam = match.homeTeam,
                                                awayTeam = match.awayTeam,
                                                homeTeamId = match.homeTeamId,
                                                awayTeamId = match.awayTeamId,
                                                standings = rows,
                                                form = details?.form,
                                                headToHead = details?.headToHead.orEmpty()
                                            )
                                        )
                                    }
                                }
                                LiveOddsSection(
                                    matchId = match.id,
                                    active = !TipStore.isFinishedStatus(match.status),
                                    fetch = { id -> previewRepository.fetchLiveOdds(id) },
                                    onOdds = { liveOddsNow = it }
                                )
                                Spacer(Modifier.height(10.dp))
                                com.example.tippscores.ui.components.LiveValueCard(
                                    prediction = liveBase,
                                    odds = liveOddsNow
                                )
                            } else {
                                // Kezdés előtt (és a meccs után): meccs előtti szorzók
                                if (cardStyle && !TipStore.isFinishedStatus(match.status)) {
                                    if (oddsBoard != null) {
                                        com.example.tippscores.ui.components.OddsBoardView(oddsBoard, preview?.odds, previewLoading, onOpenSlip)
                                    }
                                } else {
                                    PrematchOddsSection(
                                        odds = preview?.odds,
                                        loading = previewLoading,
                                        finished = TipStore.isFinishedStatus(match.status),
                                        match = match,
                                        onOpenSlip = onOpenSlip
                                    )
                                }

                                if (!TipStore.isFinishedStatus(match.status)) {
                                    if (!cardStyle) {
                                        Spacer(Modifier.height(10.dp))
                                        com.example.tippscores.ui.components.TippmixOddsCard(match = match)
                                        Spacer(Modifier.height(10.dp))
                                        com.example.tippscores.ui.components.CorrectScoreCard(match, preview?.odds, previewLoading)
                                    }
                                    // Kártyás nézetben összecsukva, hogy a szorzók legyenek elöl
                                    var extrasOpen by remember(match.id) { mutableStateOf(!cardStyle) }
                                    if (cardStyle) {
                                        Text(
                                            if (extrasOpen) "Szorzóriasztás és szorzómozgás  ▾" else "Szorzóriasztás és szorzómozgás  ▸",
                                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp))
                                                .background(colors.cardBackground).clickable { extrasOpen = !extrasOpen }.padding(16.dp),
                                            color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (extrasOpen) {
                                        Spacer(Modifier.height(10.dp))
                                        OddsAlertCard(
                                            matchId = match.id,
                                            leagueId = match.leagueId,
                                            homeTeam = match.homeTeam,
                                            awayTeam = match.awayTeam,
                                            odds = preview?.odds
                                        )

                                        Spacer(Modifier.height(10.dp))
                                        OddsMovementCard(
                                            matchId = match.id,
                                            odds = preview?.odds
                                        )
                                    }
                                }
                            }
                        }
                    }

                    7 -> {
                        item {
                            StoriesSection(
                                preview = preview,
                                loading = previewLoading,
                                homeTeam = match.homeTeam,
                                awayTeam = match.awayTeam
                            )
                        }
                    }

                    8 -> {
                        item {
                            MatchStandingsSection(
                                rows = standings,
                                homeTeam = match.homeTeam,
                                awayTeam = match.awayTeam,
                                homeTeamId = match.homeTeamId,
                                awayTeamId = match.awayTeamId,
                                leagueName = match.leagueName
                            )
                        }
                    }

                    9 -> {
                        item {
                            val explainContext = androidx.compose.ui.platform.LocalContext.current
                            val predictionInput = remember(modelTable, details?.form, details?.headToHead, match.id) {
                                modelTable?.let { rows ->
                                    val leagueFactors = try {
                                        com.example.tippscores.data.local.CalibrationLogStore(explainContext)
                                            .leagueProfiles().lookup(match.leagueId)
                                    } catch (_: Exception) {
                                        null
                                    }
                                    PredictionInput(
                                        homeTeam = match.homeTeam,
                                        awayTeam = match.awayTeam,
                                        homeTeamId = match.homeTeamId,
                                        awayTeamId = match.awayTeamId,
                                        standings = rows,
                                        form = details?.form,
                                        headToHead = details?.headToHead.orEmpty(),
                                        leagueFactors = leagueFactors
                                    )
                                }
                            }
                            val prediction = remember(predictionInput) {
                                predictionInput?.let { MatchPredictor.predict(it) }
                            }

                            com.example.tippscores.ui.components.StandingsWarning(
                                leagueId = match.leagueId,
                                standings = standings
                            )

                            if (prediction != null && !TipStore.isFinishedStatus(match.status)) {
                                val previewText = remember(prediction, groupTable, details?.headToHead, match.id) {
                                    com.example.tippscores.domain.MatchPreviewText.build(
                                        homeRaw = match.homeTeam,
                                        awayRaw = match.awayTeam,
                                        prediction = prediction,
                                        homeRow = com.example.tippscores.domain.MatchPreviewText.findRow(groupTable, match.homeTeam, match.homeTeamId),
                                        awayRow = com.example.tippscores.domain.MatchPreviewText.findRow(groupTable, match.awayTeam, match.awayTeamId),
                                        headToHead = details?.headToHead.orEmpty(),
                                        home = TeamNames.display(match.homeTeam),
                                        away = TeamNames.display(match.awayTeam)
                                    )
                                }
                                com.example.tippscores.ui.components.PreviewTextCard(previewText)
                                Spacer(Modifier.height(10.dp))
                            }

                            PredictionSection(
                                prediction = prediction,
                                odds = preview?.odds,
                                homeTeam = match.homeTeam,
                                awayTeam = match.awayTeam,
                                finished = TipStore.isFinishedStatus(match.status)
                            )

                            Spacer(Modifier.height(10.dp))

                            if (prediction != null && predictionInput != null) {
                                val explanation = remember(prediction) {
                                    com.example.tippscores.domain.ModelExplainer.explain(predictionInput, prediction)
                                }
                                com.example.tippscores.ui.components.ModelExplainCard(
                                    explanation = explanation,
                                    homeTeam = match.homeTeam,
                                    awayTeam = match.awayTeam
                                )
                                Spacer(Modifier.height(10.dp))
                            }

                            // A jóslat naplózása (csak kezdés előtt) + a lezárt meccs kiértékelése
                            val logContext = androidx.compose.ui.platform.LocalContext.current
                            var logVersion by remember(match.id) { mutableStateOf(0) }

                            LaunchedEffect(prediction, match.status) {
                                val log = com.example.tippscores.data.local.PredictionLogStore(logContext)
                                if (prediction != null && prediction.dataScore >= 2 &&
                                    !match.isLive && !TipStore.isFinishedStatus(match.status)
                                ) {
                                    log.log(match, prediction)
                                    logVersion++
                                }
                                if (log.settleFrom(listOf(match))) logVersion++
                            }

                            if (prediction != null) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val top = prediction.topScores.firstOrNull()
                                            val rows = mutableListOf(
                                                com.example.tippscores.data.util.CardRow(
                                                    "${TeamNames.display(match.homeTeam)} győzelem",
                                                    "${(prediction.homeWin * 100).toInt()}%",
                                                    strong = true
                                                ),
                                                com.example.tippscores.data.util.CardRow(
                                                    "Döntetlen",
                                                    "${(prediction.draw * 100).toInt()}%",
                                                    strong = true
                                                ),
                                                com.example.tippscores.data.util.CardRow(
                                                    "${TeamNames.display(match.awayTeam)} győzelem",
                                                    "${(prediction.awayWin * 100).toInt()}%",
                                                    strong = true
                                                ),
                                                com.example.tippscores.data.util.CardRow(
                                                    "Várható gólok",
                                                    String.format(
                                                        java.util.Locale.US, "%.1f – %.1f",
                                                        prediction.expectedHomeGoals,
                                                        prediction.expectedAwayGoals
                                                    )
                                                ),
                                                com.example.tippscores.data.util.CardRow(
                                                    "Több mint 2,5 gól",
                                                    "${(prediction.over25 * 100).toInt()}%"
                                                ),
                                                com.example.tippscores.data.util.CardRow(
                                                    "Mindkét csapat szerez gólt",
                                                    "${(prediction.bothTeamsScore * 100).toInt()}%"
                                                )
                                            )
                                            if (top != null) {
                                                rows += com.example.tippscores.data.util.CardRow(
                                                    "Legvalószínűbb eredmény",
                                                    "${top.homeGoals} – ${top.awayGoals}",
                                                    sub = "${(top.probability * 100).toInt()}% esély"
                                                )
                                            }
                                            com.example.tippscores.data.util.ShareCard.share(
                                                context = logContext,
                                                title = "🔮 ${TeamNames.display(match.homeTeam)} – ${TeamNames.display(match.awayTeam)}",
                                                subtitle = "Előrejelzés (megbízhatóság: ${prediction.confidenceLabel})",
                                                rows = rows,
                                                footer = "Tippscores modell • statisztikai becslés"
                                            )
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
                                ) {
                                    Text(
                                        "📤 Előrejelzés megosztása képként",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        color = ThemeSettings.accent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }

                                Spacer(Modifier.height(10.dp))
                            }

                            ModelReportCard(refreshKey = logVersion)
                        }
                    }

                }
                Unit }
            }
        }
    }

    val currentPlayer = selectedPlayer

    if (currentPlayer != null) {

        var playerProfile by remember(currentPlayer.id) { mutableStateOf<PlayerProfile?>(null) }
        var profileLoading by remember(currentPlayer.id) { mutableStateOf(currentPlayer.id != null) }

        LaunchedEffect(currentPlayer.id) {
            val playerId = currentPlayer.id
            if (playerId != null) {
                profileLoading = true
                playerProfile = try {
                    detailsRepository.fetchPlayerProfile(playerId)
                } catch (e: Exception) {
                    null
                }
                profileLoading = false
            }
        }

        PlayerCardDialog(
            player = currentPlayer,
            teamName = selectedPlayerTeam,
            profile = playerProfile,
            profileLoading = profileLoading,
            onDismiss = { selectedPlayer = null }
        )
    }
}

@Composable
private fun MatchHeaderCard(
    match: Match,
    colors: com.example.tippscores.ui.theme.AppColorScheme,
    favoriteTeamNames: Set<String>,
    onToggleFollowTeam: (String) -> Unit,
    onTeamClick: (String, String) -> Unit
) {
    // Prémium hősz-kártya: mély színátmenetes háttér, fehér szöveg, világos és sötét módban is
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (match.isLive) ThemeSettings.liveColor.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.10f)
        )
    ) {
        val goalFlash = rememberChangeFlash((match.homeScore ?: -1) + 1000 * (match.awayScore ?: -1))
        Column(
            modifier = Modifier
                .background(heroBrush(match.isLive))
                .drawBehind {
                    val a = goalFlash.value
                    if (a > 0f) drawRect(Color.White.copy(alpha = 0.20f * a))
                }
                .padding(18.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (match.isLive) ThemeSettings.liveColor else Color.White.copy(alpha = 0.12f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (match.isLive) {
                        LivePulseDot()
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = match.status,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            TeamDetailRow(
                name = match.homeTeam,
                logoUrl = match.homeTeamLogo,
                country = match.leagueCountry,
                teamId = match.homeTeamId,
                score = match.homeScore,
                isFollowed = favoriteTeamNames.contains(match.homeTeam),
                primaryText = Color.White,
                onFollowClick = { onToggleFollowTeam(match.homeTeam) },
                onProfileClick = { onTeamClick(match.homeTeam, match.homeTeamLogo) }
            )

            Spacer(Modifier.height(12.dp))

            TeamDetailRow(
                name = match.awayTeam,
                logoUrl = match.awayTeamLogo,
                country = match.leagueCountry,
                teamId = match.awayTeamId,
                score = match.awayScore,
                isFollowed = favoriteTeamNames.contains(match.awayTeam),
                primaryText = Color.White,
                onFollowClick = { onToggleFollowTeam(match.awayTeam) },
                onProfileClick = { onTeamClick(match.awayTeam, match.awayTeamLogo) }
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = "Koppints a csapat nevére a követéshez.",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun TeamDetailRow(
    name: String,
    logoUrl: String,
    country: String = "",
    teamId: String? = null,
    score: Int?,
    isFollowed: Boolean,
    primaryText: Color,
    onFollowClick: () -> Unit,
    onProfileClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onFollowClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TeamLogo(
            logoUrl = logoUrl,
            teamName = name,
            size = 38.dp,
            country = country,
            teamId = teamId
        )
        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = (if (isFollowed) "● " else "") + TeamNames.display(name),
                color = if (isFollowed) ThemeSettings.accent.onDark() else primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                modifier = Modifier.clickable(onClick = onProfileClick)
            )
            Text(
                text = "Csapatprofil",
                color = ThemeSettings.accent.onDark(),
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onProfileClick)
            )
        }

        val scorePop = rememberChangePop(score)
        Text(
            text = score?.toString() ?: "-",
            color = primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 24.sp,
            modifier = Modifier
                .popScale(scorePop)
                .background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun TeamLogo(
    logoUrl: String,
    teamName: String,
    size: androidx.compose.ui.unit.Dp,
    country: String = "",
    teamId: String? = null
) {
    com.example.tippscores.ui.components.TeamBadge(
        name = teamName,
        logoUrl = logoUrl,
        size = size,
        circle = true,
        country = country,
        teamId = teamId
    )
}

@Composable
private fun StatisticsSection(
    details: MatchDetails?,
    homeTeam: String,
    awayTeam: String
) {
    val colors = LocalAppColors.current
    val stats = details?.statistics.orEmpty()

    if (stats.isEmpty()) {
        EmptyDetailsCard("A részletes statisztika ehhez a mérkőzéshez jelenleg nem érhető el." + detailsDiagnosticsText())
        return
    }

    val possession = stats.find {
        it.label.contains("labdabirtok", true) || it.label.contains("possession", true)
    }
    val otherStats = stats.filter { it != possession }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {

        possession?.let {
            PossessionCard(it, homeTeam, awayTeam, colors)
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Mérkőzés statisztikák",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(12.dp))

                otherStats.forEachIndexed { index, stat ->
                    ProfessionalStatisticRow(stat, colors)
                    if (index != otherStats.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = colors.divider.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PossessionCard(
    stat: com.example.tippscores.data.model.MatchStatistic,
    homeTeam: String,
    awayTeam: String,
    colors: com.example.tippscores.ui.theme.AppColorScheme
) {
    val home = stat.home.replace("%", "").trim().toFloatOrNull() ?: 50f
    val away = stat.away.replace("%", "").trim().toFloatOrNull() ?: 50f

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "Labdabirtoklás",
                color = colors.secondaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(TeamNames.display(homeTeam), color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(TeamNames.display(awayTeam), color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }

            Spacer(Modifier.height(8.dp))

            // Animált sáv: a hányad rajzolási fázisban olvasódik, így élő változáskor sem épül újra képkockánként
            val total = (home + away).takeIf { it > 0f } ?: 100f
            val target = (home / total).coerceIn(0.08f, 0.92f)
            val frac = remember { androidx.compose.animation.core.Animatable(target) }
            androidx.compose.runtime.LaunchedEffect(target) {
                frac.animateTo(target, androidx.compose.animation.core.tween(700))
            }
            val homeColor = ThemeSettings.accent
            val awayColor = Color(0xFFDC2626)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .drawBehind {
                        val split = size.width * frac.value
                        drawRect(homeColor, size = androidx.compose.ui.geometry.Size(split, size.height))
                        drawRect(
                            awayColor,
                            topLeft = androidx.compose.ui.geometry.Offset(split, 0f),
                            size = androidx.compose.ui.geometry.Size(size.width - split, size.height)
                        )
                    }
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${home.toInt()}%", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("${away.toInt()}%", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun ProfessionalStatisticRow(
    stat: com.example.tippscores.data.model.MatchStatistic,
    colors: com.example.tippscores.ui.theme.AppColorScheme
) {
    val homeNum = stat.home.replace(",", ".").replace("%", "").trim().toFloatOrNull()
    val awayNum = stat.away.replace(",", ".").replace("%", "").trim().toFloatOrNull()
    val total = (homeNum ?: 0f) + (awayNum ?: 0f)
    val homeRatio = if (total > 0) (homeNum ?: 0f) / total else 0.5f

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stat.home,
                color = if ((homeNum ?: 0f) > (awayNum ?: 0f)) ThemeSettings.accent else colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.width(48.dp)
            )
            Text(
                stat.label,
                color = colors.secondaryText,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            Text(
                stat.away,
                color = if ((awayNum ?: 0f) > (homeNum ?: 0f)) Color(0xFFDC2626) else colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.width(48.dp)
            )
        }

        if (homeNum != null && awayNum != null && total > 0f) {
            Spacer(Modifier.height(6.dp))
            val barAnim = remember { Animatable(0f) }
            LaunchedEffect(homeRatio) { barAnim.animateTo(homeRatio, tween(600)) }
            val barColor = ThemeSettings.accent
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.divider.copy(alpha = 0.3f))
                    .drawBehind {
                        drawRect(barColor, size = Size(size.width * barAnim.value, size.height))
                    }
            )
        }
    }
}

@Composable
private fun EventRow(event: MatchEvent) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                event.minute,
                color = ThemeSettings.accent,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                modifier = Modifier.width(40.dp)
            )
            Text(
                eventIcon(event.type),
                fontSize = 18.sp,
                modifier = Modifier.width(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${event.type} • ${event.player}",
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    listOfNotNull(event.team.takeIf { it != "–" }, event.assist?.let { "Gólpassz: $it" }, event.detail)
                        .joinToString(" • "),
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
            }
        }
    }
}

private fun eventIcon(type: String): String =
    when {
        type.contains("Gól", true) || type.contains("goal", true) -> "⚽"
        type.contains("Sárga", true) || type.contains("yellow", true) -> "🟨"
        type.contains("Piros", true) || type.contains("red", true) -> "🟥"
        type.contains("Csere", true) || type.contains("sub", true) || type.contains("substitution", true) -> "🔄"
        type.contains("Penalty", true) || type.contains("tizenegyes", true) -> "⚽"
        type.contains("Own", true) || type.contains("öngól", true) -> "⚽"
        else -> "•"
    }

@Composable
private fun LineupSection(
    title: String,
    lineup: MatchLineup,
    onPlayerClick: (LineupPlayer) -> Unit,
    onCoachClick: (String, String) -> Unit
) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                title,
                color = colors.primaryText,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )

            val formationText = lineup.formation?.takeIf { it.isNotBlank() }
            val coachText = lineup.coach?.takeIf { it.isNotBlank() }
            val coachId = lineup.coachId?.takeIf { it.isNotBlank() }

            if (formationText != null || coachText != null) {
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (formationText != null) {
                        Text(formationText, color = colors.tertiaryText, fontSize = 10.sp)
                    }
                    if (formationText != null && coachText != null) {
                        Text(" • ", color = colors.tertiaryText, fontSize = 10.sp)
                    }
                    if (coachText != null) {
                        if (coachId != null) {
                            Text(
                                "$coachText ›",
                                color = ThemeSettings.accent,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                modifier = Modifier.clickable { onCoachClick(coachId, coachText) }
                            )
                        } else {
                            Text(coachText, color = colors.tertiaryText, fontSize = 10.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (lineup.startingPlayers.isNotEmpty()) {
                PitchView(lineup = lineup, onPlayerClick = onPlayerClick)
            }

            if (lineup.substitutePlayers.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    "Cserepad",
                    color = colors.secondaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(5.dp))
                lineup.substitutePlayers.forEach { player ->
                    PlayerRow(player, onClick = { onPlayerClick(player) })
                }
            }
        }
    }
}

// ================================================================
// PÁLYAKÉP (kezdő 11, formáció szerint elrendezve)
// ================================================================

@Composable
private fun PitchView(lineup: MatchLineup, onPlayerClick: (LineupPlayer) -> Unit) {

    val rows = remember(lineup) { buildPitchRows(lineup) }

    if (rows.isEmpty()) {
        return
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1E8449), Color(0xFF14532D))
                )
            )
    ) {

        Canvas(modifier = Modifier.fillMaxSize()) {

            val lineColor = Color.White.copy(alpha = 0.45f)
            val stroke = Stroke(width = 1.5.dp.toPx())
            val margin = 8.dp.toPx()

            drawRect(
                color = lineColor,
                topLeft = Offset(margin, margin),
                size = Size(size.width - margin * 2, size.height - margin * 2),
                style = stroke
            )

            drawLine(
                color = lineColor,
                start = Offset(margin, size.height / 2f),
                end = Offset(size.width - margin, size.height / 2f),
                strokeWidth = stroke.width
            )

            drawCircle(
                color = lineColor,
                radius = size.width * 0.16f,
                center = Offset(size.width / 2f, size.height / 2f),
                style = stroke
            )

            val boxWidth = size.width * 0.56f
            val boxHeight = size.height * 0.13f

            drawRect(
                color = lineColor,
                topLeft = Offset((size.width - boxWidth) / 2f, margin),
                size = Size(boxWidth, boxHeight),
                style = stroke
            )

            drawRect(
                color = lineColor,
                topLeft = Offset((size.width - boxWidth) / 2f, size.height - margin - boxHeight),
                size = Size(boxWidth, boxHeight),
                style = stroke
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 14.dp, horizontal = 4.dp),

            verticalArrangement = Arrangement.SpaceEvenly
        ) {

            // A pályán a kapus legyen legalul, a támadók legfelül -
            // ezért fordítva jelenítjük meg, mint ahogy a formáció
            // (védők -> középpályások -> támadók) sorolja őket.
            rows.asReversed().forEach { row ->

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEach { player ->
                        PitchPlayerMarker(player, onClick = { onPlayerClick(player) })
                    }
                }
            }
        }
    }
}

@Composable
private fun PitchPlayerMarker(player: LineupPlayer, onClick: () -> Unit) {

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(56.dp)
            .clickable(onClick = onClick)
    ) {

        Box {

            if (!player.photoUrl.isNullOrBlank()) {

                AsyncImage(
                    model = player.photoUrl,
                    contentDescription = "${player.name} fotója",
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, Color.White, CircleShape),
                    contentScale = ContentScale.Crop
                )

            } else {

                Surface(
                    modifier = Modifier
                        .size(36.dp)
                        .border(1.5.dp, Color.White, CircleShape),
                    shape = CircleShape,
                    color = Color(0xFF0F172A).copy(alpha = 0.55f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = player.number?.takeIf { it.isNotBlank() } ?: "👤",
                            color = Color.White,
                            fontSize = if (player.number.isNullOrBlank()) 14.sp else 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (player.isCaptain) {

                Surface(
                    modifier = Modifier
                        .size(15.dp)
                        .align(Alignment.TopEnd),
                    shape = CircleShape,
                    color = Color(0xFFFBBF24)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "C",
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF422006)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))

        Text(
            text = shortenPlayerName(player.name),
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(56.dp)
        )
    }
}

// ================================================================
// JÁTÉKOSKÁRTYA (pályán/cserepadon koppintva)
// ================================================================

@Composable
private fun PlayerCardDialog(
    player: LineupPlayer,
    teamName: String,
    profile: PlayerProfile?,
    profileLoading: Boolean,
    onDismiss: () -> Unit
) {
    val colors = LocalAppColors.current

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (!player.photoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = player.photoUrl,
                            contentDescription = "${player.name} fotója",
                            modifier = Modifier
                                .size(96.dp)
                                .clip(CircleShape)
                                .border(2.dp, ThemeSettings.accent, CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Surface(
                            modifier = Modifier
                                .size(96.dp)
                                .border(2.dp, ThemeSettings.accent, CircleShape),
                            shape = CircleShape,
                            color = colors.statusChipBackground
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    player.number?.takeIf { it.isNotBlank() } ?: "👤",
                                    fontSize = 30.sp,
                                    color = colors.primaryText,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    player.name + if (player.isCaptain) " (C)" else "",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(2.dp))

                Text(
                    listOfNotNull(
                        teamName.takeIf { it.isNotBlank() },
                        player.number?.takeIf { it.isNotBlank() }?.let { "#$it" },
                        (profile?.position ?: player.position)?.takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    color = colors.secondaryText,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = colors.divider)
                Spacer(Modifier.height(14.dp))

                when {

                    profileLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = ThemeSettings.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    profile != null -> {
                        PlayerInfoRow("Kor", profile.age)
                        PlayerInfoRow("Nemzetiség", rememberHu(profile.nationality))
                        PlayerInfoRow("Születési dátum", profile.birthdate)
                        PlayerInfoRow("Születési hely", profile.birthplace)
                        PlayerInfoRow("Magasság", profile.height?.let { "$it cm" })
                        PlayerInfoRow("Testsúly", profile.weight?.let { "$it kg" })
                        PlayerInfoRow("Erősebb láb", translatePreferredFoot(profile.preferredFoot))
                        PlayerInfoRow("Piaci érték", formatMarketValue(profile.marketValueEur))

                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = colors.divider)
                        Spacer(Modifier.height(10.dp))

                        Text(
                            profile.seasonLabel?.let { "Szezon statisztika – $it" } ?: "Szezon statisztika",
                            color = colors.tertiaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                        Spacer(Modifier.height(4.dp))

                        PlayerInfoRow("Mérkőzések", profile.appearances)
                        PlayerInfoRow("Gólok", profile.goals)
                        PlayerInfoRow("Gólpasszok", profile.assists)
                        PlayerInfoRow("Percek a pályán", profile.minutesPlayed)
                        PlayerInfoRow("Értékelés", shortRating(profile.rating))
                        PlayerInfoRow("Sárga lap", profile.yellowCards)
                        PlayerInfoRow("Piros lap", profile.redCards)
                        PlayerInfoRow("Kezdőként", profile.startingLineups)
                        PlayerInfoRow("Lövések (kapura)", pairText(profile.shotsTotal, profile.shotsOnTarget))
                        PlayerInfoRow("Kulcspasszok", profile.keyPasses)
                        PlayerInfoRow("Cselek (sikeres / összes)", ratioText(profile.dribbleSuccess, profile.dribbleAttempts))
                        PlayerInfoRow("Párharcok (nyert / összes)", ratioText(profile.duelsWon, profile.duelsTotal))
                        PlayerInfoRow("Szerelések", profile.tackles)
                        PlayerInfoRow("Labdaszerzések", profile.interceptions)
                        PlayerInfoRow("Elkövetett szabálytalanság", profile.foulsCommitted)
                        PlayerInfoRow("Kiharcolt szabálytalanság", profile.foulsDrawn)
                        PlayerInfoRow("Tizenegyes (gól / kihagyott)", ratioText(profile.penScored, profile.penMissed))
                        PlayerInfoRow("Védések", profile.saves)
                        PlayerInfoRow("Kapott gólok", profile.goalsConceded?.takeIf { profile.saves != null })

                        val hasCareer = listOf(
                            profile.careerAppearances, profile.careerMinutes, profile.careerAssists,
                            profile.careerShotsTotal, profile.careerPenScored, profile.careerRating
                        ).any { !it.isNullOrBlank() }

                        if (hasCareer) {
                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(color = colors.divider)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Klubkarrier (összesen)",
                                color = colors.tertiaryText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            PlayerInfoRow("Mérkőzések", profile.careerAppearances)
                            PlayerInfoRow("Percek a pályán", profile.careerMinutes)
                            PlayerInfoRow("Gólpasszok", profile.careerAssists)
                            PlayerInfoRow("Lövések (kapura)", pairText(profile.careerShotsTotal, profile.careerShotsOnTarget))
                            PlayerInfoRow("Tizenegyesgólok", profile.careerPenScored)
                            PlayerInfoRow("Átlag értékelés", shortRating(profile.careerRating))
                        }

                        if (profile.trophies.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(color = colors.divider)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Trófeák",
                                color = colors.tertiaryText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            profile.trophies.forEach { trophy ->
                                PlayerInfoRow(
                                    trophy.league,
                                    listOfNotNull(rememberHu(trophy.status), trophy.count?.let { "×$it" })
                                        .joinToString(" ")
                                        .takeIf { it.isNotBlank() }
                                )
                            }
                        }

                        if (profile.transfers.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(color = colors.divider)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Átigazolások",
                                color = colors.tertiaryText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            profile.transfers.take(8).forEach { transfer ->
                                PlayerInfoRow(
                                    transfer.date,
                                    listOfNotNull(
                                        listOfNotNull(transfer.from, transfer.to)
                                            .joinToString(" → ")
                                            .takeIf { it.isNotBlank() },
                                        rememberHu(transfer.type),
                                        transfer.price
                                    ).joinToString(" • ")
                                )
                            }
                        }
                    }

                    player.id == null -> {
                        Text(
                            "Ehhez a mérkőzéshez a StatPal nem ad játékos-azonosítót, így bővebb adat jelenleg nem tölthető be.",
                            color = colors.tertiaryText,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    else -> {
                        Text(
                            "A további adatok jelenleg nem érhetők el ehhez a játékoshoz.",
                            color = colors.tertiaryText,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onDismiss),
                    shape = RoundedCornerShape(10.dp),
                    color = colors.statusChipBackground
                ) {
                    Text(
                        "Bezárás",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        textAlign = TextAlign.Center,
                        color = colors.primaryText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerInfoRow(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Text(
            label,
            color = colors.tertiaryText,
            fontSize = 11.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            color = colors.primaryText,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp
        )
    }
}

private fun shortRating(raw: String?): String? =
    raw?.toDoubleOrNull()?.let { "%.2f".format(it) } ?: raw

private fun pairText(total: String?, inner: String?): String? =
    when {
        total.isNullOrBlank() -> null
        inner.isNullOrBlank() -> total
        else -> "$total ($inner)"
    }

private fun ratioText(first: String?, second: String?): String? =
    when {
        first.isNullOrBlank() && second.isNullOrBlank() -> null
        second.isNullOrBlank() -> first
        first.isNullOrBlank() -> "– / $second"
        else -> "$first / $second"
    }

private fun translatePreferredFoot(foot: String?): String? =
    when (foot?.trim()?.lowercase(Locale.ROOT)) {
        "left" -> "Bal"
        "right" -> "Jobb"
        "both" -> "Mindkettő"
        null, "" -> null
        else -> foot
    }

private fun formatMarketValue(raw: String?): String? {
    val value = raw?.toLongOrNull() ?: return null
    return when {
        value >= 1_000_000 -> "%.1f M €".format(value / 1_000_000.0)
        value >= 1_000 -> "%.0f E €".format(value / 1_000.0)
        else -> "$value €"
    }
}

/** Csak a vezetéknevet mutatjuk a pályán - kevés a hely egy teljes névnek. */
private fun shortenPlayerName(fullName: String): String {
    val parts = fullName.trim().split(" ").filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> fullName
        else -> parts.last()
    }
}

/**
 * A kezdő 11-et sorokba rendezi (kapus, védők, középpályások, támadók)
 * a formáció string alapján (pl. "4-3-3"). Ha a formáció hiányzik vagy
 * nem egyezik a játékosok számával, egy ésszerű alapértelmezett
 * elrendezést használunk, hogy akkor is legyen pályakép.
 */
private fun buildPitchRows(lineup: MatchLineup): List<List<LineupPlayer>> {

    val players = lineup.startingPlayers

    if (players.isEmpty()) {
        return emptyList()
    }

    val keeperIndex = players.indexOfFirst { player ->
        val pos = player.position?.uppercase(Locale.ROOT).orEmpty()
        pos.contains("GK") || pos.contains("KAPUS") ||
            pos.contains("GOALKEEPER") || pos.contains("KEEPER")
    }.let { if (it >= 0) it else 0 }

    val keeper = players[keeperIndex]
    val outfield = players.filterIndexed { index, _ -> index != keeperIndex }

    val rowSizes = parseFormationRows(lineup.formation, outfield.size)

    val rows = mutableListOf<List<LineupPlayer>>()
    rows.add(listOf(keeper))

    var cursor = 0
    for (rowSize in rowSizes) {
        val row = outfield.drop(cursor).take(rowSize)
        if (row.isNotEmpty()) {
            rows.add(row)
        }
        cursor += rowSize
    }

    if (cursor < outfield.size) {
        rows.add(outfield.drop(cursor))
    }

    return rows
}

private fun parseFormationRows(formation: String?, outfieldCount: Int): List<Int> {

    val parsed = formation
        ?.split("-", "–", ":", "/")
        ?.mapNotNull { it.trim().toIntOrNull() }
        ?.filter { it > 0 }
        .orEmpty()

    val sum = parsed.sum()

    return when {
        parsed.isNotEmpty() && sum == outfieldCount -> parsed

        outfieldCount > 0 -> {
            // Nincs használható formáció - kb. 3-4 fős sorokra osztjuk,
            // hogy akkor is legyen áttekinthető pályakép.
            val rows = mutableListOf<Int>()
            var remaining = outfieldCount
            while (remaining > 0) {
                val take = if (remaining > 4) 4 else remaining
                rows.add(take)
                remaining -= take
            }
            rows
        }

        else -> emptyList()
    }
}

@Composable
private fun PlayerRow(player: LineupPlayer, onClick: () -> Unit = {}) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!player.photoUrl.isNullOrBlank()) {
            AsyncImage(
                model = player.photoUrl,
                contentDescription = "${player.name} fotója",
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape),
                contentScale = ContentScale.Crop
            )
        } else {
            Surface(
                modifier = Modifier.size(34.dp),
                shape = CircleShape,
                color = colors.statusChipBackground
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("👤", fontSize = 16.sp)
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        if (!player.number.isNullOrBlank()) {
            Text(
                player.number,
                color = colors.tertiaryText,
                fontSize = 10.sp,
                modifier = Modifier.width(24.dp)
            )
        }

        Text(
            player.name + if (player.isCaptain) " ©" else "",
            color = colors.primaryText,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f)
        )

        player.position?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = colors.tertiaryText, fontSize = 10.sp)
        }
    }
}

@Composable
private fun HeadToHeadSection(
    matches: List<HeadToHeadMatch>,
    homeTeam: String,
    awayTeam: String
) {
    val colors = LocalAppColors.current

    if (matches.isEmpty()) {
        EmptyDetailsCard("Az egymás elleni mérkőzések adatai jelenleg nem érhetők el.")
        return
    }

    val sides = com.example.tippscores.domain.Meetings.of(matches, homeTeam, awayTeam)
    val homeWins = sides.count { it.home > it.away }
    val awayWins = sides.count { it.home < it.away }
    val draws = matches.count {
        val h = it.homeScore.toIntOrNull()
        val a = it.awayScore.toIntOrNull()
        h != null && a != null && h == a
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Egymás elleni mérleg", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    H2HSummary(TeamNames.display(homeTeam), homeWins, colors.primaryText)
                    H2HSummary("Döntetlen", draws, colors.secondaryText)
                    H2HSummary(TeamNames.display(awayTeam), awayWins, colors.primaryText)
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("Utolsó 10 egymás elleni", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                matches.forEach { match ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(formatH2HDate(match.date), color = colors.tertiaryText, fontSize = 9.sp, modifier = Modifier.width(72.dp))
                        Column(Modifier.weight(1f)) {
                            Text(TeamNames.display(match.homeTeam), color = colors.primaryText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text(TeamNames.display(match.awayTeam), color = colors.secondaryText, fontSize = 11.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${match.homeScore} – ${match.awayScore}", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun H2HSummary(label: String, value: Int, textColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(90.dp)) {
        Text(value.toString(), color = textColor, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        Text(label, color = LocalAppColors.current.tertiaryText, fontSize = 9.sp, textAlign = TextAlign.Center)
    }
}

private fun formatH2HDate(value: String): String =
    value.take(10).ifBlank { "–" }

@Composable
private fun EmptyDetailsCard(text: String) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(16.dp),
            color = colors.tertiaryText,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun ExtraInfoCard(details: MatchDetails?) {
    val colors = LocalAppColors.current
    if (details == null) return
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (details.hasPrediction) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🎯", fontSize = 18.sp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Előrejelzés", color = colors.tertiaryText, fontSize = 10.sp)
                        Text(rememberHu(details.prediction) ?: "", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
            if (details.hasWeather) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🌤️", fontSize = 18.sp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Időjárás", color = colors.tertiaryText, fontSize = 10.sp)
                        val weatherParts = (details.weather ?: "").split(" • ")
                        val weatherCondition = rememberHu(weatherParts.getOrNull(1))
                        Text(
                            listOfNotNull(weatherParts.firstOrNull()?.takeIf { it.isNotBlank() }, weatherCondition)
                                .joinToString(" • "),
                            color = colors.secondaryText,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            if (details.hasInjuries) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🏥", fontSize = 18.sp)
                        Spacer(Modifier.width(10.dp))
                        Text("Sérültek / eltiltások", color = colors.tertiaryText, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    details.injuries.forEach { injury ->
                        Text("• $injury", color = colors.primaryText, fontSize = 12.sp, modifier = Modifier.padding(start = 28.dp))
                    }
                }
            }
        }
    }
}
