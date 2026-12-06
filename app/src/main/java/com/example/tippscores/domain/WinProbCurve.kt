package com.example.tippscores.domain

import java.util.Locale
import kotlin.math.exp
import kotlin.math.floor

enum class CurveKind { GOAL, RED }

/**
 * Egy görbét alakító esemény. A [home] az az oldal, amelyiké az esemény:
 * gólnál a gólt szerző (öngólnál a kedvezményezett) csapat, piros lapnál a kiállított csapat.
 */
data class CurveEvent(
    val minute: Float,
    val kind: CurveKind,
    val home: Boolean,
    val player: String = ""
)

/** A végeredmény esélyei egy adott percben (összegük 1). */
data class CurvePoint(val minute: Int, val home: Double, val draw: Double, val away: Double)

/** Egy esemény hatása az esélyekre (előtte → utána) kész magyar szöveggel. */
data class CurveImpact(val minute: Float, val kind: CurveKind, val home: Boolean, val text: String)

data class WinProbCurve(
    val points: List<CurvePoint>,
    val impacts: List<CurveImpact>,
    val endMinute: Int,
    val homeGoals: Int,
    val awayGoals: Int,
    /** A legutolsó pont esélyei. */
    val nowHome: Double,
    val nowDraw: Double,
    val nowAway: Double,
    /** Az élő piacok a legutolsó állásból. */
    val over25: Double,
    val bothScore: Double
)

/**
 * Esélygörbe: a meccs előtti várható gólokból (a modell) és az eseményekből (gól, piros lap)
 * percenként újraszámolja a végeredmény esélyeit. A hátralévő gólok Poisson-eloszlásúak
 * ([LiveModel]); a piros lap a kiállított csapat hátralévő gólvárakozását ~20%-kal csökkenti,
 * az ellenfélét ~18%-kal növeli (kettőnél tovább nem halmozzuk). Nincs hálózati lekérés.
 */
object WinProbCurveBuilder {

    private const val OWN_RED = 0.80
    private const val OPP_RED = 1.18
    private const val MAX_RED = 2

    private class State(val h: Int, val a: Int, val rh: Int, val ra: Int)

    private fun stateAfter(events: List<CurveEvent>, count: Int): State {
        var h = 0
        var a = 0
        var rh = 0
        var ra = 0
        for (i in 0 until count) {
            val e = events[i]
            when (e.kind) {
                CurveKind.GOAL -> if (e.home) h++ else a++
                CurveKind.RED -> if (e.home) rh++ else ra++
            }
        }
        return State(h, a, rh, ra)
    }

    private fun lambdas(full: Pair<Double, Double>, minute: Int, s: State): Pair<Double, Double> {
        val homeRem = LiveModel.remainingLambda(full.first, minute)
        val awayRem = LiveModel.remainingLambda(full.second, minute)
        val h = homeRem * pow(OWN_RED, minOf(s.rh, MAX_RED)) * pow(OPP_RED, minOf(s.ra, MAX_RED))
        val a = awayRem * pow(OWN_RED, minOf(s.ra, MAX_RED)) * pow(OPP_RED, minOf(s.rh, MAX_RED))
        return h to a
    }

    private fun pow(base: Double, n: Int): Double {
        var r = 1.0
        repeat(n) { r *= base }
        return r
    }

    private fun probs(full: Pair<Double, Double>, minute: Int, s: State): Triple<Double, Double, Double> {
        val (lh, la) = lambdas(full, minute, s)
        return LiveModel.outcomeProbabilities(s.h, s.a, lh, la)
    }

    private fun pct(v: Double) = String.format(Locale.US, "%.0f%%", v * 100)

    /**
     * @param expectedHome / expectedAway a meccs előtti várható gólok (a modellből)
     * @param endMinute az utolsó kiszámolt perc: élőben az aktuális perc, lefutott meccsnél a vége (min. 90)
     */
    fun build(
        expectedHome: Double,
        expectedAway: Double,
        events: List<CurveEvent>,
        endMinute: Int,
        homeName: String,
        awayName: String
    ): WinProbCurve {
        val full = expectedHome.coerceIn(0.2, 4.5) to expectedAway.coerceIn(0.2, 4.5)
        val end = endMinute.coerceIn(1, 130)
        val sorted = events.sortedBy { it.minute }

        // Percenkénti pontok: a percig bezárólag bekövetkezett események állapotával
        val points = ArrayList<CurvePoint>(end + 1)
        var applied = 0
        for (m in 0..end) {
            while (applied < sorted.size && sorted[applied].minute <= m) applied++
            val (ph, pd, pa) = probs(full, m, stateAfter(sorted, applied))
            points += CurvePoint(m, ph, pd, pa)
        }

        // Az események hatása: ugyanabban a percben közvetlenül előtte → utána
        val impacts = ArrayList<CurveImpact>()
        for (i in sorted.indices) {
            val e = sorted[i]
            if (e.minute > end) break
            val m = floor(e.minute.toDouble()).toInt().coerceIn(0, 130)
            val before = probs(full, m, stateAfter(sorted, i))
            val after = probs(full, m, stateAfter(sorted, i + 1))
            // gólnál a gólt szerző, piros lapnál a kiállított csapat győzelmi esélye a mérvadó
            val team = if (e.home) homeName else awayName
            val b = if (e.home) before.first else before.third
            val a = if (e.home) after.first else after.third
            val who = e.player.takeIf { it.isNotBlank() }?.let { " – $it" }.orEmpty()
            val text = when (e.kind) {
                CurveKind.GOAL -> "⚽ ${minuteLabel(e.minute)} gól ($team$who): $team győzelme ${pct(b)} → ${pct(a)}"
                CurveKind.RED -> "🟥 ${minuteLabel(e.minute)} piros lap ($team$who): $team győzelme ${pct(b)} → ${pct(a)}"
            }
            impacts += CurveImpact(e.minute, e.kind, e.home, text)
        }

        val sortedApplied = sorted.filter { it.minute <= end }
        val st = stateAfter(sortedApplied, sortedApplied.size)
        val (lh, la) = lambdas(full, end, st)
        val now = LiveModel.outcomeProbabilities(st.h, st.a, lh, la)
        val over = LiveModel.overProbability(st.h, st.a, lh, la, 2.5)
        val btts = bothScore(st.h, st.a, lh, la)

        return WinProbCurve(
            points = points,
            impacts = impacts,
            endMinute = end,
            homeGoals = st.h,
            awayGoals = st.a,
            nowHome = now.first,
            nowDraw = now.second,
            nowAway = now.third,
            over25 = over,
            bothScore = btts
        )
    }

    /** Mindkét csapat szerez gólt: ha egyik már lőtt, annak 1, különben 1 − e^(−λ). */
    fun bothScore(homeGoals: Int, awayGoals: Int, lambdaHome: Double, lambdaAway: Double): Double {
        val ph = if (homeGoals > 0) 1.0 else 1.0 - exp(-lambdaHome)
        val pa = if (awayGoals > 0) 1.0 else 1.0 - exp(-lambdaAway)
        return (ph * pa).coerceIn(0.0, 1.0)
    }

    private fun minuteLabel(m: Float): String = "${floor(m.toDouble()).toInt()}'"
}
