package com.example.tippscores.data.repository

import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.util.JsonX
import kotlinx.coroutines.CancellationException

/** Egy hiányzó (sérült / eltiltott) játékos. A "questionable" = bizonytalan, hogy játszik-e. */
data class SidelinedPlayer(
    val name: String,
    val status: String,
    val questionable: Boolean
) {
    /**
     * Mennyire számít a hiány: a sérülés és az eltiltás 1,0, az "inaktív" (gyakran csak nincs a
     * keretben) 0,3; a bizonytalan játékos a súly 35%-a.
     */
    val weight: Double
        get() {
            val base = if (status.lowercase().contains("inactive")) 0.3 else 1.0
            return if (questionable) base * 0.35 else base
        }
}

data class TeamSidelined(val players: List<SidelinedPlayer>) {
    /** A hiányzók összesített terhelése (súlyozott darabszám). */
    val load: Double get() = players.sumOf { it.weight }

    /** Biztosan hiányzók száma. */
    val confirmed: Int get() = players.count { !it.questionable }

    /** Rövid felsorolás a felületre: a biztos hiányzók nevei. */
    fun describe(max: Int = 4): String {
        val sure = players.filter { !it.questionable }
        if (sure.isEmpty()) return ""
        val names = sure.take(max).joinToString(", ") { it.name }
        return if (sure.size > max) "$names +${sure.size - max}" else names
    }
}

data class MatchSidelined(val home: TeamSidelined, val away: TeamSidelined)

/**
 * A StatPal sérülés- és eltiltás-listája (injuries-suspensions): egyetlen kérés adja az összes
 * közelgő meccs hiányzóit, óránként frissül, ezért a választ fél óráig memóriában tartjuk.
 */
class SidelinedRepository(
    private val statpalKeyProvider: () -> String
) {

    private class Entry(
        val ids: Set<String>,
        val homeNorm: String,
        val awayNorm: String,
        val sidelined: MatchSidelined
    )

    // A gyorsítótár az egész appban közös (a companion-ben), így a Tippajánló, a szelvény-figyelő és a
    // részletek-ablak együtt is csak fél óránként kérik le a hiányzó-listát.

    suspend fun lookup(match: Match): MatchSidelined? {
        ensureLoaded()
        val list = entries
        if (list.isEmpty()) return null

        list.firstOrNull { match.id in it.ids }?.let { return it.sidelined }

        val h = JsonX.norm(match.homeTeam)
        val a = JsonX.norm(match.awayTeam)
        if (h.length < 3 || a.length < 3) return null

        fun same(x: String, y: String): Boolean =
            x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))

        return list.firstOrNull { same(h, it.homeNorm) && same(a, it.awayNorm) }?.sidelined
    }

    private suspend fun ensureLoaded() {
        val now = System.currentTimeMillis()
        if (entries.isNotEmpty() && now - loadedAt < TTL_MS) return
        if (now - failedAt < FAIL_BLOCK_MS) return

        val key = statpalKeyProvider().trim()
        if (key.isEmpty()) return

        try {
            val json = NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "$BASE/injuries-suspensions",
                accessKey = key
            )
            entries = parse(json)
            loadedAt = now
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("SidelinedRepository", e)
            failedAt = now
        }
    }

    private fun parse(root: com.google.gson.JsonObject): List<Entry> {
        val data = JsonX.obj(root.get("injuries_suspensions")) ?: return emptyList()
        val out = ArrayList<Entry>()

        for (league in JsonX.objects(data.get("league"))) {
            for (m in JsonX.objects(league.get("match"))) {
                val ids = listOf("main_id", "fallback_id_1", "fallback_id_2", "fallback_id_3")
                    .mapNotNull { JsonX.text(m, it) }
                    .toSet()
                val home = JsonX.obj(m.get("home"))
                val away = JsonX.obj(m.get("away"))
                if (home == null || away == null) continue

                out += Entry(
                    ids = ids,
                    homeNorm = JsonX.norm(JsonX.text(home, "name").orEmpty()),
                    awayNorm = JsonX.norm(JsonX.text(away, "name").orEmpty()),
                    sidelined = MatchSidelined(parseTeam(home), parseTeam(away))
                )
            }
        }
        return out
    }

    private fun parseTeam(team: com.google.gson.JsonObject): TeamSidelined {
        val sidelined = JsonX.obj(team.get("sidelined"))
        val players = ArrayList<SidelinedPlayer>()

        fun read(block: String, questionable: Boolean) {
            val node = JsonX.obj(sidelined?.get(block)) ?: return
            for (p in JsonX.objects(node.get("player"))) {
                val name = JsonX.text(p, "name") ?: continue
                players += SidelinedPlayer(name, JsonX.text(p, "status").orEmpty(), questionable)
            }
        }
        read("to_miss", false)
        read("questionable", true)
        return TeamSidelined(players)
    }

    private companion object {
        @Volatile
        var entries: List<Entry> = emptyList()

        @Volatile
        var loadedAt = 0L

        @Volatile
        var failedAt = 0L

        const val BASE = "https://statpal.io/api/v2/soccer"
        const val TTL_MS = 30 * 60 * 1000L
        const val FAIL_BLOCK_MS = 5 * 60 * 1000L
    }
}
