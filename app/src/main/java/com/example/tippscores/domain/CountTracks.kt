package com.example.tippscores.domain

import kotlin.math.ceil
import kotlin.math.roundToInt

/** Egy darabszámra szóló tipp élő állása. [fill]: hol tart a vonalig, [pace]: hol kellene tartania most (0 és 1 között). */
class CountTrack(val label: String, val value: Int?, val fill: Float, val pace: Float?, val state: State, val text: String, val end: Int? = null) {
    enum class State { DONE, GOOD, BEHIND, LOST, UNKNOWN }
}

/** Élő számláló: hány szabálytalanság, les, szöglet vagy lap van már, és mennyi hiányzik vagy fér még bele. */
object CountTracks {
    private const val EARLY = 0.2

    fun of(market: String, outcome: String, home: String, away: String, rec: MatchStatRecord?, minute: Int?): List<CountTrack> {
        val parts = if (BetMarkets.isCountMarket(market)) listOf(BetMarkets.countMarketPart(market, outcome)) else if (market == BetMarkets.BUILDER || market == BetMarkets.PART_SINGLE) BetMarkets.parts(outcome) else emptyList()
        return parts.mapNotNull { p -> BetMarkets.countOverLine(p)?.let { (over, line) -> track(BetMarkets.describePart(p, home, away), over, line, BetMarkets.countValue(p, rec), part(MoreMarkets.line(p)?.half, minute), MoreMarkets.line(p)?.half == 1 && (minute ?: 0) > 45) } }
    }

    /** A tipp játékidejének mekkora része telt el; null, ha még nem kezdődött el vagy nem tudni. */
    private fun part(half: Int?, minute: Int?): Double? {
        val m = minute?.coerceIn(0, 90) ?: return null
        return (if (half == 1) m / 45.0 else if (half == 2) (m - 45) / 45.0 else m / 90.0).coerceAtMost(1.0).takeIf { it > 0 }
    }

    internal fun track(label: String, over: Boolean, line: Double, value: Int?, part: Double?, closed: Boolean = false): CountTrack {
        if (value == null) return CountTrack(label, null, 0f, null, CountTrack.State.UNKNOWN, "Ehhez most nem jön élő szám.")
        val need = ceil(line).toInt()
        val end = part?.takeIf { it >= EARLY && it < 1 }?.let { (value / it).roundToInt() }
        val fill = (value / need.toFloat()).coerceIn(0f, 1f)
        val pace = part?.toFloat()?.takeIf { it < 1f && value < need }
        val left = need - value
        return when {
            // Az 1. félidő tippje a szünet után már nem változik
            closed && (value > line) == over -> CountTrack(label, value, fill, null, CountTrack.State.DONE, "Megvan.")
            closed -> CountTrack(label, value, fill, null, CountTrack.State.LOST, "Ez már nem jön be.")
            over && value > line -> CountTrack(label, value, 1f, null, CountTrack.State.DONE, "Megvan.")
            over -> CountTrack(
                label, value, fill, pace, if (end == null || end > line) CountTrack.State.GOOD else CountTrack.State.BEHIND,
                "Még $left kell." + (if (end == null) "" else if (end > line) " Ebben az ütemben meglesz, a végére kb. $end." else " Ebben az ütemben kevés lesz, a végére kb. $end."), end
            )
            value > line -> CountTrack(label, value, 1f, null, CountTrack.State.LOST, "Átlépte a vonalat.")
            else -> CountTrack(
                label, value, fill, pace, if (end == null || end < line) CountTrack.State.GOOD else CountTrack.State.BEHIND,
                (if (left == 1) "Több már nem fér bele." else "Még ${left - 1} fér bele.") + (if (end == null) "" else if (end < line) " Ebben az ütemben belefér, a végére kb. $end." else " Ebben az ütemben sok lesz, a végére kb. $end."), end
            )
        }
    }
}
