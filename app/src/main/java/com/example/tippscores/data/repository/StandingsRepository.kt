package com.example.tippscores.data.repository

import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.util.TtlCache
import kotlinx.coroutines.CancellationException

/**
 * Bajnoki tabella a StatPal "Get Standings" végpontjából:
 * v2/soccer/leagues/{league_id}/standings
 * A válasz olvasása: [StandingsParser].
 */
class StandingsRepository(
    private val statpalKeyProvider: () -> String
) {

    private val cache = TtlCache<List<StandingRow>>(maxEntries = 80)

    suspend fun fetchStandings(leagueId: String?): List<StandingRow> {
        val id = leagueId?.trim().orEmpty()
        val key = statpalKeyProvider().trim()
        if (id.isEmpty() || key.isEmpty()) return emptyList()

        cache.get(id, CACHE_MS)?.let { return it }

        val ctx = NetworkModule.appContext

        // Tartós gyorsítótár: a háttérfutások és az újraindítás után sem kérjük le újra 8 órán belül.
        com.example.tippscores.data.local.StandingsDiskCache.get(ctx, id)?.let { cached ->
            cache.put(id, cached)
            ctx?.let { com.example.tippscores.data.local.TeamFormStore.record(it, cached) }
            return cached
        }
        if (com.example.tippscores.data.local.LeagueCooldown.isPaused(
                ctx, com.example.tippscores.data.local.LeagueCooldown.STANDINGS, id
            )
        ) {
            return emptyList()
        }

        return try {
            val root = NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "https://statpal.io/api/v2/soccer/leagues/$id/standings",
                accessKey = key
            )
            val rows = StandingsParser.parse(root)
            com.example.tippscores.data.local.LeagueCooldown.success(
                ctx, com.example.tippscores.data.local.LeagueCooldown.STANDINGS, id
            )
            if (rows.isNotEmpty()) {
                cache.put(id, rows)
                com.example.tippscores.data.local.StandingsDiskCache.put(ctx, id, rows)
                NetworkModule.appContext?.let { com.example.tippscores.data.local.TeamFormStore.record(it, rows) }
            }
            rows
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            com.example.tippscores.data.local.LeagueCooldown.failure(
                ctx, com.example.tippscores.data.local.LeagueCooldown.STANDINGS, id, e
            )
            emptyList()
        }
    }

    private companion object {
        const val CACHE_MS = 10 * 60 * 1000L
    }
}
