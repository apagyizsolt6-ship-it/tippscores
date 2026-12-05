package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.CalibrationLogStore
import com.example.tippscores.data.local.LeagueBlocklist
import com.example.tippscores.data.local.SeasonHistoryStore
import com.example.tippscores.data.local.TeamStatsStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.LeagueTier
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.MatchPredictor
import com.example.tippscores.domain.PredictionInput
import com.example.tippscores.domain.TeamStatPriors
import com.example.tippscores.domain.TipAdvisor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AdvisorResult(
    val picks: List<AdvisorPick>,
    /** Hány, még nem kezdődött meccs volt a listában. */
    val upcoming: Int,
    /** Hányra készült modell-tipp (volt tabella). */
    val modelled: Int,
    /** Hány bajnokságot hagytunk ki (nincs tabella, vagy a keret miatt). */
    val leaguesSkipped: Int
)

/**
 * Az esély-alapú tippajánló: a még nem kezdődött meccsekre modell-jóslatot készít (szorzó nélkül),
 * és belőle tippeket generál több piacon. A tabellát a bajnokságonként egyszer kéri (gyorsítótárból is jön).
 */
object AdvisorService {

    private const val CACHE_MS = 10 * 60 * 1000L

    private var cacheKey = ""
    private var cacheAt = 0L
    private var cache: AdvisorResult? = null

    /** Az utolsó kiszámolt eredmény: a fül újranyitásakor azonnal látszik, nem kell újraszámolni. */
    val lastResult: AdvisorResult? get() = cache

    // Csak a még nem kezdődött meccsek számítanak: az élő frissítés vagy egy meccs kezdése ne ejtse ki a gyorsítótárat.
    private fun keyOf(matches: List<Match>): String {
        val stats = TeamStatPriors.all().sumOf { it.league.records.size }
        return matches.filter { !it.leagueId.isNullOrBlank() && ListFilter.isUpcoming(it) }
            .map { it.id }.sorted().joinToString(",") + "#" + stats
    }

    suspend fun run(
        context: Context,
        matches: List<Match>,
        maxLeagues: Int = 16,
        force: Boolean = false,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): AdvisorResult = withContext(Dispatchers.Default) { ApiCallBreakdown.tagIfDefault("Tippajánló") {
        val app = context.applicationContext
        SeasonHistoryStore.ensureLoaded(app)
        TeamStatsStore.ensureLoaded(app)

        val key = keyOf(matches)
        val cached = cache
        if (!force && cached != null && key == cacheKey && System.currentTimeMillis() - cacheAt < CACHE_MS) {
            return@tagIfDefault cached
        }

        val prefs = ApiPreferences(app)
        val standingsRepo = StandingsRepository { prefs.statpalApiKey }
        val blocked = LeagueBlocklist.ids(app)
        val profiles = try {
            CalibrationLogStore(app).leagueProfiles()
        } catch (_: Exception) {
            null
        }

        val upcoming = matches.filter {
            !it.leagueId.isNullOrBlank() && it.leagueId !in blocked && ListFilter.isUpcoming(it)
        }
        val byLeague = upcoming.groupBy { it.leagueId!! }
        val ordered = byLeague.entries
            .sortedWith(
                compareBy<Map.Entry<String, List<Match>>> { e -> e.value.minOf { LeagueTier.of(it).ordinal } }
                    .thenByDescending { it.value.size }
            )
        val taken = ordered.take(maxLeagues)
        var skipped = ordered.size - taken.size

        val picks = ArrayList<AdvisorPick>()
        var modelled = 0
        var done = 0
        for ((leagueId, leagueMatches) in taken) {
            onProgress(done, taken.size)
            done++
            if (ApiUsageStats.overBudget(app)) {
                skipped++
                continue
            }
            val standings = try {
                standingsRepo.fetchStandings(leagueId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            val rows = standings.filter { it.played > 0 }
            if (rows.isEmpty()) {
                skipped++
                continue
            }
            val playedAvg = rows.map { it.played }.average()
            val factors = profiles?.lookup(leagueId)
            val statIndex = TeamStatPriors.get(leagueId)

            for (m in leagueMatches) {
                val prediction = try {
                    MatchPredictor.predict(
                        PredictionInput(
                            homeTeam = m.homeTeam,
                            awayTeam = m.awayTeam,
                            homeTeamId = m.homeTeamId,
                            awayTeamId = m.awayTeamId,
                            standings = standings,
                            leagueFactors = factors
                        )
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } ?: continue
                if (!prediction.usedStandings) continue
                modelled++
                picks += TipAdvisor.picksFor(m, prediction, playedAvg, statIndex)
            }
        }
        onProgress(taken.size, taken.size)

        val result = AdvisorResult(picks, upcoming.size, modelled, skipped)
        cache = result
        cacheKey = key
        cacheAt = System.currentTimeMillis()
        result
    } }
}
