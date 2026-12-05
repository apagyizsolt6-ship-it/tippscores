package com.example.tippscores.domain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random

/** Egy lehetséges végeredmény és az esélye. */
data class ScoreLine(val home: Int, val away: Int, val prob: Double)

/** Egy tipp esélyének sávja a szimulációból: átlag, alsó (10%) és felső (90%) érték. */
data class PickBand(val mean: Double, val low: Double, val high: Double) {
    val width: Double get() = high - low
}

/** Egy meccs Monte Carlo szimulációjának összegzése. */
data class MatchSimulation(
    val expHome: Double,
    val expAway: Double,
    /** A várható gólok bizonytalansága (a logaritmikus szórás). */
    val sigma: Double,
    val draws: Int,
    val samples: Int,
    val homeWin: Double,
    val draw: Double,
    val awayWin: Double,
    val over15: Double,
    val over25: Double,
    val over35: Double,
    val btts: Double,
    /** A legvalószínűbb végeredmények (a lejátszott meccsekből). */
    val topScores: List<ScoreLine>,
    /** Az összgól eloszlása 0..6+ (az utolsó elem: 6 vagy több). */
    val goalDist: List<Double>,
    /** Kulcsonként a tipp esély-sávja. */
    val picks: Map<String, PickBand>
)

/**
 * Monte Carlo meccs-szimuláció. A modell várható góljait nem tekinti biztosnak: sokszor (DRAWS) kihúz
 * egy-egy lehetséges „valódi” várható gólpárt a bizonytalanság körül, mindegyikre kiszámolja a teljes
 * Poisson-gólmátrixot, majd az így kapott esélyek átlagából és szóródásából lesz a tipp esély-sávja.
 * Ezen felül SAMPLES db meccset le is játszik, ebből a legvalószínűbb végeredmények jönnek.
 * Tiszta függvények, a kimenet a magértéktől (seed) függ: ugyanarra a meccsre mindig ugyanaz.
 */
object ScoreSim {

    const val DRAWS = 400
    const val SAMPLES = 8000
    private const val MAXG = 10
    private const val N = MAXG + 1

    /** Poisson-eloszlás 0..MAXG gólra (a hiányzó farok miatt normálva). */
    fun pmf(lambda: Double): DoubleArray {
        val l = lambda.coerceIn(0.05, 6.0)
        val out = DoubleArray(N)
        var p = exp(-l)
        out[0] = p
        for (k in 1..MAXG) {
            p = p * l / k
            out[k] = p
        }
        val s = out.sum()
        for (i in out.indices) out[i] = out[i] / s
        return out
    }

    /** A gólmodellel kiértékelhető tipp igazságtáblája a (hazai, vendég) párokra; null, ha a piac nem gólpiac. */
    fun truth(key: String): BooleanArray? {
        if (AdvisorSettle.evaluate(key, 0, 0, null) == null) return null
        val t = BooleanArray(N * N)
        for (i in 0 until N) for (j in 0 until N) t[i * N + j] = AdvisorSettle.evaluate(key, i, j, null) == true
        return t
    }

    /** A várható gólok bizonytalansága: gyengébb adatnál és alsóbb ligában nagyobb. */
    fun sigmaFor(quality: Int, tier: LeagueTier): Double =
        ((0.30 - 0.18 * quality.coerceIn(0, 100) / 100.0) / tier.trust).coerceIn(0.08, 0.40)

    private fun gauss(rnd: Random): Double {
        val u1 = rnd.nextDouble().coerceAtLeast(1e-12)
        val u2 = rnd.nextDouble()
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
    }

    private fun prob(mix: DoubleArray, t: BooleanArray): Double {
        var s = 0.0
        for (i in mix.indices) if (t[i]) s += mix[i]
        return s
    }

    fun simulate(
        expHome: Double,
        expAway: Double,
        quality: Int,
        tier: LeagueTier,
        seed: Long,
        keys: List<String>
    ): MatchSimulation {
        val rnd = Random(seed)
        val sigma = sigmaFor(quality, tier)
        val truths = HashMap<String, BooleanArray>()
        keys.forEach { k -> truth(k)?.let { truths[k] = it } }

        val cumH = Array(DRAWS) { DoubleArray(N) }
        val cumA = Array(DRAWS) { DoubleArray(N) }
        val mix = DoubleArray(N * N)
        val perKey = HashMap<String, DoubleArray>()
        truths.keys.forEach { perKey[it] = DoubleArray(DRAWS) }

        for (d in 0 until DRAWS) {
            val lh = expHome * exp(sigma * gauss(rnd) - sigma * sigma / 2.0)
            val la = expAway * exp(sigma * gauss(rnd) - sigma * sigma / 2.0)
            val ph = pmf(lh)
            val pa = pmf(la)
            var ch = 0.0
            var ca = 0.0
            for (i in 0 until N) {
                ch += ph[i]
                ca += pa[i]
                cumH[d][i] = ch
                cumA[d][i] = ca
            }
            for (i in 0 until N) for (j in 0 until N) mix[i * N + j] += ph[i] * pa[j] / DRAWS
            for ((k, t) in truths) {
                var s = 0.0
                for (i in 0 until N) for (j in 0 until N) if (t[i * N + j]) s += ph[i] * pa[j]
                perKey[k]!![d] = s
            }
        }

        val bands = HashMap<String, PickBand>()
        for ((k, arr) in perKey) {
            val sorted = arr.sortedArray()
            bands[k] = PickBand(
                mean = arr.average(),
                low = sorted[(DRAWS * 0.10).toInt()],
                high = sorted[(DRAWS * 0.90).toInt().coerceAtMost(DRAWS - 1)]
            )
        }

        // Lejátszott meccsek: a legvalószínűbb végeredmények
        val counts = IntArray(N * N)
        for (s in 0 until SAMPLES) {
            val d = rnd.nextInt(DRAWS)
            val u = rnd.nextDouble()
            val v = rnd.nextDouble()
            var hg = MAXG
            for (i in 0 until N) if (cumH[d][i] >= u) { hg = i; break }
            var ag = MAXG
            for (i in 0 until N) if (cumA[d][i] >= v) { ag = i; break }
            counts[hg * N + ag]++
        }
        val top = counts.indices.sortedByDescending { counts[it] }.take(5)
            .map { ScoreLine(it / N, it % N, counts[it].toDouble() / SAMPLES) }

        val goalDist = DoubleArray(7)
        for (i in 0 until N) for (j in 0 until N) goalDist[minOf(i + j, 6)] += mix[i * N + j]

        fun p(key: String): Double = prob(mix, truth(key) ?: BooleanArray(N * N))
        val over = { total: Int ->
            var s = 0.0
            for (i in 0 until N) for (j in 0 until N) if (i + j >= total) s += mix[i * N + j]
            s
        }
        return MatchSimulation(
            expHome = expHome, expAway = expAway, sigma = sigma, draws = DRAWS, samples = SAMPLES,
            homeWin = p("1X2:H"), draw = p("1X2:D"), awayWin = p("1X2:A"),
            over15 = over(2), over25 = over(3), over35 = over(4), btts = p("BTTS:Y"),
            topScores = top, goalDist = goalDist.toList(), picks = bands
        )
    }

    /** Egy tipp meccsének szimulációja (a tipp piacával együtt); null, ha nincs várható gól. */
    fun forPick(p: AdvisorPick, extraKeys: List<String> = emptyList()): MatchSimulation? {
        if (p.expHome <= 0.0 || p.expAway <= 0.0) return null
        return simulate(
            p.expHome, p.expAway, p.quality, p.leagueTier,
            seed = p.matchId.hashCode().toLong() * 31L + 7L,
            keys = listOf(p.key) + extraKeys
        )
    }
}
