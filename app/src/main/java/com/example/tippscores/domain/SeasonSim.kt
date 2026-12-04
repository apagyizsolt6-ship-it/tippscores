package com.example.tippscores.domain

import java.util.Random

data class SimResult(
    /** A keret a végén: pesszimista (10%), középső (50%) és optimista (90%) kimenetel. */
    val p10: Double,
    val p50: Double,
    val p90: Double,
    /** Az esély, hogy a végén kevesebb a keret, mint az induláskor. */
    val lossChance: Double,
    /** Az esély, hogy a keret menet közben a tét alá esik (nem lehet folytatni). */
    val ruinChance: Double,
    /** A három görbe lépésenként (0. elem = induló keret). */
    val p10Path: List<Double>,
    val p50Path: List<Double>,
    val p90Path: List<Double>
)

/** Monte Carlo szimuláció: hogyan alakulhat a keret adott találati aránnyal, szorzóval és téttel. */
object SeasonSim {

    fun simulate(
        bankroll: Double,
        stake: Double,
        odd: Double,
        winProb: Double,
        count: Int,
        runs: Int = 2000,
        seed: Long = 42L
    ): SimResult {
        val n = count.coerceIn(1, 500)
        val p = winProb.coerceIn(0.0, 1.0)
        val rnd = Random(seed)
        val finals = DoubleArray(runs)
        // steps[i][run]
        val steps = Array(n + 1) { DoubleArray(runs) }
        var ruined = 0

        for (r in 0 until runs) {
            var b = bankroll
            var broke = false
            steps[0][r] = b
            for (i in 1..n) {
                if (!broke && b < stake) {
                    broke = true
                    ruined++
                }
                if (!broke) {
                    b += if (rnd.nextDouble() < p) stake * (odd - 1.0) else -stake
                }
                steps[i][r] = b
            }
            finals[r] = b
        }

        fun pct(values: DoubleArray, q: Double): Double {
            val sorted = values.sortedArray()
            val idx = ((sorted.size - 1) * q).toInt().coerceIn(0, sorted.size - 1)
            return sorted[idx]
        }

        val p10 = ArrayList<Double>(n + 1)
        val p50 = ArrayList<Double>(n + 1)
        val p90 = ArrayList<Double>(n + 1)
        for (i in 0..n) {
            val sorted = steps[i].sortedArray()
            p10.add(sorted[((runs - 1) * 0.10).toInt()])
            p50.add(sorted[((runs - 1) * 0.50).toInt()])
            p90.add(sorted[((runs - 1) * 0.90).toInt()])
        }

        return SimResult(
            p10 = pct(finals, 0.10),
            p50 = pct(finals, 0.50),
            p90 = pct(finals, 0.90),
            lossChance = finals.count { it < bankroll } / runs.toDouble(),
            ruinChance = ruined / runs.toDouble(),
            p10Path = p10,
            p50Path = p50,
            p90Path = p90
        )
    }
}
