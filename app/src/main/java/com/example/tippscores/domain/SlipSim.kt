package com.example.tippscores.domain

import kotlin.random.Random

/**
 * Szelvény-szimuláció: a szelvény meccseit egyszerre játssza le sokszor.
 * Az ugyanarra a meccsre tett lábak ugyanazt a lejátszott végeredményt kapják, így az összefüggésük
 * (pl. Hazai + 2,5 felett) helyesen számít. A végeredményből nem eldönthető piacok (szöglet, lap…)
 * a láb saját esélyével, függetlenül számítanak.
 */
object SlipSim {

    private const val MAXG = 12

    class Leg(
        val matchId: String,
        val market: String,
        val outcome: String,
        /** A láb saját (modell) esélye, ha a végeredményből nem eldönthető. */
        val prob: Double,
        /** Már eldőlt: true = nyert (vagy érvénytelen), false = vesztett, null = nyitott. */
        val decided: Boolean? = null,
        /** Lefújt meccs végeredménye, ha a láb még nincs lezárva. */
        val finalHome: Int? = null,
        val finalAway: Int? = null
    )

    enum class Mode { DONE, SCORE, OWN }

    class Result(
        val runs: Int,
        /** Az egész szelvény bejövésének esélye. */
        val chance: Double,
        /** Ha a lábak függetlenek lennének (az esélyek szorzata). */
        val independent: Double,
        /** Lábanként a bejövés esélye. */
        val legChance: DoubleArray,
        /** hits[k] = annak esélye, hogy pontosan k láb jön be. */
        val hits: DoubleArray,
        val modes: List<Mode>,
        /** Igaz, ha van legalább két láb ugyanazon a meccsen, végeredményből eldönthető piaccal. */
        val linked: Boolean
    )

    /**
     * [evaluate]: a piac kiértékelése egy végeredménnyel (null = nem eldönthető).
     * [inputs]: meccsenként a szimuláció bemenete; ahol nincs, ott a láb saját esélye számít.
     */
    fun run(
        legs: List<Leg>,
        inputs: Map<String, MatchSim.Input>,
        evaluate: (market: String, outcome: String, home: Int, away: Int) -> Boolean?,
        runs: Int,
        seed: Long = System.nanoTime(),
        progress: (Int) -> Unit = {},
        stop: () -> Boolean = { false }
    ): Result? {
        val n = legs.size
        val rnd = Random(seed)
        val modes = ArrayList<Mode>(n)
        val tables = arrayOfNulls<BooleanArray>(n)
        val fixed = arrayOfNulls<Boolean>(n)
        for ((i, leg) in legs.withIndex()) {
            when {
                leg.decided != null -> { modes += Mode.DONE; fixed[i] = leg.decided }
                leg.finalHome != null && leg.finalAway != null -> {
                    val v = runCatching { evaluate(leg.market, leg.outcome, leg.finalHome, leg.finalAway) }.getOrNull()
                    if (v != null) { modes += Mode.DONE; fixed[i] = v } else modes += Mode.OWN
                }
                inputs[leg.matchId] != null -> {
                    val t = BooleanArray((MAXG + 1) * (MAXG + 1))
                    var ok = true
                    loop@ for (h in 0..MAXG) for (a in 0..MAXG) {
                        val v = runCatching { evaluate(leg.market, leg.outcome, h, a) }.getOrNull()
                        if (v == null) { ok = false; break@loop }
                        t[h * (MAXG + 1) + a] = v
                    }
                    if (ok) { tables[i] = t; modes += Mode.SCORE } else modes += Mode.OWN
                }
                else -> modes += Mode.OWN
            }
        }
        val ids = legs.indices.filter { modes[it] == Mode.SCORE }.map { legs[it].matchId }.distinct()
        val samplers = ids.associateWith { MatchSim.Sampler(inputs.getValue(it)) }
        val legSampler = Array(n) { i -> if (modes[i] == Mode.SCORE) samplers[legs[i].matchId] else null }
        val linked = ids.any { id -> legs.indices.count { modes[it] == Mode.SCORE && legs[it].matchId == id } >= 2 }

        val legWins = IntArray(n)
        val hitCount = IntArray(n + 1)
        var all = 0
        val step = (runs / 40).coerceAtLeast(500)
        val samplerList = samplers.values.toList()
        for (r in 1..runs) {
            for (s in samplerList) s.next(rnd)
            var k = 0
            for (i in 0 until n) {
                val win = when (modes[i]) {
                    Mode.DONE -> fixed[i] == true
                    Mode.SCORE -> {
                        val s = legSampler[i]!!
                        tables[i]!![s.home.coerceAtMost(MAXG) * (MAXG + 1) + s.away.coerceAtMost(MAXG)]
                    }
                    Mode.OWN -> rnd.nextDouble() < legs[i].prob
                }
                if (win) { k++; legWins[i]++ }
            }
            hitCount[k]++
            if (k == n) all++
            if (r % step == 0) {
                if (stop()) return null
                progress(r)
            }
        }
        progress(runs)
        val d = runs.toDouble()
        val legChance = DoubleArray(n) { legWins[it] / d }
        return Result(
            runs = runs,
            chance = all / d,
            independent = legChance.fold(1.0) { acc, p -> acc * p },
            legChance = legChance,
            hits = DoubleArray(n + 1) { hitCount[it] / d },
            modes = modes,
            linked = linked
        )
    }
}
