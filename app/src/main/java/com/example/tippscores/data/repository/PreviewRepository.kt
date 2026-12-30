package com.example.tippscores.data.repository

import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.model.LiveOdds
import com.example.tippscores.data.model.LiveOddsLine
import com.example.tippscores.data.model.LiveOddsBoardResult
import com.example.tippscores.data.model.LiveOddsMarket
import com.example.tippscores.data.model.LiveOddsMatch
import com.example.tippscores.data.model.LiveOddsResult
import com.example.tippscores.data.model.MatchPreview
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.data.model.OddsOutcome
import com.example.tippscores.data.model.PitchResult
import com.example.tippscores.data.model.PredictionInfo
import com.example.tippscores.data.model.Storyline
import com.example.tippscores.data.model.WeatherInfo
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.util.JsonX
import com.example.tippscores.data.util.TtlCache
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.OddsMath
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.math.abs
import retrofit2.HttpException

/**
 * A mérkőzés "Előzetes" füle: StatPal storylines, modell-tipp, időjárás
 * és fogadóirodai szorzók. Minden részt külön, hibatűrően kérünk le: ha
 * egy végpont nem elérhető (vagy az adott meccsre nincs adat), a többi
 * rész ettől még megjelenik.
 */
class PreviewRepository(
    private val statpalKeyProvider: () -> String
) {

    private val cache = TtlCache<MatchPreview>(maxEntries = 60)

    suspend fun fetch(matchId: String, leagueId: String?, isLive: Boolean): MatchPreview? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || matchId.isBlank()) return null

        val cacheKey = "$matchId:$isLive"
        cache.get(cacheKey, if (isLive) LIVE_TTL_MS else PRE_TTL_MS)?.let { return it }

        val preview = coroutineScope {
            val stories = async {
                firstJson(key, listOf("$BASE/live-storylines?match_id=$matchId"))
            }
            val prediction = async {
                firstJson(key, listOf("$BASE/predictions?match_id=$matchId"))
            }
            val weather = async {
                firstJson(key, listOf("$BASE/weather-forecast?match_id=$matchId"))
            }
            val odds = async { fetchLeagueOdds(key, leagueId) }

            val storyResult = parseStorylines(stories.await())

            MatchPreview(
                storylines = storyResult.storylines,
                rivalry = storyResult.rivalry,
                prediction = parsePrediction(prediction.await()),
                weather = parseWeather(weather.await()),
                odds = parseLeagueOdds(odds.await(), matchId, isLive)
            )
        }

        if (!preview.isEmpty) cache.put(cacheKey, preview)
        return preview
    }

    // ------------------------------------------------------------
    // ÉLŐ SZORZÓK  (odds/live?match_id=…, 5 mp-enként frissül a StatPalnál)
    // ------------------------------------------------------------

    suspend fun fetchLiveOdds(matchId: String): LiveOddsResult {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || matchId.isBlank()) {
            return LiveOddsResult(null, "Hiányzik a StatPal API-kulcs.")
        }

        return try {
            val root = NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "$BASE/odds/live?match_id=$matchId",
                accessKey = key
            )

            val match = JsonX.obj(root.get("live_match"))
                ?: JsonX.objects(root.get("live_matches")).firstOrNull()
                ?: return LiveOddsResult(null, null)

            LiveOddsResult(odds = parseLiveOdds(match), error = null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            // 404 / üres: ehhez a meccshez nincs élő szorzó.
            if (e.code() == 404 || e.code() == 400) LiveOddsResult(null, null)
            else LiveOddsResult(null, "A szorzók most nem érhetők el (HTTP ${e.code()}).")
        } catch (e: Exception) {
            LiveOddsResult(null, "A szorzók most nem érhetők el.")
        }
    }

    // ------------------------------------------------------------
    // ÉLŐ PÁLYA  (ugyanaz a végpont: match_info.state_name / ball_pos + stats)
    // ------------------------------------------------------------

    suspend fun fetchPitch(match: com.example.tippscores.data.model.Match): PitchResult {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || match.id.isBlank()) return PitchResult(null, "Hiányzik a StatPal API-kulcs.")

        return try {
            suspend fun load(query: String) = com.example.tippscores.data.local.ApiCallBreakdown.tag("Élő pálya") {
                NetworkModule.statpalMatchDetailsApi.getDetails(url = "$BASE/odds/live$query", accessKey = key)
            }
            fun find(r: JsonObject) = LivePitch.pick(
                LivePitch.candidates(r), match.homeTeamId, match.awayTeamId, match.homeTeam, match.awayTeam
            )
            var root = load("?match_id=${com.example.tippscores.domain.MatchIds.feedId(match.id)}")
            var row = find(root)
            // Két meccs közös azonosítójánál a StatPal a másikat is adhatja: ilyenkor a teljes élő listából keressük ki
            if (row == null && LivePitch.candidates(root).isNotEmpty()) {
                root = load("")
                row = find(root)
            }
            PitchResult(row?.let { LivePitch.parse(root, it, match.id) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() == 404 || e.code() == 400) PitchResult(null)
            else PitchResult(null, "Az élő pálya most nem érhető el (HTTP ${e.code()}).")
        } catch (e: Exception) {
            AppLog.warn("PreviewRepository", e)
            PitchResult(null, "Az élő pálya most nem érhető el.")
        }
    }

    /**
     * Az összes megadott élő meccs pályaadata egyetlen kérésből, meccsazonosító szerint. Amelyikhez nincs adat, kimarad.
     * null: a kérés nem sikerült.
     */
    suspend fun fetchAllPitches(matches: List<com.example.tippscores.data.model.Match>): Map<String, com.example.tippscores.data.model.PitchFrame>? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || matches.isEmpty()) return null
        return try {
            val root = com.example.tippscores.data.local.ApiCallBreakdown.tag("Rendező") {
                NetworkModule.statpalMatchDetailsApi.getDetails(url = "$BASE/odds/live", accessKey = key)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { LivePitch.parseAll(root, matches) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("PreviewRepository", e)
            null
        }
    }

    /** Egy odds/live meccs-objektum értelmezése (egy meccsnél és az összes élő meccsnél is ez fut). */
    private fun parseLiveOdds(match: JsonObject): LiveOdds {
        val info = JsonX.obj(match.get("match_info"))
        val status = JsonX.obj(match.get("status"))

        val markets = JsonX.objects(match.get("odds")).mapNotNull { m ->
            val name = JsonX.text(m, "market_name", "name") ?: return@mapNotNull null
            val lines = JsonX.objects(m.get("lines")).mapNotNull { l ->
                val label = JsonX.text(l, "name") ?: return@mapNotNull null
                LiveOddsLine(
                    id = JsonX.text(l, "id") ?: label,
                    name = label,
                    odd = JsonX.toDouble(JsonX.text(l, "odd")),
                    suspended = JsonX.text(l, "suspended") == "1",
                    handicap = JsonX.text(l, "handicap"),
                    isMain = JsonX.text(l, "is_main") == "1"
                )
            }
            if (lines.isEmpty()) {
                null
            } else {
                LiveOddsMarket(
                    id = JsonX.text(m, "market_id") ?: name,
                    name = name,
                    suspended = JsonX.text(m, "suspended") == "1",
                    lines = lines
                )
            }
        }

        return LiveOdds(
                minute = JsonX.text(info, "minute"),
                score = JsonX.text(info, "score"),
                period = JsonX.text(info, "period"),
                stateName = JsonX.text(info, "state_name"),
                stopped = JsonX.text(status, "stopped") == "1" || JsonX.text(status, "blocked") == "1",
                finished = JsonX.text(status, "finished") == "1",
                markets = markets
        )
    }

    /**
     * Az összes élő meccs szorzója egy hívásban (odds/live match_id nélkül). A hibát szöveg jelzi,
     * a „nincs élő meccs” üres lista.
     */
    suspend fun fetchAllLiveOdds(): LiveOddsBoardResult {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty()) return LiveOddsBoardResult(emptyList(), "Hiányzik a StatPal API-kulcs.", 0L)

        return try {
            val root = NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "$BASE/odds/live",
                accessKey = key
            )
            val rows = JsonX.objects(root.get("live_matches")).mapNotNull { m ->
                val info = JsonX.obj(m.get("match_info")) ?: return@mapNotNull null
                val teams = JsonX.obj(m.get("team_info"))
                val mainId = JsonX.text(info, "main_id") ?: return@mapNotNull null
                val home = JsonX.text(JsonX.obj(teams?.get("home")), "name").orEmpty()
                val away = JsonX.text(JsonX.obj(teams?.get("away")), "name").orEmpty()
                LiveOddsMatch(
                    mainId = mainId,
                    home = home,
                    away = away,
                    leagueId = JsonX.text(info, "league_id"),
                    league = JsonX.text(info, "league").orEmpty(),
                    odds = parseLiveOdds(m)
                )
            }
            LiveOddsBoardResult(rows, null, JsonX.text(root, "updated_ts")?.toLongOrNull() ?: System.currentTimeMillis())
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() == 404 || e.code() == 400) LiveOddsBoardResult(emptyList(), null, 0L)
            else LiveOddsBoardResult(emptyList(), "Az élő szorzók most nem érhetők el (HTTP ${e.code()}).", 0L)
        } catch (e: Exception) {
            LiveOddsBoardResult(emptyList(), "Az élő szorzók most nem érhetők el.", 0L)
        }
    }

    private suspend fun firstJson(key: String, urls: List<String>): JsonObject? {
        for (url in urls) {
            try {
                val json = NetworkModule.statpalMatchDetailsApi.getDetails(
                    url = url,
                    accessKey = key
                )
                if (json.entrySet().isNotEmpty()) return json
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("PreviewRepository", e)
            }
        }
        return null
    }

    // ------------------------------------------------------------
    // SZTORIK  (live_storylines: match_context / home / away / rivalry)
    // ------------------------------------------------------------

    private class StoryResult(
        val storylines: List<Storyline>,
        val rivalry: String?
    )

    private fun parseStorylines(root: JsonObject?): StoryResult {
        val live = JsonX.obj(root?.get("live_storylines"))
            ?: return StoryResult(emptyList(), null)

        val meta = JsonX.obj(root?.get("meta"))
        val homeName = JsonX.text(JsonX.obj(meta?.get("home_team")), "name") ?: "Hazai csapat"
        val awayName = JsonX.text(JsonX.obj(meta?.get("away_team")), "name") ?: "Vendégcsapat"

        val result = mutableListOf<Storyline>()

        fun addSection(element: JsonElement?, label: String) {
            JsonX.objects(element).forEach { o ->
                val type = JsonX.text(o, "type")?.lowercase()
                if (type == "quote") {
                    val quote = JsonX.text(o, "quote", "text") ?: return@forEach
                    result += Storyline(
                        section = label,
                        isQuote = true,
                        text = quote,
                        speaker = JsonX.text(o, "speaker"),
                        context = JsonX.text(o, "context")
                    )
                } else {
                    val summary = JsonX.text(o, "summary", "text", "insight", "content")
                        ?: return@forEach
                    result += Storyline(section = label, text = summary)
                }
            }
        }

        addSection(live.get("match_context"), "Mérkőzés")
        addSection(live.get("home"), homeName)
        addSection(live.get("away"), awayName)

        val rivalryObject = JsonX.obj(live.get("rivalry"))
        val derbyName = JsonX.text(rivalryObject, "derby_name_localized", "derby_name")
        val rivalry = when {
            derbyName != null -> "Derbi: $derbyName"
            JsonX.text(rivalryObject, "is_named_derby") == "true" -> "Híres derbi"
            JsonX.text(rivalryObject, "same_city") == "true" -> "Városi rangadó"
            else -> null
        }

        return StoryResult(result.distinctBy { it.text }.take(16), rivalry)
    }

    // ------------------------------------------------------------
    // MODELL-TIPP  (prediction: choice / reasoning / pre_match_odds)
    // ------------------------------------------------------------

    private fun parsePrediction(root: JsonObject?): PredictionInfo? {
        val prediction = JsonX.obj(root?.get("prediction")) ?: return null
        val choice = JsonX.text(prediction, "choice", "outcome", "pick") ?: return null

        val odds = JsonX.obj(prediction.get("pre_match_odds"))
        val market = JsonX.text(odds, "market")
        val modifier = JsonX.text(odds, "modifier")

        val marketLabel = market?.let {
            val base = when (it.lowercase()) {
                "asian_handicap" -> "Ázsiai hendikep"
                "over_under", "goals_over_under" -> "Gólok száma"
                "1x2", "match_winner" -> "Mérkőzés kimenetele"
                "both_teams_to_score", "btts" -> "Mindkét csapat szerez gólt"
                else -> it.replace('_', ' ').replaceFirstChar { c -> c.uppercase() }
            }
            if (modifier != null) "$base ($modifier)" else base
        }

        val selection = JsonX.text(odds, "selection")?.let {
            when (it.lowercase()) {
                "home" -> "Hazai"
                "away" -> "Vendég"
                "draw" -> "Döntetlen"
                "over" -> "Több"
                "under" -> "Kevesebb"
                else -> it
            }
        }

        return PredictionInfo(
            market = marketLabel,
            selection = selection,
            pick = choice,
            odds = JsonX.toDouble(JsonX.text(odds, "odd", "odds")),
            reasoning = JsonX.text(prediction, "reasoning", "analysis", "explanation")
        )
    }

    // ------------------------------------------------------------
    // IDŐJÁRÁS  (location + forecast)
    // ------------------------------------------------------------

    private fun parseWeather(root: JsonObject?): WeatherInfo? {
        val forecast = JsonX.obj(root?.get("forecast")) ?: return null
        val location = JsonX.obj(root?.get("location"))

        val temperature = JsonX.text(forecast, "temp_celsius")?.let { "$it °C" }
        val condition = JsonX.text(forecast, "condition")
        if (temperature == null && condition == null) return null

        val windDirection = JsonX.text(forecast, "wind_direction")

        return WeatherInfo(
            place = listOfNotNull(
                JsonX.text(location, "city"),
                JsonX.text(location, "country")
            ).joinToString(", ").takeIf { it.isNotBlank() },
            localTime = JsonX.text(root, "match_time_local"),
            temperature = temperature,
            condition = condition,
            feelsLike = JsonX.text(forecast, "feels_like_celsius")?.let { "$it °C" },
            wind = JsonX.text(forecast, "wind_kmh")?.let {
                "$it km/h" + (windDirection?.let { d -> " $d" } ?: "")
            },
            rainChance = JsonX.text(forecast, "rain_chance_percent")?.let { "$it%" },
            humidity = JsonX.text(forecast, "humidity_percent")?.let { "$it%" },
            cloudCover = JsonX.text(forecast, "cloud_cover_percent")?.let { "$it%" },
            uvIndex = JsonX.text(forecast, "uv_index")
        )
    }

    /** Csak az időjárás (az élő "Közvetítés" képhez). */
    suspend fun fetchWeather(matchId: String): WeatherInfo? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || matchId.isBlank()) return null
        return parseWeather(firstJson(key, listOf("$BASE/weather-forecast?match_id=$matchId")))
    }

    /**
     * Csak a meccs előtti szorzók (a szorzóriasztásokhoz): egyetlen kérés
     * bajnokságonként, a többi előzetes-adat lekérése nélkül.
     */
    suspend fun fetchPrematchOdds(
        matchId: String,
        leagueId: String?,
        homeTeam: String? = null,
        awayTeam: String? = null
    ): OddsInfo? {
        val key = statpalKeyProvider().trim()
        if (key.isEmpty() || matchId.isBlank()) return null
        return parseLeagueOdds(fetchLeagueOdds(key, leagueId), matchId, false, homeTeam, awayTeam)
    }

    // ------------------------------------------------------------
    // SZORZÓK  (leagues/{league_id}/odds/prematch)
    // ------------------------------------------------------------

    /** Egy iroda teljes, egy piacra vonatkozó szorzó-készlete (pl. 1-X-2 vagy Over-Under). */
    private class BookSet(
        val kind: String,
        val bookmaker: String,
        val odds: Map<String, Double>
    )

    private class Collected {
        val sets = mutableListOf<BookSet>()

        /** Hibás / következetlen szorzó-készletek száma piaconként. */
        val rejected = HashMap<String, Int>()

        /** Szolgáltatói piacok részkód-kimenetelei: cím → részkód → (iroda, szorzó) lista. */
        val parts = LinkedHashMap<String, LinkedHashMap<String, MutableList<Pair<String, Double>>>>()
    }

    private class PartEntry(val title: String, val part: String, val value: Double)

    private val anyLineRegex = Regex("""(?<![0-9.])(\d{1,2})\.5(?![0-9])""")
    private val scoreLabelRegex = Regex("""^(\d{1,2})\s*[:\-]\s*(\d{1,2})$""")
    private val marginLabelRegex = Regex("""^([12])\s*by\s*(\d)(\+?)$""")
    private val exactLabelRegex = Regex("""^(?:more\s*)?(\d)(\+?)$""")

    private fun halfLine(text: String?): Int? =
        text?.let { anyLineRegex.find(it.replace(',', '.'))?.groupValues?.get(1)?.toIntOrNull() }

    /**
     * A szolgáltató egy piacát (név + kimenetelek) fogadáskészítő-részkódokra képezi le. Csak az ismert, teljes
     * mérkőzésre szóló piacokat; félidős, szöglet-/lapkézi-hendikep és egyéb piacokat nem.
     */
    private fun mapPartMarket(marketName: String, entries: List<Triple<String, String?, Double>>): List<PartEntry> {
        val name = marketName.trim().lowercase().replace("(", "").replace(")", "").replace(Regex("\\s+"), " ")
        val out = ArrayList<PartEntry>()
        fun res(label: String): String? = when (label.trim().lowercase()) {
            "home", "1" -> "Hazai"; "draw", "x" -> "Döntetlen"; "away", "2" -> "Vendég"; else -> null
        }
        fun dc(label: String): String? = when (label.trim().lowercase().replace(" ", "")) {
            "home/draw", "1x" -> BetMarkets.DC_HOME
            "draw/away", "x2" -> BetMarkets.DC_AWAY
            "home/away", "12" -> BetMarkets.DC_NO_DRAW
            else -> null
        }
        fun yes(label: String): Boolean? = when (label.trim().lowercase()) { "yes" -> true; "no" -> false; else -> null }
        fun over(label: String): Boolean? {
            val l = label.trim().lowercase()
            return when {
                l.startsWith("over") -> true
                l.startsWith("under") -> false
                else -> null
            }
        }
        fun home(label: String): Boolean? = when (label.trim().lowercase()) { "home", "1" -> true; "away", "2" -> false; else -> null }

        for ((label, line, value) in entries) {
            // A ritka pontos végeredmény (0-5) szorzója 500 fölött is lehet
            if (value <= 1.01 || value > (if (name == "correct score") 1001.0 else 500.0)) continue
            val halfNo = when {
                name.endsWith("1st half") || name.endsWith("first half") -> 1
                name.endsWith("2nd half") -> 2
                else -> 0
            }
            when (name) {
                "1x2 1st half", "1x2 2nd half" -> res(label)?.let { r ->
                    out += PartEntry("$halfNo. félidő eredménye", BetMarkets.halfPart(halfNo, r), value)
                }
                "double chance - 1st half", "double chance - 2nd half" -> dc(label)?.let { d ->
                    out += PartEntry("$halfNo. félidő kétesélyes", BetMarkets.halfPart(halfNo, d), value)
                }
                "both teams to score - 1st half", "both teams to score - 2nd half" -> yes(label)?.let { y ->
                    out += PartEntry("$halfNo. félidő: mindkét csapat szerez gólt", BetMarkets.halfPart(halfNo, if (y) "Igen" else "Nem"), value)
                }
                "odd/even 1st half", "odd/even 2nd half" -> when (label.trim().lowercase()) {
                    "odd" -> out += PartEntry("$halfNo. félidő páros/páratlan", BetMarkets.halfPart(halfNo, BetMarkets.ODD), value)
                    "even" -> out += PartEntry("$halfNo. félidő páros/páratlan", BetMarkets.halfPart(halfNo, BetMarkets.EVEN), value)
                }
                "over/under 1st half", "over/under 2nd half" -> {
                    val n = halfLine(line)
                    val o = over(label)
                    if (n != null && n <= 5 && o != null) {
                        out += PartEntry("$halfNo. félidő gólok $n,5", BetMarkets.halfPart(halfNo, (if (o) "Több" else "Kevesebb") + " mint $n,5"), value)
                    }
                }
                "ht/ft double" -> {
                    val pair = label.trim().lowercase().split("/")
                    val a1 = if (pair.size == 2) res(pair[0]) else null
                    val b1 = if (pair.size == 2) res(pair[1]) else null
                    if (a1 != null && b1 != null) out += PartEntry("Félidő/végeredmény", BetMarkets.htftPart(a1, b1), value)
                }
                "correct score 1st half" -> scoreLabelRegex.matchEntire(label.trim())?.let { m ->
                    out += PartEntry("1. félidő pontos eredménye", BetMarkets.halfPart(1, BetMarkets.scorePart(m.groupValues[1].toInt(), m.groupValues[2].toInt())), value)
                }
                "1st half exact goals number", "2nd half exact goals number" -> exactLabelRegex.matchEntire(label.trim().lowercase())?.let { m ->
                    val n = m.groupValues[1].toInt()
                    val more = label.trim().lowercase().startsWith("more") || m.groupValues[2] == "+"
                    val half = if (name.startsWith("1st")) 1 else 2
                    out += PartEntry("$half. félidő pontos gólszáma", BetMarkets.halfPart(half, "Pontos gólszám: $n" + if (more) "+" else ""), value)
                }
                "cards over/under", "cards over under" -> {
                    val n = halfLine(line)
                    val o = over(label)
                    if (n != null && o != null) {
                        out += PartEntry("Büntetőlapok száma $n,5", BetMarkets.countPart(BetMarkets.CARD, o, n + 0.5), value)
                    }
                }
                "home team total cards", "away team total cards" -> {
                    val n = halfLine(line)
                    val o = over(label)
                    if (n != null && o != null) {
                        val team = if (name.startsWith("home")) "Hazai" else "Vendég"
                        out += PartEntry("$team csapat büntetőlapjai $n,5", BetMarkets.teamCountPart(team, BetMarkets.CARD, o, n + 0.5), value)
                    }
                }
                "home team score a goal", "clean sheet - away" -> yes(label)?.let { y ->
                    out += PartEntry("Hazai csapat szerez gólt", if (y) BetMarkets.HOME_SCORES else BetMarkets.HOME_NO_SCORE, value)
                }
                "away team score a goal", "clean sheet - home" -> yes(label)?.let { y ->
                    out += PartEntry("Vendég csapat szerez gólt", if (y) BetMarkets.AWAY_SCORES else BetMarkets.AWAY_NO_SCORE, value)
                }
                "win to nil - home" -> yes(label)?.let { y ->
                    out += PartEntry("Hazai nyer kapott gól nélkül", if (y) BetMarkets.HOME_WTN else BetMarkets.HOME_NOT_WTN, value)
                }
                "win to nil - away" -> yes(label)?.let { y ->
                    out += PartEntry("Vendég nyer kapott gól nélkül", if (y) BetMarkets.AWAY_WTN else BetMarkets.AWAY_NOT_WTN, value)
                }
                "odd/even" -> when (label.trim().lowercase()) {
                    "odd" -> out += PartEntry("Páros / páratlan gólszám", BetMarkets.ODD, value)
                    "even" -> out += PartEntry("Páros / páratlan gólszám", BetMarkets.EVEN, value)
                }
                "home odd/even" -> when (label.trim().lowercase()) {
                    "odd" -> out += PartEntry("Hazai csapat gólja páros/páratlan", BetMarkets.HOME_ODD, value)
                    "even" -> out += PartEntry("Hazai csapat gólja páros/páratlan", BetMarkets.HOME_EVEN, value)
                }
                "away odd/even" -> when (label.trim().lowercase()) {
                    "odd" -> out += PartEntry("Vendég csapat gólja páros/páratlan", BetMarkets.AWAY_ODD, value)
                    "even" -> out += PartEntry("Vendég csapat gólja páros/páratlan", BetMarkets.AWAY_EVEN, value)
                }
                "exact goals number" -> exactLabelRegex.matchEntire(label.trim().lowercase())?.let { m ->
                    val n = m.groupValues[1].toInt()
                    val more = label.trim().lowercase().startsWith("more") || m.groupValues[2] == "+"
                    out += PartEntry("Pontos gólszám", "Pontos gólszám: $n" + if (more) "+" else "", value)
                }
                "home team exact goals number", "away team exact goals number" -> exactLabelRegex.matchEntire(label.trim().lowercase())?.let { m ->
                    val n = m.groupValues[1].toInt()
                    val more = label.trim().lowercase().startsWith("more") || m.groupValues[2] == "+"
                    val team = if (name.startsWith("home")) "Hazai" else "Vendég"
                    out += PartEntry("$team csapat gólszáma", BetMarkets.teamExactPart(team, n, more), value)
                }
                "winning margin" -> marginLabelRegex.matchEntire(label.trim().lowercase())?.let { m ->
                    val team = if (m.groupValues[1] == "1") "Hazai" else "Vendég"
                    out += PartEntry("Nyerési különbség", BetMarkets.marginPart(team, m.groupValues[2].toInt(), m.groupValues[3] == "+"), value)
                }
                "correct score" -> scoreLabelRegex.matchEntire(label.trim())?.let { m ->
                    out += PartEntry("Pontos végeredmény", BetMarkets.scorePart(m.groupValues[1].toInt(), m.groupValues[2].toInt()), value)
                }
                "total - home", "total - away" -> {
                    val n = halfLine(line)
                    val o = over(label)
                    if (n != null && n <= 9 && o != null) {
                        val team = if (name.endsWith("home")) "Hazai" else "Vendég"
                        val dir = if (o) "Több" else "Kevesebb"
                        out += PartEntry("$team csapat gólja $n,5", "$team gól: $dir mint $n,5", value)
                    }
                }
                "corners over under", "corners over/under" -> {
                    val n = halfLine(line)
                    val o = over(label)
                    if (n != null && o != null) {
                        out += PartEntry("Szögletek száma $n,5", BetMarkets.countPart(BetMarkets.CORNER, o, n + 0.5), value)
                    }
                }
                "home corners over/under", "away corners over/under" -> {
                    val n = halfLine(line)
                    val o = over(label)
                    if (n != null && o != null) {
                        val team = if (name.startsWith("home")) "Hazai" else "Vendég"
                        out += PartEntry("$team csapat szögletei $n,5", BetMarkets.teamCountPart(team, BetMarkets.CORNER, o, n + 0.5), value)
                    }
                }
            }
        }
        return out
    }

    /** Egy iroda egy piacának összes (címke, vonal, szorzó) bejegyzése: a "total" blokkokból és az "odd" listából. */
    private fun bookmakerEntries(bookmaker: JsonObject): List<Triple<String, String?, Double>> {
        val entries = ArrayList<Triple<String, String?, Double>>()
        JsonX.objects(bookmaker.get("total")).forEach { line ->
            if (JsonX.text(line, "stop")?.lowercase() == "true") return@forEach
            val lineName = JsonX.text(line, "name")
            JsonX.objects(line.get("odd")).forEach { item ->
                val label = JsonX.text(item, "name") ?: return@forEach
                val value = JsonX.toDouble(JsonX.text(item, "value", "odd", "odds")) ?: return@forEach
                entries += Triple(label, lineName, value)
            }
        }
        JsonX.objects(bookmaker.get("odd")).forEach { item ->
            val label = JsonX.text(item, "name") ?: return@forEach
            val line = JsonX.text(item, "total", "handicap", "line", "hcp")
            val value = JsonX.toDouble(JsonX.text(item, "value", "odd", "odds")) ?: return@forEach
            entries += Triple(label, line, value)
        }
        return entries
    }

    /** A részkód-piacok szorzóinak összevonása irodák között (kiugrók szűrésével). */
    private fun buildPartMarkets(collected: Collected): List<OddsMarket> =
        collected.parts.mapNotNull { (title, byPart) ->
            val outcomes = byPart.mapNotNull { (part, entries) ->
                if (entries.isEmpty()) return@mapNotNull null
                val median = OddsMath.median(entries.map { it.second })
                val kept = if (entries.size >= 3) entries.filter { OddsMath.withinBand(it.second, median) } else entries
                val usable = if (kept.isEmpty()) entries else kept
                val best = usable.maxByOrNull { it.second } ?: entries.first()
                val avg = usable.map { it.second }.average()
                OddsOutcome(
                    label = part,
                    average = avg,
                    best = best.second,
                    bestBookmaker = best.first,
                    probability = (1.0 / avg).coerceIn(0.0, 1.0),
                    median = median,
                    bookmakerCount = usable.size,
                    droppedCount = entries.size - usable.size,
                    bestSupport = usable.count { it.first != best.first && abs(it.second / best.second - 1.0) <= 0.06 }
                )
            }
            if (outcomes.isEmpty()) null else OddsMarket(title = title, outcomes = outcomes, partMarket = true)
        }

    private val leagueOddsCache = TtlCache<JsonObject>(maxEntries = 4)

    /**
     * A StatPal egy bajnokság összes közelgő mérkőzésének szorzóit egyben adja
     * (30 percenként frissül), ezért a választ bajnokságonként gyorsítótárazzuk.
     */
    private suspend fun fetchLeagueOdds(key: String, leagueId: String?): JsonObject? {
        val id = leagueId?.trim().orEmpty()
        if (id.isEmpty()) return null

        leagueOddsCache.get(id, LEAGUE_ODDS_TTL_MS)?.let {
            com.example.tippscores.data.remote.OddsFeedStatus.leagueOk(id, null)
            return it
        }

        // Hibás bajnokságot egy ideig nem kérdezünk újra (meccsenként ismételné a hibás hívást)
        val blockedUntil = failedLeagueUntil[id] ?: 0L
        val ctx = NetworkModule.appContext
        if (System.currentTimeMillis() < blockedUntil ||
            com.example.tippscores.data.local.LeagueCooldown.isPaused(
                ctx, com.example.tippscores.data.local.LeagueCooldown.ODDS, id
            )
        ) {
            com.example.tippscores.data.remote.OddsFeedStatus.leagueFailedCached(id)
            return null
        }

        return try {
            val json = getOddsWithRetry(id, key)
            if (json.entrySet().isEmpty()) {
                com.example.tippscores.data.remote.OddsFeedStatus.leagueEmpty(id)
                null
            } else {
                val pre = oddsRoot(json)
                val updated = JsonX.text(pre, "updated_ts")
                    ?: JsonX.text(pre, "updated")
                    ?: JsonX.text(json, "updated")
                com.example.tippscores.data.remote.OddsFeedStatus.leagueOk(id, updated)
                leagueOddsCache.put(id, json)
                com.example.tippscores.data.local.LeagueCooldown.success(
                    ctx, com.example.tippscores.data.local.LeagueCooldown.ODDS, id
                )
                json
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failedLeagueUntil[id] = System.currentTimeMillis() + FAILED_LEAGUE_BLOCK_MS
            com.example.tippscores.data.local.LeagueCooldown.failure(
                ctx, com.example.tippscores.data.local.LeagueCooldown.ODDS, id, e
            )
            com.example.tippscores.data.remote.OddsFeedStatus.leagueError(id, e)
            null
        }
    }

    private val failedLeagueUntil = HashMap<String, Long>()

    /** A StatPal néha átmeneti 5xx hibát ad: egyszer újrapróbáljuk. */
    private suspend fun getOddsWithRetry(id: String, key: String): JsonObject {
        return try {
            NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "$BASE/leagues/$id/odds/prematch",
                accessKey = key
            )
        } catch (e: retrofit2.HttpException) {
            // Csak az első hibánál próbáljuk újra: ha a bajnokság már korábban is hibázott, nem érdemes.
            val before = com.example.tippscores.data.local.LeagueCooldown.failures(
                NetworkModule.appContext, com.example.tippscores.data.local.LeagueCooldown.ODDS, id
            )
            if (e.code() < 500 || before > 0) throw e
            kotlinx.coroutines.delay(700)
            NetworkModule.statpalMatchDetailsApi.getDetails(
                url = "$BASE/leagues/$id/odds/prematch",
                accessKey = key
            )
        }
    }

    private fun parseLeagueOdds(
        root: JsonObject?,
        matchId: String,
        isLive: Boolean,
        homeTeam: String? = null,
        awayTeam: String? = null
    ): OddsInfo? {
        val league = JsonX.objects(oddsRoot(root)?.get("league"))
            .firstOrNull()
        if (league == null) {
            com.example.tippscores.data.remote.OddsFeedStatus.matchNotInFeed(matchId)
            return null
        }

        val matchObjects = JsonX.objects(league.get("match"))
        // A saját, ütközés miatti végződés („~…”) nélkül keresünk; ha a StatPal azonosító több meccsé is,
        // a csapatnév dönt
        val feed = com.example.tippscores.domain.MatchIds.feedId(matchId)
        val byId = matchObjects.filter { match ->
            listOf("main_id", "fallback_id_1", "fallback_id_2", "fallback_id_3")
                .any { JsonX.text(match, it) == feed }
        }
        val target = (if (byId.size > 1 || (matchId != feed && byId.isNotEmpty())) findByTeams(byId, homeTeam, awayTeam) else byId.firstOrNull())
            ?: findByTeams(matchObjects, homeTeam, awayTeam)
        if (target == null) {
            com.example.tippscores.data.remote.OddsFeedStatus.matchNotInFeed(matchId)
            return null
        }

        val collected = Collected()

        JsonX.objects(target.get("odds")).forEach { market ->
            if (JsonX.text(market, "stop")?.lowercase() == "true") return@forEach

            val marketName = JsonX.text(market, "name").orEmpty()

            // Új, részkód-alapú piacok (csapatgól, szöglet, pontos eredmény stb.): külön ágon gyűjtjük
            JsonX.objects(market.get("bookmaker")).forEachIndexed { index, bookmaker ->
                val bmName = JsonX.text(bookmaker, "name") ?: "iroda ${index + 1}"
                mapPartMarket(marketName, bookmakerEntries(bookmaker)).forEach { e ->
                    collected.parts.getOrPut(e.title) { LinkedHashMap() }
                        .getOrPut(e.part) { mutableListOf() }
                        .add(bmName to e.value)
                }
            }

            if (isIgnoredMarket(marketName)) return@forEach

            JsonX.objects(market.get("bookmaker")).forEachIndexed { index, bookmaker ->
                val bookmakerName = JsonX.text(bookmaker, "name") ?: "iroda ${index + 1}"

                // Gólszám (Over/Under) szorzók: a "total" blokkban vannak, soronként egy vonallal
                JsonX.objects(bookmaker.get("total")).forEach { line ->
                    if (JsonX.text(line, "stop")?.lowercase() == "true") return@forEach
                    val lineName = JsonX.text(line, "name") ?: return@forEach
                    if (lineOf(lineName) == null) return@forEach

                    val totalPairs = JsonX.objects(line.get("odd")).mapNotNull { item ->
                        val label = JsonX.text(item, "name") ?: return@mapNotNull null
                        val value = JsonX.toDouble(JsonX.text(item, "value", "odd", "odds"))
                            ?: return@mapNotNull null
                        if (value <= 1.0) return@mapNotNull null
                        "$label $lineName".lowercase() to value
                    }
                    collect(totalPairs, marketName, bookmakerName, collected)
                }

                val pairs = JsonX.objects(bookmaker.get("odd")).mapNotNull { item ->
                    val label = JsonX.text(item, "name") ?: return@mapNotNull null
                    val line = JsonX.text(item, "total", "handicap", "line", "hcp")
                    val value = JsonX.toDouble(JsonX.text(item, "value", "odd", "odds"))
                        ?: return@mapNotNull null
                    if (value <= 1.0) return@mapNotNull null

                    val fullLabel = if (line != null && !label.contains(line)) "$label $line" else label
                    fullLabel.lowercase() to value
                }

                collect(pairs, marketName, bookmakerName, collected)
            }
        }

        val feedNames = JsonX.objects(target.get("odds")).mapNotNull { market ->
            val name = JsonX.text(market, "name") ?: return@mapNotNull null
            val bm = JsonX.objects(market.get("bookmaker")).firstOrNull()
            val labels = ArrayList<String>()
            if (bm != null) {
                JsonX.objects(bm.get("odd")).take(6).forEach { o ->
                    val l = JsonX.text(o, "name") ?: return@forEach
                    val extra = JsonX.text(o, "total", "handicap", "line", "hcp")
                    labels += if (extra != null) "$l $extra" else l
                }
                JsonX.objects(bm.get("total")).take(3).forEach { t ->
                    JsonX.text(t, "name")?.let { labels += "total $it" }
                }
            }
            if (labels.isEmpty()) name else name + " [" + labels.joinToString(", ") + "]"
        }.distinct()

        val built = buildOddsInfo(collected, isLive)
        if (built == null) com.example.tippscores.data.remote.OddsFeedStatus.matchNoMarkets(matchId)
        return built?.copy(feedMarkets = feedNames)
    }

    /** A szorzó-válasz gyökere: a dokumentáció szerint "prematch_odds" (régebben "pre_match_odds"). */
    private fun oddsRoot(root: JsonObject?): JsonObject? =
        JsonX.obj(root?.get("prematch_odds"))
            ?: JsonX.obj(root?.get("pre_match_odds"))
            ?: JsonX.obj(root?.get("prematchodds"))

    /** Félidős, szögletes, lapos és csapatszintű piacokat nem keverünk a fő piacokba. */
    private fun isIgnoredMarket(name: String): Boolean {
        val n = name.lowercase()
        return listOf(
            "half", "1st", "2nd", "first", "second", "corner", "card", "booking",
            "home team", "away team", "player", "minute", "extra time", "penalt",
            "qualif", "outright"
        ).any { n.contains(it) }
    }

    /** Tartalék: ha az azonosító nem egyezik, a két csapatnév alapján keresi a meccset. */
    private fun findByTeams(matches: List<JsonObject>, homeTeam: String?, awayTeam: String?): JsonObject? {
        val h = JsonX.norm(homeTeam.orEmpty())
        val a = JsonX.norm(awayTeam.orEmpty())
        if (h.length < 3 || a.length < 3) return null

        fun same(x: String, y: String): Boolean =
            x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))

        return matches.firstOrNull { m ->
            val mh = JsonX.norm(JsonX.text(JsonX.obj(m.get("home")), "name").orEmpty())
            val ma = JsonX.norm(JsonX.text(JsonX.obj(m.get("away")), "name").orEmpty())
            same(h, mh) && same(a, ma)
        }
    }

    /**
     * Egy iroda egy piacának (név, szorzó) párjait osztályozza (1X2 / gólszám 2,5 / BTTS).
     * Csak TELJES készletet fogad el (pl. mindhárom 1-X-2 szorzó), és csak ha az iroda árrése
     * hihető: az olyan készlet, amelynek az inverz-összege 1 alatti vagy túl nagy, hibás
     * vagy másik vonalra szóló adat, ezért eldobjuk.
     */
    private fun collect(
        pairs: List<Pair<String, Double>>,
        marketName: String,
        bookmaker: String,
        out: Collected
    ) {
        if (pairs.isEmpty()) return

        val labels = pairs.map { it.first.replace(" ", "").replace(",", ".") }
        val market = marketName.lowercase()

        val i1 = labels.indexOfFirst { it == "home" || it == "1" }
        val iX = labels.indexOfFirst { it == "draw" || it == "x" }
        val i2 = labels.indexOfFirst { it == "away" || it == "2" }
        if (i1 >= 0 && iX >= 0 && i2 >= 0) {
            if (isMainThreeWay(market)) {
                accept(
                    MARKET_1X2,
                    mapOf("1" to pairs[i1].second, "X" to pairs[iX].second, "2" to pairs[i2].second),
                    bookmaker,
                    out
                )
            }
            return
        }

        val overLines = labels.filter { it.startsWith("over") }.mapNotNull { lineOf(it) }.distinct()
        var anyTotals = false
        overLines.forEach { line ->
            val over = labels.indexOfFirst { it.startsWith("over") && lineOf(it) == line }
            val under = labels.indexOfFirst { it.startsWith("under") && lineOf(it) == line }
            if (over >= 0 && under >= 0) {
                anyTotals = true
                if (isPlainTotal(market)) {
                    val kind = if (line == 2.5) MARKET_GOALS else lineKind(line)
                    accept(
                        kind,
                        mapOf("OVER" to pairs[over].second, "UNDER" to pairs[under].second),
                        bookmaker,
                        out
                    )
                }
            }
        }
        if (anyTotals) return

        if (market.contains("double") && !market.contains("&") && !market.contains("half")) {
            val keyed = HashMap<String, Double>()
            labels.forEachIndexed { idx, l ->
                val key = when (l) {
                    "1x", "home/draw", "homeordraw", "homedraw", "1/x" -> "1X"
                    "x2", "draw/away", "draworaway", "drawaway", "x/2" -> "X2"
                    "12", "home/away", "homeoraway", "homeaway", "1/2" -> "12"
                    else -> null
                }
                if (key != null && !keyed.containsKey(key)) keyed[key] = pairs[idx].second
            }
            if (keyed.size == 3) accept(KIND_DC, keyed, bookmaker, out, minSum = 1.95, maxSum = 2.45, maxOdd = 30.0)
            return
        }

        val yes = labels.indexOf("yes")
        val no = labels.indexOf("no")
        if (yes >= 0 && no >= 0 && isBtts(market)) {
            accept(
                MARKET_BTTS,
                mapOf("YES" to pairs[yes].second, "NO" to pairs[no].second),
                bookmaker,
                out
            )
        }
    }

    private fun accept(
        kind: String,
        odds: Map<String, Double>,
        bookmaker: String,
        out: Collected,
        minSum: Double = 0.985,
        maxSum: Double = if (kind == MARKET_1X2) 1.22 else 1.18,
        maxOdd: Double = 80.0
    ) {
        val values = odds.values.toList()
        val sane = values.all { it > 1.01 && it < maxOdd }
        val sum = OddsMath.overround(values)

        if (!sane || sum < minSum || sum > maxSum) {
            out.rejected[kind] = (out.rejected[kind] ?: 0) + 1
            return
        }
        if (out.sets.any { it.kind == kind && it.bookmaker == bookmaker }) return
        out.sets += BookSet(kind, bookmaker, odds)
    }

    private val lineRegex = Regex("""(?<![0-9.])([0-4])\.50?(?![0-9])""")

    /** A támogatott gólvonal (0,5 / 1,5 / 2,5 / 3,5 / 4,5) a szövegből; null, ha nincs ilyen. */
    private fun lineOf(text: String): Double? =
        lineRegex.find(text.replace(',', '.'))?.groupValues?.get(1)?.toIntOrNull()?.let { it + 0.5 }

    private fun lineKind(line: Double): String = "GL" + String.format(java.util.Locale.US, "%.1f", line)

    private val line25Regex = Regex("""(?<![0-9.])2\.50?(?![0-9])""")

    /** Pontosan a 2,5-ös vonal (a 12,5 vagy a 2,25 nem az). */
    private fun isLine25(text: String): Boolean =
        line25Regex.containsMatchIn(text.replace(',', '.'))

    private fun isMainThreeWay(market: String): Boolean =
        listOf(
            "handicap", "asian", "double", "no bet", "exact", "correct", "margin", "qualif",
            "&", "european", "both teams", "btts", "total", "over"
        ).none { market.contains(it) }

    private fun isPlainTotal(market: String): Boolean =
        listOf(
            "team", "handicap", "exact", "range", "winning", "multi", "&", "odd/even", "odd even"
        ).none { market.contains(it) }

    private fun isBtts(market: String): Boolean =
        (market.contains("both") || market.contains("btts") || market.contains("score")) &&
            listOf(
                "&", " and ", "result", "total", "over", "+", "correct", "exact",
                "first", "last", "to win"
            ).none { market.contains(it) }

    /** A Pinnacle az éles (sharp) piac: a konszenzusban nagyobb súllyal számít. */
    private fun isSharp(bookmaker: String): Boolean {
        val n = bookmaker.lowercase()
        return n.contains("pinn") || n.startsWith("pncl")
    }

    /**
     * A használható készletekből kimenetelenként: kiugró szorzók szűrése a medián körüli sávval,
     * a megmaradtakból átlag / legjobb, és az irodánként margin-mentesített esélyek mediánja
     * (a Pinnacle kétszeres súllyal) adja a konszenzus-valószínűséget.
     */
    private fun buildOddsInfo(collected: Collected, isLive: Boolean): OddsInfo? {
        if (collected.sets.isEmpty()) return null

        val bookmakers = collected.sets.map { it.bookmaker }.distinct().size

        val markets = listOf(MARKET_1X2, MARKET_GOALS, MARKET_BTTS).mapNotNull { kind ->
            val sets = collected.sets.filter { it.kind == kind }
            if (sets.isEmpty()) return@mapNotNull null

            val labels = when (kind) {
                MARKET_1X2 -> listOf("1", "X", "2")
                MARKET_GOALS -> listOf("OVER", "UNDER")
                else -> listOf("YES", "NO")
            }

            val fairBySet: List<List<Double>> = sets.map { s ->
                OddsMath.devigPower(labels.map { l -> s.odds.getValue(l) })
            }
            val medianFair: List<Double> = labels.indices.map { i ->
                OddsMath.median(fairBySet.map { f -> f[i] })
            }
            val sharpIndex = sets.indexOfFirst { isSharp(it.bookmaker) }
            val sharpFair: List<Double>? = if (sharpIndex >= 0) fairBySet[sharpIndex] else null

            val mixed: List<Double> = labels.indices.map { i ->
                if (sharpFair != null) 0.5 * sharpFair[i] + 0.5 * medianFair[i] else medianFair[i]
            }
            val mixedSum = mixed.sum()
            val fair: List<Double> = mixed.map { if (mixedSum > 0) it / mixedSum else 0.0 }

            val outcomes = labels.mapIndexed { i, label ->
                val entries: List<Pair<String, Double>> =
                    sets.map { s -> s.bookmaker to s.odds.getValue(label) }
                val median = OddsMath.median(entries.map { e -> e.second })

                val kept = if (entries.size >= 3) {
                    entries.filter { e -> OddsMath.withinBand(e.second, median) }
                } else {
                    entries
                }
                val usable = if (kept.isEmpty()) entries else kept

                val best = usable.maxByOrNull { e -> e.second } ?: entries.first()
                val support = usable.count { e ->
                    e.first != best.first && abs(e.second / best.second - 1.0) <= 0.06
                }

                OddsOutcome(
                    label = displayLabel(kind, label),
                    average = usable.map { e -> e.second }.average(),
                    best = best.second,
                    bestBookmaker = best.first,
                    probability = fair[i],
                    median = median,
                    bookmakerCount = usable.size,
                    droppedCount = entries.size - usable.size,
                    bestSupport = support,
                    sharpProbability = sharpFair?.get(i)
                )
            }

            val margin = OddsMath.median(
                sets.map { s -> OddsMath.overround(labels.map { l -> s.odds.getValue(l) }) }
            ) - 1.0

            OddsMarket(
                title = when (kind) {
                    MARKET_1X2 -> "Mérkőzés kimenetele (1X2)"
                    MARKET_GOALS -> "Gólok száma (2,5)"
                    else -> "Mindkét csapat szerez gólt"
                },
                outcomes = outcomes,
                margin = margin.coerceAtLeast(0.0),
                rejectedSets = collected.rejected[kind] ?: 0
            )
        }

        if (markets.isEmpty()) return null
        return OddsInfo(
            isLive = isLive,
            bookmakerCount = bookmakers,
            markets = markets,
            extraMarkets = buildExtraMarkets(collected) + buildPartMarkets(collected)
        )
    }

    /** Kétesélyes és gólvonalak: a fő piacoktól külön lista (csak a szelvény-építéshez). */
    private fun buildExtraMarkets(collected: Collected): List<OddsMarket> {
        val order = listOf(KIND_DC, "GL0.5", "GL1.5", "GL3.5", "GL4.5")
        return order.mapNotNull { kind ->
            val sets = collected.sets.filter { it.kind == kind }
            if (sets.isEmpty()) return@mapNotNull null

            val dc = kind == KIND_DC
            val keys = if (dc) listOf("1X", "X2", "12") else listOf("OVER", "UNDER")
            val total = if (dc) 2.0 else 1.0
            val line = if (dc) "" else kind.removePrefix("GL").replace('.', ',')
            val labels = if (dc) {
                listOf(BetMarkets.DC_HOME, BetMarkets.DC_AWAY, BetMarkets.DC_NO_DRAW)
            } else {
                listOf("Több mint $line", "Kevesebb mint $line")
            }

            val fairBySet = sets.map { s ->
                val inv = keys.map { k -> 1.0 / s.odds.getValue(k) }
                val sum = inv.sum()
                inv.map { it / sum * total }
            }
            val medianFair = keys.indices.map { i -> OddsMath.median(fairBySet.map { f -> f[i] }) }
            val fairSum = medianFair.sum()
            val fair = medianFair.map { if (fairSum > 0) it / fairSum * total else 0.0 }

            val outcomes = keys.mapIndexed { i, key ->
                val entries = sets.map { s -> s.bookmaker to s.odds.getValue(key) }
                val median = OddsMath.median(entries.map { e -> e.second })
                val kept = if (entries.size >= 3) {
                    entries.filter { e -> OddsMath.withinBand(e.second, median) }
                } else {
                    entries
                }
                val usable = if (kept.isEmpty()) entries else kept
                val best = usable.maxByOrNull { e -> e.second } ?: entries.first()
                val support = usable.count { e ->
                    e.first != best.first && abs(e.second / best.second - 1.0) <= 0.06
                }
                OddsOutcome(
                    label = labels[i],
                    average = usable.map { e -> e.second }.average(),
                    best = best.second,
                    bestBookmaker = best.first,
                    probability = fair[i],
                    median = median,
                    bookmakerCount = usable.size,
                    droppedCount = entries.size - usable.size,
                    bestSupport = support
                )
            }

            val margin = OddsMath.median(
                sets.map { s -> keys.sumOf { k -> 1.0 / s.odds.getValue(k) } / total }
            ) - 1.0

            OddsMarket(
                title = if (dc) BetMarkets.DOUBLE_CHANCE else BetMarkets.LINE_PREFIX + line,
                outcomes = outcomes,
                margin = margin.coerceAtLeast(0.0),
                rejectedSets = collected.rejected[kind] ?: 0
            )
        }
    }

    private fun displayLabel(market: String, label: String): String =
        when (market) {
            MARKET_1X2 -> when (label) {
                "1" -> "Hazai"
                "X" -> "Döntetlen"
                else -> "Vendég"
            }
            MARKET_GOALS -> if (label == "OVER") "Több mint 2,5" else "Kevesebb mint 2,5"
            else -> if (label == "YES") "Igen" else "Nem"
        }

    private companion object {
        const val BASE = "https://statpal.io/api/v2/soccer"
        const val PRE_TTL_MS = 10 * 60 * 1000L
        const val LIVE_TTL_MS = 30 * 1000L
        const val LEAGUE_ODDS_TTL_MS = 15 * 60 * 1000L
        const val FAILED_LEAGUE_BLOCK_MS = 5 * 60 * 1000L

        const val MARKET_1X2 = "1X2"
        const val MARKET_GOALS = "GOALS"
        const val MARKET_BTTS = "BTTS"
        const val KIND_DC = "DC"
    }
}
