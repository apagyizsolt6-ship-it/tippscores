package com.example.tippscores.data.repository

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.CalibrationLogStore
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.data.local.PredictionLogStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.domain.ModelPrediction
import com.example.tippscores.domain.TrustWeights
import com.example.tippscores.domain.ValueScan
import com.example.tippscores.domain.ValueTipFinder

/**
 * Az értékes tippek szkennere. Egyetlen futás:
 *  - megkeresi az értékes tippeket,
 *  - naplózza a modell jóslatait (a Modell-ellenőrzéshez és a hangoláshoz),
 *  - elmenti a szorzók pillanatfelvételét (a szorzómozgás-grafikonhoz).
 *
 * Az eredményt a memóriában tartja, hogy a fülváltás ne indítson új lekérdezést.
 */
object ValueScanService {

    private const val CACHE_MS = 10 * 60 * 1000L
    private const val AUTO_MIN_GAP_MS = 60 * 60 * 1000L

    /** A szorzómozgást csak legalább ennyi idős első mérés óta számoljuk (különben zaj). */
    private const val MOVE_MIN_AGE_MS = 45 * 60 * 1000L

    private var cachedKey: String = ""
    private var cachedAt: Long = 0L
    private var cachedScan: ValueScan? = null

    private var standings: StandingsRepository? = null
    private var preview: PreviewRepository? = null
    private var details: MatchDetailsRepository? = null
    private var sidelined: SidelinedRepository? = null

    /** Az app indulásakor az Activity átadja a meglévő repositorykat. */
    fun configure(
        standingsRepository: StandingsRepository,
        previewRepository: PreviewRepository,
        detailsRepository: MatchDetailsRepository
    ) {
        standings = standingsRepository
        preview = previewRepository
        details = detailsRepository
    }

    /** Háttér (worker) használathoz: ha az app nem futott, saját repositorykat épít. */
    private fun ensureConfigured(context: Context) {
        if (sidelined == null) {
            val p = ApiPreferences(context.applicationContext)
            sidelined = SidelinedRepository { p.statpalApiKey }
        }
        if (standings != null && preview != null && details != null) return
        val prefs = ApiPreferences(context.applicationContext)
        val keyProvider: () -> String = { prefs.statpalApiKey }
        if (sidelined == null) sidelined = SidelinedRepository(keyProvider)
        standings = StandingsRepository(keyProvider)
        preview = PreviewRepository(keyProvider)
        details = MatchDetailsRepository(keyProvider)
    }

    /** A legutóbbi keresés tippjei (a kora nem számít), a Bot kézi javaslatához. */
    fun lastTips(): List<com.example.tippscores.domain.ValueTip> = cachedScan?.tips.orEmpty()

    /** A legutóbbi (még friss) eredmény ugyanarra a meccslistára, vagy null. */
    fun cached(matches: List<Match>): ValueScan? {
        val key = keyOf(matches)
        return if (key == cachedKey && System.currentTimeMillis() - cachedAt < CACHE_MS) cachedScan else null
    }

    suspend fun run(
        context: Context,
        matches: List<Match>,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): ValueScan =
        com.example.tippscores.data.local.ApiCallBreakdown.tagIfDefault("Értékes tippek keresése (kézi)") {
            // A modellszámítás nehéz: háttérszálon fut, hogy a felület ne akadjon (a hívó a főszálról is indíthatja)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runInternal(context, matches, onProgress)
            }
        }

    private suspend fun runInternal(
        context: Context,
        requested: List<Match>,
        onProgress: (Int, Int) -> Unit
    ): ValueScan {
        ensureConfigured(context)
        val appContext = context.applicationContext
        // A tartósan kizárt bajnokságokat a háttérkeresés kihagyja (Diagnosztika → Kizárt bajnokságok)
        val blocked = com.example.tippscores.data.local.LeagueBlocklist.ids(appContext)
        val matches = if (blocked.isEmpty()) requested else requested.filter { m ->
            m.leagueId.isNullOrBlank() || m.leagueId !in blocked
        }
        val logStore = PredictionLogStore(appContext)
        val config = com.example.tippscores.data.local.ValueScanConfig(appContext)

        // A meccsenkénti mentés helyett a keresés végén egyszerre mentünk (a naplók nagyok).
        val calibrationStore = CalibrationLogStore(appContext)
        val weights: TrustWeights = try {
            calibrationStore.learn()
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
            TrustWeights.EMPTY
        }
        val stack = try {
            calibrationStore.learnStack(com.example.tippscores.data.local.ValueTipLogStore(appContext).all())
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
            com.example.tippscores.domain.StackModel.EMPTY
        }
        val leagueProfiles = try {
            calibrationStore.leagueProfiles()
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
            com.example.tippscores.domain.LeagueProfileSet.EMPTY
        }
        val sidelinedRepo = sidelined
        val historyBefore: Map<String, List<com.example.tippscores.data.local.OddsPoint>> = try {
            OddsHistoryStore.all(appContext)
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
            emptyMap()
        }
        val oddsToRecord = mutableListOf<Pair<String, OddsInfo>>()
        val analyses = mutableListOf<Triple<Match, ModelPrediction, OddsInfo>>()

        val scan = ValueTipFinder.find(
            matches = matches,
            standingsRepository = standings!!,
            previewRepository = preview!!,
            detailsRepository = details,
            onPrediction = { match, prediction ->
                // Csak a jóslat előtti (kezdés előtti) meccseket naplózzuk, a lista már így szűrt.
                logStore.log(match, prediction)
            },
            onOdds = { match, odds ->
                oddsToRecord += match.id to odds
            },
            maxLeagues = config.maxLeagues,
            onlyLeagueIds = config.selectedLeagueIds,
            countsLookup = { m -> realCounts(appContext, m) },
            stack = stack,
            trustLookup = { group, marketProb -> weights.lookup(group, marketProb) },
            oddsMovement = { matchId, market, outcome, current ->
                val key = OddsHistoryStore.key(market, outcome)
                val first = historyBefore[matchId].orEmpty().firstOrNull { it.odds.containsKey(key) }
                val firstOdd = first?.odds?.get(key)
                if (first == null || firstOdd == null || firstOdd <= 0.0 ||
                    System.currentTimeMillis() - first.at < MOVE_MIN_AGE_MS
                ) {
                    null
                } else {
                    current / firstOdd - 1.0
                }
            },
            onAnalysis = { match, prediction, odds ->
                analyses += Triple(match, prediction, odds)
            },
            sidelinedLookup = { match ->
                try {
                    sidelinedRepo?.lookup(match)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("ValueScanService", e)
                    null
                }
            },
            leagueFactorsLookup = { id -> leagueProfiles.lookup(id) },
            onProgress = onProgress,
            ratingsLookup = { m -> ratings(appContext, m) }
        )

        try {
            OddsHistoryStore.recordAll(appContext, oddsToRecord)
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
        }
        try {
            calibrationStore.recordAll(analyses)
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
        }
        try {
            if (ApiPreferences(appContext).oddsDropNotify) {
                com.example.tippscores.notifications.OddsDropAlerts.process(
                    appContext, matches, scan, oddsToRecord, historyBefore
                )
            }
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
        }

        try {
            com.example.tippscores.data.local.ValueTipLogStore(appContext).log(scan.tips)
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
        }

        // A lejátszott meccsek szöglet-/lapszáma a naplózott tippekhez (Riport + tanulás)
        try {
            TipCountSettler.run(appContext)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
        }

        try {
            com.example.tippscores.data.local.SuggestionLogStore(appContext).logFrom(scan.tips)
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
        }
        try {
            com.example.tippscores.widget.TipsWidgetProvider.publish(appContext, scan.tips)
        } catch (e: Exception) {
            AppLog.warn("ValueScanService", e)
        }

        cachedKey = keyOf(requested)
        cachedAt = System.currentTimeMillis()
        cachedScan = scan

        ApiPreferences(appContext).lastAutoScanAt = System.currentTimeMillis()
        return scan
    }

    /**
     * Automatikus futás (megnyitáskor / háttérben): csak ha be van kapcsolva, és az utolsó
     * futás óta eltelt legalább egy óra, hogy ne fogyjon az API-keret.
     */
    suspend fun runIfDue(context: Context, matches: List<Match>, force: Boolean = false): ValueScan? {
        val prefs = ApiPreferences(context.applicationContext)
        if (!prefs.autoPredictionLog && !force) return null
        if (prefs.statpalApiKey.trim().isEmpty() || matches.isEmpty()) return null

        // Napi API-keret: az automatikus szkennelés megáll, ha elérte (a kézi keresés nem)
        if (!force && com.example.tippscores.data.local.ApiUsageStats.overBudget(context)) return null

        val gap = System.currentTimeMillis() - prefs.lastAutoScanAt
        if (!force && gap < AUTO_MIN_GAP_MS) return null

        return run(context, matches)
    }

    private fun keyOf(matches: List<Match>): String =
        matches.map { it.id }.sorted().joinToString(",")

    /** A szöglet-/lapszám várható értéke a letöltött bajnoki statisztikából; null, ha nincs (általános átlagot nem használunk). */
    /** A bajnokságonkénti csapaterő-táblák (a szezon statisztikájából), futásonként egyszer számolva. */
    private val ratingTables = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, com.example.tippscores.domain.TeamRatings.Table?>>()

    /** A meccs várható góljai az egész szezonból illesztett csapaterővel; null, ha kevés az adat. */
    fun ratings(context: Context, match: Match): com.example.tippscores.domain.TeamRatings.Expected? =
        try {
            val id = match.leagueId
            if (id.isNullOrBlank()) null else {
                com.example.tippscores.data.local.TeamStatsStore.ensureLoaded(context)
                val idx = com.example.tippscores.domain.TeamStatPriors.get(id)
                val now = System.currentTimeMillis()
                val cached = ratingTables[id]?.takeIf { now - it.first < CACHE_MS }
                val table = cached?.second ?: idx?.let { com.example.tippscores.domain.TeamRatings.fromRecords(it.league.records, now) }.also { ratingTables[id] = now to it }
                table?.expect(match.homeTeamId, match.homeTeam, match.awayTeamId, match.awayTeam)
            }
        } catch (_: Exception) {
            null
        }

    private fun realCounts(context: Context, match: Match): com.example.tippscores.domain.BetMarkets.Counts? =
        try {
            com.example.tippscores.data.local.TeamStatsStore.ensureLoaded(context)
            val idx = com.example.tippscores.domain.TeamStatPriors.get(match.leagueId)
            val c = idx?.corners(match.homeTeam, match.awayTeam, match.homeTeamId, match.awayTeamId)
            val k = idx?.cards(match.homeTeam, match.awayTeam, match.homeTeamId, match.awayTeamId)
            if (c == null && k == null) null else com.example.tippscores.domain.BetMarkets.Counts(c, k)
        } catch (_: Exception) {
            null
        }
}
