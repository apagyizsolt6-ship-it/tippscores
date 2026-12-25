package com.example.tippscores

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import com.example.tippscores.ui.theme.LocalAppColors
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppDatabase
import com.example.tippscores.data.local.FollowStore
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.remote.StatpalImages
import com.example.tippscores.data.repository.PlayerRepository
import com.example.tippscores.data.repository.PreviewRepository
import com.example.tippscores.data.repository.StandingsRepository
import com.example.tippscores.data.util.JsonX
import com.example.tippscores.ui.screens.LeagueScreen
import com.example.tippscores.ui.screens.PlayerProfileScreen
import com.example.tippscores.ui.screens.CalendarScreen
import com.example.tippscores.ui.screens.TipsScreen
import com.example.tippscores.data.repository.CoachProfileRepository
import com.example.tippscores.data.repository.MatchRepository
import com.example.tippscores.data.repository.TeamProfileRepository
import com.example.tippscores.notifications.AppForeground
import com.example.tippscores.notifications.GoalCheckWorker
import com.example.tippscores.notifications.GoalWatchService
import com.example.tippscores.notifications.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.tippscores.data.update.UpdateChecker
import com.example.tippscores.data.update.UpdateInfo
import com.example.tippscores.ui.components.GoalBannerHost
import com.example.tippscores.ui.components.UpdateDialog
import com.example.tippscores.ui.screens.CoachProfileScreen
import com.example.tippscores.ui.screens.MatchDetailScreen
import com.example.tippscores.ui.screens.MainSectionHost
import com.example.tippscores.ui.screens.MatchListScreen
import com.example.tippscores.ui.screens.TeamProfileScreen
import com.example.tippscores.ui.theme.TippScoresTheme
import com.example.tippscores.ui.viewmodel.MatchViewModel
import java.util.concurrent.TimeUnit

class MainActivity : androidx.fragment.app.FragmentActivity() {

    /** A widgetről érkezett kérés: melyik Tippek-fület nyissa meg (-1 = nincs). */
    private var widgetTab by androidx.compose.runtime.mutableStateOf(-1)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        widgetTab = intent.getIntExtra(com.example.tippscores.widget.TipsWidgetProvider.EXTRA_TIPS_TAB, -1)
    }

    private val apiPreferences by lazy {
        ApiPreferences(this)
    }

    private val database by lazy {
        AppDatabase.getDatabase(this)
    }

    private val repository by lazy {
        MatchRepository(
            database.matchDao(),
            apiPreferences
        )
    }

    private val teamProfileRepository by lazy {
        TeamProfileRepository(
            statpalKeyProvider = { apiPreferences.statpalApiKey }
        )
    }

    private val coachProfileRepository by lazy {
        CoachProfileRepository(
            statpalKeyProvider = { apiPreferences.statpalApiKey }
        )
    }

    private val previewRepository by lazy {
        PreviewRepository(
            statpalKeyProvider = { apiPreferences.statpalApiKey }
        )
    }

    private val standingsRepository by lazy {
        StandingsRepository(
            statpalKeyProvider = { apiPreferences.statpalApiKey }
        )
    }

    private val tipStore by lazy {
        TipStore(this)
    }

    private val playerRepository by lazy {
        PlayerRepository(
            statpalKeyProvider = { apiPreferences.statpalApiKey }
        )
    }

    private val followStore by lazy {
        FollowStore(this)
    }

    private val detailsRepository by lazy {
        com.example.tippscores.data.repository.MatchDetailsRepository(
            statpalKeyProvider = { apiPreferences.statpalApiKey },
        )
    }

    private val viewModel: MatchViewModel by viewModels {

        object : ViewModelProvider.Factory {

            override fun <T : ViewModel> create(
                modelClass: Class<T>
            ): T {

                @Suppress("UNCHECKED_CAST")

                return MatchViewModel(
                    repository = repository,
                    apiPreferences = apiPreferences,
                    detailsRepository = detailsRepository
                ) as T
            }
        }
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }

    private fun requestNotificationPermissionIfNeeded() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {

            val granted =
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

            if (!granted) {
                notificationPermissionLauncher.launch(
                    Manifest.permission.POST_NOTIFICATIONS
                )
            }
        }
    }

    private fun updateGoalNotificationScheduling(enabled: Boolean) {

        val workManager =
            WorkManager.getInstance(applicationContext)

        if (enabled) {

            val request =
                PeriodicWorkRequestBuilder<GoalCheckWorker>(
                    15,
                    TimeUnit.MINUTES
                ).build()

            workManager.enqueueUniquePeriodicWork(
                "goal_check",
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )

        } else {

            // A szorzóriasztások ugyanezt a háttérfeladatot használják: addig marad, amíg van riasztás.
            if (com.example.tippscores.data.local.OddsAlertStore(applicationContext).all().isEmpty() &&
                !apiPreferences.autoPredictionLog && !apiPreferences.valueTipNotify && !apiPreferences.dailyTipsNotify &&
                com.example.tippscores.data.local.SlipStore(applicationContext).slips().none {
                    it.status == com.example.tippscores.data.local.SlipStatus.OPEN
                }
            ) {
                workManager.cancelUniqueWork("goal_check")
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Belépési zár: a háttérből visszatérve (a beállított idő után) újra zár
        com.example.tippscores.data.local.AppLock.cameBack()
        AppForeground.inForeground = true
        viewModel.setAppInForeground(true)
        // Családi szerver: a követett meccsek szinkronja (korlátozott gyakoriságú, háttérben fut)
        com.example.tippscores.push.PushSync.syncAsync(this)
    }

    override fun onStop() {
        com.example.tippscores.data.local.AppLock.wentBackground()
        AppForeground.inForeground = false
        viewModel.setAppInForeground(false)
        // A használat közben módosított kedvencek / szelvények átadása a szervernek
        com.example.tippscores.push.PushSync.syncAsync(this, force = true)
        try {
            com.example.tippscores.widget.FavMatchWidgetProvider.refresh(this)
        } catch (_: Exception) {
        }
        super.onStop()
    }

    override fun onCreate(
        savedInstanceState: Bundle?
    ) {
        super.onCreate(savedInstanceState)
        com.example.tippscores.data.local.AppLock.load(this)
        com.example.tippscores.data.local.AppLock.applySecure(this)

        com.example.tippscores.data.remote.NetworkModule.init(this)
        com.example.tippscores.ui.theme.ThemeSettings.init(this)
        com.example.tippscores.data.local.ModelCalibrationStore.apply(this)
        com.example.tippscores.data.local.SeasonHistoryStore.ensureLoaded(this)
        // A Compose-állapotot tartalmazó objektumot az első felépítés ELŐTT kell létrehozni: ha a hálózati szál hozná létre
        // közben, a felület régebbi pillanatképe „később létrejött állapotot” olvasna, és az app kilép.
        listOf<Any>(
            com.example.tippscores.data.remote.OfflineState.offline,
            com.example.tippscores.data.remote.FeedStatus.updatedAtMillis,
            com.example.tippscores.data.repository.ListOddsService.version,
            com.example.tippscores.data.local.TeamFormStore.version
        )

        StatpalImages.keyProvider = { apiPreferences.statpalApiKey }

        // Az élő "Közvetítés" képhez: időjárás és felállás, meccsenként egyszer
        com.example.tippscores.ui.components.PitchStyle.load(this)
        com.example.tippscores.ui.components.CrowdSoundSetting.load(this)
        com.example.tippscores.ui.components.BatterySaver.load(this)
        com.example.tippscores.ui.components.GoalBuzz.load(this)
        com.example.tippscores.data.local.LookPrefs.load(this)
        com.example.tippscores.ui.components.GoalBlast.load(this)
        com.example.tippscores.ui.components.TeamSkinSetting.load(this)
        com.example.tippscores.ui.components.SharedWarning.load(this)
        com.example.tippscores.ui.components.PitchSource.fetch = { m -> previewRepository.fetchPitch(m) }
        com.example.tippscores.ui.components.PitchSource.fetchAll = { list -> previewRepository.fetchAllPitches(list) }
        com.example.tippscores.ui.components.TvExtras.source = { m ->
            // Közös azonosítójú meccsnél a másik meccs adatát is kaphatnánk, ezért ott nem kérdezünk
            if (m.id.contains("~")) {
                com.example.tippscores.ui.components.TvExtras.Extra(null, null, null)
            } else {
                val weather = previewRepository.fetchWeather(m.id)
                val lineups = detailsRepository.fetchLineupPair(m.id, m.homeTeam, m.awayTeam)
                com.example.tippscores.ui.components.TvExtras.Extra(
                    weather, lineups?.first?.formation, lineups?.second?.formation,
                    lineups?.first?.startingPlayers.orEmpty().map { it.number.orEmpty() },
                    lineups?.second?.startingPlayers.orEmpty().map { it.number.orEmpty() },
                    lineups?.first?.startingPlayers.orEmpty().map { it.name },
                    lineups?.second?.startingPlayers.orEmpty().map { it.name }
                )
            }
        }
        com.example.tippscores.ui.components.TvExtras.events = { m ->
            if (m.id.contains("~")) emptyList()
            else detailsRepository.fetch(m.id, m.homeTeam, m.awayTeam, m.homeTeamId, m.awayTeamId, m.leagueId).events
        }

        com.example.tippscores.data.repository.ValueScanService.configure(
            standingsRepository = standingsRepository,
            previewRepository = previewRepository,
            detailsRepository = detailsRepository
        )

        // A háttérellenőrzésnek futnia kell, ha van aktív szorzóriasztás, vagy be van kapcsolva
        // az automatikus jóslat-naplózás / napi értékes tipp értesítés.
        if (com.example.tippscores.data.local.OddsAlertStore(this).all().isNotEmpty() ||
            apiPreferences.autoPredictionLog || apiPreferences.valueTipNotify || apiPreferences.dailyTipsNotify ||
            com.example.tippscores.data.local.SlipStore(this).slips().any {
                it.status == com.example.tippscores.data.local.SlipStatus.OPEN
            }
        ) {
            com.example.tippscores.notifications.OddsAlertChecker.ensureScheduled(this)
        }

        if (apiPreferences.goalNotificationsEnabled) {
            updateGoalNotificationScheduling(true)

            // Valós idejű gólkövetés: az app megnyitásakor (újra)indul, ha be van kapcsolva.
            if (apiPreferences.realtimeGoalService) {
                GoalWatchService.start(this)
            }
        }

        widgetTab = intent?.getIntExtra(com.example.tippscores.widget.TipsWidgetProvider.EXTRA_TIPS_TAB, -1) ?: -1

        setContent {

            val rawMatches by
                viewModel.matches.collectAsState()

            // Ráadás-óra: 90 után 90+1, 90+2… amíg le nem fújják (20 mp-enként frissül)
            val stoppageTick by androidx.compose.runtime.produceState(0) {
                while (true) {
                    kotlinx.coroutines.delay(20_000L)
                    if (com.example.tippscores.domain.StoppageClock.active) value++
                }
            }
            val matches = androidx.compose.runtime.remember(rawMatches, stoppageTick) {
                com.example.tippscores.domain.StoppageClock.apply(rawMatches)
            }

            val isLoading by
                viewModel.isLoading.collectAsState()

            val errorMessage by
                viewModel.errorMessage.collectAsState()

            val statpalKey by
                viewModel.statpalKey.collectAsState()

            val lastUpdated by
                viewModel.lastUpdated.collectAsState()

            val listUpdatedAt by
                viewModel.listUpdatedAt.collectAsState()

            val listRefreshingBg by
                viewModel.listRefreshingFlow.collectAsState()

            val selectedOffset by
                viewModel.selectedOffset.collectAsState()

            val matchDetails by
                viewModel.matchDetails.collectAsState()

            val detailsLoading by
                viewModel.detailsLoading.collectAsState()

            val detailsError by
                viewModel.detailsError.collectAsState()

            val detailsUpdatedAt by
                viewModel.detailsUpdatedAt.collectAsState()

            val detailsRefreshing by
                viewModel.detailsRefreshing.collectAsState()

            val featuredAdditions by
                viewModel.featuredAdditions.collectAsState()

            val featuredRemovals by
                viewModel.featuredRemovals.collectAsState()

            val favoriteTeamNames by
                viewModel.favoriteTeamNames.collectAsState()

            // Téma: rendszer / világos / sötét (Beállítások)
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val darkMode = when (com.example.tippscores.ui.theme.ThemeSettings.mode) {
                com.example.tippscores.ui.theme.ThemeSettings.MODE_LIGHT -> false
                com.example.tippscores.ui.theme.ThemeSettings.MODE_DARK -> true
                else -> systemDark
            }

            // Betűméret: a rendszer betűméretét szorozza
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            val scaledDensity = androidx.compose.ui.unit.Density(
                density = baseDensity.density,
                fontScale = baseDensity.fontScale *
                    com.example.tippscores.ui.theme.ThemeSettings.fontScale
            )

            val goalNotificationsEnabled by
                viewModel.goalNotificationsEnabled.collectAsState()

            var realtimeGoal by remember {
                mutableStateOf(apiPreferences.realtimeGoalService)
            }

            // Meccs előtti emlékeztetők szinkronizálása a megjelenített nap meccseivel.
            LaunchedEffect(matches, selectedOffset) {
                withContext(Dispatchers.IO) {
                    try {
                        ReminderScheduler.sync(applicationContext, matches, selectedOffset)
                    } catch (_: Exception) {
                    }
                }
            }

            var selectedMatchId by
                remember {
                    mutableStateOf<String?>(null)
                }

            var selectedTeamName by
                remember {
                    mutableStateOf<String?>(null)
                }

            var selectedTeamLogo by
                remember {
                    mutableStateOf("")
                }

            var selectedTeamId by
                remember {
                    mutableStateOf<String?>(null)
                }

            var selectedTeamLeagueId by
                remember {
                    mutableStateOf<String?>(null)
                }

            var selectedCoachId by
                remember {
                    mutableStateOf<String?>(null)
                }

            var selectedCoachName by
                remember {
                    mutableStateOf("")
                }

            var selectedPlayerId by
                remember {
                    mutableStateOf<String?>(null)
                }

            var selectedPlayerName by
                remember {
                    mutableStateOf("")
                }

            var selectedLeagueId by
                remember {
                    mutableStateOf<String?>(null)
                }

            var selectedLeagueName by
                remember {
                    mutableStateOf("")
                }

            var selectedLeagueCountry by
                remember {
                    mutableStateOf("")
                }

            var selectedLeagueFlag by
                remember {
                    mutableStateOf("")
                }

            var showTips by
                remember {
                    mutableStateOf(false)
                }

            var tipsInitialTab by
                remember {
                    mutableStateOf(0)
                }

            // Widget koppintás: közvetlenül a megfelelő Tippek-fület nyitja meg
            androidx.compose.runtime.LaunchedEffect(widgetTab) {
                if (widgetTab >= 0) {
                    tipsInitialTab = widgetTab
                    showTips = true
                    widgetTab = -1
                }
            }

            var showCalendar by
                remember {
                    mutableStateOf(false)
                }

            // Appon belüli frissítés: induláskor csendben megnézi, van-e újabb verzió (6 óránként).
            var pendingUpdate by
                remember {
                    mutableStateOf<UpdateInfo?>(null)
                }

            LaunchedEffect(Unit) {
                pendingUpdate = try {
                    UpdateChecker.checkInBackground(applicationContext)
                } catch (_: Exception) {
                    null
                }
            }

            // A naptárból megnyitott meccs (a jövőbeli napok meccsei nincsenek a napi listában).
            var calendarMatch by
                remember {
                    mutableStateOf<com.example.tippscores.data.model.Match?>(null)
                }

            LaunchedEffect(matches) {
                // A naplók kiértékelése háttérszálon fut: a fő szál a rajzolással marad elfoglalva
                withContext(Dispatchers.IO) {
                    try {
                        tipStore.settleFrom(matches)
                        com.example.tippscores.data.local.PredictionLogStore(applicationContext)
                            .settleFrom(matches)
                        com.example.tippscores.data.local.SlipStore(applicationContext)
                            .settleFrom(matches)
                        com.example.tippscores.data.local.ValueTipLogStore(applicationContext)
                            .settleFrom(matches)
                        com.example.tippscores.data.local.DailyTipLogStore(applicationContext)
                            .settle(matches)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
            }

            // Beolvasott szelvény után a megnyitott részletek bezárulnak, hogy a Szelvény fül látszódjon
            val scanned = com.example.tippscores.ui.components.ScanSignal.saved
            LaunchedEffect(scanned) {
                if (scanned > com.example.tippscores.ui.components.ScanSignal.seenByApp) {
                    com.example.tippscores.ui.components.ScanSignal.seenByApp = scanned
                    if (selectedMatchId != null) viewModel.clearMatchDetails()
                    selectedMatchId = null
                    calendarMatch = null
                    selectedTeamName = null
                    selectedCoachId = null
                    selectedPlayerId = null
                    selectedLeagueId = null
                    com.example.tippscores.ui.screens.LivePitchesRequest.open = false
                    showTips = false
                    showCalendar = false
                }
            }

            // A nagy tárak feldolgozása háttérszálon, még a fülek megnyitása előtt
            LaunchedEffect(Unit) {
                com.example.tippscores.data.local.StoreWarmup.run(applicationContext)
            }

            // Automatikus jóslat-naplózás megnyitáskor (legfeljebb óránként, ha be van kapcsolva)
            LaunchedEffect(matches) {
                if (matches.isNotEmpty()) {
                    try {
                        com.example.tippscores.data.repository.ValueScanService
                            .runIfDue(applicationContext, matches)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }

            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides scaledDensity
            ) {
            MaterialTheme(
                colorScheme =
                    if (darkMode) darkColorScheme() else lightColorScheme()
            ) {

                TippScoresTheme(
                    darkMode = darkMode
                ) {

                    val currentMatchId = selectedMatchId
                    val currentTeamName = selectedTeamName
                    val currentCoachId = selectedCoachId
                    val currentLeagueId = selectedLeagueId
                    val currentPlayerId = selectedPlayerId

                    val screenKey = when {
                        currentPlayerId != null -> "player"
                        currentCoachId != null -> "coach"
                        currentTeamName != null -> "team"
                        currentMatchId != null -> "match"
                        currentLeagueId != null -> "league"
                        com.example.tippscores.ui.screens.LivePitchesRequest.open -> "pitches"
                        showTips -> "tips"
                        showCalendar -> "calendar"
                        else -> "list"
                    }

                    // Széles képernyőn (tablet, telefon fekve) a lista és a meccs részletei egymás mellett
                    val wide = LocalConfiguration.current.screenWidthDp >= 700
                    val twoPane = wide && (screenKey == "list" || screenKey == "match")

                    Box(modifier = with(com.example.tippscores.ui.components.TurboFly) { Modifier.fillMaxSize().watchTaps() }) {

                    // A képernyők egymásra rétegezve élnek: ami alatta van, megőrzi az állapotát
                    // (görgetés, fül, keresés, betöltött adatok), amíg vissza nem lépsz hozzá.
                    // A rendszer Vissza gombja mindig a legfelső réteget zárja be.
                    BackHandler(enabled = screenKey != "list") {
                        when (screenKey) {
                            "player" -> {
                                selectedPlayerId = null
                                selectedPlayerName = ""
                            }
                            "coach" -> {
                                selectedCoachId = null
                                selectedCoachName = ""
                            }
                            "team" -> {
                                selectedTeamName = null
                                selectedTeamLogo = ""
                                selectedTeamId = null
                                selectedTeamLeagueId = null
                            }
                            "match" -> {
                                viewModel.clearMatchDetails()
                                selectedMatchId = null
                                calendarMatch = null
                            }
                            "league" -> selectedLeagueId = null
                            "pitches" -> com.example.tippscores.ui.screens.LivePitchesRequest.open = false
                            "calendar" -> showCalendar = false
                            "tips" -> showTips = false
                        }
                    }

                        Box(
                            modifier = if (twoPane) Modifier.fillMaxHeight().fillMaxWidth(0.4f)
                            else Modifier.fillMaxSize()
                        ) {
                        MatchListScreen(

                            isCovered = screenKey != "list" && !(twoPane && screenKey == "match"),

                            sectionContent = { section, navigate, openMatch ->
                                MainSectionHost(
                                    section = section,
                                    matches = matches,
                                    tipStore = tipStore,
                                    navigate = navigate,
                                    openMatch = openMatch,
                                    baseOffset = selectedOffset,
                                    dayLoader = { offset, force -> viewModel.loadMatchesForDay(offset, force) },
                                    listRefresh = com.example.tippscores.ui.components.ListRefreshInfo(
                                        updatedAt = listUpdatedAt,
                                        refreshing = isLoading || listRefreshingBg,
                                        intervalSeconds = viewModel.listRefreshIntervalSeconds(),
                                        onRefresh = { viewModel.refreshData() }
                                    )
                                )
                            },

                            dayLoader = { offset, force -> viewModel.loadMatchesForDay(offset, force) },

                            matches = matches,

                            errorMessage = errorMessage,

                            isLoading = isLoading,

                            statpalKey = statpalKey,

                            selectedOffset = selectedOffset,

                            featuredAdditions = featuredAdditions,

                            featuredRemovals = featuredRemovals,

                            darkMode = darkMode,

                            goalNotificationsEnabled = goalNotificationsEnabled,

                            onRefresh = {
                                viewModel.refreshData()
                            },

                            onDateSelected = { offset ->
                                viewModel.selectOffset(offset)
                            },

                            onSaveKeys = { sKey ->
                                viewModel.saveKeysAndRefresh(sKey)
                            },

                            onToggleFavorite = { matchId ->
                                viewModel.toggleFavorite(matchId)
                            },

                            onToggleFollowTeam = { teamName ->
                                viewModel.toggleFavoriteTeam(teamName)
                            },

                            onToggleFeaturedLeague = { leagueKey, isPreset, currentlyFeatured ->
                                viewModel.toggleFeaturedLeague(leagueKey, isPreset, currentlyFeatured)
                            },

                            onDarkModeChange = { enabled ->
                                viewModel.setDarkMode(enabled)
                            },

                            onGoalNotificationsChange = { enabled ->

                                viewModel.setGoalNotificationsEnabled(enabled)

                                updateGoalNotificationScheduling(enabled)

                                if (enabled) {
                                    requestNotificationPermissionIfNeeded()
                                    if (apiPreferences.realtimeGoalService) {
                                        GoalWatchService.start(this@MainActivity)
                                    }
                                } else {
                                    GoalWatchService.stop(this@MainActivity)
                                }
                            },

                            realtimeGoalEnabled = realtimeGoal,

                            onRealtimeGoalChange = { enabled ->
                                apiPreferences.realtimeGoalService = enabled
                                realtimeGoal = enabled

                                if (enabled) {
                                    requestNotificationPermissionIfNeeded()
                                    GoalWatchService.start(this@MainActivity)
                                } else {
                                    GoalWatchService.stop(this@MainActivity)
                                }
                            },

                            lastUpdated = lastUpdated,

                            onLeagueClick = { leagueId, leagueName, country, flag ->
                                selectedLeagueId = leagueId
                                selectedLeagueName = leagueName
                                selectedLeagueCountry = country
                                selectedLeagueFlag = flag
                            },

                            onOpenTips = {
                                tipsInitialTab = 0
                                showTips = true
                            },

                            onOpenCalendar = {
                                showCalendar = true
                            },

                            standingsRepository = standingsRepository,

                            onTeamClick = { teamName, logoUrl ->
                                val normTarget = JsonX.norm(teamName)
                                val found = matches.firstOrNull {
                                    JsonX.norm(it.homeTeam) == normTarget || JsonX.norm(it.awayTeam) == normTarget
                                }
                                selectedTeamId = when {
                                    found == null -> null
                                    JsonX.norm(found.homeTeam) == normTarget -> found.homeTeamId
                                    else -> found.awayTeamId
                                }
                                selectedTeamLeagueId = found?.leagueId
                                selectedTeamName = teamName
                                selectedTeamLogo = logoUrl
                            },

                            onMatchClick = { matchId ->
                                selectedMatchId = matchId
                                matches.find { it.id == matchId }?.let {
                                    viewModel.openMatchDetails(it)
                                }
                            }
                        )
                        }

                    if (twoPane && currentMatchId == null) {
                        Box(
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.6f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Válassz egy meccset a bal oldali listából",
                                color = LocalAppColors.current.secondaryText
                            )
                        }
                    }

                    if (showCalendar) {

                        CalendarScreen(
                            loadSchedule = { force -> viewModel.loadSchedule(force) },
                            followStore = followStore,
                            onMatchClick = { entry ->
                                calendarMatch = entry.match
                                selectedMatchId = entry.match.id
                                viewModel.openMatchDetails(entry.match)
                            },
                            onPlayerClick = { playerId, playerName ->
                                selectedPlayerId = playerId
                                selectedPlayerName = playerName
                            },
                            onBack = {
                                showCalendar = false
                            }
                        )

                    }

                    if (showTips) {

                        TipsScreen(
                            tipStore = tipStore,
                            onBack = {
                                showTips = false
                                tipsInitialTab = 0
                            },
                            matches = matches,
                            baseOffset = selectedOffset,
                            dayLoader = { offset, force -> viewModel.loadMatchesForDay(offset, force) },
                            initialTab = tipsInitialTab
                        )

                    }

                    if (com.example.tippscores.ui.screens.LivePitchesRequest.open) {

                        com.example.tippscores.ui.screens.LivePitchesScreen(
                            matches = matches,
                            active = screenKey == "pitches",
                            fetch = { m -> previewRepository.fetchPitch(m) },
                            onOpenMatch = { m ->
                                selectedMatchId = m.id
                                viewModel.openMatchDetails(m)
                            },
                            onBack = { com.example.tippscores.ui.screens.LivePitchesRequest.open = false }
                        )

                    }

                    if (currentLeagueId != null) {

                        // Kiemelés: ugyanaz a kulcs és szabály, mint a meccslistában (ország|bajnokság)
                        val hubMatch = matches.firstOrNull { it.leagueId == currentLeagueId }
                        val hubKey = hubMatch?.let { "${it.leagueCountry}|${it.leagueName}" }
                            ?: "$selectedLeagueCountry|$selectedLeagueName"
                        val hubPreset = (hubMatch?.presetOrder
                            ?: com.example.tippscores.data.localization.FeaturedLeagues.presetOrder(
                                selectedLeagueCountry,
                                selectedLeagueName
                            )) >= 0
                        val hubFeatured = (hubPreset && hubKey !in featuredRemovals) || hubKey in featuredAdditions

                        LeagueScreen(
                            leagueId = currentLeagueId,
                            leagueName = selectedLeagueName,
                            country = selectedLeagueCountry,
                            flag = selectedLeagueFlag,
                            standingsRepository = standingsRepository,
                            teamRepository = teamProfileRepository,
                            leagueMatches = matches.filter { it.leagueId == currentLeagueId },
                            onMatchClick = { matchId ->
                                selectedMatchId = matchId
                                matches.find { it.id == matchId }?.let {
                                    viewModel.openMatchDetails(it)
                                }
                            },
                            onPlayerClick = { playerId, playerName ->
                                selectedPlayerId = playerId
                                selectedPlayerName = playerName
                            },
                            onBack = {
                                selectedLeagueId = null
                            },
                            featured = hubFeatured,
                            onToggleFeatured = {
                                viewModel.toggleFeaturedLeague(hubKey, hubPreset, hubFeatured)
                            }
                        )

                    }

                    if (currentMatchId != null) {

                        // Kinyíló meccsoldal: a kártya helyéről nő fel
                        val openK = com.example.tippscores.ui.components.rememberOpenFx(currentMatchId)
                        Box(
                            modifier = (if (twoPane) Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.6f)
                            else Modifier.fillMaxSize()).then(com.example.tippscores.ui.components.openFxModifier(openK))
                        ) {
                        MatchDetailScreen(

                            match =
                                matches.find { it.id == currentMatchId }
                                    ?: calendarMatch?.takeIf { it.id == currentMatchId },

                            details =
                                matchDetails,

                            detailsLoading =
                                detailsLoading,

                            detailsError =
                                detailsError,

                            detailsRepository =
                                detailsRepository,

                            onRetryDetails = {
                                viewModel.retryMatchDetails()
                            },

                            detailsUpdatedAt = detailsUpdatedAt,

                            detailsRefreshing = detailsRefreshing,

                            onRefreshNow = {
                                viewModel.refreshMatchDetailsNow()
                            },

                            // A szelvény fülre ugrás: bezárja a meccs részleteit és a fölötte lévő rétegeket
                            onOpenSlip = {
                                viewModel.clearMatchDetails()
                                selectedMatchId = null
                                calendarMatch = null
                                selectedTeamName = null
                                selectedCoachId = null
                                selectedPlayerId = null
                                selectedLeagueId = null
                                showTips = false
                                showCalendar = false
                                com.example.tippscores.ui.screens.LivePitchesRequest.open = false
                                com.example.tippscores.ui.screens.TabRequest.pending =
                                    com.example.tippscores.ui.screens.MainSection.SLIP
                            },

                            favoriteTeamNames =
                                favoriteTeamNames,

                            onBack = {
                                viewModel.clearMatchDetails()
                                selectedMatchId = null
                                calendarMatch = null
                            },

                            onToggleFavorite = { matchId ->
                                viewModel.toggleFavorite(matchId)
                            },

                            onToggleFollowTeam = { teamName ->
                                viewModel.toggleFavoriteTeam(teamName)
                            },

                            onCoachClick = { coachId, coachName ->
                                selectedCoachId = coachId
                                selectedCoachName = coachName
                            },

                            standingsRepository = standingsRepository,
                            previewRepository = previewRepository,

                            tipStore = tipStore,

                            teamRepository = teamProfileRepository,

                            onOpenPlayerProfile = { playerId, playerName ->
                                selectedPlayerId = playerId
                                selectedPlayerName = playerName
                            },

                            onTeamClick = { teamName, logoUrl ->
                                val openMatch = matches.find { it.id == currentMatchId }
                                val normTarget = JsonX.norm(teamName)

                                val foundId = when {
                                    openMatch?.homeTeam == teamName && !openMatch.homeTeamId.isNullOrBlank() ->
                                        openMatch.homeTeamId
                                    openMatch?.awayTeam == teamName && !openMatch.awayTeamId.isNullOrBlank() ->
                                        openMatch.awayTeamId
                                    else -> matches.firstNotNullOfOrNull { m ->
                                        when {
                                            JsonX.norm(m.homeTeam) == normTarget && !m.homeTeamId.isNullOrBlank() ->
                                                m.homeTeamId
                                            JsonX.norm(m.awayTeam) == normTarget && !m.awayTeamId.isNullOrBlank() ->
                                                m.awayTeamId
                                            else -> null
                                        }
                                    }
                                }

                                selectedTeamId = foundId
                                selectedTeamLeagueId = openMatch?.leagueId
                                selectedTeamName = teamName
                                selectedTeamLogo = logoUrl
                            }
                        )
                        }

                    }

                    if (currentTeamName != null) {

                        TeamProfileScreen(
                            teamId = selectedTeamId,
                            teamName = currentTeamName,
                            fallbackLogoUrl = selectedTeamLogo,
                            repository = teamProfileRepository,
                            standingsRepository = standingsRepository,
                            leagueIdHint = selectedTeamLeagueId,
                            onPlayerClick = { playerId, playerName ->
                                selectedPlayerId = playerId
                                selectedPlayerName = playerName
                            },
                            onCoachClick = { coachId, coachName ->
                                selectedCoachId = coachId
                                selectedCoachName = coachName
                            },
                            onBack = {
                                selectedTeamName = null
                                selectedTeamLogo = ""
                                selectedTeamId = null
                                selectedTeamLeagueId = null
                            }
                        )

                    }

                    if (currentCoachId != null) {

                        CoachProfileScreen(
                            coachId = currentCoachId,
                            coachName = selectedCoachName,
                            repository = coachProfileRepository,
                            onBack = {
                                selectedCoachId = null
                                selectedCoachName = ""
                            }
                        )

                    }

                    if (currentPlayerId != null) {

                        PlayerProfileScreen(
                            playerId = currentPlayerId,
                            playerName = selectedPlayerName,
                            playerRepository = playerRepository,
                            teamRepository = teamProfileRepository,
                            followStore = followStore,
                            onBack = {
                                selectedPlayerId = null
                                selectedPlayerName = ""
                            },
                            onPlayerClick = { otherId, otherName ->
                                selectedPlayerId = otherId
                                selectedPlayerName = otherName
                            },
                            onTeamClick = { teamId, teamName ->
                                selectedPlayerId = null
                                selectedPlayerName = ""
                                selectedTeamId = teamId
                                selectedTeamName = teamName
                                selectedTeamLogo = ""
                                selectedTeamLeagueId = null
                            }
                        )

                    }


                    // Gól esetén lecsúszó, animált sáv + rezgés (kedvenc / követett csapat, kedvenc meccs).
                    GoalBannerHost(
                        events = viewModel.goalEvents,
                        onOpenMatch = { event ->
                            selectedMatchId = event.matchId
                            matches.find { it.id == event.matchId }?.let {
                                viewModel.openMatchDetails(it)
                            }
                        }
                    )

                    pendingUpdate?.let { update ->
                        UpdateDialog(
                            preloaded = update,
                            onDismiss = { pendingUpdate = null },
                            onLater = { info ->
                                UpdateChecker.markDismissed(applicationContext, info.versionCode)
                            }
                        )
                    }
                    
                    if (screenKey == "list") {
                        com.example.tippscores.ui.components.FeedStaleBanner(
                            modifier = Modifier
                                .align(androidx.compose.ui.Alignment.BottomCenter)
                                .padding(bottom = 84.dp)
                        )
                    }
                    com.example.tippscores.ui.components.OfflineBanner(
                        modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                    )

                    // Teljes képernyős stadion (elfordított telefon), minden más fölött
                    androidx.compose.runtime.SideEffect {
                        com.example.tippscores.ui.components.FullStadium.screen = screenKey
                    }
                    com.example.tippscores.ui.components.SlipStageScreen(matches) { m ->
                        com.example.tippscores.ui.components.SlipStageRequest.close()
                        selectedMatchId = m.id
                        viewModel.openMatchDetails(m)
                    }
                    com.example.tippscores.ui.components.MatchdayScreen(
                        matches, selectedOffset, dayLoader = { offset, force -> viewModel.loadMatchesForDay(offset, force) },
                        onToday = { viewModel.selectOffset(0) }
                    )
                    com.example.tippscores.ui.components.FullStadiumScreen(this@MainActivity)
                    com.example.tippscores.ui.components.MatchShowScreen(this@MainActivity)
                    com.example.tippscores.ui.components.GoalBlastScreen()
                    // Lebegő mini-meccs és a gyors tippek lapja, minden más fölött
                    com.example.tippscores.ui.components.TipEngineRequest.known = matches
                    com.example.tippscores.ui.components.LiveBubble(matches, hidden = selectedOffset != 0)
                    com.example.tippscores.ui.components.QuickPickHost()
                    com.example.tippscores.ui.components.TipEngineHost()

                    // Indító animáció: a háttérben közben már tölt a főképernyő
                    val splashPrefs = remember { ApiPreferences(this@MainActivity) }
                    var splashDone by androidx.compose.runtime.saveable.rememberSaveable {
                        mutableStateOf(!splashPrefs.startupAnimation)
                    }
                    if (!splashDone) {
                        com.example.tippscores.ui.components.StartupSplash(
                            matches = if (selectedOffset == 0) matches else emptyList(),
                            onFinished = { splashDone = true }
                        )
                    }
                    // Belépési zár: az indító animáció után, minden más fölött
                    if (splashDone) com.example.tippscores.ui.components.AppLockOverlay()
                    // Nyertes szelvény-ceremónia (prémium, színes kinézet)
                    if (splashDone && com.example.tippscores.ui.theme.CardHomeSettings.isColor) {
                        com.example.tippscores.ui.components.WinCeremonyHost()
                    }
                    // Turbó szelvényépítő: repülő tippek és a mentés-animáció
                    if (splashDone) com.example.tippscores.ui.components.TurboLayer()
                    // Lepottyanó gól-értesítés (követett / szelvényes meccsek)
                    if (splashDone) com.example.tippscores.ui.components.InAppNoteHost()
                    // A Beállításokból kipróbált animáció
                    val previewSplash = com.example.tippscores.data.local.SplashChoice.preview
                    if (splashDone && previewSplash >= 0) {
                        androidx.compose.runtime.key(previewSplash, com.example.tippscores.data.local.SplashChoice.previewRun) {
                            com.example.tippscores.ui.components.StartupSplash(
                                matches = if (selectedOffset == 0) matches else emptyList(),
                                style = previewSplash,
                                onFinished = { com.example.tippscores.data.local.SplashChoice.preview = -1 }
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
