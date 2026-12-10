package com.example.tippscores.domain

import com.example.tippscores.data.local.CalibrationEntry
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * A saját lezárt meccseidből tanult „második réteg” a piac fölött (logisztikus regresszió).
 *
 * Egy kimenetel esélye: σ(b0 + b1·logit(q) + b2·d + b3·d·r), ahol
 *  q = a piac (árrés nélküli) esélye, d = logit(modell) − logit(q), r = hány adatforrásra épült a jóslat (0..1).
 * Kiindulás (b = 0, 1, 0, 0) a piac maga; a modell csak annyit kap, amennyit az adatok igazolnak.
 *
 * Védelmek: erős regularizáció a piac felé; piaccsoportonként legalább [MIN_MATCHES] lezárt meccs;
 * a tanult súlyokat csak akkor használjuk, ha egy KITARTOTT (időben későbbi) mintán a Brier-hiba
 * ténylegesen kisebb, mint a piacé. Ha nem, a csoport a régi (súlyozott keverék) logikánál marad.
 */
class StackFit(
    val b: DoubleArray,
    /** A tanításhoz használt lezárt meccsek száma. */
    val matches: Int,
    /** Kitartott mintán: a piac és a tanult modell átlagos négyzetes hibája. */
    val brierMarket: Double,
    val brierStack: Double,
    val useful: Boolean
)

class StackModel(private val fits: Map<String, StackFit>) {

    val isEmpty: Boolean get() = fits.isEmpty()

    /** A tanult esély, vagy null, ha ennél a piaccsoportnál a modell nem (még nem) bizonyított. */
    fun predict(group: String, modelProb: Double, marketProb: Double, richness: Double): Double? {
        val f = fits[group]?.takeIf { it.useful } ?: return null
        if (modelProb <= 0.0 || modelProb >= 1.0 || marketProb <= 0.0 || marketProb >= 1.0) return null
        return StackMath.predict(f.b, modelProb, marketProb, richness)
    }

    /** Emberi összefoglaló a Riportra. */
    fun summaryLines(): List<String> = fits.entries.sortedBy { it.key }.map { (group, f) ->
        val label = TrustWeights.groupLabel(group)
        if (f.useful) {
            val gain = (f.brierMarket - f.brierStack) / f.brierMarket * 100.0
            "$label: használatban – ${f.matches} meccsből tanulva; a kitartott mintán " +
                String.format(Locale.US, "%.1f", gain) + "%-kal kisebb hiba, mint a piacé"
        } else {
            "$label: ${f.matches} meccsből tanulva, de a kitartott mintán nem jobb a piacnál – még nem használja"
        }
    }

    companion object {
        val EMPTY = StackModel(emptyMap())
        const val MIN_MATCHES = 100

        /** Az adatforrás-maszkból (SourceReport.mask) 0..1 érték. */
        fun richnessOf(mask: Int): Double = Integer.bitCount(mask and 0x1F) / 5.0
    }
}

internal object StackMath {
    fun logit(p: Double): Double = ln(p / (1.0 - p))
    fun sigmoid(x: Double): Double = 1.0 / (1.0 + exp(-x))

    fun features(p: Double, q: Double, r: Double): DoubleArray {
        val z = logit(q.coerceIn(0.005, 0.995))
        val d = (logit(p.coerceIn(0.005, 0.995)) - z).coerceIn(-1.5, 1.5)
        return doubleArrayOf(1.0, z, d, d * r)
    }

    fun predict(b: DoubleArray, p: Double, q: Double, r: Double): Double {
        val x = features(p, q, r)
        var s = 0.0
        for (i in x.indices) s += b[i] * x[i]
        return sigmoid(s).coerceIn(0.01, 0.99)
    }
}

object StackLearner {

    private val PRIOR = doubleArrayOf(0.0, 1.0, 0.0, 0.0)

    /** Regularizáció a piac (PRIOR) felé; minél nagyobb, annál óvatosabb a tanulás. */
    private const val LAMBDA = 8.0
    private const val MIN_GAIN = 0.0005

    private class Sample(val x: DoubleArray, val y: Double, val q: Double)

    fun learn(entries: List<CalibrationEntry>): StackModel {
        val settled = entries.filter { it.isSettled }.sortedBy { it.createdAt }
        if (settled.size < StackModel.MIN_MATCHES) return StackModel.EMPTY

        // Piaccsoportonként: meccsenkénti minták (időrendben)
        val perGroup = HashMap<String, MutableList<List<Sample>>>()
        for (e in settled) {
            val h = e.finalHome ?: continue
            val a = e.finalAway ?: continue
            val r = StackModel.richnessOf(e.src ?: 0)

            fun one(p: Double, q: Double, y: Double): Sample? =
                if (p <= 0.0 || p >= 1.0 || q <= 0.0 || q >= 1.0) null
                else Sample(StackMath.features(p, q, r), y, q)

            val g1 = listOfNotNull(
                one(e.pH, e.qH, if (h > a) 1.0 else 0.0),
                one(e.pD, e.qD, if (h == a) 1.0 else 0.0),
                one(e.pA, e.qA, if (a > h) 1.0 else 0.0)
            )
            if (g1.isNotEmpty()) perGroup.getOrPut("1X2") { mutableListOf() }.add(g1)

            if (e.pOver >= 0.0 && e.qOver > 0.0) {
                val y = if (h + a >= 3) 1.0 else 0.0
                val g = listOfNotNull(one(e.pOver, e.qOver, y), one(1.0 - e.pOver, 1.0 - e.qOver, 1.0 - y))
                if (g.isNotEmpty()) perGroup.getOrPut("Gólok") { mutableListOf() }.add(g)
            }
            if (e.pBtts >= 0.0 && e.qBtts > 0.0) {
                val y = if (h > 0 && a > 0) 1.0 else 0.0
                val g = listOfNotNull(one(e.pBtts, e.qBtts, y), one(1.0 - e.pBtts, 1.0 - e.qBtts, 1.0 - y))
                if (g.isNotEmpty()) perGroup.getOrPut("BTTS") { mutableListOf() }.add(g)
            }
        }

        val fits = HashMap<String, StackFit>()
        for ((group, games) in perGroup) {
            if (games.size < StackModel.MIN_MATCHES) continue

            // Időben későbbi 25% = kitartott minta
            val split = (games.size * 0.75).toInt()
            val train = games.take(split).flatten()
            val test = games.drop(split).flatten()
            if (train.isEmpty() || test.isEmpty()) continue

            val trial = fit(train)
            val brierMarket = test.sumOf { (it.q - it.y) * (it.q - it.y) } / test.size
            val brierStack = test.sumOf {
                val pr = predictFrom(trial, it.x)
                (pr - it.y) * (pr - it.y)
            } / test.size

            val finalB = fit(games.flatten())
            fits[group] = StackFit(
                b = finalB,
                matches = games.size,
                brierMarket = brierMarket,
                brierStack = brierStack,
                useful = brierMarket - brierStack >= MIN_GAIN
            )
        }
        return StackModel(fits)
    }

    private fun predictFrom(b: DoubleArray, x: DoubleArray): Double {
        var s = 0.0
        for (i in x.indices) s += b[i] * x[i]
        return StackMath.sigmoid(s).coerceIn(0.01, 0.99)
    }

    /** Regularizált logisztikus regresszió (Newton-módszer) a piac felé húzva. */
    private fun fit(samples: List<Sample>): DoubleArray {
        val k = PRIOR.size
        val b = PRIOR.copyOf()
        repeat(25) {
            val g = DoubleArray(k)
            val h = Array(k) { DoubleArray(k) }
            for (s in samples) {
                val p = predictFrom(b, s.x)
                val w = p * (1.0 - p)
                for (i in 0 until k) {
                    g[i] += (p - s.y) * s.x[i]
                    for (j in 0 until k) h[i][j] += w * s.x[i] * s.x[j]
                }
            }
            for (i in 0 until k) {
                g[i] += LAMBDA * (b[i] - PRIOR[i])
                h[i][i] += LAMBDA
            }
            val step = solve(h, g) ?: return b
            var move = 0.0
            for (i in 0 until k) {
                b[i] -= step[i]
                move = maxOf(move, abs(step[i]))
            }
            if (move < 1e-6) return b
        }
        return b
    }

    /** Gauss-elimináció részleges főelem-kiválasztással; null, ha szinguláris. */
    private fun solve(a: Array<DoubleArray>, rhs: DoubleArray): DoubleArray? {
        val n = rhs.size
        val m = Array(n) { i -> DoubleArray(n + 1) { j -> if (j < n) a[i][j] else rhs[i] } }
        for (c in 0 until n) {
            var piv = c
            for (r in c + 1 until n) if (abs(m[r][c]) > abs(m[piv][c])) piv = r
            if (abs(m[piv][c]) < 1e-12) return null
            val tmp = m[c]; m[c] = m[piv]; m[piv] = tmp
            for (r in c + 1 until n) {
                val f = m[r][c] / m[c][c]
                for (j in c until n + 1) m[r][j] -= f * m[c][j]
            }
        }
        val x = DoubleArray(n)
        for (i in n - 1 downTo 0) {
            var s = m[i][n]
            for (j in i + 1 until n) s -= m[i][j] * x[j]
            x[i] = s / m[i][i]
        }
        return x
    }
}
