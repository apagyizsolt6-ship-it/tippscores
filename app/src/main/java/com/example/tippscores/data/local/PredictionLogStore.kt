package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.ModelPrediction
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * A modell meccs ELŐTT készült jóslata + (a meccs végén) a valós eredmény.
 * Csak a kezdés előtt mentjük, hogy az értékelés ne legyen elfogult.
 */
data class LoggedPrediction(
    val matchId: String,
    val homeTeam: String,
    val awayTeam: String,
    val league: String = "",
    val pHome: Double,
    val pDraw: Double,
    val pAway: Double,
    val expectedHome: Double,
    val expectedAway: Double,
    val over25: Double,
    val btts: Double,
    val topHome: Int,
    val topAway: Int,
    val createdAt: Long,
    val finalHome: Int? = null,
    val finalAway: Int? = null,
    // A hangolás előtti várható gólok (régi bejegyzéseknél null: ilyenkor expectedHome/Away)
    val rawHome: Double? = null,
    val rawAway: Double? = null
) {
    val isSettled: Boolean get() = finalHome != null && finalAway != null

    /** 0 = hazai, 1 = döntetlen, 2 = vendég: a modell legvalószínűbb kimenetele. */
    val predictedOutcome: Int
        get() = when {
            pHome >= pDraw && pHome >= pAway -> 0
            pAway >= pDraw -> 2
            else -> 1
        }

    val actualOutcome: Int?
        get() {
            val h = finalHome ?: return null
            val a = finalAway ?: return null
            return if (h > a) 0 else if (h == a) 1 else 2
        }

    val outcomeHit: Boolean? get() = actualOutcome?.let { it == predictedOutcome }

    val exactHit: Boolean?
        get() {
            val h = finalHome ?: return null
            val a = finalAway ?: return null
            return h == topHome && a == topAway
        }

    val overHit: Boolean?
        get() {
            val h = finalHome ?: return null
            val a = finalAway ?: return null
            return ((h + a) > 2) == (over25 >= 0.5)
        }

    val bttsHit: Boolean?
        get() {
            val h = finalHome ?: return null
            val a = finalAway ?: return null
            return ((h > 0 && a > 0)) == (btts >= 0.5)
        }

    /** Többosztályos Brier-pontszám: 0 = tökéletes, 2 = a lehető legrosszabb. */
    val brier: Double?
        get() {
            val actual = actualOutcome ?: return null
            val probs = listOf(pHome, pDraw, pAway)
            return probs.indices.sumOf { i ->
                val target = if (i == actual) 1.0 else 0.0
                (probs[i] - target) * (probs[i] - target)
            }
        }

    /** A modell által a legvalószínűbbnek tartott kimenetel valószínűsége. */
    val topProbability: Double get() = maxOf(pHome, pDraw, pAway)
}

/** Egy kalibrációs sáv: a modell magabiztossága vs. a tényleges találati arány. */
data class CalibrationBucket(
    val label: String,
    val count: Int,
    val averageConfidence: Double,
    val hitRate: Double
)

data class ModelReport(
    val settled: Int,
    val pending: Int,
    val outcomeAccuracy: Double,
    val exactAccuracy: Double,
    val overAccuracy: Double,
    val bttsAccuracy: Double,
    val brier: Double,
    /** Egy "mindig 1/3-1/3-1/3" tipp Brier-pontszáma: ennél jobbnak kell lennie a modellnek. */
    val baselineBrier: Double,
    val buckets: List<CalibrationBucket>,
    val recent: List<LoggedPrediction>
)

class PredictionLogStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val gson = Gson()

    fun all(): List<LoggedPrediction> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            JsonMemo.get("predlog", raw) {
                val type = object : TypeToken<List<LoggedPrediction>>() {}.type
                val list: List<LoggedPrediction>? = gson.fromJson(raw, type)
                list.orEmpty()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Elmenti (vagy frissíti) a meccs jóslatát, ha az még nincs lezárva. */
    fun log(match: Match, prediction: ModelPrediction) {
        val top = prediction.topScores.firstOrNull()
        val entry = LoggedPrediction(
            matchId = match.id,
            homeTeam = match.homeTeam,
            awayTeam = match.awayTeam,
            league = match.leagueName,
            pHome = prediction.homeWin,
            pDraw = prediction.draw,
            pAway = prediction.awayWin,
            expectedHome = prediction.expectedHomeGoals,
            expectedAway = prediction.expectedAwayGoals,
            over25 = prediction.over25,
            btts = prediction.bothTeamsScore,
            topHome = top?.homeGoals ?: 1,
            topAway = top?.awayGoals ?: 1,
            createdAt = System.currentTimeMillis(),
            rawHome = prediction.rawExpectedHome,
            rawAway = prediction.rawExpectedAway
        )

        val current = all()
        val existing = current.firstOrNull { it.matchId == match.id }
        if (existing != null && existing.isSettled) return

        val updated = (current.filterNot { it.matchId == match.id } + entry)
            .sortedByDescending { it.createdAt }
            .take(MAX_ENTRIES)
        write(updated)
    }

    /** A lezárult meccsek eredményét beírja a naplóba. Igaz, ha változott valami. */
    fun settleFrom(matches: List<Match>): Boolean {
        val current = all()
        if (current.none { !it.isSettled }) return false

        var changed = false
        val updated = current.map { entry ->
            if (entry.isSettled) return@map entry
            val match = matches.firstOrNull { it.id == entry.matchId } ?: return@map entry
            val home = match.homeScore
            val away = match.awayScore
            if (!TipStore.isFinishedStatus(match.status) || home == null || away == null) {
                return@map entry
            }
            changed = true
            entry.copy(finalHome = home, finalAway = away)
        }

        if (changed) write(updated)
        return changed
    }

    fun report(): ModelReport {
        val entries = all()
        val settled = entries.filter { it.isSettled }

        fun rate(select: (LoggedPrediction) -> Boolean?): Double {
            val values = settled.mapNotNull(select)
            return if (values.isEmpty()) 0.0 else values.count { it } * 1.0 / values.size
        }

        val brier = settled.mapNotNull { it.brier }
        val baseline = settled.mapNotNull { entry ->
            val actual = entry.actualOutcome ?: return@mapNotNull null
            (0..2).sumOf { i ->
                val target = if (i == actual) 1.0 else 0.0
                (1.0 / 3 - target) * (1.0 / 3 - target)
            }
        }

        val ranges = listOf(
            "33–45%" to (0.0 to 0.45),
            "45–55%" to (0.45 to 0.55),
            "55–65%" to (0.55 to 0.65),
            "65% fölött" to (0.65 to 1.01)
        )

        val buckets = ranges.mapNotNull { (label, range) ->
            val inRange = settled.filter { it.topProbability >= range.first && it.topProbability < range.second }
            if (inRange.isEmpty()) {
                null
            } else {
                CalibrationBucket(
                    label = label,
                    count = inRange.size,
                    averageConfidence = inRange.map { it.topProbability }.average(),
                    hitRate = inRange.count { it.outcomeHit == true } * 1.0 / inRange.size
                )
            }
        }

        return ModelReport(
            settled = settled.size,
            pending = entries.size - settled.size,
            outcomeAccuracy = rate { it.outcomeHit },
            exactAccuracy = rate { it.exactHit },
            overAccuracy = rate { it.overHit },
            bttsAccuracy = rate { it.bttsHit },
            brier = if (brier.isEmpty()) 0.0 else brier.average(),
            baselineBrier = if (baseline.isEmpty()) 0.0 else baseline.average(),
            buckets = buckets,
            recent = settled.sortedByDescending { it.createdAt }.take(8)
        )
    }

    private fun write(list: List<LoggedPrediction>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    private companion object {
        const val PREFS = "tippscores_prediction_log"
        const val KEY = "entries"
        const val MAX_ENTRIES = 400
    }
}
