package com.example.tippscores.domain

import kotlin.math.ceil
import kotlin.math.roundToInt

/** Egy darabszámra szóló tipp élő állása. [fill]: hol tart a vonalig, [pace]: hol kellene tartania most (0 és 1 között). */
class CountTrack(val label: String, val value: Int?, val fill: Float, val pace: Float?, val state: State, val text: String, val end: Int? = null, val over: Boolean = true) {
    enum class State { DONE, GOOD, BEHIND, LOST, UNKNOWN }
}

/** Élő számláló: hány szabálytalanság, les, szöglet vagy lap van már, és mennyi hiányzik vagy fér még bele. */
object CountTracks {
    private const val EARLY = 0.2

    private fun parts(market: String, outcome: String): List<String> =
        if (BetMarkets.isCountMarket(market)) listOf(BetMarkets.countMarketPart(market, outcome)) else if (market == BetMarkets.BUILDER || market == BetMarkets.PART_SINGLE) BetMarkets.parts(outcome) else emptyList()

    /** Igaz, ha a tipp minden részének van saját számlálója. */
    fun covers(market: String, outcome: String): Boolean = parts(market, outcome).let { l -> l.isNotEmpty() && l.all { BetMarkets.countOverLine(it) != null } }

    /** Van-e a tippben szöglet, illetve lap (a hozzájuk tartozó élő sorokhoz). */
    fun hasCorner(market: String, outcome: String): Boolean = has(market, outcome, BetMarkets.CORNER, MoreMarkets.Kind.CORNER)
    fun hasCard(market: String, outcome: String): Boolean = has(market, outcome, BetMarkets.CARD, MoreMarkets.Kind.CARD)
    private fun has(market: String, outcome: String, old: String, kind: MoreMarkets.Kind) =
        parts(market, outcome).any { BetMarkets.countKindUnit(it)?.first == old || MoreMarkets.line(it)?.kind == kind }

    /** A játékperc az állapot szövegéből; szünetben 45. */
    fun minuteOf(status: String): Int? = LiveModel.parseMinute(status) ?: if (status.contains("HT", true) || status.contains("szünet", true)) 45 else null

    /**
     * Darabszámos tippnél menet közben a „vesztésre áll” félrevezető: a szám csak nőhet. Helyette az ütem szerinti állás;
     * null, ha nincs élő szám, vagy a tipp más része (például egy gól) most tényleg nem teljesül.
     */
    fun status(market: String, outcome: String, home: String, away: String, h: Int, a: Int, rec: MatchStatRecord?, minute: Int?): Pair<String, CountTrack.State>? {
        val tracks = of(market, outcome, home, away, rec, minute)
        if (tracks.isEmpty() || parts(market, outcome).any { BetMarkets.countOverLine(it) == null && BetMarkets.partWins(it, h, a, rec) != true }) return null
        val worst = listOf(CountTrack.State.LOST, CountTrack.State.UNKNOWN, CountTrack.State.BEHIND, CountTrack.State.GOOD, CountTrack.State.DONE).first { s -> tracks.any { it.state == s } }
        // Több számlálónál a még nyitottak közül csak egyetlennél egyértelmű, mennyi hiányzik
        val left = tracks.filter { it.state != CountTrack.State.DONE }.singleOrNull()?.let { ", " + it.text.substringBefore(".").replaceFirstChar { c -> c.lowercase() } }.orEmpty()
        return when (worst) {
            CountTrack.State.UNKNOWN -> null
            CountTrack.State.LOST -> "ez már nem jön be" to worst
            CountTrack.State.DONE -> "megvan" to worst
            CountTrack.State.BEHIND -> (if (tracks.all { it.over }) "lemaradásban" else "szorul") + left to worst
            // A meccs elején még nincs ütem, amihez mérni lehetne
            CountTrack.State.GOOD -> if (tracks.any { it.state == worst && it.end == null }) left.removePrefix(", ").ifEmpty { "még nyitott" } to CountTrack.State.UNKNOWN else "jó úton$left" to worst
        }
    }

    /** Igaz, ha a darabszámos tipp még tartja az ütemet (vagy korai megmondani), tehát nem áll vesztésre. */
    fun open(market: String, outcome: String, home: String, away: String, h: Int, a: Int, rec: MatchStatRecord?, status: String): Boolean =
        status(market, outcome, home, away, h, a, rec, minuteOf(status))?.second.let { it == CountTrack.State.GOOD || it == CountTrack.State.UNKNOWN }

    fun of(market: String, outcome: String, home: String, away: String, rec: MatchStatRecord?, minute: Int?): List<CountTrack> {
        return parts(market, outcome).mapNotNull { p -> BetMarkets.countOverLine(p)?.let { (over, line) -> track(BetMarkets.describePart(p, home, away), over, line, BetMarkets.countValue(p, rec), part(MoreMarkets.line(p)?.half, minute), MoreMarkets.line(p)?.half == 1 && (minute ?: 0) > 45) } }
    }

    /** A tipp játékidejének mekkora része telt el; null, ha még nem kezdődött el vagy nem tudni. */
    private fun part(half: Int?, minute: Int?): Double? {
        val m = minute?.coerceIn(0, 90) ?: return null
        return (if (half == 1) m / 45.0 else if (half == 2) (m - 45) / 45.0 else m / 90.0).coerceAtMost(1.0).takeIf { it > 0 }
    }

    internal fun track(label: String, over: Boolean, line: Double, value: Int?, part: Double?, closed: Boolean = false): CountTrack {
        if (value == null) return CountTrack(label, null, 0f, null, CountTrack.State.UNKNOWN, "Ehhez most nem jön élő szám.")
        val need = ceil(line).toInt()
        val end = part?.takeIf { it >= EARLY }?.let { (value / it).roundToInt() }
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
                (if (left == 1) "Több már nem fér bele." else "Még ${left - 1} fér bele.") + (if (end == null) "" else if (end < line) " Ebben az ütemben belefér, a végére kb. $end." else " Ebben az ütemben sok lesz, a végére kb. $end."), end, over = false
            )
        }
    }
}
