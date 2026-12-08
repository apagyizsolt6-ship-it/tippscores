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

        val byMatch = openLegs.groupBy { it.matchId }
        val state = app.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)

        // A pending meccsek kezdési ideje a mai listából (egy kérés)
        val soon = HashMap<String, Int>()
        try {
            val daily = NetworkModule.statpalApi.getDailyMatches(0, key)
            daily.data?.leagues.orEmpty().flatMap { it.matches.orEmpty() }.forEach { m ->
                val id = m.mainId?.takeIf { it.isNotBlank() } ?: return@forEach
                if (id !in byMatch || state.getBoolean("done_$id", false)) return@forEach
                val minutes = KickoffTime.minutesUntilUtc(m.status?.trim().orEmpty()) ?: return@forEach
                if (minutes <= WINDOW_MIN) soon[id] = minutes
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

            if (confirmed) notify(app, id, sample, legs, missingText)
        }
    }

    private fun notify(context: Context, matchId: String, sample: SlipLeg, legs: List<SlipLeg>, missing: List<String>) {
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
            append("\n🎟 Szelvényeden: ")
            append(legs.distinctBy { it.outcome }.joinToString(", ") { MyMatches.legText(it) })
        }
        NotificationHelper.showReminderNotification(context, ("lineup$matchId").hashCode(), title, text)
    }
}
