package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.repository.MatchDetailsRepository
import com.example.tippscores.domain.KickoffTime
import com.example.tippscores.domain.LineupDiff
import kotlinx.coroutines.CancellationException

/**
 * Kezdőcsapat-figyelő: a nyitott szelvények meccseire, a kezdés előtt kb. 80 percen belül lekéri az
 * összeállítást. A várható tizenegyet megjegyzi, és a megerősített összeállításnál egyszer értesít:
 * ki marad ki a várhatóból. Háttérből, a 15 percenkénti ellenőrzésből fut.
 */
object LineupWatcher {

    private const val STATE_PREFS = "tippscores_lineup_watch"

    /** Ennyi percen belül kezdődő meccsek összeállítását kérdezzük. */
    private const val WINDOW_MIN = 80

    private const val SEP = "|"

    suspend fun run(context: Context) {
        val app = context.applicationContext
        val prefs = ApiPreferences(app)
        if (!prefs.slipNotify) return
        val key = prefs.statpalApiKey.trim()
        if (key.isEmpty() || ApiUsageStats.overBudget(app)) return

        val openLegs = SlipStore(app).slips()
            .filter { it.status == SlipStatus.OPEN }
            .flatMap { slip -> slip.legs.filter { it.won == null } }
        if (openLegs.isEmpty()) return

        val byMatch = openLegs.groupBy { com.example.tippscores.domain.MatchIds.feedId(it.matchId) }
        val state = app.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)

        // A pending meccsek kezdési ideje a mai listából (egy kérés)
        val soon = HashMap<String, Int>()
        val leagueOf = HashMap<String, String?>()
        try {
            val daily = NetworkModule.statpalApi.getDailyMatches(0, key)
            daily.data?.leagues.orEmpty().forEach { l ->
                l.matches.orEmpty().forEach { m ->
                    val id = m.mainId?.takeIf { it.isNotBlank() } ?: return@forEach
                    if (id !in byMatch || state.getBoolean("done_$id", false)) return@forEach
                    // a StatPal azonosítója néha több meccsé is: csak a mi meccsünk kezdési ideje számít
                    if (byMatch[id].orEmpty().none { NotifyScope.sameTeams(it.homeTeam, it.awayTeam, m.home?.name.orEmpty(), m.away?.name.orEmpty()) }) return@forEach
                    val minutes = KickoffTime.minutesUntilUtc(m.status?.trim().orEmpty()) ?: return@forEach
                    if (minutes <= WINDOW_MIN) { soon[id] = minutes; leagueOf[id] = l.id }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("LineupWatcher", e)
            return
        }
        if (soon.isEmpty()) return

        val repository = MatchDetailsRepository { prefs.statpalApiKey }
        for (id in soon.keys) {
            val legs = byMatch[id].orEmpty()
            val sample = legs.firstOrNull() ?: continue
            val fetched = try {
                repository.fetchLineupPair(id, sample.homeTeam, sample.awayTeam)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("LineupWatcher", e)
                null
            }
            val pair = fetched ?: continue

            val sides = listOf(
                Triple("home", sample.homeTeam, pair.first),
                Triple("away", sample.awayTeam, pair.second)
            )
            val editor = state.edit()
            var confirmed = true
            val missingText = ArrayList<String>()
            for ((sideKey, teamName, lineup) in sides) {
                val names = lineup.startingPlayers.map { it.name }
                if (names.size < 11) {
                    confirmed = false
                    continue
                }
                val projectedKey = "proj_${id}_$sideKey"
                if (lineup.isProjected) {
                    confirmed = false
                    if (!state.contains(projectedKey)) editor.putString(projectedKey, names.joinToString(SEP))
                } else {
                    val stored = state.getString(projectedKey, null)?.split(SEP).orEmpty()
                    val missing = LineupDiff.missing(stored, names)
                    if (missing.isNotEmpty()) missingText.add("$teamName: " + missing.joinToString(", "))
                }
            }
            if (confirmed) editor.putBoolean("done_$id", true)
            editor.apply()

            if (confirmed) {
                // Kezdőcsapat-korrekció: a hiányzó kulcsemberek hatása a tippjeid esélyére
                val changes = try {
                    impact(app, prefs, leagueOf[id], sample, legs, pair)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("LineupWatcher", e)
                    emptyList()
                }
                notify(app, id, sample, legs, missingText, changes)
            }
        }
    }

    /** A tippek esélyének változása a kezdők miatt; elmenti a szelvény címkéihez is. */
    private suspend fun impact(
        app: Context, prefs: ApiPreferences, leagueId: String?, sample: SlipLeg, legs: List<SlipLeg>,
        pair: Pair<com.example.tippscores.data.model.MatchLineup, com.example.tippscores.data.model.MatchLineup>
    ): List<String> {
        val players = com.example.tippscores.data.repository.TeamProfileRepository { prefs.statpalApiKey }.fetchLeagueStats(leagueId)?.players.orEmpty()
        val r = com.example.tippscores.data.local.LineupImpactStore.compute(app, leagueId, sample.homeTeam, sample.awayTeam, null, null, pair.first, pair.second, players) ?: return emptyList()
        val changes = com.example.tippscores.data.local.LineupImpactStore.legChanges(legs, r)
        com.example.tippscores.data.local.LineupImpactStore.save(app, sample.matchId, changes.map { (l, c) -> Triple(l.market, l.outcome, c.before to c.after) })
        if (!prefs.lineupImpactNotify) return emptyList()
        val who = (r.home.missing.map { it.name } + r.away.missing.map { it.name }).take(3)
        return changes.filter { com.example.tippscores.domain.LineupImpact.notable(it.second) }.map { (l, c) ->
            (if (who.isNotEmpty()) who.joinToString(", ") + " nem kezd. " else "") +
                "A „${l.outcome}” tipped esélye ${Math.round(c.before * 100)}%-ról ${Math.round(c.after * 100)}%-ra " +
                (if (c.delta < 0) "csökkent." else "nőtt.")
        }
    }

    private fun notify(context: Context, matchId: String, sample: SlipLeg, legs: List<SlipLeg>, missing: List<String>, changes: List<String> = emptyList()) {
        val title = "📋 Kezdőcsapat: ${sample.homeTeam} – ${sample.awayTeam}"
        val text = buildString {
            append("Megerősített összeállítás. ")
            if (missing.isEmpty()) {
                append("Nincs változás a várható tizenegyhez képest.")
            } else {
                append("Kimarad a várhatóból – ")
                append(missing.joinToString("; "))
                append(".")
            }
            if (changes.isNotEmpty()) {
                append("\n📉 ")
                append(changes.joinToString("\n"))
            }
            append("\n🎟 Szelvényeden: ")
            append(legs.distinctBy { it.outcome }.joinToString(", ") { MyMatches.legText(it) })
        }
        NotificationHelper.showReminderNotification(context, ("lineup$matchId").hashCode(), title, text)
    }
}
