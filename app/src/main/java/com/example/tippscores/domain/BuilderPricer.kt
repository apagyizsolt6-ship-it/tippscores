package com.example.tippscores.domain

import kotlin.math.exp

/**
 * Fogadáskészítő-árazó. Egy meccsen belül a tippek összefüggnek: ha mindkét csapat lő, a 2,5 gól felett is sokkal
 * valószínűbb. Ezért a gólos részeket nem szorozza össze, hanem a teljes eredménymátrixon számolja az együttes esélyt
 * ([BetMarkets.partWins] minden lehetséges végeredményre). A darabszámos részek (szöglet, les…) esélye külön jön, ezekkel
 * már szoroz (a gólokkal csak gyengén függenek össze).
 */
object BuilderPricer {

    private const val MAX_GOALS = 10
    private const val RHO = -0.06

    /** Poisson-eredménymátrix Dixon–Coles-korrekcióval; [i][j] = hazai i, vendég j gól esélye. */
    fun matrix(home: Double, away: Double): Array<DoubleArray> {
        fun pois(l: Double): DoubleArray { val o = DoubleArray(MAX_GOALS + 1); var p = exp(-l); o[0] = p; for (k in 1..MAX_GOALS) { p = p * l / k; o[k] = p }; return o }
        val ph = pois(home); val pa = pois(away)
        val m = Array(MAX_GOALS + 1) { i -> DoubleArray(MAX_GOALS + 1) { j -> ph[i] * pa[j] } }
        m[0][0] *= 1 - home * away * RHO; m[0][1] *= 1 + home * RHO; m[1][0] *= 1 + away * RHO; m[1][1] *= 1 - RHO
        val s = m.sumOf { it.sum() }
        for (r in m) for (j in r.indices) r[j] /= s
        return m
    }

    /** Egy rész esélye a mátrixból; null, ha a végeredményből nem dönthető el (darabszám, félidő). */
    fun single(part: String, m: Array<DoubleArray>): Double? = joint(listOf(part), m)

    /** A gólos részek együttes esélye; null, ha van köztük olyan, ami a végeredményből nem dönthető el. */
    fun joint(parts: List<String>, m: Array<DoubleArray>): Double? {
        var sum = 0.0
        for (i in m.indices) for (j in m[i].indices) {
            var all = true
            for (p in parts) {
                val w = BetMarkets.partWins(p, i, j) ?: return null
                if (!w) { all = false; break }
            }
            if (all) sum += m[i][j]
        }
        return sum
    }

    class Price(
        val parts: List<Pair<String, Double>>,
        /** Ha függetlenek lennének: az egyes esélyek szorzata. */
        val independent: Double,
        /** A valódi együttes esély. */
        val joint: Double,
        /** Igaz, ha a részek ütik egymást (a valódi esély sokkal kisebb a szorzatnál). */
        val clash: Boolean,
        /** Részek, amelyeket a motor nem tudott árazni (nincs adat). */
        val unknown: List<String>
    ) {
        val fair: Double get() = if (joint > 0.0) 1.0 / joint else 999.0
        fun value(odd: Double): Double = joint * odd - 1.0
    }

    /**
     * Az árazás. [counts]: a darabszámos részek esélye (például a [CountEngine]-ből); ami ott sincs, az [Price.unknown]-ba kerül.
     */
    fun price(parts: List<String>, m: Array<DoubleArray>, counts: (String) -> Double?): Price {
        val goal = parts.filter { single(it, m) != null }
        val rest = parts - goal.toSet()
        val singles = goal.map { it to single(it, m)!! } + rest.mapNotNull { p -> counts(p)?.let { p to it } }
        val unknown = rest.filter { counts(it) == null }
        val independent = singles.fold(1.0) { a, (_, p) -> a * p }
        val jointGoals = if (goal.isEmpty()) 1.0 else joint(goal, m) ?: 0.0
        val joint = jointGoals * rest.mapNotNull { counts(it) }.fold(1.0) { a, p -> a * p }
        return Price(singles, independent, joint, independent > 0.0 && joint < independent * 0.5, unknown)
    }

    /**
     * Ha egy rész cseréje (ugyanaz a piac, egy vonallal lejjebb vagy feljebb) javít az értéken, azt javasolja.
     * [alternatives]: részenként a lehetséges cserék a szorzóváltozással (a teljes kombó új szorzója).
     */
    fun better(parts: List<String>, m: Array<DoubleArray>, counts: (String) -> Double?, odd: Double, alternatives: Map<String, List<Pair<String, Double>>>): Pair<String, String>? {
        val base = price(parts, m, counts).value(odd)
        var best: Triple<String, String, Double>? = null
        for ((from, opts) in alternatives) for ((to, newOdd) in opts) {
            val v = price(parts.map { if (it == from) to else it }, m, counts).value(newOdd)
            if (v > base + 0.02 && v > (best?.third ?: 0.0)) best = Triple(from, to, v)
        }
        return best?.let { it.first to it.second }
    }
}
