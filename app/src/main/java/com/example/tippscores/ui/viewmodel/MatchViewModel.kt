package com.example.tippscores.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.model.GoalEvent
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchDetails
import com.example.tippscores.data.repository.MatchRepository
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MatchViewModel(
    private val repository: MatchRepository,
    private val apiPreferences: ApiPreferences,
    private val detailsRepository: com.example.tippscores.data.repository.MatchDetailsRepository
) : ViewModel() {

    // ========================================================
    // KEDVENC MECCSEK (a csillag a mérkőzéssoron)
    // ========================================================

    private val _favoriteIds =
        MutableStateFlow(apiPreferences.favoriteMatchIds)

    val favoriteIds: StateFlow<Set<String>> =
        _favoriteIds

    fun toggleFavorite(matchId: String) {
        val m = try { matches.value.firstOrNull { it.id == matchId } } catch (_: Exception) { null }
        _favoriteIds.value = apiPreferences.toggleFavoriteMatch(matchId, m?.homeTeam.orEmpty(), m?.awayTeam.orEmpty())
    }

    // ========================================================
    // KEDVENC CSAPATOK (csapat követése minden napra)
    // ========================================================

    private val _favoriteTeamNames =
        MutableStateFlow(apiPreferences.favoriteTeamNames)

    val favoriteTeamNames: StateFlow<Set<String>> =
        _favoriteTeamNames

    fun toggleFavoriteTeam(teamName: String) {
        _favoriteTeamNames.value = apiPreferences.toggleFavoriteTeam(teamName)
    }

    // ========================================================
    // KIEMELT BAJNOKSÁGOK (az 5 alapértelmezett + a felhasználó
    // saját kiemelései/visszavonásai)
    // ========================================================

    private val _featuredAdditions =
        MutableStateFlow(apiPreferences.featuredLeagueAdditions)

    val featuredAdditions: StateFlow<Set<String>> =
        _featuredAdditions

    private val _featuredRemovals =
        MutableStateFlow(apiPreferences.featuredLeagueRemovals)

    val featuredRemovals: StateFlow<Set<String>> =
        _featuredRemovals

    fun toggleFeaturedLeague(leagueKey: String, isPreset: Boolean, currentlyFeatured: Boolean) {
        apiPreferences.toggleFeaturedLeague(leagueKey, isPreset, currentlyFeatured)
        _featuredAdditions.value = apiPreferences.featuredLeagueAdditions
        _featuredRemovals.value = apiPreferences.featuredLeagueRemovals
    }

    // ========================================================
    // SÖTÉT MÓD
    // ========================================================

    private val _darkMode =
        MutableStateFlow(apiPreferences.darkModeEnabled)

    val darkMode: StateFlow<Boolean> =
        _darkMode

    fun setDarkMode(enabled: Boolean) {
        apiPreferences.darkModeEnabled = enabled
        _darkMode.value = enabled
    }

    // ========================================================
    // PUSH ÉRTESÍTÉS GÓLNÁL
    // ========================================================

    private val _goalNotificationsEnabled =
        MutableStateFlow(apiPreferences.goalNotificationsEnabled)

    val goalNotificationsEnabled: StateFlow<Boolean> =
        _goalNotificationsEnabled
    private val _lastUpdated = MutableStateFlow<String?>(null)
    val lastUpdated: StateFlow<String?> = _lastUpdated.asStateFlow()

    private fun updateLastUpdated() {
        val sdf = SimpleDateFormat("HH:mm", Locale("hu", "HU"))
        _lastUpdated.value = "Frissítve: ${sdf.format(Date())}"
        _listUpdatedAt.value = System.currentTimeMillis()
    }

    /** A meccslista legutóbbi sikeres frissítésének ideje (a Szelvény fül frissítő sávjához). */
    private val _listUpdatedAt = MutableStateFlow<Long?>(null)
    val listUpdatedAt: StateFlow<Long?> = _listUpdatedAt.asStateFlow()

    /** Igaz, amíg a csendes (háttér) listafrissítés fut. */
    private val _listRefreshingFlow = MutableStateFlow(false)
    val listRefreshingFlow: StateFlow<Boolean> = _listRefreshingFlow.asStateFlow()

    /** Az automatikus listafrissítés jelenlegi időköze másodpercben (0 = ki). */
    fun listRefreshIntervalSeconds(): Int = (effectiveRefreshIntervalMs() / 1000L).toInt()



    fun setGoalNotificationsEnabled(enabled: Boolean) {
        apiPreferences.goalNotificationsEnabled = enabled
        _goalNotificationsEnabled.value = enabled
    }

    // ========================================================
    // MÉRKŐZÉSEK (a nyers lista + kedvenc-jelölés + csapatkövetés)
    // ========================================================

    val matches: StateFlow<List<Match>> =
        combine(
            repository.allMatches,
            _favoriteIds,
            _favoriteTeamNames
        ) { list, favIds, favTeams ->
            // A kedvenc azonosítóját a StatPal később más meccsnek is kiadhatja: ha tudjuk a kedvenc csapatait,
            // csak az a meccs kedvenc, amelyiknek a csapatai is egyeznek
            val favPairs = try { apiPreferences.favoriteMatchPairs } catch (_: Exception) { emptyMap() }
            list.map {
                val pair = favPairs[it.id]
                it.copy(
                    isFavorite = favIds.contains(it.id) && (pair == null ||
                        com.example.tippscores.notifications.NotifyScope.sameTeams(pair.substringBefore("|"), pair.substringAfter("|"), it.homeTeam, it.awayTeam)),
                    isHomeTeamFollowed = favTeams.contains(it.homeTeam),
                    isAwayTeamFollowed = favTeams.contains(it.awayTeam)
                )
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // ========================================================
    // LOADING
    // ========================================================

    private val _isLoading =
        MutableStateFlow(false)

    val isLoading: StateFlow<Boolean> =
        _isLoading

    // ========================================================
    // HIBA
    // ========================================================

    private val _errorMessage =
        MutableStateFlow<String?>(null)

    val errorMessage: StateFlow<String?> =
        _errorMessage

    // ========================================================
    // API KULCSOK
    // ========================================================

    private val _statpalKey =
        MutableStateFlow(
            apiPreferences.statpalApiKey
        )

    val statpalKey: StateFlow<String> =
        _statpalKey

    // ========================================================
    // KIVÁLASZTOTT NAP
    // ========================================================

    private val _selectedOffset =
        MutableStateFlow(0)

    val selectedOffset: StateFlow<Int> =
        _selectedOffset



    // ========================================================
    // MÉRKŐZÉS RÉSZLETEK
    // ========================================================

    private val _matchDetails =
        MutableStateFlow<MatchDetails?>(null)

    val matchDetails: StateFlow<MatchDetails?> =
        _matchDetails

    private val _detailsLoading =
        MutableStateFlow(false)

    val detailsLoading: StateFlow<Boolean> =
        _detailsLoading

    private val _detailsError =
        MutableStateFlow<String?>(null)

    val detailsError: StateFlow<String?> =
        _detailsError

    // --- Automatikus (15 mp-es) frissítés a megnyitott meccsnél ---

    private var detailsRefreshJob: Job? = null

    private var appInForeground = true

    private val _detailsUpdatedAt = MutableStateFlow<Long?>(null)

    val detailsUpdatedAt: StateFlow<Long?> =
        _detailsUpdatedAt

    private val _detailsRefreshing = MutableStateFlow(false)

    val detailsRefreshing: StateFlow<Boolean> =
        _detailsRefreshing

    /** Háttérben az app nem frissít (spórol az akkumulátorral és az API-kerettel). */
    fun setAppInForeground(value: Boolean) {
        val returned = value && !appInForeground
        appInForeground = value

        // Visszatéréskor azonnal frissítünk (pl. éjszaka óta háttérben volt, átfordult a nap)
        if (returned && apiPreferences.listRefreshSeconds > 0) {
            viewModelScope.launch {
                if (openedMatchId == null && !_isLoading.value && apiPreferences.statpalApiKey.isNotBlank()) {
                    silentRefreshList()
                }
            }
        }
    }

    fun refreshMatchDetailsNow() {
        viewModelScope.launch {
            silentRefreshDetails()
        }
    }

    private suspend fun silentRefreshDetails() {
        val id = openedMatchId ?: return
        if (_detailsRefreshing.value) return

        val match = matches.value.find { it.id == id } ?: return

        _detailsRefreshing.value = true
        try {
            // Az élő eredmény és állapot frissítése a lista törlése nélkül.
            if (!TipStore.isFinishedStatus(match.status)) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { repository.refreshLiveScores() }
            }

            val fresh = detailsRepository.fetch(
                matchId = match.id,
                homeTeam = match.homeTeam,
                awayTeam = match.awayTeam,
                homeTeamId = match.homeTeamId,
                awayTeamId = match.awayTeamId,
                leagueId = match.leagueId
            )

            if (openedMatchId == id) {
                // Ha egy átmeneti hiba miatt üres adat jött, a korábbi jó adat marad.
                val old = _matchDetails.value
                _matchDetails.value = if (old == null) {
                    fresh
                } else {
                    fresh.copy(
                        statistics = fresh.statistics.ifEmpty { old.statistics },
                        events = fresh.events.ifEmpty { old.events },
                        homeLineup = if (fresh.homeLineup.startingPlayers.isEmpty() && fresh.homeLineup.substitutePlayers.isEmpty()) old.homeLineup else fresh.homeLineup,
                        awayLineup = if (fresh.awayLineup.startingPlayers.isEmpty() && fresh.awayLineup.substitutePlayers.isEmpty()) old.awayLineup else fresh.awayLineup,
                        headToHead = fresh.headToHead.ifEmpty { old.headToHead },
                        form = fresh.form ?: old.form,
                        prediction = fresh.prediction ?: old.prediction,
                        weather = fresh.weather ?: old.weather,
                        injuries = fresh.injuries.ifEmpty { old.injuries }
                    )
                }
                _detailsUpdatedAt.value = System.currentTimeMillis()
                _detailsError.value = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Hiba esetén a korábbi adat marad látható.
            e.printStackTrace()
        } finally {
            _detailsRefreshing.value = false
        }
    }

    private fun startDetailsAutoRefresh() {
        detailsRefreshJob?.cancel()

        detailsRefreshJob = viewModelScope.launch {
            var tick = 0

            while (isActive) {
                delay(DETAILS_REFRESH_MS)
                tick++

                val id = openedMatchId ?: break

                if (!appInForeground || _detailsLoading.value) continue

                val match = matches.value.find { it.id == id } ?: continue

                if (TipStore.isFinishedStatus(match.status)) continue

                // Élő meccsnél 15 mp-enként, még nem kezdődött meccsnél 60 mp-enként.
                if (match.isLive || tick % 4 == 0) {
                    silentRefreshDetails()
                }
            }
        }
    }

    private var openedMatchId: String? = null

    fun openMatchDetails(match: Match) {
        if (openedMatchId == match.id && _matchDetails.value != null) return

        openedMatchId = match.id
        _matchDetails.value = null
        _detailsError.value = null

        viewModelScope.launch {
            _detailsLoading.value = true
            try {
                _matchDetails.value = detailsRepository.fetch(
                    matchId = match.id,
                    homeTeam = match.homeTeam,
                    awayTeam = match.awayTeam,
                    homeTeamId = match.homeTeamId,
                    awayTeamId = match.awayTeamId,
                leagueId = match.leagueId
                )
                _detailsUpdatedAt.value = System.currentTimeMillis()
            } catch (e: Exception) {
                e.printStackTrace()
                _detailsError.value =
                    e.localizedMessage ?: "A mérkőzés részletes adatai nem tölthetők be."
            } finally {
                _detailsLoading.value = false
            }
        }

        startDetailsAutoRefresh()
    }

    fun retryMatchDetails() {
        val id = openedMatchId ?: return
        val match = matches.value.find { it.id == id } ?: return
        openedMatchId = null
        openMatchDetails(match)
    }

    fun clearMatchDetails() {
        detailsRefreshJob?.cancel()
        detailsRefreshJob = null
        _detailsUpdatedAt.value = null
        _detailsRefreshing.value = false

        openedMatchId = null
        _matchDetails.value = null
        _detailsError.value = null
        _detailsLoading.value = false
    }
    // ========================================================
    // INIT
    // ========================================================

    init {
        refreshData()
        startListAutoRefresh()
        startGoalDetection()
    }

    // ========================================================
    // MECCSNAPTÁR
    // ========================================================

    /** A kedvenc csapatok / kedvenc meccsek közelgő meccsei a következő 7 napra. */
    suspend fun loadSchedule(forceRefresh: Boolean): List<com.example.tippscores.data.model.ScheduleEntry> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { repository.fetchSchedule(
            days = 7,
            followedTeams = _favoriteTeamNames.value,
            favoriteIds = _favoriteIds.value,
            forceRefresh = forceRefresh
        ) }

    // ========================================================
    // GÓLFELISMERÉS (gólsáv + rezgés az appban)
    // ========================================================

    private val _goalEvents = MutableSharedFlow<GoalEvent>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    /** Frissen észlelt gólok (csak kedvenc / követett csapat, kedvenc vagy megnyitott meccs). */
    val goalEvents: SharedFlow<GoalEvent> = _goalEvents.asSharedFlow()

    private var lastLiveScores: Map<String, Pair<Int, Int>> = emptyMap()
    private var liveScoresPrimed = false

    /** Gyanús állás-csökkenés megerősítésre vár (kezdéskor a feed néha ingadozik): meccs → új állás. */
    private val pendingCancel = HashMap<String, Pair<Int, Int>>()
    private val glitchSince = HashMap<String, Long>()

    /** Mióta látjuk az adott meccs jelenlegi (alap) állását: a pár másodpercig látott „gól” feed-ingadozás, nem valódi gól. */
    private val scoreSince = HashMap<String, Pair<Pair<Int, Int>, Long>>()
    private val GLITCH_WINDOW_MS = 90_000L

    private fun startGoalDetection() {
        viewModelScope.launch {
            repository.allMatches.collect { list ->
                detectGoals(list)
            }
        }
    }

    /** A nyitott szelvényeken (és a készülő szelvényen) szereplő meccsek: ezek góljairól az előtérben is jelez a sáv. */
    private fun slipMatchIds(): Set<String> {
        return try {
            val ctx = com.example.tippscores.data.remote.NetworkModule.appContext ?: return emptySet()
            val store = com.example.tippscores.data.local.SlipStore(ctx)
            val ids = HashSet<String>()
            store.slips().filter { it.status == com.example.tippscores.data.local.SlipStatus.OPEN }
                .forEach { sl -> sl.legs.forEach { ids.add(it.matchId) } }
            store.draft().forEach { ids.add(it.matchId) }
            ids
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun detectGoals(list: List<Match>) {
        val current = HashMap<String, Pair<Int, Int>>()
        list.forEach { m ->
            val h = m.homeScore
            val a = m.awayScore
            if (m.isLive && h != null && a != null) {
                current[m.id] = h to a
            }
        }

        val hold = HashMap<String, Pair<Int, Int>>()
        if (liveScoresPrimed && _goalNotificationsEnabled.value && appInForeground) {
            val favTeams = _favoriteTeamNames.value
            val scope by lazy {
                val ctx = com.example.tippscores.data.remote.NetworkModule.appContext
                if (ctx == null) null else com.example.tippscores.notifications.NotifyScope.build(ctx)
            }

            list.forEach { m ->
                val prev = lastLiveScores[m.id] ?: return@forEach
                val cur = current[m.id] ?: return@forEach

                val homeGoal = cur.first > prev.first
                val awayGoal = cur.second > prev.second
                // Visszavont gól: valamelyik csapat állása csökkent
                val homeCancelled = cur.first < prev.first
                val awayCancelled = cur.second < prev.second
                val cancelled = (homeCancelled || awayCancelled) && !homeGoal && !awayGoal
                // Egyszerre több gól eltűnése adathiba: nem jelezzük, és egy ideig a régi állás marad az alap
                if (cancelled && com.example.tippscores.domain.ScoreGuard.isGlitch(prev.first, prev.second, cur.first, cur.second)) {
                    val now = System.currentTimeMillis()
                    val since = glitchSince.getOrPut(m.id) { now }
                    if (now - since < com.example.tippscores.domain.ScoreGuard.GLITCH_HOLD_MS) hold[m.id] = prev
                    pendingCancel.remove(m.id)
                    return@forEach
                }
                glitchSince.remove(m.id)
                if (cancelled) {
                    // Ha a magasabb állás csak rövid ideig látszott (kezdéskor a feed ingadozik), az nem volt valódi gól:
                    // az új állást csendben elfogadjuk, nincs „Gól visszavonva” jelzés.
                    val seen = scoreSince[m.id]
                    if (seen != null && seen.first == prev && System.currentTimeMillis() - seen.second < GLITCH_WINDOW_MS) {
                        pendingCancel.remove(m.id)
                        return@forEach
                    }
                    // Csak akkor jelezzük, ha a csökkent állás a következő frissítésnél is ugyanaz;
                    // addig a régi állás marad az összehasonlítás alapja.
                    if (pendingCancel[m.id] != cur) {
                        pendingCancel[m.id] = cur
                        hold[m.id] = prev
                        return@forEach
                    }
                    pendingCancel.remove(m.id)
                } else {
                    pendingCancel.remove(m.id)
                }
                if (!homeGoal && !awayGoal && !cancelled) return@forEach
                if (cancelled) {
                    com.example.tippscores.data.local.AppLog.warn(
                        "GoalCancel",
                        Exception("sáv: ${m.homeTeam}–${m.awayTeam}, előző=${prev.first}-${prev.second}, most=${cur.first}-${cur.second}, státusz=${m.status}")
                    )
                }

                // Csak a TE meccseid (kedvenc, kitűzött, nyitott/készülő szelvényen még élő tipp) – azonosító ÉS
                // csapatnév alapján. A StatPal az azonosítót más (akár másnapi) meccsnek is kiadja, ezért egy régi
                // szelvény vagy kedvenc azonosítója magában nem elég.
                val relevant =
                    favTeams.contains(m.homeTeam) ||
                        favTeams.contains(m.awayTeam) ||
                        openedMatchId == m.id ||
                        scope?.watches(com.example.tippscores.domain.MatchIds.feedId(m.id), m.id, m.homeTeam, m.awayTeam) == true

                if (relevant) {
                    _goalEvents.tryEmit(
                        GoalEvent(
                            matchId = m.id,
                            scorerTeam = if (cancelled) {
                                if (homeCancelled) m.homeTeam else m.awayTeam
                            } else if (homeGoal) m.homeTeam else m.awayTeam,
                            homeTeam = m.homeTeam,
                            awayTeam = m.awayTeam,
                            homeScore = cur.first,
                            awayScore = cur.second,
                            status = m.status,
                            cancelled = cancelled
                        )
                    )
                }
            }
        }

        val baseline = if (hold.isEmpty()) current else current + hold
        val nowMs = System.currentTimeMillis()
        baseline.forEach { (id, sc) ->
            if (scoreSince[id]?.first != sc) scoreSince[id] = sc to nowMs
        }
        scoreSince.keys.retainAll(baseline.keys)
        lastLiveScores = baseline
        liveScoresPrimed = true
    }

    // ========================================================
    // SAJÁT, VILLOGÁSMENTES LISTAFRISSÍTÉS
    // ========================================================

    private var listRefreshJob: Job? = null
    private var listRefreshing = false

    /**
     * Háttérben futó, csendes frissítés a meccslistához:
     *  - ma (offset 0) és van élő meccs: 20 mp-enként a napi lista atomi cseréje;
     *  - ma, de nincs élő meccs: 60 mp-enként ugyanez (kezdő meccsek észlelése);
     *  - más napnál nincs automatikus frissítés.
     * Háttérben vagy megnyitott meccsrészletnél nem fut (azt a részlet saját
     * ciklusa frissíti).
     */
    private fun startListAutoRefresh() {
        listRefreshJob?.cancel()
        listRefreshJob = viewModelScope.launch {
            var lastRunAt = System.currentTimeMillis()
            while (isActive) {
                delay(LIST_REFRESH_TICK_MS)

                val intervalMs = effectiveRefreshIntervalMs()
                if (intervalMs <= 0L) continue
                if (System.currentTimeMillis() - lastRunAt < intervalMs) continue

                if (!appInForeground) continue
                if (openedMatchId != null) continue
                if (_isLoading.value || listRefreshing) continue
                if (_selectedOffset.value != 0) continue
                if (apiPreferences.statpalApiKey.isBlank()) continue

                lastRunAt = System.currentTimeMillis()
                silentRefreshList()
            }
        }
    }

    /**
     * A lista frissítési ideje: 0 = ki, fix 30/60 mp, vagy -1 = Auto:
     *  - élő meccsnél 30 mp, ha 60 percen belül kezdődik meccs: 60 mp, egyébként 3 perc;
     *  - ha a napi API-keret 80%-a elfogyott, az időköz megduplázódik.
     */
    private fun effectiveRefreshIntervalMs(): Long {
        val setting = apiPreferences.listRefreshSeconds
        if (setting == 0) return 0L
        if (setting > 0) return setting * 1000L

        val list = matches.value
        var interval = when {
            list.any { it.isLive } -> 30_000L
            startsWithinAnHour(list) -> 60_000L
            else -> 180_000L
        }

        val ctx = com.example.tippscores.data.remote.NetworkModule.appContext
        val budget = apiPreferences.dailyApiBudget
        if (ctx != null && budget > 0) {
            val used = com.example.tippscores.data.local.ApiUsageStats.today(ctx)
            if (used >= budget * 0.8) interval *= 2
        }
        return interval
    }

    /** Igaz, ha van olyan meccs, amelynek kezdési ideje ("HH:mm" állapot) a következő órán belül van. */
    private fun startsWithinAnHour(list: List<com.example.tippscores.data.model.Match>): Boolean {
        val cal = java.util.Calendar.getInstance()
        val nowMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        val regex = Regex("^(\\d{1,2}):(\\d{2})$")
        return list.any { m ->
            val t = regex.find(m.status.trim()) ?: return@any false
            val minutes = (t.groupValues[1].toIntOrNull() ?: return@any false) * 60 +
                (t.groupValues[2].toIntOrNull() ?: return@any false)
            val diff = minutes - nowMin
            diff in -10..60
        }
    }

    /**
     * Csendes frissítés: a megszokott napi listát tölti le (ugyanazt, mint a
     * kézi frissítés), és atomi cserével írja be – nincs skeleton, nincs
     * köztes üres állapot, hiba esetén a meglévő lista marad.
     */
    private suspend fun silentRefreshList() {
        if (listRefreshing) return
        listRefreshing = true
        _listRefreshingFlow.value = true
        try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { repository.fetchMatchesForOffset(
                offset = _selectedOffset.value,
                clearOnError = false
            ) }
            updateLastUpdated()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Csendes hiba: a korábbi lista marad.
            e.printStackTrace()
        } finally {
            listRefreshing = false
            _listRefreshingFlow.value = false
        }
    }

    // ========================================================
    // AKTUÁLIS NAP FRISSÍTÉSE
    // ========================================================

    fun refreshData() {

        loadMatches(
            offset = _selectedOffset.value,
            // Ha már van lista, a frissítés csendes (nincs skeleton / villogás).
            showSkeleton = matches.value.isEmpty()
        )
    }

    // ========================================================
    // NAP KIVÁLASZTÁSA
    // ========================================================

    fun selectOffset(
        offset: Int
    ) {

        val safeOffset =
            offset.coerceIn(-7, 7)

        if (_selectedOffset.value == safeOffset) {
            refreshData()
            return
        }

        _selectedOffset.value =
            safeOffset

        // Másik nap: más meccsek jönnek, ezért itt marad a betöltésjelző.
        loadMatches(
            offset = safeOffset,
            showSkeleton = true
        )
    }

    /** Egy másik nap meccsei (csak olvasás, a főoldali listát nem érinti) – a Tippjáték napválasztójához. */
    suspend fun loadMatchesForDay(offset: Int, forceRefresh: Boolean = false): List<com.example.tippscores.data.model.Match> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            repository.fetchMatchesForDay(offset, forceRefresh)
        }

    // ========================================================
    // MÉRKŐZÉSEK BETÖLTÉSE
    // ========================================================

    private var loadJob: Job? = null

    private fun loadMatches(
        offset: Int,
        showSkeleton: Boolean = true
    ) {

        // Csendes frissítés nem szakít meg és nem előz meg egy futó betöltést.
        if (!showSkeleton && loadJob?.isActive == true) return

        // Új (skeletonos) kérés esetén a korábbi betöltést megszakítjuk.
        loadJob?.cancel()

        loadJob = viewModelScope.launch {

            if (showSkeleton) {
                _isLoading.value = true
            }
            if (showSkeleton || matches.value.isEmpty()) {
                _errorMessage.value = null
            }

            try {

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { repository.fetchMatchesForOffset(
                    offset = offset,
                    clearOnError = showSkeleton
                ) }

                _errorMessage.value = null

            } catch (e: CancellationException) {

                throw e

            } catch (e: Exception) {

                e.printStackTrace()

                // Csendes frissítésnél a meglévő lista marad, nem cseréljük hibaképernyőre.
                if (showSkeleton || matches.value.isEmpty()) {
                    _errorMessage.value =
                        e.localizedMessage
                            ?: "Nem sikerült betölteni a mérkőzéseket."
                }

            } finally {

                // Megszakításnál a helyébe lépő betöltés kezeli a jelzőt.
                if (showSkeleton && isActive) {
                    _isLoading.value = false
                }
                updateLastUpdated()
            }
        }
    }

    // ========================================================
    // LIVE ADATOK
    // ========================================================

    fun refreshLiveData() {

        viewModelScope.launch {

            _isLoading.value = true
            _errorMessage.value = null

            try {

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { repository.fetchLiveMatches() }

            } catch (e: Exception) {

                e.printStackTrace()

                _errorMessage.value =
                    e.localizedMessage
                        ?: "Nem sikerült betölteni az élő mérkőzéseket."

            } finally {

                _isLoading.value = false
                updateLastUpdated()
            }
        }
    }

    // ========================================================
    // API KULCSOK MENTÉSE
    // ========================================================

    fun saveKeysAndRefresh(
        statpalKey: String
    ) {

        val cleanStatpalKey =
            statpalKey.trim()

        apiPreferences.statpalApiKey =
            cleanStatpalKey

        _statpalKey.value =
            cleanStatpalKey

        refreshData()
    }
}

private const val DETAILS_REFRESH_MS = 15_000L
private const val LIST_REFRESH_TICK_MS = 5_000L
