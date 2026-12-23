package com.example.tippscores.data.repository

import com.example.tippscores.data.local.AppLog
import android.util.Log
import com.example.tippscores.data.model.FormMatch
import com.example.tippscores.data.model.HeadToHeadMatch
import com.example.tippscores.data.model.MatchForm
import com.example.tippscores.data.model.TeamForm
import com.example.tippscores.data.model.LineupPlayer
import com.example.tippscores.data.model.MatchDetails
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.MatchLineup
import com.example.tippscores.data.model.MatchHighlight
import com.example.tippscores.data.model.MatchStatistic
import com.example.tippscores.data.model.PlayerProfile
import com.example.tippscores.data.model.PlayerTransfer
import com.example.tippscores.data.model.TeamTrophy
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.util.JsonX
import com.example.tippscores.data.util.TtlCache
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import retrofit2.HttpException

private const val LINEUP_TTL_MS = 2 * 60 * 1000L
/**
 * Egyszerű diagnosztika: az utolsó statisztika/esemény lekérések eredménye
 * (melyik StatPal cím mit válaszolt). Az üres kártyákon jelenik meg.
 */
object DetailsDiagnostics {
    private val lines = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun set(kind: String, text: String) {
        lines[kind] = text
    }

    fun clear(kind: String) {
        lines.remove(kind)
    }

    fun text(): String =
        lines.entries.sortedBy { it.key }.joinToString("\n\n") { it.value }
}

private const val SLOW_TTL_MS = 30 * 60 * 1000L
private const val PROBE_INTERVAL_MS = 60 * 1000L
private const val LOG_TAG = "TippDetails"

/**
 * Mérkőzés részletek – csak StatPal.
 */
class MatchDetailsRepository(
    private val statpalKeyProvider: () -> String
) {

    suspend fun fetch(
        matchId: String,
        homeTeam: String,
        awayTeam: String,
        homeTeamId: String? = null,
        awayTeamId: String? = null,
        leagueId: String? = null
    ): MatchDetails = coroutineScope {
        // Statisztika: leagues/{liga-id}/matches/stats (a liga összes meccse, ebből
        // választjuk ki a mienket). Események: ugyanebből (event_summary), tartalékként
        // az élő feed (matches/live) meccsén belüli "events".
        val statpalStats = async { fetchLeagueMatchStats(leagueId, matchId) }
        val statpalEvents = async {
            val fromStats = statpalStats.await()
            if (fromStats != null &&
                MatchDetailsParser.parseEvents(fromStats, homeTeam, awayTeam, homeTeamId, awayTeamId).isNotEmpty()
            ) {
                DetailsDiagnostics.clear("events")
                fromStats
            } else {
                fetchLiveFeedMatch(matchId, homeTeam, awayTeam, homeTeamId, awayTeamId)
            }
        }
        val statpalLineups = async {
            // A megerősített összeállítás ritkán változik: 2 percig gyorsítótárazzuk.
            cached("lineups:$matchId", LINEUP_TTL_MS) { fetchLineups(matchId) }
        }

        val parsed = MatchDetailsParser.parse(
            statisticsJson = statpalStats.await(),
            eventsJson = statpalEvents.await(),
            rostersJson = statpalLineups.await(),
            homeTeam = homeTeam,
            awayTeam = awayTeam,
            homeTeamId = homeTeamId,
            awayTeamId = awayTeamId
        )

        com.example.tippscores.domain.RefereeCache.put(matchId, parsed.referee)

        // Egymás elleni + forma: ugyanaz a StatPal head-to-head hívás adja (egyszer kérjük le).
        val h2h = async {
            cached("h2hbundle:$homeTeamId:$awayTeamId", SLOW_TTL_MS) {
                fetchH2HBundle(homeTeamId, awayTeamId, homeTeam, awayTeam)
                    .takeIf { it.matches.isNotEmpty() || it.form != null }
            }
        }
        val prediction = async {
            cached("prediction:$matchId", SLOW_TTL_MS) { fetchPrediction(matchId) }
        }
        val weather = async {
            cached("weather:$matchId", SLOW_TTL_MS) { fetchWeather(matchId) }
        }

        MatchDetails(
            statistics = parsed.statistics,
            events = parsed.events,
            homeLineup = parsed.homeLineup,
            awayLineup = parsed.awayLineup,
            headToHead = h2h.await()?.matches.orEmpty(),
            form = h2h.await()?.form,
            highlight = null,
            prediction = prediction.await(),
            weather = weather.await(),
            injuries = parsed.injuries,
            referee = parsed.referee
        )
    }

    /**
     * Csak a forma és az egymás elleni meccsek (az előrejelzéshez), a teljes részletek
     * lekérése nélkül. Ugyanazt a gyorsítótárat használja, mint a fetch().
     */
    suspend fun fetchFormAndH2H(
        homeTeamId: String?,
        awayTeamId: String?,
        homeTeam: String,
        awayTeam: String
    ): Pair<MatchForm?, List<HeadToHeadMatch>> {
        val bundle = cached("h2hbundle:$homeTeamId:$awayTeamId", SLOW_TTL_MS) {
            fetchH2HBundle(homeTeamId, awayTeamId, homeTeam, awayTeam)
                .takeIf { it.matches.isNotEmpty() || it.form != null }
        }
        return bundle?.form to bundle?.matches.orEmpty()
    }

    /**
     * A StatPal "Get Player" végpontja (v2/soccer/players/{player_id}).
     *
     * A szezon-statisztika a "club_league_statistics" listából jön (a
     * játékos jelenlegi klubjának sora), a pályafutás-összesítés az
     * "overall_club_statistics" blokkból. A kettőt nem keverjük.
     */
    suspend fun fetchPlayerProfile(playerId: String): PlayerProfile? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || playerId.isBlank()) return null

        return cached("player:$playerId", SLOW_TTL_MS) { loadPlayerProfile(playerId, key) }
    }

    private suspend fun loadPlayerProfile(playerId: String, key: String): PlayerProfile? {

        return try {
            val root = NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "https://statpal.io/api/v2/soccer/players/$playerId",
                accessKey = key
            )

            val playerObj = objOrNull(root, "player") ?: return null

            val playerTeamId = firstString(playerObj, "team_id")
            val clubs = objectList(objOrNull(playerObj, "club_league_statistics")?.get("club"))
            val season = clubs.firstOrNull { firstString(it, "team_id") == playerTeamId }
                ?: clubs.firstOrNull()
            val overall = objOrNull(playerObj, "overall_club_statistics")

            fun s(vararg keys: String): String? = season?.let { firstString(it, *keys) }
            fun c(vararg keys: String): String? = overall?.let { firstString(it, *keys) }

            val trophies = objectList(objOrNull(playerObj, "trophies")?.get("trophy"))
                .mapNotNull { t ->
                    val league = firstString(t, "league") ?: return@mapNotNull null
                    TeamTrophy(
                        league = league,
                        country = firstString(t, "country"),
                        status = firstString(t, "status"),
                        count = firstString(t, "count"),
                        seasons = firstString(t, "seasons")?.trim()?.trimEnd(',')?.trim()
                    )
                }

            val transfers = mutableListOf<PlayerTransfer>()
            collectTransfers(playerObj.get("transfers"), transfers)

            val seasonLabel = listOfNotNull(
                s("league"),
                s("season")
            ).joinToString(" ").takeIf { it.isNotBlank() }

            PlayerProfile(
                id = firstString(playerObj, "id") ?: playerId,
                name = firstString(playerObj, "name") ?: "Ismeretlen játékos",
                age = firstString(playerObj, "age"),
                nationality = firstString(playerObj, "nationality"),
                position = firstString(playerObj, "position"),
                height = firstString(playerObj, "height"),
                weight = firstString(playerObj, "weight"),
                preferredFoot = firstString(playerObj, "preferred_foot"),
                team = firstString(playerObj, "team"),
                marketValueEur = firstString(playerObj, "market_value_eur"),
                appearances = s("appearances", "appearences"),
                goals = s("goals"),
                assists = s("assists"),
                minutesPlayed = s("minutes_played"),
                rating = s("rating"),
                yellowCards = s("yellowcards"),
                redCards = s("redcards"),
                birthdate = firstString(playerObj, "birthdate"),
                birthplace = listOfNotNull(
                    firstString(playerObj, "birthplace"),
                    firstString(playerObj, "birthcountry")
                ).distinct().joinToString(", ").takeIf { it.isNotBlank() },
                seasonLabel = seasonLabel,
                startingLineups = s("starting_lineups", "lineups"),
                shotsTotal = s("shots_total"),
                shotsOnTarget = s("shots_on_target", "shots_on"),
                keyPasses = s("key_passes"),
                dribbleAttempts = s("dribble_attempts"),
                dribbleSuccess = s("dribble_success"),
                duelsTotal = s("duels_total"),
                duelsWon = s("duels_won"),
                tackles = s("tackles"),
                interceptions = s("interceptions"),
                foulsCommitted = s("fouls_committed"),
                foulsDrawn = s("fouls_drawn"),
                penScored = s("pen_scored", "penalties_scored"),
                penMissed = s("pen_missed", "penalties_missed"),
                saves = s("saves"),
                goalsConceded = s("goals_conceded"),
                careerAppearances = c("appearances", "appearences"),
                careerMinutes = c("minutes_played"),
                careerAssists = c("assists"),
                careerShotsTotal = c("shots_total"),
                careerShotsOnTarget = c("shots_on_target", "shots_on"),
                careerPenScored = c("pen_scored", "penalties_scored"),
                careerRating = c("rating"),
                trophies = trophies,
                transfers = transfers
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun objOrNull(obj: JsonObject?, name: String): JsonObject? =
        obj?.get(name)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun objectList(element: JsonElement?): List<JsonObject> {
        if (element == null || element.isJsonNull) return emptyList()
        return when {
            element.isJsonArray ->
                element.asJsonArray.filter { it.isJsonObject }.map { it.asJsonObject }
            element.isJsonObject -> listOf(element.asJsonObject)
            else -> emptyList()
        }
    }

    /**
     * A játékos átigazolásainak pontos szerkezetét a StatPal mintában még
     * nem láttuk (üres volt), ezért rugalmasan keressük: minden olyan
     * objektum átigazolás, ahol van dátum és honnan / hova csapat.
     */
    private fun collectTransfers(element: JsonElement?, out: MutableList<PlayerTransfer>) {
        if (element == null || element.isJsonNull) return
        when {
            element.isJsonArray -> element.asJsonArray.forEach { collectTransfers(it, out) }
            element.isJsonObject -> {
                val obj = element.asJsonObject
                val from = firstString(obj, "from", "from_team", "team_from", "from_team_name")
                val to = firstString(obj, "to", "to_team", "team_to", "to_team_name")
                val date = firstString(obj, "date", "transfer_date")
                if (date != null && (from != null || to != null)) {
                    out += PlayerTransfer(
                        date = date,
                        from = from,
                        to = to,
                        type = firstString(obj, "type"),
                        price = firstString(obj, "price", "fee")
                    )
                } else {
                    obj.entrySet().forEach { collectTransfers(it.value, out) }
                }
            }
        }
    }

    /**
     * Kezdőcsapat / cserepad. A StatPal "Team Lineups" végpontja (a
     * /team-lineups, ugyanúgy match_id paraméterrel, mint a predictions és
     * weather-forecast) előzetes ("projected") és megerősített ("confirmed")
     * összeállítást is ad. A korábbi rosters / lineups útvonalak tartalékok.
     * Csak olyan választ fogadunk el, amiben tényleg van játékoslista.
     */
    private suspend fun fetchLineups(matchId: String): JsonObject? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || matchId.isBlank()) return null

        val urls = listOf(
            "https://statpal.io/api/v2/soccer/team-lineups?match_id=$matchId",
            "https://statpal.io/api/v2/soccer/matches/$matchId/team-lineups",
            "https://statpal.io/api/v2/soccer/matches/$matchId/rosters"
        )

        for (url in urls) {
            try {
                val json = NetworkModule.statpalMatchDetailsApi.getDetails(
                    url = url,
                    accessKey = key
                )
                if (hasLineupData(json)) return json
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("MatchDetailsRepository", e)
            }
        }
        return null
    }

    /** A kezdőcsapat-figyelőnek: a két csapat összeállítása egyetlen lekéréssel (gyorsítótár nélkül); null, ha nincs adat. */
    suspend fun fetchLineupPair(matchId: String, homeTeam: String, awayTeam: String): Pair<MatchLineup, MatchLineup>? {
        val json = fetchLineups(matchId) ?: return null
        com.example.tippscores.domain.RefereeCache.put(matchId, RefereeName.find(json))
        return MatchDetailsParser.parseLineup(json, homeTeam, true) to MatchDetailsParser.parseLineup(json, awayTeam, false)
    }

    private fun hasLineupData(json: JsonObject): Boolean {
        val text = json.toString().lowercase()
        return text.contains("starting_xi") ||
            text.contains("startxi") ||
            text.contains("\"starters\"") ||
            text.contains("\"bench\"") ||
            text.contains("\"substitutes\"")
    }

    // ------------------------------------------------------------
    // Statisztika / események: több lehetséges StatPal útvonal. Az első
    // ténylegesen használható (feldolgozható adatot adó) útvonalat
    // megjegyezzük, így a 15 mp-es frissítés már csak azt hívja.
    // ------------------------------------------------------------

    private val workingUrls = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val lastProbeAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun statsUrls(id: String) = listOf(
        "https://statpal.io/api/v2/soccer/match-stats?match_id=$id",
        "https://statpal.io/api/v2/soccer/matches/$id/match-stats",
        "https://statpal.io/api/v2/soccer/matches/live/$id",
        "https://statpal.io/api/v2/soccer/matches/live/$id/stats",
        "https://statpal.io/api/v2/soccer/matches/live/stats?match_id=$id",
        "https://statpal.io/api/v2/soccer/matches/$id/stats",
        "https://statpal.io/api/v2/soccer/matches/$id/live-match-stats",
        "https://statpal.io/api/v2/soccer/live-match-stats?match_id=$id",
        "https://statpal.io/api/v2/soccer/live-stats?match_id=$id",
        "https://statpal.io/api/v2/soccer/matches/$id/live-stats",
        "https://statpal.io/api/v2/soccer/live-detailed-stats?match_id=$id",
        "https://statpal.io/api/v2/soccer/matches/$id",
        "https://statpal.io/api/v2/soccer/match?match_id=$id"
    )

    private fun eventUrls(id: String) = listOf(
        "https://statpal.io/api/v2/soccer/matches/live/$id/plays",
        "https://statpal.io/api/v2/soccer/matches/$id/live-plays",
        "https://statpal.io/api/v2/soccer/live-plays?match_id=$id",
        "https://statpal.io/api/v2/soccer/matches/$id/plays",
        "https://statpal.io/api/v2/soccer/plays?match_id=$id",
        "https://statpal.io/api/v2/soccer/matches/$id/events",
        "https://statpal.io/api/v2/soccer/events?match_id=$id",
        "https://statpal.io/api/v2/soccer/matches/$id/live-events"
    )

    private suspend fun fetchFirstUsable(
        kind: String,
        matchId: String,
        urls: List<String>,
        isUsable: (JsonObject) -> Boolean
    ): JsonObject? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || matchId.isBlank()) return null

        val cacheKey = "$kind:$matchId"
        val trace = mutableListOf<String>()

        fun short(url: String) = url.removePrefix("https://statpal.io/api/v2/soccer/")

        suspend fun attempt(url: String): JsonObject? =
            try {
                val json = NetworkModule.statpalMatchDetailsApi.getDetails(
                    url = url,
                    accessKey = key
                )
                if (isUsable(json)) {
                    json
                } else {
                    val keys = json.keySet().joinToString(",").take(60)
                    trace += "${short(url)} → 200, de nincs értelmezhető adat [$keys] ${json.toString().take(90)}"
                    Log.w(LOG_TAG, "$kind: nincs feldolgozható adat: $url :: ${json.toString().take(300)}")
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                trace += "${short(url)} → HTTP ${e.code()}"
                Log.w(LOG_TAG, "$kind: HTTP ${e.code()} :: $url")
                null
            } catch (e: Exception) {
                trace += "${short(url)} → ${e.javaClass.simpleName}: ${e.message?.take(60)}"
                Log.w(LOG_TAG, "$kind: hiba :: $url :: ${e.message}")
                null
            }

        val known = workingUrls[cacheKey]
        if (known != null) {
            attempt(known)?.let {
                DetailsDiagnostics.clear(kind)
                return it
            }
        }

        // Ha egyik útvonal sem adott adatot, legfeljebb percenként próbáljuk újra az összeset.
        val now = System.currentTimeMillis()
        val last = lastProbeAt[cacheKey] ?: 0L
        if (now - last < PROBE_INTERVAL_MS) return null
        lastProbeAt[cacheKey] = now

        for (url in urls) {
            if (url == known) continue
            attempt(url)?.let {
                workingUrls[cacheKey] = url
                DetailsDiagnostics.clear(kind)
                return it
            }
        }

        DetailsDiagnostics.set(kind, "[$kind] id=$matchId\n" + trace.joinToString("\n"))
        return null
    }

    // ------------------------------------------------------------
    // StatPal v2: statisztika / események
    // ------------------------------------------------------------

    private fun idsOf(o: JsonObject): List<String> =
        listOf("main_id", "fallback_id_1", "fallback_id_2", "fallback_id_3", "id")
            .mapNotNull { k ->
                val v = o.get(k)
                if (v != null && v.isJsonPrimitive) v.asString.trim().takeIf { it.isNotEmpty() } else null
            }

    private fun findMatchObject(el: JsonElement?, matchId: String): JsonObject? {
        if (el == null || el.isJsonNull) return null
        if (el.isJsonArray) {
            for (child in el.asJsonArray) findMatchObject(child, matchId)?.let { return it }
            return null
        }
        if (!el.isJsonObject) return null
        val o = el.asJsonObject
        // Csak azt tekintjük meccsnek, ahol van main_id (így a csapat "id" nem téveszt meg).
        if (o.has("main_id") && idsOf(o).contains(matchId)) return o
        for ((_, v) in o.entrySet()) findMatchObject(v, matchId)?.let { return it }
        return null
    }

    private fun countMatches(el: JsonElement?): Int {
        if (el == null || el.isJsonNull) return 0
        if (el.isJsonArray) return el.asJsonArray.sumOf { countMatches(it) }
        if (!el.isJsonObject) return 0
        val o = el.asJsonObject
        if (o.has("main_id")) return 1
        return o.entrySet().sumOf { countMatches(it.value) }
    }

    /** "dd.MM.yyyy" → "yyyyMMdd"; a dátum nélküli (mai) lekérésnél a mai nap. */
    private fun dayKey(date: String?): String {
        val m = Regex("(\\d{2})\\.(\\d{2})\\.(\\d{4})").matchEntire(date.orEmpty().trim())
        return if (m != null) m.groupValues[3] + m.groupValues[2] + m.groupValues[1]
        else java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
    }

    /** Egy élő meccs eddigi szöglet- és lapszáma egyetlen hívásból (a liga statisztikájából); null, ha nincs adat. */
    suspend fun fetchLiveStatRecord(leagueId: String?, matchId: String): com.example.tippscores.domain.MatchStatRecord? {
        val wrapped = fetchLeagueMatchStats(leagueId, matchId) ?: return null
        // Ugyanabból a válaszból a szabálytalanság, a les, a gólok és a lapok sorrendje is
        val stats = MatchDetailsParser.parseStatistics(wrapped)
        val facts = com.example.tippscores.domain.LiveCounts.withCounts(childObject(wrapped, "match")?.let { com.example.tippscores.domain.FactsParser.parse(it) }, stats)
        val rec = com.example.tippscores.domain.LiveCounts.fromStatistics(stats, matchId)
            ?: com.example.tippscores.domain.MatchStatRecord(matchId = matchId, homeId = "", homeName = "", awayId = "", awayName = "").takeIf { facts != null }
        return rec?.copy(facts = facts)
    }

    private suspend fun fetchLeagueMatchStats(leagueId: String?, matchId: String): JsonObject? {
        val key = statpalKeyProvider().trim()
        val league = leagueId?.trim().orEmpty()
        if (key.isEmpty() || matchId.isBlank()) return null
        if (league.isEmpty()) {
            DetailsDiagnostics.set("stats", "[stats] nincs liga-azonosító a meccshez")
            return null
        }
        val url = "https://statpal.io/api/v2/soccer/leagues/$league/matches/stats"
        return try {
            val root = NetworkModule.statpalMatchDetailsApi.getDetails(url = url, accessKey = key)
            val match = findMatchObject(root, matchId)
            if (match == null) {
                DetailsDiagnostics.set(
                    "stats",
                    "[stats] liga=$league: ${countMatches(root)} meccs a válaszban, de a $matchId nincs köztük"
                )
                null
            } else {
                val wrapped = JsonObject()
                wrapped.add("match", match)
                if (MatchDetailsParser.parseStatistics(wrapped).isEmpty()) {
                    DetailsDiagnostics.set(
                        "stats",
                        "[stats] liga=$league: a meccs megvan, de nincs statisztika benne. Kulcsok: " +
                            match.keySet().joinToString(",").take(160)
                    )
                } else {
                    DetailsDiagnostics.clear("stats")
                }
                wrapped
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            DetailsDiagnostics.set("stats", "[stats] liga=$league: HTTP ${e.code()}")
            null
        } catch (e: Exception) {
            DetailsDiagnostics.set("stats", "[stats] liga=$league: ${e.javaClass.simpleName} ${e.message?.take(80)}")
            null
        }
    }

    // ------------------------------------------------------------
    // SZÖGLET- ÉS LAPADATOK: a bajnok összes lejátszott meccse egy hívásból (leagues/{id}/matches/stats)
    // ------------------------------------------------------------

    /** Az utolsó letöltés összegzése a diagnosztikához: meccs a válaszban / névvel azonosított / statisztikával. */
    @Volatile var lastStatRecordInfo: String = ""

    /** Az utolsó letöltés HTTP-hibakódja (0: nem HTTP-hiba volt, vagy sikerült). */
    @Volatile var lastStatRecordHttp: Int = 0

    private fun isPlainName(s: String?): Boolean =
        !s.isNullOrBlank() && s.trim().toDoubleOrNull() == null

    private fun statTeam(o: JsonObject, vararg keys: String): Pair<String, String>? {
        for (k in keys) {
            val child = o.entrySet().firstOrNull { normalize(it.key) == normalize(k) }?.value ?: continue
            if (child.isJsonObject) {
                val co = child.asJsonObject
                val name = firstString(co, "name", "team_name", "teamName", "title", "short_name")
                if (isPlainName(name)) return (firstString(co, "id", "team_id", "teamId") ?: "") to name!!.trim()
            } else if (child.isJsonPrimitive) {
                val name = child.asString
                if (isPlainName(name)) return "" to name.trim()
            }
        }
        return null
    }

    /** A meccs két csapata: közvetlenül, vagy egy szinttel lejjebb (team_info, teams…), név- vagy objektum-alakban. */
    private fun statTeams(o: JsonObject): Pair<Pair<String, String>, Pair<String, String>>? {
        fun fromContainer(c: JsonObject): Pair<Pair<String, String>, Pair<String, String>>? {
            val h = statTeam(c, "home", "localteam", "hometeam", "home_team", "team_home", "team1", "hostteam")
            val a = statTeam(c, "away", "visitorteam", "awayteam", "away_team", "team_away", "team2", "guestteam")
            if (h != null && a != null) return h to a
            val hn = firstString(c, "home_name", "hometeam_name", "localteam_name", "team1_name", "home_team_name", "host_name")
            val an = firstString(c, "away_name", "awayteam_name", "visitorteam_name", "team2_name", "away_team_name", "guest_name")
            if (isPlainName(hn) && isPlainName(an)) {
                val hi = firstString(c, "home_id", "hometeam_id", "localteam_id", "team1_id", "home_team_id") ?: ""
                val ai = firstString(c, "away_id", "awayteam_id", "visitorteam_id", "team2_id", "away_team_id") ?: ""
                return (hi to hn!!.trim()) to (ai to an!!.trim())
            }
            return null
        }
        fromContainer(o)?.let { return it }
        for ((k, v) in o.entrySet()) {
            if (!v.isJsonObject) continue
            val n = normalize(k)
            if (n.contains("stat")) continue
            if (n.contains("team") || n.contains("info") || n == "match" || n == "teams") {
                fromContainer(v.asJsonObject)?.let { return it }
            }
        }
        return null
    }

    /** Rövid leírás egy meccs-objektum szerkezetéről (kulcsok és egy szint), a diagnosztikához. */
    private fun shapeOf(o: JsonObject): String {
        val parts = o.entrySet().take(14).map { (k, v) ->
            if (v.isJsonObject) k + v.asJsonObject.keySet().take(5).joinToString(",", "{", "}") else k
        }
        return parts.joinToString(" ").take(260)
    }

    /** Befejezettnek számít-e a meccs (az élő vagy el nem kezdett meccs részadatai nem kellenek). */
    private fun isFinishedStatus(status: String?): Boolean {
        val s = status?.trim()?.uppercase().orEmpty()
        if (s.isEmpty()) return true
        if (s.first().isDigit()) return false
        return s !in setOf(
            "NS", "NOT STARTED", "SCHEDULED", "LIVE", "HT", "1H", "2H", "ET", "BT", "P",
            "POSTPONED", "CANCELLED", "CANCELED", "ABANDONED", "SUSPENDED", "INT", "PST"
        )
    }

    private fun childObject(o: JsonObject?, key: String): JsonObject? {
        val v = o?.entrySet()?.firstOrNull { normalize(it.key) == normalize(key) }?.value
        return if (v != null && v.isJsonObject) v.asJsonObject else null
    }

    /** team_stats.{side}.{stat}.total egész számként. */
    private fun teamStatTotal(o: JsonObject, side: String, stat: String): Int? {
        val node = childObject(childObject(childObject(o, "team_stats"), side), stat) ?: return null
        return firstString(node, "total")?.trim()?.toDoubleOrNull()?.toInt()
    }

    /** event_summary.{side}.{kind}.event: az események száma (tömb vagy egyetlen objektum; üres szöveg: nincs). */
    private fun cardEventCount(o: JsonObject, side: String, kind: String): Int? {
        val sideObj = childObject(childObject(o, "event_summary"), side) ?: return null
        val el = sideObj.entrySet().firstOrNull { normalize(it.key) == normalize(kind) }?.value ?: return 0
        return when {
            el.isJsonArray -> el.asJsonArray.size()
            el.isJsonObject -> {
                val ev = el.asJsonObject.get("event")
                when {
                    ev == null || ev.isJsonNull -> 0
                    ev.isJsonArray -> ev.asJsonArray.size()
                    ev.isJsonObject -> 1
                    else -> 0
                }
            }
            else -> 0
        }
    }

    /**
     * A félidő végéig (45. perc, ráadással) esett gólok száma a csapat event_summary.{side}.goals eseményeiből;
     * null, ha az események nem olvashatók (ilyenkor a félidei állás nem ismert, és a félidős piac nem zárul le magától).
     */
    private fun firstHalfGoals(o: JsonObject, side: String): Int? {
        val sideObj = childObject(childObject(o, "event_summary"), side) ?: return null
        val el = sideObj.entrySet().firstOrNull { normalize(it.key) == "goals" }?.value ?: return 0
        val raw: JsonElement? = if (el.isJsonObject) el.asJsonObject.get("event") else el
        val events = ArrayList<JsonObject>()
        when {
            raw == null || raw.isJsonNull -> {}
            raw.isJsonArray -> raw.asJsonArray.forEach { if (it.isJsonObject) events += it.asJsonObject }
            raw.isJsonObject -> events += raw.asJsonObject
            else -> {}
        }
        var n = 0
        for (e in events) {
            // A kihagyott büntető és a visszavont gól is az események közt áll
            if (firstString(e, "penalty_missed").equals("true", true) || firstString(e, "var_cancelled").equals("true", true)) continue
            val minute = firstString(e, "minute", "min", "time") ?: return null
            val m = Regex("^\\s*(\\d{1,3})").find(minute)?.groupValues?.get(1)?.toIntOrNull() ?: return null
            if (m <= 45) n++
        }
        return n
    }

    private fun collectMatchObjects(el: JsonElement?, out: MutableList<JsonObject>) {
        if (el == null || el.isJsonNull) return
        if (el.isJsonArray) {
            el.asJsonArray.forEach { collectMatchObjects(it, out) }
            return
        }
        if (!el.isJsonObject) return
        val o = el.asJsonObject
        if (o.has("main_id")) {
            out += o
            return
        }
        o.entrySet().forEach { collectMatchObjects(it.value, out) }
    }

    /**
     * A bajnokság lejátszott meccseinek szöglet- és lapadata. null: a hívás nem sikerült;
     * üres lista: a válaszban nem volt feldolgozható statisztika.
     */
    suspend fun fetchLeagueStatRecords(leagueId: String, date: String? = null): List<com.example.tippscores.domain.MatchStatRecord>? {
        val key = statpalKeyProvider().trim()
        val league = leagueId.trim()
        lastStatRecordHttp = 0
        if (key.isEmpty() || league.isEmpty()) return null
        return try {
            val root = NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "https://statpal.io/api/v2/soccer/leagues/$league/matches/stats" +
                    (if (date.isNullOrBlank()) "" else "?date=$date"),
                accessKey = key
            )
            val objects = ArrayList<JsonObject>()
            collectMatchObjects(root, objects)

            var named = 0
            var firstUnnamed: JsonObject? = null
            val records = ArrayList<com.example.tippscores.domain.MatchStatRecord>()
            fun num(v: String?): Int? = v?.trim()?.toDoubleOrNull()?.toInt()
            for (o in objects) {
                if (!isFinishedStatus(firstString(o, "status"))) continue

                val teams = statTeams(o)
                if (teams == null) {
                    if (firstUnnamed == null) firstUnnamed = o
                    continue
                }
                val (home, away) = teams
                named++

                // Szögletek: team_stats.{home|away}.corners.total
                var hc = teamStatTotal(o, "home", "corners")
                var ac = teamStatTotal(o, "away", "corners")
                if (hc == null || ac == null) {
                    val wrapped = JsonObject()
                    wrapped.add("match", o)
                    val corners = MatchDetailsParser.parseStatistics(wrapped).firstOrNull { it.label == "Szögletek" }
                    hc = num(corners?.home); ac = num(corners?.away)
                }
                // Lapok: az event_summary eseményeinek száma csapatonként (a team_stats nem tartalmazza)
                val hy = cardEventCount(o, "home", "yellowcards")
                val ay = cardEventCount(o, "away", "yellowcards")
                val hr = cardEventCount(o, "home", "redcards")
                val ar = cardEventCount(o, "away", "redcards")
                // A meccs statisztika lapjának soraiból is (les, szabálytalanság), ha a nyers számok közül hiányoznak
                val facts = com.example.tippscores.domain.LiveCounts.withCounts(
                    com.example.tippscores.domain.FactsParser.parse(o),
                    MatchDetailsParser.parseStatistics(JsonObject().apply { add("match", o) })
                )
                if ((hc == null || ac == null) && (hy == null || ay == null) && facts?.counts == null) continue

                records += com.example.tippscores.domain.MatchStatRecord(
                    matchId = firstString(o, "main_id") ?: continue,
                    homeId = home.first, homeName = home.second,
                    awayId = away.first, awayName = away.second,
                    homeCorners = if (hc != null && ac != null) hc else null,
                    awayCorners = if (hc != null && ac != null) ac else null,
                    homeYellow = if (hy != null && ay != null) hy else null,
                    awayYellow = if (hy != null && ay != null) ay else null,
                    homeRed = if (hy != null && ay != null) (hr ?: 0) else null,
                    awayRed = if (hy != null && ay != null) (ar ?: 0) else null,
                    playedOn = dayKey(date),
                    htHome = firstHalfGoals(o, "home"),
                    htAway = firstHalfGoals(o, "away"),
                    facts = facts,
                    referee = RefereeName.find(o)
                )
            }
            val sample = when {
                records.isNotEmpty() -> ""
                firstUnnamed != null -> " • csapatnév nem található: " + shapeOf(firstUnnamed)
                objects.isNotEmpty() -> " • nincs szöglet/lap az adatban: " + shapeOf(objects.first())
                else -> ""
            }
            lastStatRecordInfo =
                "liga=$league: ${objects.size} meccs, $named csapatnévvel, ${records.size} használható$sample"
            records
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            lastStatRecordHttp = e.code()
            val body = try {
                e.response()?.errorBody()?.string()?.replace(Regex("\\s+"), " ")?.take(110).orEmpty()
            } catch (e: Exception) {
                AppLog.warn("MatchDetailsRepository", e)
                ""
            }
            lastStatRecordInfo = "liga=$league: HTTP ${e.code()}" + (if (body.isNotBlank()) " – $body" else "")
            null
        } catch (e: Exception) {
            lastStatRecordInfo = "liga=$league: ${e.javaClass.simpleName}"
            null
        }
    }

    @Volatile private var liveFeedCache: Pair<Long, JsonObject>? = null

    private suspend fun fetchLiveFeedMatch(
        matchId: String,
        homeTeam: String,
        awayTeam: String,
        homeTeamId: String?,
        awayTeamId: String?
    ): JsonObject? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || matchId.isBlank()) return null
        return try {
            val now = System.currentTimeMillis()
            val cached = liveFeedCache
            val root = if (cached != null && now - cached.first < 10_000L) {
                cached.second
            } else {
                NetworkModule.statpalMatchDetailsApi.getDetails(
                    url = "https://statpal.io/api/v2/soccer/matches/live",
                    accessKey = key
                ).also { liveFeedCache = now to it }
            }
            val match = findMatchObject(root, matchId)
            if (match == null) {
                DetailsDiagnostics.set("events", "[events] a meccs nincs az élő feedben ($matchId)")
                return null
            }
            val wrapped = JsonObject()
            wrapped.add("match", match)
            if (MatchDetailsParser.parseEvents(wrapped, homeTeam, awayTeam, homeTeamId, awayTeamId).isEmpty()) {
                val ev = match.get("events")
                DetailsDiagnostics.set(
                    "events",
                    "[events] az élő feedben nincs esemény (events=${ev?.toString()?.take(80) ?: "nincs"})"
                )
                null
            } else {
                DetailsDiagnostics.clear("events")
                wrapped
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            DetailsDiagnostics.set("events", "[events] élő feed: HTTP ${e.code()}")
            null
        } catch (e: Exception) {
            DetailsDiagnostics.set("events", "[events] élő feed: ${e.javaClass.simpleName} ${e.message?.take(80)}")
            null
        }
    }

    private val responseCache = TtlCache<Any>(maxEntries = 120)

    /** Közös, lejárati idős gyorsítótár: csak a nem üres eredményeket tartjuk meg. */
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(
        key: String,
        ttlMs: Long,
        loader: suspend () -> T?
    ): T? {
        val hit = responseCache.get(key, ttlMs)
        if (hit != null) return hit as T
        val value = loader() ?: return null
        responseCache.put(key, value)
        return value
    }

    /**
     * Először a megszokott `matches/{id}/{resource}` címet próbálja, és ha
     * az nem ad használható adatot, a `{resource}?match_id={id}` formát is
     * (a StatPal többi végpontja is így működik).
     */
    private suspend fun fetchWithQueryFallback(
        matchId: String,
        resource1: String,
        resource2: String,
        queryResource: String,
        isUsable: (JsonObject) -> Boolean
    ): JsonObject? {
        val primary = fetchStatpal(matchId, resource1, resource2)
        if (primary != null && isUsable(primary)) return primary

        val key = statpalKeyProvider().trim()
        if (key.isEmpty()) return primary

        val alternative = try {
            NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "https://statpal.io/api/v2/soccer/$queryResource?match_id=$matchId",
                accessKey = key
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("MatchDetailsRepository", e)
            null
        }

        return if (alternative != null && isUsable(alternative)) alternative else primary
    }

    private fun hasStatsData(json: JsonObject): Boolean {
        val text = json.toString().lowercase()
        return text.contains("possession") || text.contains("shots") || text.contains("corner")
    }

    private fun hasEventData(json: JsonObject): Boolean {
        val text = json.toString().lowercase()
        return text.contains("minute") || text.contains("\"min\"") || text.contains("player")
    }

    private suspend fun fetchStatpal(
        matchId: String,
        resource1: String,
        resource2: String
    ): JsonObject? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty()) return null
        for (resource in listOf(resource1, resource2)) {
            try {
                return NetworkModule.statpalMatchDetailsApi.getDetails(
                    url = "https://statpal.io/api/v2/soccer/matches/$matchId/$resource",
                    accessKey = key
                )
            } catch (_: HttpException) {
            } catch (e: Exception) {
                AppLog.warn("MatchDetailsRepository", e)
            }
        }
        return null
    }

    private suspend fun fetchPrediction(matchId: String): String? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || matchId.isBlank()) return null
        return try {
            val root = NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "https://statpal.io/api/v2/soccer/predictions?match_id=$matchId",
                accessKey = key
            )
            JsonX.text(JsonX.obj(root.get("prediction")), "choice", "outcome", "pick")
        } catch (e: Exception) {
            AppLog.warn("MatchDetailsRepository", e)
            null
        }
    }

    private suspend fun fetchWeather(matchId: String): String? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || matchId.isBlank()) return null
        return try {
            val root = NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "https://statpal.io/api/v2/soccer/weather-forecast?match_id=$matchId",
                accessKey = key
            )
            val forecast = JsonX.obj(root.get("forecast"))
            val temp = JsonX.text(forecast, "temp_celsius")?.let { "$it °C" }
            val cond = JsonX.text(forecast, "condition")
            listOfNotNull(temp, cond).joinToString(" • ").ifBlank { null }
        } catch (e: Exception) {
            AppLog.warn("MatchDetailsRepository", e)
            null
        }
    }

    private class H2HBundle(
        val matches: List<HeadToHeadMatch>,
        val form: MatchForm?
    )

    private suspend fun fetchH2HBundle(
        homeTeamId: String?,
        awayTeamId: String?,
        homeTeam: String,
        awayTeam: String
    ): H2HBundle {
        val empty = H2HBundle(emptyList(), null)
        if (homeTeamId.isNullOrBlank() || awayTeamId.isNullOrBlank()) return empty
        val key = statpalKeyProvider().trim()
        if (key.isEmpty()) return empty

        return try {
            val root = NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "https://statpal.io/api/v2/soccer/head-to-head?team1_id=$homeTeamId&team2_id=$awayTeamId",
                accessKey = key
            )
            val h2h = root.getAsJsonObject("head-to-head") ?: return empty

            val meetings = JsonX.objects(JsonX.obj(h2h.get("recent_meetings"))?.get("match")).map { obj ->
                HeadToHeadMatch(
                    date = JsonX.text(obj, "date").orEmpty(),
                    homeTeam = JsonX.text(obj, "team1_name").orEmpty(),
                    awayTeam = JsonX.text(obj, "team2_name").orEmpty(),
                    homeScore = JsonX.text(obj, "team1_score") ?: "-",
                    awayScore = JsonX.text(obj, "team2_score") ?: "-"
                )
            }.take(10)

            H2HBundle(meetings, parseForm(h2h, homeTeamId, awayTeamId, homeTeam, awayTeam))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            empty
        }
    }

    /**
     * last5_home: team1 és team2 utolsó 5 HAZAI meccse; last5_away: az utolsó 5 IDEGENBELI.
     * Ebből áll össze az "utolsó 5 meccs" (összes) és az "utolsó 5 az adott pályán".
     */
    private fun parseForm(
        h2h: JsonObject,
        homeTeamId: String,
        awayTeamId: String,
        homeTeam: String,
        awayTeam: String
    ): MatchForm? {
        val last5Home = JsonX.obj(h2h.get("last5_home"))
        val last5Away = JsonX.obj(h2h.get("last5_away"))

        fun list(group: JsonObject?, teamKey: String, teamId: String, teamName: String): List<FormMatch> =
            JsonX.objects(JsonX.obj(group?.get(teamKey))?.get("match"))
                .mapNotNull { toFormMatch(it, teamId, teamName) }

        fun build(teamKey: String, teamId: String, teamName: String, venueIsHome: Boolean): TeamForm {
            val atHome = list(last5Home, teamKey, teamId, teamName)
            val away = list(last5Away, teamKey, teamId, teamName)

            val overall = (atHome + away)
                .distinctBy { "${it.date}|${it.opponent}|${it.atHome}" }
                .sortedByDescending { dateKey(it.date) }
                .take(5)

            val venue = (if (venueIsHome) atHome else away)
                .sortedByDescending { dateKey(it.date) }
                .take(5)

            return TeamForm(overall = overall, venue = venue)
        }

        val form = MatchForm(
            home = build("team1", homeTeamId, homeTeam, venueIsHome = true),
            away = build("team2", awayTeamId, awayTeam, venueIsHome = false)
        )
        return form.takeUnless { it.isEmpty }
    }

    private fun toFormMatch(o: JsonObject, teamId: String, teamName: String): FormMatch? {
        val id1 = JsonX.text(o, "team1_id")
        val id2 = JsonX.text(o, "team2_id")
        val name1 = JsonX.text(o, "team1_name").orEmpty()
        val name2 = JsonX.text(o, "team2_name").orEmpty()
        val score1 = JsonX.toInt(JsonX.text(o, "team1_score")) ?: return null
        val score2 = JsonX.toInt(JsonX.text(o, "team2_score")) ?: return null

        val isTeam1 = when {
            id1 == teamId -> true
            id2 == teamId -> false
            else -> sameTeam(name1, teamName)
        }

        return FormMatch(
            date = JsonX.text(o, "date").orEmpty(),
            opponent = if (isTeam1) name2 else name1,
            atHome = isTeam1,
            goalsFor = if (isTeam1) score1 else score2,
            goalsAgainst = if (isTeam1) score2 else score1
        )
    }

    /** "03.12.2025" -> 20251203 (rendezéshez). */
    private fun dateKey(date: String): Int {
        val parts = date.trim().split(".")
        if (parts.size < 3) return 0
        val d = parts[0].toIntOrNull() ?: return 0
        val m = parts[1].toIntOrNull() ?: return 0
        val y = parts[2].take(4).toIntOrNull() ?: return 0
        return y * 10000 + m * 100 + d
    }

    private fun MatchLineup.hasPlayers(): Boolean =
        startingPlayers.isNotEmpty() || substitutePlayers.isNotEmpty()

    private fun sameTeam(a: String, b: String): Boolean {
        val x = normalize(a)
        val y = normalize(b)
        return x == y || x.contains(y) || y.contains(x)
    }

    private fun inferTeam(obj: JsonObject, home: String, away: String): String {
        val raw = string(obj, "side", "participant", "team_id")
        return when {
            raw.equals("home", true) -> home
            raw.equals("away", true) -> away
            else -> "–"
        }
    }

    private fun findArrays(root: JsonObject, wanted: Set<String>): List<JsonArray> {
        val result = mutableListOf<JsonArray>()
        fun visit(element: JsonElement) {
            when {
                element.isJsonObject -> {
                    element.asJsonObject.entrySet().forEach { (key, child) ->
                        if (wanted.contains(normalize(key)) && child.isJsonArray) result += child.asJsonArray
                        visit(child)
                    }
                }
                element.isJsonArray -> element.asJsonArray.forEach(::visit)
            }
        }
        visit(root)
        return result
    }

    private fun firstString(obj: JsonObject, vararg keys: String): String? {
        for (key in keys) {
            obj.entrySet().firstOrNull { normalize(it.key) == normalize(key) }
                ?.value?.let { valueString(it) }?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    private fun string(obj: JsonObject, vararg keys: String): String? = firstString(obj, *keys)

    private fun firstBoolean(obj: JsonObject, vararg keys: String): Boolean {
        for (key in keys) {
            val value = obj.entrySet().firstOrNull { normalize(it.key) == normalize(key) }?.value ?: continue
            if (value.isJsonPrimitive) {
                val p = value.asJsonPrimitive
                if (p.isBoolean) return p.asBoolean
                p.asString.toBooleanStrictOrNull()?.let { return it }
            }
        }
        return false
    }

    private fun valueString(value: JsonElement?): String? {
        if (value == null || value.isJsonNull) return null
        return try {
            if (value.isJsonPrimitive) value.asString else null
        } catch (e: Exception) {
            AppLog.warn("MatchDetailsRepository", e)
            null
        }
    }

    private fun normalize(value: String): String =
        value.lowercase()
            .replace("á", "a").replace("é", "e").replace("í", "i")
            .replace("ó", "o").replace("ö", "o").replace("ő", "o")
            .replace("ú", "u").replace("ü", "u").replace("ű", "u")
            .replace("_", "").replace("-", "").replace(" ", "")

    private fun normalizeMinute(value: String): String {
        val clean = value.trim()
        if (clean.isEmpty()) return "–"
        if (clean.matches(Regex("\\d{1,3}"))) return "$clean'"
        return clean
    }

    private fun minuteSortKey(value: String): Int =
        Regex("\\d{1,3}").find(value)?.value?.toIntOrNull() ?: 999

    private fun translateStatLabel(raw: String): String = when (normalize(raw)) {
        "possession" -> "Labdabirtoklás"
        "shotsontarget" -> "Kaput eltaláló lövések"
        "shots" -> "Lövések"
        "corners", "cornerkicks" -> "Szögletek"
        "fouls" -> "Szabálytalanságok"
        "yellowcards" -> "Sárga lapok"
        "redcards" -> "Piros lapok"
        "offsides" -> "Lesek"
        "passes" -> "Passzok"
        "passesaccuracy", "passaccuracy" -> "Passzpontosság"
        "expectedgoals", "xg" -> "Várható gólok (xG)"
        "shotsaccuracy" -> "Lövési pontosság"
        else -> raw
    }

    private fun translateEventType(raw: String): String = when (normalize(raw)) {
        "goal", "goals", "score" -> "Gól"
        "owngoal" -> "Öngól"
        "yellowcard", "yellow" -> "Sárga lap"
        "redcard", "red" -> "Piros lap"
        "substitution", "substitute", "sub" -> "Csere"
        "penalty" -> "Tizenegyes"
        "missedpenalty" -> "Kihagyott tizenegyes"
        "vargoalconfirmed" -> "VAR – gól megerősítve"
        "vargoalcancelled" -> "VAR – gól törölve"
        "varpenalty" -> "VAR – tizenegyes"
        "varpenaltycancelled" -> "VAR – tizenegyes törölve"
        "vargoalcancelledoffside" -> "VAR – gól törölve (les)"
        else -> raw
    }
}

/** A meglévő StatPal parser marad fallbackként. */
private object MatchDetailsParser {

    fun parse(
        statisticsJson: JsonObject?,
        eventsJson: JsonObject?,
        rostersJson: JsonObject?,
        homeTeam: String,
        awayTeam: String,
        homeTeamId: String? = null,
        awayTeamId: String? = null
    ): MatchDetails = MatchDetails(
        statistics = parseStatistics(statisticsJson),
        events = parseEvents(eventsJson, homeTeam, awayTeam, homeTeamId, awayTeamId),
        homeLineup = parseLineup(rostersJson, homeTeam, true),
        awayLineup = parseLineup(rostersJson, awayTeam, false),
        injuries = parseSidelined(rostersJson, homeTeam, awayTeam),
        referee = RefereeName.find(statisticsJson) ?: RefereeName.find(eventsJson) ?: RefereeName.find(rostersJson)
    )

    /**
     * A rosters válasz "sidelined" listája: az adott meccs két csapatának
     * hiányzói (kiesik / kérdéses, ok: sérülés vagy eltiltás).
     */
    private fun parseSidelined(root: JsonObject?, homeTeam: String, awayTeam: String): List<String> {
        if (root == null) return emptyList()
        val result = mutableListOf<String>()
        listOf(homeTeam to true, awayTeam to false).forEach { (team, preferHome) ->
            val obj = findTeamObject(root, team, preferHome) ?: return@forEach
            for (array in findArrays(obj, setOf("sidelined", "injuries", "missing"))) {
                array.forEach { element ->
                    if (!element.isJsonObject) return@forEach
                    val p = element.asJsonObject
                    val name = firstString(p, "name", "player", "player_name") ?: return@forEach
                    val status = when (firstString(p, "status")?.lowercase()) {
                        "out" -> "kiesik"
                        "doubtful" -> "kérdéses"
                        else -> null
                    }
                    val reason = when (firstString(p, "reason")?.lowercase()) {
                        "injury" -> "sérülés"
                        "suspension", "suspended" -> "eltiltás"
                        else -> null
                    }
                    val details = listOfNotNull(status, reason).joinToString(", ")
                    result += if (details.isBlank()) "$name ($team)" else "$name ($team) – $details"
                }
            }
        }
        return result
    }

    // ------------------------------------------------------------
    // STATISZTIKA – több lehetséges JSON-szerkezetet kezel:
    //  A) [{ name/label/type, home, away }, ...]
    //  B) { home: { possession: "55", shots: "9" }, away: { ... } }
    //  C) { possession: { home: "55", away: "45" }, ... }
    // ------------------------------------------------------------

    private val nonStatKeys = setOf(
        "id", "name", "teamid", "team", "logo", "image", "formation", "coach",
        "manager", "country", "league", "date", "time", "status", "updated",
        "mainid", "matchid", "venue", "referee"
    )

    private val nonStatSubtrees = setOf(
        "lineups", "lineup", "bench", "playerstats", "teamcolors", "substitutions",
        "eventsummary", "matchinfo", "ht", "ft", "et", "penalties"
    )

    private fun looksNumeric(value: String?): Boolean =
        value != null && value.any { it.isDigit() }

    fun parseStatistics(root: JsonObject?): List<MatchStatistic> {
        if (root == null) return emptyList()
        val out = LinkedHashMap<String, MatchStatistic>()

        fun add(
            label: String?,
            home: String?,
            away: String?,
            h1: String? = null,
            h2: String? = null,
            a1: String? = null,
            a2: String? = null
        ): Boolean {
            val clean = label?.trim().orEmpty()
            if (clean.isEmpty()) return false
            if (!looksNumeric(home) && !looksNumeric(away)) return false
            val key = normalize(clean)
            if (key in nonStatKeys) return false
            out.putIfAbsent(
                key,
                MatchStatistic(
                    label = statLabel(clean),
                    home = home ?: "–",
                    away = away ?: "–",
                    homeFirstHalf = h1?.takeIf { looksNumeric(it) },
                    homeSecondHalf = h2?.takeIf { looksNumeric(it) },
                    awayFirstHalf = a1?.takeIf { looksNumeric(it) },
                    awaySecondHalf = a2?.takeIf { looksNumeric(it) }
                )
            )
            return true
        }

        // team_stats: { corners: { total, total_h1, total_h2 } } -> a félidős érték
        fun half(team: JsonObject, statKey: String, suffix: String): String? {
            val child = team.entrySet().firstOrNull { it.key == statKey }?.value
            return if (child != null && child.isJsonObject) {
                firstString(child.asJsonObject, "total_$suffix")
            } else {
                null
            }
        }

        fun childObj(o: JsonObject, vararg names: String): JsonObject? {
            for (n in names) {
                val v = o.entrySet().firstOrNull { normalize(it.key) == normalize(n) }?.value
                if (v != null && v.isJsonObject) return v.asJsonObject
            }
            return null
        }

        fun visit(el: JsonElement?, key: String?) {
            if (el == null || el.isJsonNull) return
            if (el.isJsonArray) {
                el.asJsonArray.forEach { visit(it, key) }
                return
            }
            if (!el.isJsonObject) return
            val o = el.asJsonObject
            if (key != null && normalize(key) in nonStatSubtrees) return

            val label = firstString(o, "name", "label", "type", "statistic", "stat", "title")
            val h = firstString(o, "home", "home_value", "homeValue", "local", "localteam", "value_home", "team1")
                ?: nestedValue(o, "home")
            val a = firstString(o, "away", "away_value", "awayValue", "visitor", "visitorteam", "value_away", "team2")
                ?: nestedValue(o, "away")

            // A) címke + home/away érték
            if (label != null && (h != null || a != null)) {
                if (add(label, h, a)) return
            }

            // C) a szülő kulcs a címke: possession: { home, away }
            if (label == null && key != null && (h != null || a != null)) {
                if (add(key, h, a)) return
            }

            // B) home / away blokk, benne statisztikai kulcsok
            val homeObj = childObj(o, "home", "localteam", "hometeam")
            val awayObj = childObj(o, "away", "visitorteam", "awayteam")
            if (homeObj != null && awayObj != null) {
                val isTeamHeader =
                    firstString(homeObj, "name") != null && firstString(homeObj, "name")?.any { it.isDigit() } != true
                if (!isTeamHeader) {
                    val keys = LinkedHashSet<String>()
                    homeObj.entrySet().forEach { keys += it.key }
                    awayObj.entrySet().forEach { keys += it.key }
                    var added = 0
                    for (k in keys) {
                        val hv = firstString(homeObj, k) ?: nestedValue(homeObj, k)
                        val av = firstString(awayObj, k) ?: nestedValue(awayObj, k)
                        if (hv == null && av == null) continue
                        if (add(
                                k, hv, av,
                                half(homeObj, k, "h1"), half(homeObj, k, "h2"),
                                half(awayObj, k, "h1"), half(awayObj, k, "h2")
                            )
                        ) added++
                    }
                    if (added > 0) return
                }
            }

            for ((k, v) in o.entrySet()) visit(v, k)
        }

        visit(root, null)
        return out.values.toList()
    }

    private fun statLabel(raw: String): String {
        val n = normalize(raw)
        return when {
            n.contains("possess") || n == "ballpossession" -> "Labdabirtoklás"
            n == "shotsontarget" || n == "shotsongoal" || n == "shotson" || n == "ontarget" -> "Kaput eltaláló lövések"
            n == "shotsofftarget" || n == "shotsoffgoal" || n == "shotsoff" -> "Mellé lőtt lövések"
            n == "shotsblocked" || n == "blockedshots" -> "Blokkolt lövések"
            n == "shotsinsidebox" -> "Lövések a tizenhatoson belül"
            n == "shotsoutsidebox" -> "Lövések a tizenhatoson kívül"
            n == "shots" || n == "shotstotal" || n == "totalshots" -> "Lövések"
            n == "corners" || n == "cornerkicks" || n == "cornerkick" -> "Szögletek"
            n == "fouls" || n == "foulscommitted" -> "Szabálytalanságok"
            n == "yellowcards" || n == "yellowcard" || n == "yellow" -> "Sárga lapok"
            n == "redcards" || n == "redcard" || n == "red" -> "Piros lapok"
            n == "offsides" || n == "offside" -> "Lesek"
            n == "passes" || n == "passestotal" || n == "totalpasses" -> "Passzok"
            n == "passesaccurate" || n == "accuratepasses" -> "Pontos passzok"
            n == "passesaccuracy" || n == "passaccuracy" || n == "passespercentage" -> "Passzpontosság"
            n == "expectedgoals" || n == "xg" -> "Várható gólok (xG)"
            n == "shotsaccuracy" -> "Lövési pontosság"
            n == "saves" || n == "goalkeepersaves" -> "Védések"
            n == "attacks" -> "Támadások"
            n == "dangerousattacks" -> "Veszélyes támadások"
            n == "freekicks" -> "Szabadrúgások"
            n == "throwins" -> "Bedobások"
            n == "goalkicks" -> "Kapusrúgások"
            n == "tackles" -> "Szerelések"
            n == "substitutions" -> "Cserék"
            n == "goals" -> "Gólok"
            else -> raw.replace('_', ' ').replace('-', ' ').trim()
                .replaceFirstChar { it.uppercase() }
        }
    }

    // ------------------------------------------------------------
    // ESEMÉNYEK – bármilyen mélységben megkeresi azokat az objektumokat,
    // amelyekben van játékperc és típus/játékos; a csapatot az érték vagy
    // a szülő kulcs ("home"/"away"/"localteam"/"visitorteam") alapján találja ki.
    // ------------------------------------------------------------

    private val nonEventSubtrees = setOf(
        "lineups", "lineup", "bench", "playerstats", "teamstats", "teamcolors", "matchinfo"
    )

    private val minuteRegex = Regex("""^\d{1,3}(\s*\+\s*\d{1,2})?'?$""")

    private fun playerName(o: JsonObject, vararg keys: String): String? {
        for (k in keys) {
            val v = o.entrySet().firstOrNull { normalize(it.key) == normalize(k) }?.value ?: continue
            if (v.isJsonPrimitive) {
                val t = v.asString.trim()
                if (t.isNotEmpty()) return t
            } else if (v.isJsonObject) {
                firstString(v.asJsonObject, "name", "full_name", "fullname", "player_name")?.let { return it }
            }
        }
        return null
    }

    private fun typeFromPath(path: List<String>): String? {
        for (k in path.asReversed()) {
            val n = normalize(k)
            when {
                n.contains("owngoal") -> return "owngoal"
                n.contains("goal") && !n.contains("keeper") -> return "goal"
                n.contains("yellow") -> return "yellowcard"
                n.contains("red") && n.contains("card") -> return "redcard"
                n.contains("subst") -> return "substitution"
                n.contains("penalt") -> return "penalty"
                n.contains("var") -> return "var"
            }
        }
        return null
    }

    private fun eventTypeHu(raw: String): String = when (normalize(raw)) {
        "goal", "goals", "score", "scored", "normalgoal" -> "Gól"
        "owngoal", "og" -> "Öngól"
        "yellowcard", "yellow", "yc" -> "Sárga lap"
        "redcard", "red", "rc" -> "Piros lap"
        "yellowred", "yellowredcard", "secondyellow", "2ndyellow" -> "Második sárga lap"
        "substitution", "substitute", "sub", "subst" -> "Csere"
        "penalty", "penaltygoal", "pengoal", "penscored" -> "Tizenegyes gól"
        "missedpenalty", "penaltymissed", "penmissed" -> "Kihagyott tizenegyes"
        "vargoalconfirmed" -> "VAR – gól megerősítve"
        "vargoalcancelled" -> "VAR – gól törölve"
        "varpenalty" -> "VAR – tizenegyes"
        "varpenaltycancelled" -> "VAR – tizenegyes törölve"
        "vargoalcancelledoffside" -> "VAR – gól törölve (les)"
        else -> raw
    }

    private fun sideOf(
        raw: String?,
        homeTeam: String,
        awayTeam: String,
        homeId: String?,
        awayId: String?
    ): Boolean? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        val n = normalize(value)
        when (n) {
            "home", "localteam", "local", "hometeam", "h" -> return true
            "away", "visitorteam", "visitor", "awayteam", "a" -> return false
        }
        if (!homeId.isNullOrBlank() && value == homeId) return true
        if (!awayId.isNullOrBlank() && value == awayId) return false
        val h = normalize(homeTeam)
        val a = normalize(awayTeam)
        return when {
            h.isNotEmpty() && (n == h || n.contains(h) || h.contains(n)) -> true
            a.isNotEmpty() && (n == a || n.contains(a) || a.contains(n)) -> false
            else -> null
        }
    }

    private fun minuteOf(o: JsonObject): String? {
        val raw = firstString(o, "minute", "min", "minutes", "elapsed", "clock", "timer", "time")
            ?.trim()?.removeSuffix("'")?.trim() ?: return null
        if (!minuteRegex.matches(raw) && !minuteRegex.matches("$raw'")) return null
        val extra = firstString(o, "extra_min", "extra_minute", "extra", "added_time", "injury_time")
            ?.toIntOrNull()?.takeIf { it > 0 }
        val base = raw.replace(" ", "")
        return if (extra != null && !base.contains("+")) "$base+$extra'" else "$base'"
    }

    private fun minuteSort(value: String): Int {
        val m = Regex("""(\d+)(?:\+(\d+))?""").find(value.replace(" ", "")) ?: return 99999
        return (m.groupValues[1].toIntOrNull() ?: 0) * 100 + (m.groupValues[2].toIntOrNull() ?: 0)
    }

    fun parseEvents(
        root: JsonObject?,
        homeTeam: String,
        awayTeam: String,
        homeTeamId: String? = null,
        awayTeamId: String? = null
    ): List<MatchEvent> {
        if (root == null) return emptyList()
        val result = LinkedHashMap<String, MatchEvent>()

        fun visit(el: JsonElement?, path: List<String>) {
            if (el == null || el.isJsonNull) return
            if (el.isJsonArray) {
                el.asJsonArray.forEach { visit(it, path) }
                return
            }
            if (!el.isJsonObject) return
            val o = el.asJsonObject

            val minute = minuteOf(o)
            val pathType = typeFromPath(path)
            val rawType = if (pathType == "var") {
                "var"
            } else {
                firstString(
                    o, "type", "event_type", "eventType", "kind", "action", "incident", "play_type"
                ) ?: pathType
            }
            val subIn = playerName(o, "player_on", "player_in", "playerin", "in", "sub_in")
            val subOut = playerName(o, "player_off", "player_out", "playerout", "out", "sub_out")
            val player = playerName(
                o, "player", "player_name", "playerName", "athlete", "scorer", "name"
            ) ?: subIn

            if (minute != null && rawType != null) {
                fun flag(vararg keys: String): Boolean =
                    firstString(o, *keys)?.equals("true", ignoreCase = true) == true

                val isVar = normalize(rawType) == "var"
                val typeHu = when {
                    isVar -> "VAR – " + (firstString(o, "event_type", "type") ?: "döntés")
                    flag("own_goal") -> "Öngól"
                    flag("penalty_missed") -> "Kihagyott tizenegyes"
                    flag("penalty") -> "Tizenegyes gól"
                    else -> eventTypeHu(rawType)
                }
                val isSub = typeHu == "Csere" || (subIn != null && subOut != null)

                val teamRaw = firstString(o, "team", "team_name", "teamName", "side", "participant", "team_id", "teamid")
                val pathSide = path.asReversed().firstNotNullOfOrNull { k ->
                    val n = normalize(k)
                    when {
                        n.contains("home") || n.contains("local") -> true
                        n.contains("away") || n.contains("visitor") -> false
                        else -> null
                    }
                }
                val isHome = sideOf(teamRaw, homeTeam, awayTeam, homeTeamId, awayTeamId) ?: pathSide
                val team = when (isHome) {
                    true -> homeTeam
                    false -> awayTeam
                    null -> teamRaw ?: "–"
                }

                val displayPlayer = when {
                    isSub && subIn != null && subOut != null -> "$subIn ⇄ $subOut"
                    isSub && player != null -> player
                    else -> player ?: "Ismeretlen játékos"
                }

                val assist = if (isSub) null else playerName(
                    o, "assist_player_name", "assist_player", "assist", "assist_name", "assistName", "secondary_player", "player2", "related_player"
                )
                val varCancelled = flag("var_cancelled")
                val detail = (
                    if (isVar) firstString(o, "ref_decision", "comment")
                    else firstString(o, "detail", "description", "comments", "comment", "result")
                    )
                    ?.takeUnless { isSub }
                    ?.let { if (varCancelled) "$it (VAR: törölve)" else it }
                    ?: if (varCancelled) "VAR: törölve" else null

                val event = MatchEvent(
                    minute = minute,
                    team = team,
                    player = displayPlayer,
                    assist = assist,
                    type = typeHu,
                    detail = detail
                )
                result.putIfAbsent("${event.minute}|${event.player}|${event.type}|${event.team}", event)
                return
            }

            for ((k, v) in o.entrySet()) {
                if (normalize(k) in nonEventSubtrees) continue
                visit(v, path + k)
            }
        }

        visit(root, emptyList())
        return result.values.sortedBy { minuteSort(it.minute) }
    }

    fun parseLineup(root: JsonObject?, teamName: String, preferHome: Boolean): MatchLineup {
        if (root == null) return MatchLineup()
        val obj = findTeamObject(root, teamName, preferHome) ?: root
        val starters = mutableListOf<LineupPlayer>()
        val subs = mutableListOf<LineupPlayer>()
        for (array in findArrays(obj, setOf("startxi", "startingxi", "starting_xi", "starters", "starting_players", "starting"))) array.forEach { parsePlayer(it)?.let(starters::add) }
        for (array in findArrays(obj, setOf("substitutes", "subs", "bench", "sub_players"))) array.forEach { parsePlayer(it)?.let(subs::add) }
        return MatchLineup(
            formation = firstString(obj, "formation", "team_formation", "system", "shape"),
            isProjected = firstString(root, "status").equals("projected", ignoreCase = true),
            coach = firstString(obj, "coach", "manager", "coach_name", "manager_name")
                ?: coachObjectName(obj),
            coachId = coachObjectId(obj),
            startingPlayers = starters.distinctBy { it.name },
            substitutePlayers = subs.distinctBy { it.name }
        )
    }

    /** A StatPal néha objektumként adja az edzőt: {"name": "...", "id": "..."}. */
    private fun coachObjectName(obj: JsonObject): String? {
        val coach = obj.entrySet()
            .firstOrNull { normalize(it.key) == "coach" || normalize(it.key) == "manager" }
            ?.value
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?: return null
        return firstString(coach, "name", "full_name", "fullname")
    }

    private fun coachObjectId(obj: JsonObject): String? {
        val coach = obj.entrySet()
            .firstOrNull { normalize(it.key) == "coach" || normalize(it.key) == "manager" }
            ?.value
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?: return null
        return firstString(coach, "id", "coach_id")
    }

    private fun findTeamObject(root: JsonObject, teamName: String, preferHome: Boolean): JsonObject? {
        val normalizedTeam = normalize(teamName)
        fun visit(element: JsonElement): JsonObject? {
            if (element.isJsonObject) {
                val obj = element.asJsonObject
                val objectName = firstString(obj, "team", "team_name", "teamName", "name")
                if (objectName != null && (normalize(objectName) == normalizedTeam || normalizedTeam.contains(normalize(objectName)) || normalize(objectName).contains(normalizedTeam))) return obj
                for ((key, child) in obj.entrySet()) {
                    if (normalize(key).contains(if (preferHome) "home" else "away") && child.isJsonObject) return child.asJsonObject
                    visit(child)?.let { return it }
                }
            } else if (element.isJsonArray) element.asJsonArray.forEach { visit(it)?.let { return it } }
            return null
        }
        return visit(root)
    }

    private fun parsePlayer(element: JsonElement): LineupPlayer? {
        if (!element.isJsonObject) return null
        val obj = element.asJsonObject
        val name = firstString(obj, "name", "player", "player_name", "playerName", "full_name", "fullname") ?: return null
        return LineupPlayer(
            id = firstString(obj, "id", "player_id", "playerId"),
            number = firstString(obj, "number", "shirt_number", "shirtNumber", "jersey"),
            name = name,
            position = firstString(obj, "position", "pos", "role"),
            photoUrl = firstString(obj, "photo", "photo_url", "photoUrl", "image", "image_url", "avatar"),
            isCaptain = firstBoolean(obj, "captain", "is_captain", "isCaptain")
        )
    }

    private fun findArrays(root: JsonObject, wanted: Set<String>): List<JsonArray> {
        val result = mutableListOf<JsonArray>()
        fun visit(element: JsonElement) {
            if (element.isJsonObject) {
                element.asJsonObject.entrySet().forEach { (key, child) ->
                    if (wanted.contains(normalize(key)) && child.isJsonArray) result += child.asJsonArray
                    visit(child)
                }
            } else if (element.isJsonArray) element.asJsonArray.forEach(::visit)
        }
        visit(root)
        return result
    }

    private fun firstString(obj: JsonObject, vararg keys: String): String? {
        for (key in keys) obj.entrySet().firstOrNull { normalize(it.key) == normalize(key) }?.value?.let { valueString(it) }?.takeIf { it.isNotBlank() }?.let { return it }
        return null
    }

    private fun firstBoolean(obj: JsonObject, vararg keys: String): Boolean {
        for (key in keys) {
            val value = obj.entrySet().firstOrNull { normalize(it.key) == normalize(key) }?.value ?: continue
            if (value.isJsonPrimitive) {
                val p = value.asJsonPrimitive
                if (p.isBoolean) return p.asBoolean
                p.asString.toBooleanStrictOrNull()?.let { return it }
            }
        }
        return false
    }

    private fun nestedValue(obj: JsonObject, key: String): String? {
        val child = obj.entrySet().firstOrNull { normalize(it.key) == normalize(key) }?.value
        return if (child?.isJsonObject == true) firstString(child.asJsonObject, "value", "display", "text", "total") else valueString(child)
    }

    private fun inferTeam(obj: JsonObject, home: String, away: String): String {
        val raw = firstString(obj, "team_id", "side", "participant")
        return when {
            raw.equals("home", true) -> home
            raw.equals("away", true) -> away
            else -> "–"
        }
    }

    private fun normalizeMinute(value: String): String = if (value.matches(Regex("\\d{1,3}"))) "$value'" else value.trim().ifEmpty { "–" }
    private fun minuteSortKey(value: String): Int = Regex("\\d{1,3}").find(value)?.value?.toIntOrNull() ?: 999
    private fun normalize(value: String): String = value.lowercase().replace("á","a").replace("é","e").replace("í","i").replace("ó","o").replace("ö","o").replace("ő","o").replace("ú","u").replace("ü","u").replace("ű","u").replace("_","").replace("-","").replace(" ","")
    private fun valueString(value: JsonElement?): String? = if (value?.isJsonPrimitive == true) value.asString else null
}
/**
 * A játékvezető neve egy StatPal válaszból. A mező helye és alakja változó („referee” szövegként vagy objektumként, név
 * mezővel, a meccs vagy a „matchinfo” alatt), ezért néhány szint mélyen keresi.
 */
internal object RefereeName {
    fun find(root: com.google.gson.JsonElement?, depth: Int = 0): String? {
        if (root == null || root.isJsonNull || depth > 4) return null
        if (root.isJsonArray) {
            for (e in root.asJsonArray) find(e, depth + 1)?.let { return it }
            return null
        }
        if (!root.isJsonObject) return null
        val o = root.asJsonObject
        for ((k, v) in o.entrySet()) {
            if (!k.equals("referee", true) && !k.equals("referees", true)) continue
            val name = when {
                v.isJsonPrimitive -> v.asString
                v.isJsonObject -> v.asJsonObject.let { r -> listOf("name", "full_name", "fullname").firstNotNullOfOrNull { f -> r.get(f)?.takeIf { it.isJsonPrimitive }?.asString } }
                v.isJsonArray -> v.asJsonArray.firstOrNull()?.let { e ->
                    if (e.isJsonPrimitive) e.asString else if (e.isJsonObject) e.asJsonObject.get("name")?.takeIf { it.isJsonPrimitive }?.asString else null
                }
                else -> null
            }?.trim()
            if (!name.isNullOrBlank() && name.any { it.isLetter() } && name.length <= 60) return name
        }
        for ((k, v) in o.entrySet()) {
            if (k.equals("lineups", true) || k.equals("lineup", true) || k.equals("playerstats", true)) continue
            if (v.isJsonObject || v.isJsonArray) find(v, depth + 1)?.let { return it }
        }
        return null
    }
}
