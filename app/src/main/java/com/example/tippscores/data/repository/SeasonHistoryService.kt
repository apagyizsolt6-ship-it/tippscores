package com.example.tippscores.data.repository

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.SeasonHistoryStore
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.domain.HistMatch
import com.example.tippscores.domain.HistoryPriors
import com.example.tippscores.domain.LeagueHistory
import com.example.tippscores.domain.SeasonAggregator
import com.example.tippscores.domain.SeasonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Az előző szezonok letöltése bajnokságonként (Get Seasons + Get Matches By League / Season), összesítése
 * és eltárolása. Az összesítésből a modell hosszú távú előzetest kap: bajnokság gólátlaga, hazai előny,
 * és a csapatok erőssége akkor is, ha a mostani tabella még kevés meccsből áll.
 */
object SeasonHistoryService {

    private const val BASE = "https://statpal.io/api/v2/soccer/leagues"
    private const val TTL_MS = 30L * 24 * 60 * 60 * 1000
    private const val SEASONS_TTL_MS = 12L * 60 * 60 * 1000

    /** Ennyi lezárt szezont használunk bajnokságonként. */
    private const val USE_SEASONS = 2

    /** Legfeljebb ennyi szezont kérünk le egy bajnokságnál, mire megvan a [USE_SEASONS] lezárt. */
    private const val MAX_FETCH = 4

    /** Hibás (pl. 5xx) bajnokságot ennyi ideig nem próbálunk újra: így nem fogy hiába az API-keret. */
    private const val FAIL_BLOCK_MS = 6L * 60 * 60 * 1000

    /** Egy bajnokságnál ennyi hiba után abbahagyjuk a szezonok lekérését. */
    private const val MAX_FAILS_PER_LEAGUE = 2

    @Volatile
    private var running = false

    /** Bajnokság azonosító → eddig nem próbáljuk újra (a futás védelme miatt egyszerre csak egy szál használja). */
    private val blockedUntil = HashMap<String, Long>()

    private var seasonsCache: Map<String, List<String>> = emptyMap()
    private var seasonsAt = 0L

    val isRunning: Boolean get() = running

    private suspend fun seasonsFor(key: String): Map<String, List<String>> {
        val now = System.currentTimeMillis()
        if (seasonsCache.isNotEmpty() && now - seasonsAt < SEASONS_TTL_MS) return seasonsCache
        val json = ApiCallBreakdown.tag("Szezon-adatok: szezonlista") {
            NetworkModule.statpalMatchDetailsApi.getDetails("$BASE/seasons", key)
        }
        val parsed = SeasonParser.parseSeasons(json)
        if (parsed.isNotEmpty()) {
            seasonsCache = parsed
            seasonsAt = now
        }
        return parsed
    }

    /**
     * A hiányzó vagy 30 napnál régebbi bajnokságok szezon-adatának frissítése, legfeljebb [maxLeagues]
     * bajnokság hívásonként. @return a frissített bajnokságok száma
     */
    suspend fun refreshIfDue(
        context: Context,
        leagueIds: List<String>,
        maxLeagues: Int = 3,
        force: Boolean = false
    ): Int {
        if (running) return 0
        val app = context.applicationContext
        val key = ApiPreferences(app).statpalApiKey.trim()
        if (key.isEmpty() || ApiUsageStats.overBudget(app)) return 0

        running = true
        try {
            return withContext(Dispatchers.IO) { refresh(app, key, leagueIds, maxLeagues, force) }
        } finally {
            running = false
        }
    }

    private suspend fun refresh(
        app: Context,
        key: String,
        leagueIds: List<String>,
        maxLeagues: Int,
        force: Boolean
    ): Int {
        SeasonHistoryStore.ensureLoaded(app)
        val stored = SeasonHistoryStore.load(app).associateBy { it.leagueId }.toMutableMap()
        val now = System.currentTimeMillis()

        val due = leagueIds.filter { it.isNotBlank() }.distinct()
            .filter { force || now - (stored[it]?.updatedAt ?: 0L) > TTL_MS }
            .filter { force || (blockedUntil[it] ?: 0L) <= now }
            .take(maxLeagues)
        if (due.isEmpty()) return 0

        val seasonsMap = try {
            seasonsFor(key)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("SeasonHistoryService", e)
            return 0
        }
        if (seasonsMap.isEmpty()) return 0

        var updated = 0
        for (leagueId in due) {
            if (ApiUsageStats.overBudget(app)) break
            val names = seasonsMap[leagueId].orEmpty().take(MAX_FETCH)
            val completed = ArrayList<Pair<String, List<HistMatch>>>()
            var leagueName = stored[leagueId]?.name.orEmpty()
            var failed = 0

            for (season in names) {
                if (completed.size >= USE_SEASONS) break
                val json = try {
                    ApiCallBreakdown.tag("Szezon-adatok: meccsek") {
                        NetworkModule.statpalMatchDetailsApi.getDetails(
                            "$BASE/$leagueId/matches?season=" + SeasonParser.queryName(season), key
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("SeasonHistoryService", e)
                    failed++
                    delay(300)
                    // Két hiba után a bajnokság további szezonjait sem kérjük (a kiszolgáló valószínűleg nem tudja adni)
                    if (failed >= MAX_FAILS_PER_LEAGUE) break
                    continue
                }
                val parsed = SeasonParser.parse(json)
                parsed.leagueName?.let { if (it.isNotBlank()) leagueName = it }
                // A tartó (aktuális) szezont a tabella már lefedi, ezt nem számoljuk kétszer
                if (parsed.isCurrent != true && parsed.matches.size >= SeasonAggregator.MIN_MATCHES / 2) {
                    completed.add(season to parsed.matches)
                }
                delay(300)
            }

            // Hálózati hiba után nem jelöljük késznek a bajnokságot: a következő futás újra próbálja
            if (completed.isEmpty() && failed > 0) {
                blockedUntil[leagueId] = System.currentTimeMillis() + FAIL_BLOCK_MS
                continue
            }
            stored[leagueId] = SeasonAggregator.aggregate(leagueId, leagueName, completed, System.currentTimeMillis())
            updated++
        }

        SeasonHistoryStore.save(app, stored.values)
        HistoryPriors.set(stored.values)
        return updated
    }

    /** Az összes tárolt bajnokság azonosítója (a kézi frissítéshez). */
    fun storedIds(context: Context): List<String> = SeasonHistoryStore.load(context).map { it.leagueId }

    fun summary(): List<LeagueHistory> = HistoryPriors.all().sortedByDescending { it.matches }
}
