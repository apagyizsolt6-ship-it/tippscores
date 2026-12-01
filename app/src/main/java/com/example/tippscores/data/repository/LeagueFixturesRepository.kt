package com.example.tippscores.data.repository

import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.util.JsonX
import com.example.tippscores.data.util.TtlCache
import com.example.tippscores.domain.RemainingFixture
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException

/**
 * A bajnokság hátralévő mérkőzései a StatPal "Get Matches By League" végpontjából:
 * v2/soccer/leagues/{league-id}/matches (óránként frissül).
 *
 * Hátralévőnek az számít, aminek nincs végeredménye és a státusza nem
 * befejezett / elhalasztott / törölt.
 */
class LeagueFixturesRepository(
    private val statpalKeyProvider: () -> String
) {

    private val cache = TtlCache<List<RemainingFixture>>(maxEntries = 10)

    suspend fun fetchRemaining(leagueId: String?): List<RemainingFixture> {
        val id = leagueId?.trim().orEmpty()
        val key = statpalKeyProvider().trim()
        if (id.isEmpty() || key.isEmpty()) return emptyList()

        cache.get(id, CACHE_MS)?.let { return it }

        return try {
            val root = NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "https://statpal.io/api/v2/soccer/leagues/$id/matches",
                accessKey = key
            )
            val fixtures = parse(root)
            if (fixtures.isNotEmpty()) cache.put(id, fixtures)
            fixtures
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    private fun parse(root: JsonObject): List<RemainingFixture> {
        val seen = HashSet<String>()
        val out = mutableListOf<RemainingFixture>()

        JsonX.walkObjects(root) { o ->
            val home = JsonX.obj(o.get("home")) ?: return@walkObjects
            val away = JsonX.obj(o.get("away")) ?: return@walkObjects

            val homeName = JsonX.text(home, "name") ?: return@walkObjects
            val awayName = JsonX.text(away, "name") ?: return@walkObjects

            val status = JsonX.text(o, "status").orEmpty().trim().uppercase()
            if (isClosed(status)) return@walkObjects

            // Van végeredmény: a meccs már lejátszódott
            val homeScore = JsonX.toInt(JsonX.text(home, "score"))
            val awayScore = JsonX.toInt(JsonX.text(away, "score"))
            if (homeScore != null && awayScore != null && status != "NS" && status != "HT" &&
                status.isNotEmpty() &&
                !status.contains("'") && status.firstOrNull()?.isDigit() != true
            ) {
                return@walkObjects
            }

            val matchId = JsonX.text(o, "main_id") ?: "$homeName-$awayName-${JsonX.text(o, "date")}"
            if (!seen.add(matchId)) return@walkObjects

            out += RemainingFixture(homeName, awayName)
        }

        return out
    }

    private fun isClosed(status: String): Boolean {
        if (status.isEmpty()) return false
        val finished = listOf("FT", "AET", "PEN", "AP", "FINISHED", "AFTER")
        val dead = listOf("CANC", "POST", "ABAN", "AWD", "WO", "SUSP", "INT")
        return finished.any { status == it || status.startsWith("$it ") } ||
            dead.any { status.startsWith(it) }
    }

    private companion object {
        const val CACHE_MS = 30 * 60 * 1000L
    }
}
