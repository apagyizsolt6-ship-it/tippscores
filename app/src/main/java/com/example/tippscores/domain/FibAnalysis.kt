package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import java.util.Random

/** Elemzések a Fibonacci-sorozatokhoz: találati arány, töréspont, szimuláció, piaci esélybecslés, export. */
object FibAnalysis {

    private fun settled(all: List<Slip>, cfg: FibConfig): List<Slip> =
        FibSeries.seriesSlips(all, cfg).filter { s ->
            s.status != SlipStatus.OPEN && !(s.legs.isNotEmpty() && s.legs.all { it.voided })
        }

    data class HitStats(val n: Int, val wins: Int, val rate: Double, val avgOdd: Double, val breakEven: Double)

    fun hit(all: List<Slip>, cfg: FibConfig): HitStats {
        val s = settled(all, cfg)
        val wins = s.count { it.status == SlipStatus.WON }
        val avgOdd = if (s.isEmpty()) 0.0 else s.map { it.combinedOdd }.average()
        return HitStats(
            n = s.size, wins = wins,
            rate = if (s.isEmpty()) 0.0 else wins.toDouble() / s.size,
            avgOdd = avgOdd,
            breakEven = if (avgOdd > 1.0) 1.0 / avgOdd else 0.0
        )
    }

    data class Bucket(val label: String, val n: Int, val wins: Int, val breakEven: Double) {
        val rate: Double get() = if (n == 0) 0.0 else wins.toDouble() / n
        /** Igaz, ha elég minta van és a találati arány a töréspont alatt van. */
        val bad: Boolean get() = n >= 3 && breakEven > 0.0 && rate < breakEven
    }

    private fun bucketOf(label: String, list: List<Slip>): Bucket {
        val odds = list.map { it.combinedOdd }
        val be = if (odds.isEmpty()) 0.0 else 1.0 / odds.average()
        return Bucket(label, list.size, list.count { it.status == SlipStatus.WON }, be)
    }

    fun byLeague(all: List<Slip>, cfg: FibConfig): List<Bucket> =
        settled(all, cfg)
            .groupBy { it.legs.firstOrNull()?.leagueName.orEmpty().ifBlank { "?" } }
            .map { (k, v) -> bucketOf(k, v) }
            .sortedByDescending { it.n }

    fun byOddBand(all: List<Slip>, cfg: FibConfig): List<Bucket> {
        val s = settled(all, cfg)
        val bands = listOf(
            "2,50 alatt" to { o: Double -> o < 2.5 },
            "2,50–3,19" to { o: Double -> o >= 2.5 && o < 3.2 },
            "3,20 fölött" to { o: Double -> o >= 3.2 }
        )
        return bands.map { (label, f) -> bucketOf(label, s.filter { f(it.combinedOdd) }) }.filter { it.n > 0 }
    }

    data class SimResult(
        val bets: Int,
        val trials: Int,
        val pReach8: Double,
        val pReach10: Double,
        val pReach12: Double,
        val pReach15: Double,
        val medianMaxLevel: Int,
        val p95MaxLoss: Double,
        val pNegative: Double,
        val medianBalance: Double
    )

    /** Monte Carlo: `bets` fogadás, `trials` próbálkozás a megadott találati aránnyal és szorzóval. */
    fun simulate(p: Double, odd: Double, unit: Int, bets: Int = 100, trials: Int = 4000, seed: Long = 7L, table: List<Long>? = null): SimResult {
        val rnd = Random(seed)
        val maxLevels = IntArray(trials)
        val maxLosses = DoubleArray(trials)
        val finals = DoubleArray(trials)
        var neg = 0
        for (t in 0 until trials) {
            var level = 1
            var cum = 0.0
            var bal = 0.0
            var maxL = 1
            var maxLoss = 0.0
            for (b in 0 until bets) {
                val stake = if (table != null) {
                    table[(level - 1).coerceIn(0, table.size - 1)].toDouble()
                } else if (level > FibSeries.WARN_LEVEL && odd > 1.0) {
                    cum / (odd - 1.0)
                } else {
                    FibSeries.baseStake(level.coerceAtMost(60), unit).toDouble()
                }
                if (rnd.nextDouble() < p) {
                    bal += stake * (odd - 1.0)
                    level = 1; cum = 0.0
                } else {
                    bal -= stake
                    cum += stake
                    level++
                    if (table != null && level > table.size) { level = 1; cum = 0.0 }
                    if (level > maxL) maxL = level
                    if (cum > maxLoss) maxLoss = cum
                }
            }
            maxLevels[t] = maxL
            maxLosses[t] = maxLoss
            finals[t] = bal
            if (bal < 0) neg++
        }
        fun reach(l: Int) = maxLevels.count { it >= l }.toDouble() / trials
        maxLevels.sort(); maxLosses.sort(); finals.sort()
        return SimResult(
            bets, trials, reach(8), reach(10), reach(12), reach(15),
            maxLevels[trials / 2], maxLosses[(trials * 95) / 100], neg.toDouble() / trials, finals[trials / 2]
        )
    }

    // ---- Piaci esélybecslés a G/G + x,5 igen kimenetelre ----

    private fun poisson(l: Double, k: Int): Double {
        var p = Math.exp(-l)
        for (i in 1..k) p *= l / i
        return p
    }

    /** Összgól-várható érték úgy, hogy P(gólok ≥ minGoals) = pOver. */
    internal fun lambdaFor(pOver: Double, minGoals: Int): Double {
        var lo = 0.2
        var hi = 9.0
        repeat(40) {
            val mid = (lo + hi) / 2
            var below = 0.0
            for (k in 0 until minGoals) below += poisson(mid, k)
            if (1.0 - below < pOver) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }

    /**
     * A G/G + Több mint [line] igen esélye a piac gólvonalából (és az 1X2 szorzókból a hazai/vendég arányhoz).
     * Becslés, nem pontos modell: a függetlenül Poisson-eloszlású gólokat feltételezi.
     */
    fun ggOverEstimate(over: Double?, under: Double?, pHome: Double?, pAway: Double?, line: Double): Double? {
        if (over == null || under == null || over <= 1.0 || under <= 1.0) return null
        val pOver = (1.0 / over) / (1.0 / over + 1.0 / under)
        val minGoals = (line + 0.5).toInt()
        val total = lambdaFor(pOver, minGoals)
        val share = if (pHome != null && pAway != null) (0.5 + 0.5 * (pHome - pAway)).coerceIn(0.25, 0.75) else 0.5
        val lh = total * share
        val la = total * (1 - share)
        var sum = 0.0
        for (h in 1..12) for (a in 1..12) if (h + a >= minGoals) sum += poisson(lh, h) * poisson(la, a)
        return sum.coerceIn(0.0, 1.0)
    }

    // ---- Export ----

    fun csv(all: List<Slip>, cfg: FibConfig): String {
        val df = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
        val sb = StringBuilder("datum;szint;mérkőzés;piac;tét;szorzó;állapot;profit\n")
        var level = if (cfg.overrideLevel >= 1) cfg.overrideLevel else 1
        for (s in FibSeries.seriesSlips(all, cfg)) {
            val leg = s.legs.firstOrNull()
            val match = leg?.let { "${it.homeTeam} - ${it.awayTeam}" }.orEmpty().replace(';', ',')
            sb.append(df.format(java.util.Date(s.createdAt))).append(';')
                .append(level).append(';')
                .append(match).append(';')
                .append(leg?.outcome.orEmpty().replace(';', ',')).append(';')
                .append(s.stake).append(';')
                .append(String.format(java.util.Locale.US, "%.2f", s.combinedOdd)).append(';')
                .append(s.status.name).append(';')
                .append(s.profit?.let { Math.round(it).toString() } ?: "").append('\n')
            val void = s.legs.isNotEmpty() && s.legs.all { it.voided }
            when {
                s.status == SlipStatus.OPEN || void -> Unit
                s.status == SlipStatus.WON -> level = 1
                else -> level++
            }
        }
        return sb.toString()
    }
}
