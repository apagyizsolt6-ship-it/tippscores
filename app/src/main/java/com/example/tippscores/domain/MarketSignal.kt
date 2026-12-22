package com.example.tippscores.domain

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * Piaci jelek: a szorzó mozgása és a kezdőcsapat hatása a tipp esélyére.
 *
 * Ha egy szorzó erősen esik, azt jellemzően a nagy tétek mozgatják, és az ilyen mozgás a záró szorzó felé visz: a motor
 * ezt kis súllyal beszámítja. Ha a szorzó ellened mozdul, figyelmeztet.
 */
object MarketSignal {

    /** Ekkora változás alatt zajnak veszi. */
    const val NOISE = 0.04
    /** A mozgás ennyi részét veszi át esélyként (a teljes mozgás túlzás lenne: az árrés is benne van). */
    const val WEIGHT = 0.35

    enum class Kind { FOR, AGAINST, NONE }

    class Move(val first: Double, val now: Double, val kind: Kind, val change: Double, val probNudge: Double) {
        val text: String
            get() = when (kind) {
                Kind.FOR -> "A pénz erre megy: ${percent(change)}"
                Kind.AGAINST -> "Ellened mozdul: ${percent(change)}"
                Kind.NONE -> "Nincs érdemi mozgás"
            }
    }

    private fun percent(v: Double): String = (if (v > 0) "+" else "−") + Math.round(abs(v) * 100) + "%"

    /** A tippelt kimenetel szorzójának mozgása; a [prob] esélyt ennyivel mozdítja (log-esély skálán). */
    fun move(first: Double, now: Double, prob: Double): Move {
        if (first <= 1.0 || now <= 1.0) return Move(first, now, Kind.NONE, 0.0, 0.0)
        val change = now / first - 1.0
        if (abs(change) < NOISE) return Move(first, now, Kind.NONE, change, 0.0)
        // Az esésből számolt esélyváltozás, a súllyal
        val p = prob.coerceIn(0.02, 0.98)
        val shift = ln(first / now) * WEIGHT
        val q = 1.0 / (1.0 + exp(-(ln(p / (1 - p)) + shift)))
        return Move(first, now, if (change < 0) Kind.FOR else Kind.AGAINST, change, q - p)
    }

    /** Egy hiányzó (vagy padra ültetett) játékos hatása a csapat várható góljaira: a gólok és gólpasszok részarányából. */
    fun lineupShift(teamGoals: Int, playerGoals: Int, playerAssists: Int, expected: Double): Double {
        if (teamGoals <= 0 || expected <= 0.0) return 0.0
        val share = ((playerGoals + 0.5 * playerAssists).toDouble() / teamGoals).coerceIn(0.0, 0.6)
        // A helyére beálló is lő valamennyit: a kiesésnek csak a negyede hiányzik a csapat góljaiból
        return -expected * share * 0.25
    }
}
