package com.example.tippscores.domain

import kotlin.math.exp
import kotlin.math.ln

/**
 * Darabszám-motor: szöglet, lap, szabálytalanság, les. A csapatonkénti „ennyit csinál” és „ennyit enged” számból
 * ([TeamStatIndex.expect]) várható értéket ad, a bajnokság valódi szórásával ([dispersion]) negatív binomiális
 * eloszlást, ebből pedig esélyt, valós szorzót és az esélygörbét.
 */
object CountEngine {

    /** Ha a bajnokság adatából nem mérhető, ezekkel számol. */
    fun defaultDispersion(kind: MoreMarkets.Kind): Double = when (kind) {
        MoreMarkets.Kind.CORNER -> CountModel.CORNER_DISPERSION
        MoreMarkets.Kind.CARD -> CountModel.CARD_DISPERSION
        MoreMarkets.Kind.FOUL -> 1.25
        MoreMarkets.Kind.OFFSIDE -> 1.30
        else -> 1.3
    }

    /** A meccsenkénti összeg szórásnégyzet / átlag aránya a bajnokságban (1,0 = Poisson); kevés adatnál az alapérték. */
    fun dispersion(kind: MoreMarkets.Kind, totals: List<Int>): Double {
        if (totals.size < 30) return defaultDispersion(kind)
        val m = totals.average()
        if (m <= 0.0) return defaultDispersion(kind)
        val v = totals.sumOf { (it - m) * (it - m) } / (totals.size - 1)
        // A mért és az alapérték keveréke: egy-egy kiugró meccs ne vigye el
        val w = (totals.size / 120.0).coerceAtMost(0.8)
        return ((v / m) * w + defaultDispersion(kind) * (1 - w)).coerceIn(1.0, 2.5)
    }

    /** A bajnokság meccsenkénti összegei a [kind] mutatóra. */
    fun totals(kind: MoreMarkets.Kind, records: List<MatchStatRecord>): List<Int> = records.mapNotNull { r ->
        when (kind) {
            MoreMarkets.Kind.CORNER -> r.corners
            MoreMarkets.Kind.CARD -> r.cards
            else -> r.facts?.counts?.get(kind.total)?.split("-")?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }?.sum()
        }
    }

    fun pmf(maxK: Int, mean: Double, dispersion: Double): DoubleArray {
        val out = DoubleArray(maxK + 1)
        if (mean <= 0.0) { out[0] = 1.0; return out }
        if (dispersion <= 1.0001) {
            var p = exp(-mean); out[0] = p
            for (k in 1..maxK) { p = p * mean / k; out[k] = p }
            return out
        }
        val p = 1.0 / dispersion
        val r = mean / (dispersion - 1.0)
        var v = exp(r * ln(p)); out[0] = v
        for (k in 0 until maxK) { v = v * (k + r) / (k + 1) * (1.0 - p); out[k + 1] = v }
        return out
    }

    class Line(
        val kind: MoreMarkets.Kind, val line: Double, val over: Boolean, val mean: Double, val dispersion: Double,
        /** Az esély, hogy bejön. */
        val prob: Double,
        /** Az esélygörbe: (darabszám, esély) a vonal körül. */
        val curve: List<Pair<Int, Double>>,
        val sample: Int
    ) {
        /** A valós szorzó: ettől feljebb éri meg. */
        val fair: Double get() = if (prob > 0.0) 1.0 / prob else 99.0
        /** A várható hozam egy adott szorzón (0,04 = +4%). */
        fun value(odd: Double): Double = prob * odd - 1.0
    }

    /** Egy x,5-ös vonal esélye. [team]: csak az egyik csapat darabszáma (true = hazai). */
    fun line(kind: MoreMarkets.Kind, e: CountExpectation, line: Double, over: Boolean, dispersion: Double, team: Boolean? = null): Line {
        val mean = when (team) { true -> e.home; false -> e.away; null -> e.total }
        // Egy csapatnál kisebb a szórás aránya (kevésbé hat rá a meccs hangulata)
        val d = if (team == null) dispersion else 1.0 + (dispersion - 1.0) * 0.7
        val floor = line.toInt()
        val top = maxOf(floor + 8, (mean * 2.2).toInt())
        val p = pmf(top, mean, d)
        val under = p.take(floor + 1).sum().coerceIn(0.0, 1.0)
        val from = (floor - 5).coerceAtLeast(0)
        val curve = (from..(floor + 6)).map { it to p.getOrElse(it) { 0.0 } }
        return Line(kind, line, over, mean, d, if (over) 1.0 - under else under, curve, e.sample)
    }

    /** A legközelebbi x,5-ös vonalak a várható érték körül (amit a Tippmix jellemzően kiír). */
    fun lines(mean: Double): List<Double> {
        val c = mean.toInt()
        return listOf(c - 1.5, c - 0.5, c + 0.5, c + 1.5).filter { it > 0 }
    }
}
