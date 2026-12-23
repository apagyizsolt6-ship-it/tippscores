package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.LeaguePlayerStat
import com.example.tippscores.data.model.MatchLineup
import com.example.tippscores.domain.HistoryNames
import com.example.tippscores.domain.LegParts
import com.example.tippscores.domain.LineupImpact
import com.example.tippscores.domain.TeamRatings
import com.example.tippscores.domain.TeamStatPriors

/**
 * A kezdőcsapat-korrekció eredménye tippenként (a szelvényen a „Kezdők: 58% → 55%” címkéhez), és a közös számítás,
 * amit a kezdőcsapat-figyelő és a meccsoldal is használ.
 */
object LineupImpactStore {

    private const val PREFS = "tippscores_lineup_impact"
    private const val MAX = 300

    private fun key(matchId: String, market: String, outcome: String) = "$matchId|$market|$outcome"

    /** A tipp esélye a kezdők előtt és után (null, ha nincs adat). */
    fun get(context: Context, matchId: String, market: String, outcome: String): Pair<Double, Double>? {
        val v = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(matchId, market, outcome), null) ?: return null
        val p = v.split("|").mapNotNull { it.toDoubleOrNull() }
        return if (p.size == 2) p[0] to p[1] else null
    }

    /** Igaz, ha a meccsre már van kiszámolt kezdőcsapat-hatás (akkor is, ha nem változott semmi). */
    fun checked(context: Context, matchId: String): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("done|$matchId", false)

    fun save(context: Context, matchId: String, values: List<Triple<String, String, Pair<Double, Double>>>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val e = prefs.edit()
        if (prefs.all.size > MAX) e.clear()
        e.putBoolean("done|$matchId", true)
        values.forEach { (m, o, p) -> e.putString(key(matchId, m, o), "${p.first}|${p.second}") }
        e.apply()
    }

    /** Egy csapat keretének játékosai a bajnoki statisztikából (azonosító vagy név alapján). */
    fun squad(players: List<LeaguePlayerStat>, teamId: String?, team: String): List<LineupImpact.Player> {
        val n = HistoryNames.normalize(team)
        return players.filter { p -> (teamId != null && p.teamId == teamId) || HistoryNames.normalize(p.teamName) == n }
            .map { LineupImpact.Player(it.playerId, it.name, it.goals, it.assists, it.appearances) }
    }

    /**
     * A teljes számítás: hiányzó kulcsemberek, új várható gólok. A meccs előtti várható gólok a szezon csapaterejéből jönnek
     * (ha nincs, a bajnoki átlagból). null, ha nincs megerősített kezdő vagy játékosadat.
     */
    fun compute(
        context: Context, leagueId: String?, home: String, away: String, homeId: String?, awayId: String?,
        homeLineup: MatchLineup, awayLineup: MatchLineup, players: List<LeaguePlayerStat>
    ): LineupImpact.Result? {
        if (homeLineup.isProjected || awayLineup.isProjected) return null
        if (homeLineup.startingPlayers.size < 11 || awayLineup.startingPlayers.size < 11 || players.isEmpty()) return null
        try { TeamStatsStore.ensureLoaded(context.applicationContext) } catch (_: Exception) { }
        val records = TeamStatPriors.get(leagueId)?.league?.records.orEmpty()
        val table = TeamRatings.fromRecords(records, System.currentTimeMillis())
        val e = table?.expect(homeId, home, awayId, away)
        val lh = e?.home ?: table?.homeAvg ?: 1.45
        val la = e?.away ?: table?.awayAvg ?: 1.15
        val hs = LineupImpact.missing(squad(players, homeId, home), homeLineup.startingPlayers.map { it.id to it.name }, lh)
        val aws = LineupImpact.missing(squad(players, awayId, away), awayLineup.startingPlayers.map { it.id to it.name }, la)
        return LineupImpact.apply(hs, aws, lh, la)
    }

    /** A szelvényeid tippjei erre a meccsre: esély előtte és utána (gólos tippeknél). */
    fun legChanges(legs: List<SlipLeg>, r: LineupImpact.Result): List<Pair<SlipLeg, LineupImpact.Change>> =
        legs.distinctBy { it.market + "|" + it.outcome }.mapNotNull { l ->
            val parts = LegParts.fullTime(l.market, l.outcome) ?: return@mapNotNull null
            LineupImpact.change(l.outcome, parts, r)?.let { l to it }
        }
}
