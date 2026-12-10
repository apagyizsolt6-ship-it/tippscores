package com.example.tippscores.domain

import com.example.tippscores.data.local.CalibrationEntry
import com.example.tippscores.data.local.LoggedValueTip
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

/**
 * A szöglet-/lappiac tanult modell-súlya: a végső esély = piac + súly · (nyers modell − piac).
 * [tau] a súly (0 = a modell semmit sem ér a piachoz képest, 1 = teljesen hihető).
 */
class CountFit(
    val tau: Double,
    val tips: Int,
    val brierBase: Double,
    val brierFit: Double,
    val useful: Boolean
)

class StackModel(
    private val fits: Map<String, StackFit>,
    private val countFits: Map<String, CountFit> = emptyMap()
) {

    val isEmpty: Boolean get() = fits.isEmpty() && countFits.isEmpty()

    /** A szöglet- (true) vagy lap- (false) tippek tanult súlya, vagy null, ha még nem bizonyított. */
    fun countTrust(corner: Boolean): Double? =
        countFits[if (corner) StackLearner.CORNERS else StackLearner.CARDS]?.takeIf { it.useful }?.tau

    /** A tanult esély, vagy null, ha ennél a piaccsoportnál a modell nem (még nem) bizonyított. */
    fun predict(group: String, modelProb: Double, marketProb: Double, richness: Double, rest: Double = 0.0): Double? {
        val f = fits[group]?.takeIf { it.useful } ?: return null
        if (modelProb <= 0.0 || modelProb >= 1.0 || marketProb <= 0.0 || marketProb >= 1.0) return null
        return StackMath.predict(f.b, modelProb, marketProb, richness, rest)
    }

    /** Emberi összefoglaló a Riportra. */
    fun summaryLines(): List<String> = countSummary() + fits.entries.sortedBy { it.key }.map { (group, f) ->
        val label = TrustWeights.groupLabel(group)
        if (f.useful) {
            val gain = (f.brierMarket - f.brierStack) / f.brierMarket * 100.0
            "$label: használatban – ${f.matches} meccsből tanulva; a kitartott mintán " +
                String.format(Locale.US, "%.1f", gain) + "%-kal kisebb hiba, mint a piacé"
        } else {
            "$label: ${f.matches} meccsből tanulva, de a kitartott mintán nem jobb a piacnál – még nem használja"
        }
    }

    private fun countSummary(): List<String> = countFits.entries.sortedBy { it.key }.map { (kind, f) ->
        val w = String.format(Locale.US, "%.0f", f.tau * 100.0)
        if (f.useful) {
            "$kind: használatban – ${f.tips} lezárt tippből tanulva a modell súlya $w% (a piaccal szemben)"
        } else {
            "$kind: ${f.tips} lezárt tippből tanulva, de a kitartott mintán nem jobb az alapértéknél – még nem használja"
        }
    }

    companion object {
        val EMPTY = StackModel(emptyMap())
        const val MIN_MATCHES = 100

        /** Az adatforrás-maszkból (SourceReport.mask) 0..1 érték. */
        fun richnessOf(mask: Int): Double = Integer.bitCount(mask and 0x1F) / 5.0

        /**
         * A pihenőnap-különbség az adott kimenetel szemszögéből, −1..1: a hazai győzelemnél a hazai pihentebb,
         * a vendég győzelemnél a vendég pihentebb → pozitív. Döntetlennél és gólpiacoknál 0.
         * A 5 napnál hosszabb pihenő már nem számít előnynek.
         */
        fun restSignal(restHome: Int?, restAway: Int?, side: Int): Double {
            if (side == 0 || restHome == null || restAway == null) return 0.0
            val diff = (minOf(restHome, 5) - minOf(restAway, 5)) / 4.0
            return (side * diff).coerceIn(-1.0, 1.0)
        }
    }
}

internal object StackMath {
    fun logit(p: Double): Double = ln(p / (1.0 - p))
    fun sigmoid(x: Double): Double = 1.0 / (1.0 + exp(-x))

    fun features(p: Double, q: Double, r: Double, rest: Double = 0.0): DoubleArray {
        val z = logit(q.coerceIn(0.005, 0.995))
        val d = (logit(p.coerceIn(0.005, 0.995)) - z).coerceIn(-1.5, 1.5)
        return doubleArrayOf(1.0, z, d, d * r, rest)
    }

    fun predict(b: DoubleArray, p: Double, q: Double, r: Double, rest: Double = 0.0): Double {
        val x = features(p, q, r, rest)
        var s = 0.0
        for (i in x.indices) s += b[i] * x[i]
        return sigmoid(s).coerceIn(0.01, 0.99)
    }
}

object StackLearner {

    private val PRIOR = doubleArrayOf(0.0, 1.0, 0.0, 0.0, 0.0)

    /** Regularizáció a piac (PRIOR) felé; minél nagyobb, annál óvatosabb a tanulás. */
    private const val LAMBDA = 8.0
    private const val MIN_GAIN = 0.0005

    private class Sample(val x: DoubleArray, val y: Double, val q: Double)

    const val CORNERS = "Szögletek"
    const val CARDS = "Büntetőlapok"

    private const val COUNT_MIN_TIPS = 40
    private const val COUNT_PRIOR_TAU = 0.5
    private const val COUNT_PRIOR_WEIGHT = 40.0

    /** A szöglet-/laptippek tanult modell-súlya a saját lezárt tippjeidből. */
    private fun learnCounts(tips: List<LoggedValueTip>): Map<String, CountFit> {
        val out = HashMap<String, CountFit>()
        for (kind in listOf(CORNERS, CARDS)) {
            val list = tips.filter {
                it.isCount && it.isSettled && it.won != null && it.rawProb > 0.0 &&
                    it.marketProb > 0.0 && it.marketProb < 1.0 &&
                    (BetMarkets.isCardMarket(it.market) == (kind == CARDS))
            }.sortedBy { it.createdAt }
            if (list.size < COUNT_MIN_TIPS) continue

            fun y(t: LoggedValueTip) = if (t.won == true) 1.0 else 0.0
            fun d(t: LoggedValueTip) = t.rawProb - t.marketProb

            fun fitTau(sample: List<LoggedValueTip>): Double {
                var num = 0.0
                var den = 0.0
                for (t in sample) {
                    num += (y(t) - t.marketProb) * d(t)
                    den += d(t) * d(t)
                }
                val lambda = COUNT_PRIOR_WEIGHT * (den / sample.size)
                return ((num + lambda * COUNT_PRIOR_TAU) / (den + lambda)).coerceIn(0.0, 0.9)
            }

            fun brier(sample: List<LoggedValueTip>, tau: Double): Double =
                sample.sumOf { t ->
                    val p = (t.marketProb + tau * d(t)).coerceIn(0.01, 0.99)
                    (p - y(t)) * (p - y(t))
                } / sample.size

            val split = (list.size * 0.75).toInt()
            val train = list.take(split)
            val test = list.drop(split)
            if (train.isEmpty() || test.isEmpty()) continue

            val trialTau = fitTau(train)
            val base = brier(test, COUNT_PRIOR_TAU)
            val fit = brier(test, trialTau)
            out[kind] = CountFit(
                tau = fitTau(list),
                tips = list.size,
                brierBase = base,
                brierFit = fit,
                useful = base - fit >= MIN_GAIN
            )
        }
        return out
    }

    fun learn(entries: List<CalibrationEntry>, tips: List<LoggedValueTip> = emptyList()): StackModel {
        val countFits = learnCounts(tips)
        val settled = entries.filter { it.isSettled }.sortedBy { it.createdAt }
        if (settled.size < StackModel.MIN_MATCHES) {
            return if (countFits.isEmpty()) StackModel.EMPTY else StackModel(emptyMap(), countFits)
        }

        // Piaccsoportonként: meccsenkénti minták (időrendben)
        val perGroup = HashMap<String, MutableList<List<Sample>>>()
        for (e in settled) {
            val h = e.finalHome ?: continue
            val a = e.finalAway ?: continue
            val r = StackModel.richnessOf(e.src ?: 0)

            fun one(p: Double, q: Double, y: Double, side: Int = 0): Sample? =
                if (p <= 0.0 || p >= 1.0 || q <= 0.0 || q >= 1.0) null
                else Sample(StackMath.features(p, q, r, StackModel.restSignal(e.restH, e.restA, side)), y, q)

            val g1 = listOfNotNull(
                one(e.pH, e.qH, if (h > a) 1.0 else 0.0, 1),
                one(e.pD, e.qD, if (h == a) 1.0 else 0.0),
                one(e.pA, e.qA, if (a > h) 1.0 else 0.0, -1)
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
        return StackModel(fits, countFits)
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
