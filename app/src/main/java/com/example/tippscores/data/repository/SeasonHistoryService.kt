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

    /** Hibás (pl. 5xx) bajnokságot ennyi ideig nem próbálunk újra; ismételt hibánál a várakozás nő (6 ó, 24 ó, 72 ó). */
    private val FAIL_BLOCK_STEPS_MS = longArrayOf(6L, 24L, 72L).map { it * 60 * 60 * 1000 }

    /** Ennyi egymás utáni hiba után az egész futást leállítjuk és egy ideig semmit nem kérünk (a kiszolgáló hibázik). */
    private const val MAX_RUN_FAILS = 3
    private const val GLOBAL_BLOCK_MS = 60L * 60 * 1000

    private const val PREFS = "season_history_blocks"
    private const val KEY_GLOBAL = "global_until"

    /** Egy bajnokságnál ennyi hiba után abbahagyjuk a szezonok lekérését. */
    private const val MAX_FAILS_PER_LEAGUE = 2

    @Volatile
    private var running = false

    /** Bajnokság azonosító → eddig nem próbáljuk újra (a futás védelme miatt egyszerre csak egy szál használja). */
    private val blockedUntil = HashMap<String, Long>()

    /** Bajnokság azonosító → egymás utáni hibás futások száma. */
    private val failCount = HashMap<String, Int>()

    private var globalBlockedUntil = 0L
    private var blocksLoaded = false

    /** A tiltások az app újraindítása után is megmaradnak (korábban elvesztek, és újra 200 hibás hívás lett belőle). */
    private fun loadBlocks(app: Context) {
        if (blocksLoaded) return
        blocksLoaded = true
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        globalBlockedUntil = prefs.getLong(KEY_GLOBAL, 0L)
        prefs.all.forEach { (k, v) ->
            if (k.startsWith("b_") && v is Long) blockedUntil[k.removePrefix("b_")] = v
            if (k.startsWith("f_") && v is Int) failCount[k.removePrefix("f_")] = v
        }
    }

    private fun saveBlocks(app: Context) {
        val e = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
        e.putLong(KEY_GLOBAL, globalBlockedUntil)
        val now = System.currentTimeMillis()
        blockedUntil.forEach { (k, v) -> if (v > now) e.putLong("b_$k", v) }
        failCount.forEach { (k, v) -> e.putInt("f_$k", v) }
        e.apply()
    }

    private var seasonsCache: Map<String, List<String>> = emptyMap()
    private var seasonsAt = 0L

    val isRunning: Boolean get() = running

    internal suspend fun seasonsFor(key: String): Map<String, List<String>> {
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
        loadBlocks(app)
        if (!force && globalBlockedUntil > System.currentTimeMillis()) return 0
        var runFails = 0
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
            // A szezonlista sem jön: egy órán át nem próbálkozunk
            globalBlockedUntil = System.currentTimeMillis() + GLOBAL_BLOCK_MS
            saveBlocks(app)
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
                if (runFails >= MAX_RUN_FAILS) break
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
                    runFails++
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
                val n = (failCount[leagueId] ?: 0) + 1
                failCount[leagueId] = n
                blockedUntil[leagueId] =
                    System.currentTimeMillis() + FAIL_BLOCK_STEPS_MS[minOf(n, FAIL_BLOCK_STEPS_MS.size) - 1]
                if (runFails >= MAX_RUN_FAILS) break
                continue
            }
            failCount.remove(leagueId)
            blockedUntil.remove(leagueId)
            stored[leagueId] = SeasonAggregator.aggregate(leagueId, leagueName, completed, System.currentTimeMillis())
            updated++
        }

        if (runFails >= MAX_RUN_FAILS) globalBlockedUntil = System.currentTimeMillis() + GLOBAL_BLOCK_MS
        saveBlocks(app)
        SeasonHistoryStore.save(app, stored.values)
        HistoryPriors.set(stored.values)
        return updated
    }

    /** Az összes tárolt bajnokság azonosítója (a kézi frissítéshez). */
    fun storedIds(context: Context): List<String> = SeasonHistoryStore.load(context).map { it.leagueId }

    fun summary(): List<LeagueHistory> = HistoryPriors.all().sortedByDescending { it.matches }
}
