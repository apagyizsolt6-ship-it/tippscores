package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.KickoffClock
import com.example.tippscores.data.local.StandingsDiskCache
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.domain.MatchStatRecord
import com.example.tippscores.domain.PastMatch
import com.example.tippscores.domain.PastParser
import com.example.tippscores.domain.ReadLeg
import com.example.tippscores.domain.SeasonParser
import com.example.tippscores.domain.SlipReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException

/**
 * Régi meccsek eredménye a bajnokság szezonjából. A szelvényen nincs rajta a bajnokság, ezért előbb a két csapat neve alapján
 * keresi meg a tárolt tabellákban és a mostani napok meccslistáiban, aztán csak azt az egy-két szezont tölti le, amelyik kell.
 */
internal class PastMatchService(context: Context, private val day: suspend (Int) -> List<Match>) {
    private val app = context.applicationContext
    private val key = ApiPreferences(app).statpalApiKey.trim()

    /** Bajnokság → a csapatai, illetve a bajnokság neve az appban. */
    private val teams = HashMap<String, MutableSet<String>>()
    private val names = HashMap<String, Pair<String, String>>()
    private var daysRead = 0

    var failed = false
        private set

    /** Az összes átnézett meccs, a kézi kereséshez. */
    val pool = ArrayList<Match>()

    init {
        StandingsDiskCache.all(app).forEach { (id, rows) -> teams.getOrPut(id) { HashSet() } += rows.map { it.team } }
    }

    private suspend fun readMoreDays(leg: ReadLeg) {
        // A mai naptól kifelé haladva, egy hétig mindkét irányban
        val order = listOf(0) + (1..7).flatMap { listOf(-it, it) }
        while (daysRead < order.size && !known(leg)) {
            day(order[daysRead++]).forEach { m ->
                val id = m.leagueId?.takeIf { it.isNotBlank() } ?: return@forEach
                teams.getOrPut(id) { HashSet() } += listOf(m.homeTeam, m.awayTeam)
                names[id] = m.leagueName to m.leagueCountry
            }
        }
    }

    private fun known(leg: ReadLeg) = (listOf(leg.home to leg.away) + leg.splits).any { (h, a) -> PastParser.hasBoth(h, a, teams) }

    suspend fun find(leg: ReadLeg): SlipReader.Found<Match> {
        val date = leg.day
        if (date == null || key.isEmpty()) return SlipReader.Found(null, false, emptyList())
        readMoreDays(leg)
        val leagues = (listOf(leg.home to leg.away) + leg.splits).flatMap { (h, a) -> PastParser.leaguesFor(h, a, teams) }.distinct().take(MAX_LEAGUES)
        var best: SlipReader.Found<Match>? = null
        for (id in leagues) {
            val list = onDay(id, date).map { toMatch(it) }
            pool += list
            val f = SlipReader.find(leg, list.map { m ->
                SlipReader.Candidate(m, listOf(m.homeTeam, TeamNames.display(m.homeTeam)), listOf(m.awayTeam, TeamNames.display(m.awayTeam)), SlipScanner.minuteOf(m))
            })
            if (f.sure) return f
            if (best?.item == null && f.item != null) best = f
        }
        return best ?: SlipReader.Found(null, false, emptyList())
    }

    private val local = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    /** A bajnokság meccsei a megadott helyi napon. */
    private suspend fun onDay(league: String, date: String): List<PastMatch> {
        fun List<PastMatch>.that() = filter { local.format(Date(it.at)) == date }
        val all = try {
            SeasonHistoryService.seasonsFor(key)[league].orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("PastMatchService", e)
            emptyList()
        }
        for (season in PastParser.seasonsFor(all, date).take(2)) {
            season(league, season, season == all.firstOrNull())?.that()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        if (all.isEmpty()) season(league, "", true)?.that()?.takeIf { it.isNotEmpty() }?.let { return it }
        // Ha a szezon nem jön le, a napi részletes végpontból is kiderülhet az eredmény
        return load("$BASE/$league/matches/stats?date=" + dotted(date), league, "$league|$date")?.that().orEmpty()
    }

    private suspend fun season(league: String, name: String, newest: Boolean): List<PastMatch>? {
        val id = "$league|$name"
        val plain = "$BASE/$league/matches"
        val exact = if (name.isEmpty()) plain else plain + "?season=" + SeasonParser.queryName(name)
        return load(exact, league, id) ?: if (newest && name.isNotEmpty()) load(plain, league, id) else null
    }

    private suspend fun load(url: String, league: String, id: String): List<PastMatch>? {
        synchronized(cache) { cache[id] }?.let { return it }
        return try {
            val json = ApiCallBreakdown.tag("Régi szelvény: eredmények") { NetworkModule.statpalMatchDetailsApi.getDetails(url, key) }
            PastParser.parse(json, league).takeIf { it.isNotEmpty() }?.also { synchronized(cache) { cache[id] = it } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("PastMatchService", e)
            failed = true
            null
        }
    }

    private val half = HashMap<String, PastMatch>()

    private fun toMatch(p: PastMatch): Match {
        KickoffClock.put(p.id, p.at)
        half[p.id] = p
        val (league, country) = names[p.leagueId] ?: ("" to "")
        return Match(
            id = p.id, leagueName = league, leagueCountry = country, leagueId = p.leagueId, homeTeam = p.home, homeTeamId = p.homeId, homeTeamLogo = "", awayTeam = p.away, awayTeamId = p.awayId,
            awayTeamLogo = "", homeScore = p.homeGoals, awayScore = p.awayGoals, status = "Vége", isLive = false, tipPrediction = null, tipConfidence = null
        )
    }

    /** A szöglet-, lap- és félidős tippekhez szükséges adatok egy befejezett meccsről; null, ha nincs. */
    suspend fun record(m: Match): MatchStatRecord? {
        val league = m.leagueId?.takeIf { it.isNotBlank() } ?: return null
        val at = KickoffClock.get(m.id) ?: return null
        val utc = SimpleDateFormat("dd.MM.yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(at))
        val list = synchronized(stats) { stats["$league|$utc"] } ?: MatchDetailsRepository { key }.fetchLeagueStatRecords(league, utc)?.also { synchronized(stats) { stats["$league|$utc"] = it } }
        val r = list.orEmpty().firstOrNull { it.matchId == m.id } ?: list.orEmpty().firstOrNull { SlipReader.likeness(it.homeName, m.homeTeam) >= 0.8 && SlipReader.likeness(it.awayName, m.awayTeam) >= 0.8 }
        val p = half[m.id]
        if (r == null && p?.htHome == null) return null
        return (r ?: MatchStatRecord(matchId = m.id, homeId = "", homeName = "", awayId = "", awayName = "")).let { if (p?.htHome != null && p.htAway != null) it.copy(htHome = p.htHome, htAway = p.htAway) else it }
    }

    private fun dotted(date: String) = date.split("-").reversed().joinToString(".")

    private companion object {
        const val BASE = "https://statpal.io/api/v2/soccer/leagues"
        const val MAX_LEAGUES = 4

        /** A letöltött szezonok az app bezárásáig megmaradnak, így a következő régi szelvény már alig kér adatot. */
        val cache = object : LinkedHashMap<String, List<PastMatch>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<PastMatch>>?) = size > 12
        }
        val stats = HashMap<String, List<MatchStatRecord>>()
    }
}
