package com.example.tippscores.domain

import kotlin.math.exp

/**
 * A fő piacokon (1X2, 2,5 gól, mindkét csapat gól) túli piacok és a fogadáskészítő.
 *
 * - Kétesélyes: "Hazai vagy döntetlen", "Vendég vagy döntetlen", "Hazai vagy vendég".
 * - Gólvonalak: "Gólvonal 1,5" stb. "Több mint X,5" / "Kevesebb mint X,5" kimenetelekkel.
 * - Fogadáskészítő: több kimenetel EGY meccsről, egyetlen szelvény-lábként. A kimenetel szövege a részeket
 *   " + " jellel összefűzve tartalmazza (pl. "Hazai + Több mint 1,5"), így a kiértékelés a szövegből megy.
 *
 * A neveket szándékosan nem tartalmazzák az "1X2", "Gólok" és "Mindkét" szavakat, hogy a régi, ezekre
 * építő funkciók ne értelmezzék félre az új piacokat.
 */
object BetMarkets {
    const val DOUBLE_CHANCE = "Kétesélyes"
    const val LINE_PREFIX = "Gólvonal "
    const val BUILDER = "Fogadáskészítő"
    const val PART_SEP = " + "

    const val DC_HOME = "Hazai vagy döntetlen"
    const val DC_AWAY = "Vendég vagy döntetlen"
    const val DC_NO_DRAW = "Hazai vagy vendég"

    /** A fogadáskészítő legfeljebb ennyi részből állhat. */
    const val MAX_PARTS = 5

    private val LINE_RE = Regex("^(Több|Kevesebb) mint (\\d),5$")

    fun isExtra(market: String): Boolean =
        market == DOUBLE_CHANCE || market.startsWith(LINE_PREFIX) || market == BUILDER

    /** Egy önálló kimenetel (a fogadáskészítő egy része) kiértékelése; null, ha ismeretlen. */
    fun partWins(part: String, h: Int, a: Int): Boolean? {
        when (part) {
            "Hazai" -> return h > a
            "Döntetlen" -> return h == a
            "Vendég" -> return h < a
            DC_HOME -> return h >= a
            DC_AWAY -> return a >= h
            DC_NO_DRAW -> return h != a
            "Igen" -> return h > 0 && a > 0
            "Nem" -> return !(h > 0 && a > 0)
        }
        val m = LINE_RE.matchEntire(part) ?: return null
        val line = m.groupValues[2].toInt()
        val total = h + a
        return if (m.groupValues[1] == "Több") total > line else total <= line
    }

    /** Az új piacok kiértékelése (a SlipStore.evaluate hívja); null, ha nem új piac vagy ismeretlen kimenetel. */
    fun evaluate(market: String, outcome: String, h: Int, a: Int): Boolean? {
        if (market == BUILDER) {
            var all = true
            for (part in outcome.split(PART_SEP)) {
                val r = partWins(part, h, a) ?: return null
                if (!r) all = false
            }
            return all
        }
        if (market == DOUBLE_CHANCE || market.startsWith(LINE_PREFIX)) return partWins(outcome, h, a)
        return null
    }

    fun parts(outcome: String): List<String> = outcome.split(PART_SEP)

    /** Olvasható szöveg a szelvényre (csapatnevekkel). */
    fun describe(outcome: String, home: String, away: String): String =
        parts(outcome).joinToString(", ") { p ->
            when (p) {
                "Hazai" -> "$home nyer"
                "Vendég" -> "$away nyer"
                DC_HOME -> "$home vagy döntetlen"
                DC_AWAY -> "$away vagy döntetlen"
                DC_NO_DRAW -> "$home vagy $away nyer"
                "Igen" -> "Mindkét csapat szerez gólt"
                "Nem" -> "Nem szerez mindkét csapat gólt"
                else -> p
            }
        }

    // ------------------------------------------------------------------
    // Poisson-modell a közös esélyhez
    // ------------------------------------------------------------------

    private const val N = 12

    private fun poisson(lambda: Double): DoubleArray {
        val out = DoubleArray(N)
        var p = exp(-lambda)
        out[0] = p
        for (k in 1 until N) {
            p *= lambda / k
            out[k] = p
        }
        return out
    }

    /** A (h, a) végeredmények valószínűségei a két csapat várható góljából (a farok eldobva, normalizálva). */
    fun scoreGrid(lh: Double, la: Double): Array<DoubleArray> {
        val ph = poisson(lh.coerceIn(0.05, 6.0))
        val pa = poisson(la.coerceIn(0.05, 6.0))
        var sum = 0.0
        val g = Array(N) { i -> DoubleArray(N) { j -> (ph[i] * pa[j]).also { sum += it } } }
        if (sum > 0) for (i in 0 until N) for (j in 0 until N) g[i][j] /= sum
        return g
    }

    /** Annak az esélye, hogy az összes rész egyszerre teljesül (a korreláció a közös eredményeloszlásból adódik). */
    fun jointProbability(parts: List<String>, lh: Double, la: Double): Double {
        val g = scoreGrid(lh, la)
        var p = 0.0
        for (i in 0 until N) for (j in 0 until N) {
            if (parts.all { partWins(it, i, j) == true }) p += g[i][j]
        }
        return p.coerceIn(0.0, 1.0)
    }

    /** Van-e egyáltalán olyan végeredmény, amely mindegyik résznek megfelel (pl. Hazai + Vendég: nincs). */
    fun feasible(parts: List<String>): Boolean {
        for (i in 0 until N) for (j in 0 until N) {
            if (parts.all { partWins(it, i, j) == true }) return true
        }
        return false
    }

    /** A modell becslése az új piacok kimeneteleire a várható gólokból; null, ha nem új piac. */
    fun modelProbability(market: String, outcome: String, lh: Double, la: Double): Double? {
        if (!isExtra(market)) return null
        val parts = parts(outcome)
        if (parts.any { partWins(it, 0, 0) == null }) return null
        return jointProbability(parts, lh, la)
    }

    /** Várható gólok illesztése a piac valószínűségeihez (ha nincs tabella a modellhez). */
    fun fitLambdas(pHome: Double, pDraw: Double, pAway: Double, pOver25: Double?): Pair<Double, Double> {
        var best = 1.45 to 1.15
        var bestErr = Double.MAX_VALUE
        var lh = 0.2
        while (lh <= 3.5) {
            var la = 0.2
            while (la <= 3.5) {
                val g = scoreGrid(lh, la)
                var h = 0.0
                var d = 0.0
                var a = 0.0
                var o = 0.0
                for (i in 0 until N) for (j in 0 until N) {
                    val v = g[i][j]
                    if (i > j) h += v else if (i == j) d += v else a += v
                    if (i + j >= 3) o += v
                }
                var e = sq(h - pHome) + sq(d - pDraw) + sq(a - pAway) + 0.002 * sq(lh + la - 2.6)
                if (pOver25 != null) e += sq(o - pOver25)
                if (e < bestErr) {
                    bestErr = e
                    best = lh to la
                }
                la += 0.1
            }
            lh += 0.1
        }
        return best
    }

    private fun sq(x: Double) = x * x

    /**
     * Becsült fogadáskészítő-szorzó a közös esélyből, kb. 8% árréssel. Csak tájékoztató: a fogadóiroda valós
     * szorzóját a felhasználó írja be.
     */
    fun estimatedOdd(probability: Double, margin: Double = 0.08): Double {
        if (probability <= 0.0) return 1.01
        val o = (1.0 - margin) / probability
        return (Math.round(o * 100.0) / 100.0).coerceIn(1.01, 1000.0)
    }
}
