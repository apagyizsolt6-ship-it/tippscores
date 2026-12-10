package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.domain.LeagueProfileSet
import com.example.tippscores.domain.LeagueProfiles
import com.example.tippscores.domain.MatchPredictor
import com.example.tippscores.domain.ModelPrediction
import com.example.tippscores.domain.TrustLearner
import com.example.tippscores.domain.TrustWeights
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Egy meccs modell- és piaci valószínűségei a kezdés előtt, majd a tényleges eredmény.
 * A -1 érték = nincs adat. Ebből tanulja meg az app, mennyire érdemes hinni a modellnek.
 */
data class CalibrationEntry(
    val matchId: String,
    val league: String = "",
    val createdAt: Long,
    val pH: Double = -1.0,
    val pD: Double = -1.0,
    val pA: Double = -1.0,
    val pOver: Double = -1.0,
    val pBtts: Double = -1.0,
    val qH: Double = -1.0,
    val qD: Double = -1.0,
    val qA: Double = -1.0,
    val qOver: Double = -1.0,
    val qBtts: Double = -1.0,
    val finalHome: Int? = null,
    val finalAway: Int? = null,
    /** A bajnokság azonosítója (a bajnokságonkénti tanuláshoz). */
    val leagueId: String = "",
    /** A modell hangolás előtti várható góljai (a liga-profilhoz). */
    val rawH: Double = -1.0,
    val rawA: Double = -1.0,
    /** Mely adatforrásra épült a jóslat (bitmaszk, lásd SourceReport); null = régi bejegyzés. */
    val src: Int? = null,
    /** Hány napja játszott utoljára a hazai / vendég csapat a jóslat idején (null = nem ismert). */
    val restH: Int? = null,
    val restA: Int? = null
) {
    val isSettled: Boolean get() = finalHome != null && finalAway != null
}

class CalibrationLogStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<CalibrationEntry> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<CalibrationEntry>>() {}.type
            val list: List<CalibrationEntry>? = gson.fromJson(raw, type)
            list.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Több meccs mentése egyszerre (a le nem zárt bejegyzés a legfrissebb adatra íródik át). */
    fun recordAll(items: List<Triple<Match, ModelPrediction, OddsInfo>>) {
        if (items.isEmpty()) return

        val map = LinkedHashMap<String, CalibrationEntry>()
        all().forEach { map[it.matchId] = it }
        val now = System.currentTimeMillis()

        for ((match, prediction, odds) in items) {
            val old = map[match.id]
            if (old != null && old.isSettled) continue

            fun market(title: String, label: String): Double =
                odds.markets.firstOrNull { it.title.contains(title) }
                    ?.outcomes?.firstOrNull { it.label == label }
                    ?.probability?.takeIf { it > 0.0 } ?: -1.0

            map[match.id] = CalibrationEntry(
                matchId = match.id,
                league = match.leagueName,
                createdAt = old?.createdAt ?: now,
                pH = prediction.homeWin,
                pD = prediction.draw,
                pA = prediction.awayWin,
                pOver = prediction.over25,
                pBtts = prediction.bothTeamsScore,
                qH = market("1X2", "Hazai"),
                qD = market("1X2", "Döntetlen"),
                qA = market("1X2", "Vendég"),
                qOver = market("Gólok", "Több mint 2,5"),
                qBtts = market("Mindkét", "Igen"),
                leagueId = match.leagueId.orEmpty(),
                rawH = prediction.rawExpectedHome,
                rawA = prediction.rawExpectedAway,
                src = com.example.tippscores.domain.SourceReport.mask(prediction),
                restH = prediction.restHome,
                restA = prediction.restAway
            )
        }

        var list = map.values.toList()
        if (list.size > MAX_ENTRIES) {
            val drop = list.size - MAX_ENTRIES
            val oldSettled = list.filter { it.isSettled }.sortedBy { it.createdAt }
                .take(drop).map { it.matchId }.toSet()
            list = list.filter { it.matchId !in oldSettled }
        }
        write(list)
    }

    fun settleFrom(matches: List<Match>): Boolean {
        val current = all()
        if (current.none { !it.isSettled }) return false

        var changed = false
        val updated = current.map { entry ->
            if (entry.isSettled) return@map entry
            val m = matches.firstOrNull { it.id == entry.matchId } ?: return@map entry
            val h = m.homeScore
            val a = m.awayScore
            if (!TipStore.isFinishedStatus(m.status) || h == null || a == null) return@map entry
            changed = true
            entry.copy(finalHome = h, finalAway = a)
        }
        if (changed) write(updated)
        return changed
    }

    /** A lezárt meccsekből tanult modell-súlyok. */
    fun learn(): TrustWeights = TrustLearner.learn(all())

    /** A lezárt meccsekből tanult második réteg a piac fölött (kitartott mintán ellenőrizve). */
    fun learnStack(tips: List<LoggedValueTip> = emptyList()): com.example.tippscores.domain.StackModel =
        com.example.tippscores.domain.StackLearner.learn(all(), tips)

    /** A lezárt meccsekből tanult bajnokság-profilok (a jelenlegi globális hangoláshoz képest). */
    fun leagueProfiles(): LeagueProfileSet =
        LeagueProfiles.build(all(), MatchPredictor.calibration)

    private fun write(list: List<CalibrationEntry>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    companion object {
        const val PREFS = "tippscores_calibration_log"
        private const val KEY = "entries"
        private const val MAX_ENTRIES = 1500
    }
}
