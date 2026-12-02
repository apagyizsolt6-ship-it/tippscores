package com.example.tippscores.domain

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * Szorzó-számítások: medián, margin-eltávolítás, kiugró értékek szűrése, és a 2,5 gól feletti
 * valószínűségből a piac által várt gólszám. Tiszta függvények, Androidtól függetlenek.
 */
object OddsMath {

    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    /** A szorzókból számolt "nyers" valószínűségek összege: 1 fölött = az iroda árrése. */
    fun overround(odds: List<Double>): Double = odds.sumOf { 1.0 / it }

    /**
     * Margin nélküli valószínűségek a hatványmódszerrel: olyan k kitevőt keres, amelyre
     * a (1/szorzó)^k összege pontosan 1. Ez a kisebb esélyű kimeneteleknél nagyobb árrést
     * tételez fel (a favorit–esélytelen torzítás miatt), ezért pontosabb az arányos osztásnál.
     */
    fun devigPower(odds: List<Double>): List<Double> {
        if (odds.isEmpty()) return emptyList()
        val inverse = odds.map { 1.0 / it }
        val sum = inverse.sum()
        if (abs(sum - 1.0) < 1e-9) return inverse

        var low = if (sum > 1.0) 1.0 else 0.2
        var high = if (sum > 1.0) 8.0 else 1.0
        repeat(60) {
            val mid = (low + high) / 2.0
            val total = inverse.sumOf { it.pow(mid) }
            // A kitevő növelésével az összeg csökken (az elemek 1 alattiak)
            if (total > 1.0) low = mid else high = mid
        }
        val k = (low + high) / 2.0
        val result = inverse.map { it.pow(k) }
        val norm = result.sum()
        return if (norm > 0) result.map { it / norm } else inverse.map { it / sum }
    }

    /** Elfogadható relatív eltérés a mediántól: a nagyobb szorzóknál tágabb. */
    fun outlierTolerance(median: Double): Double =
        (0.15 + 0.01 * median).coerceAtMost(0.35)

    /** Igaz, ha az érték a medián körüli sávban van. */
    fun withinBand(value: Double, median: Double): Boolean =
        median <= 0.0 || abs(value / median - 1.0) <= outlierTolerance(median)

    /** P(összes gól ≥ 3), ha az összgól Poisson(lambda) eloszlású. */
    fun overProbability(lambda: Double): Double =
        1.0 - exp(-lambda) * (1.0 + lambda + lambda * lambda / 2.0)

    /** Az az összgól-várhatóérték, amelynél a 2,5 feletti esély p (félbevágással). */
    fun lambdaFromOver25(p: Double): Double {
        val target = p.coerceIn(0.02, 0.98)
        var low = 0.2
        var high = 7.0
        repeat(50) {
            val mid = (low + high) / 2.0
            if (overProbability(mid) < target) low = mid else high = mid
        }
        return (low + high) / 2.0
    }
}
