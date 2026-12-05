package com.example.tippscores.domain

/** Egy tipp tét-javaslata. Egység: a keret 1%-a. */
data class StakeAdvice(
    /** Javasolt tét egységben (0,5-ös lépések); 0 = ne tedd meg. */
    val units: Double,
    /** A keret javasolt hányada (0..1). */
    val fraction: Double,
    /** A teljes Kelly-tét hányada (0, ha nincs ismert szorzó vagy nincs előny). */
    val kelly: Double,
    /** Az óvatos esélyből számolt várható hozam; null, ha a szorzó nem ismert. */
    val edge: Double?,
    /** Az a legkisebb szorzó, amelytől a tipp az óvatos esély alapján megéri. */
    val minOdds: Double,
    val odds: Double?
)

/**
 * Tétkezelés: törtrésszel vett Kelly az ismert szorzónál, egyébként bizalmi alapú egységtét.
 * Mindig az ÓVATOS (alsó sávú) esélyből számol, így a modell bizonytalansága csökkenti a tétet.
 */
object Staking {

    const val UNIT = 0.01
    const val MAX_PICK_FRACTION = 0.03

    /** A napi összes tét felső határa egységben (a keret 5%-a). */
    const val DAILY_CAP_UNITS = 5.0

    /** Min. szorzó: az óvatos esély reális szorzója + 3% előny. */
    fun minOdds(pCons: Double): Double = 1.03 / pCons.coerceAtLeast(0.05)

    private fun roundUnits(u: Double): Double {
        if (u < 0.25) return 0.0
        return Math.round(u * 2.0) / 2.0
    }

    fun advise(pCons: Double, quality: Int, odds: Double?, kellyFraction: Double = 0.25): StakeAdvice {
        val minO = minOdds(pCons)
        if (odds != null && odds > 1.0) {
            val edge = pCons * odds - 1.0
            val kelly = if (edge > 0) edge / (odds - 1.0) else 0.0
            val frac = (kelly * kellyFraction).coerceAtMost(MAX_PICK_FRACTION)
            return StakeAdvice(roundUnits(frac / UNIT), frac, kelly, edge, minO, odds)
        }
        val units = when {
            pCons >= 0.75 && quality >= 55 -> 1.5
            pCons >= 0.65 && quality >= 45 -> 1.0
            pCons >= 0.58 -> 0.5
            else -> 0.0
        }
        return StakeAdvice(units, units * UNIT, 0.0, null, minO, null)
    }

    /** Ha az egységek összege meghaladja a napi keretet, arányosan lecsökkenti (0,5-ös lépésre kerekítve). */
    fun scaleToCap(units: List<Double>, cap: Double = DAILY_CAP_UNITS): List<Double> {
        val sum = units.sum()
        if (sum <= cap || sum <= 0.0) return units
        val k = cap / sum
        return units.map { roundUnits(it * k) }
    }
}
