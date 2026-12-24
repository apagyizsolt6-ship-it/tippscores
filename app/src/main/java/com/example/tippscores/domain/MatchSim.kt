package com.example.tippscores.domain

import kotlin.math.exp
import kotlin.random.Random

/**
 * Meccs-szimulátor: a két csapat várható gólszámából sokszor lejátssza a meccset.
 * A gólok időben nem egyenletesek: a hajrában és a ráadásperceknél nagyobb az esélyük.
 * Élőben az aktuális percből és állásból indul, a piros lapokat és az élő nyomást is figyelembe veszi.
 */
object MatchSim {

    const val FULL = 90
    const val CAP = 5
    val RUN_OPTIONS = listOf(1_000, 10_000, 50_000, 100_000)
    const val LIVE_MAX = 10_000

    private const val OWN_RED = 0.80
    private const val OPP_RED = 1.18

    /** Percenkénti gól-súly (1..90. perc), összege 1. A 45. és a 90. perc a ráadást is tartalmazza. */
    private val WEIGHTS: DoubleArray = DoubleArray(FULL) { i ->
        val m = i + 1
        val base = 0.85 + 0.40 * m / FULL
        when (m) {
            45 -> base * 2.2
            90 -> base * 3.4
            in 1..4 -> base * 0.75
            else -> base
        }
    }.let { w -> val s = w.sum(); DoubleArray(w.size) { w[it] / s } }

    /** Kumulált súly: CUM[k] = az 1..k. perc súlya. */
    private val CUM: DoubleArray = DoubleArray(FULL + 1).also { c -> for (i in 0 until FULL) c[i + 1] = c[i] + WEIGHTS[i] }

    enum class Source { RATINGS, MIXED, ODDS }

    class Input(
        val home: Double,
        val away: Double,
        val source: Source,
        val minute: Int = 0,
        val homeGoals: Int = 0,
        val awayGoals: Int = 0,
        val homeReds: Int = 0,
        val awayReds: Int = 0,
        /** 0..1, az utolsó percek szöglet- és lapüteméből. */
        val pressure: Float = 0f
    ) {
        val live: Boolean get() = minute > 0
    }

    class Result(
        val runs: Int,
        /** [hazai gól][vendég gól], CAP = CAP vagy több. */
        val grid: Array<DoubleArray>,
        val homeWin: Double,
        val draw: Double,
        val awayWin: Double,
        val over: DoubleArray,
        val btts: Double,
        val moreGoal: Double,
        val nextHome: Double,
        val nextAway: Double,
        /** Annak esélye, hogy az adott 15 perces szakaszban lesz gól (csak a még hátralévő részben). */
        val segments: DoubleArray,
        /** Az első (élőben a következő) gól átlagos perce, ha lesz. */
        val nextMinute: Double?,
        val avgHome: Double,
        val avgAway: Double
    ) {
        fun top(n: Int): List<Triple<Int, Int, Double>> =
            (0..CAP).flatMap { h -> (0..CAP).map { a -> Triple(h, a, grid[h][a]) } }.sortedByDescending { it.third }.take(n)
    }

    enum class Kind { GOAL, YELLOW, RED }
    class Event(val minute: Int, val home: Boolean, val kind: Kind)
    class Replay(val events: List<Event>, val homeGoals: Int, val awayGoals: Int)

    /** A hátralévő gólsúly a megadott perc után (90 után a ráadás egy kis maradéka). */
    fun remaining(minute: Int): Double =
        if (minute >= FULL) WEIGHTS[FULL - 1] * 0.25 else 1.0 - CUM[minute.coerceAtLeast(0)]

    private fun lambdas(i: Input): Pair<Double, Double> {
        val rest = remaining(i.minute)
        var lh = i.home * rest
        var la = i.away * rest
        repeat(i.homeReds.coerceAtMost(2)) { lh *= OWN_RED; la *= OPP_RED }
        repeat(i.awayReds.coerceAtMost(2)) { la *= OWN_RED; lh *= OPP_RED }
        if (i.live && i.pressure > 0f) {
            val f = 1.0 + 0.15 * i.pressure
            lh *= f; la *= f
        }
        return lh to la
    }

    private fun poisson(rnd: Random, lambda: Double): Int {
        if (lambda <= 0.0) return 0
        val l = exp(-lambda)
        var k = 0
        var p = 1.0
        do { k++; p *= rnd.nextDouble() } while (p > l && k < 30)
        return k - 1
    }

    /** Egy gól perce a hátralévő időből, a súlyok szerint. */
    private fun minuteOf(rnd: Random, from: Int): Int {
        if (from >= FULL) return FULL
        val lo = CUM[from]
        val x = lo + rnd.nextDouble() * (1.0 - lo)
        var a = from
        var b = FULL
        while (a < b) {
            val mid = (a + b) / 2
            if (CUM[mid + 1] < x) a = mid + 1 else b = mid
        }
        return (a + 1).coerceIn(from + 1, FULL)
    }

    /**
     * Lejátssza a meccset [runs]-szor. A [progress] a kész lejátszások számát kapja (kb. 40 lépésben),
     * a [stop] igaz értékére félbeszakad (null az eredmény).
     */
    fun run(input: Input, runs: Int, seed: Long = System.nanoTime(), progress: (Int) -> Unit = {}, stop: () -> Boolean = { false }): Result? {
        val rnd = Random(seed)
        val (lh, la) = lambdas(input)
        val grid = Array(CAP + 1) { DoubleArray(CAP + 1) }
        var hw = 0; var dr = 0; var aw = 0; var bt = 0; var more = 0; var nh = 0; var na = 0
        val over = IntArray(4)
        val seg = IntArray(6)
        var nextSum = 0.0
        var sumH = 0L; var sumA = 0L
        val step = (runs / 40).coerceAtLeast(500)
        val segHit = BooleanArray(6)
        for (r in 1..runs) {
            val gh = poisson(rnd, lh)
            val ga = poisson(rnd, la)
            var first = Int.MAX_VALUE
            var firstHome = false
            java.util.Arrays.fill(segHit, false)
            for (g in 0 until gh + ga) {
                val m = minuteOf(rnd, input.minute)
                segHit[((m - 1) / 15).coerceIn(0, 5)] = true
                if (m < first) { first = m; firstHome = g < gh }
            }
            for (s in 0..5) if (segHit[s]) seg[s]++
            if (gh + ga > 0) {
                more++
                nextSum += first
                if (firstHome) nh++ else na++
            }
            val h = input.homeGoals + gh
            val a = input.awayGoals + ga
            sumH += h; sumA += a
            grid[h.coerceAtMost(CAP)][a.coerceAtMost(CAP)] += 1.0
            when { h > a -> hw++; h == a -> dr++; else -> aw++ }
            if (h > 0 && a > 0) bt++
            val t = h + a
            for (k in 0..3) if (t > k + 0.5) over[k]++
            if (r % step == 0) {
                if (stop()) return null
                progress(r)
            }
        }
        progress(runs)
        val n = runs.toDouble()
        for (row in grid) for (j in row.indices) row[j] /= n
        return Result(
            runs = runs, grid = grid,
            homeWin = hw / n, draw = dr / n, awayWin = aw / n,
            over = DoubleArray(4) { over[it] / n }, btts = bt / n,
            moreGoal = more / n, nextHome = nh / n, nextAway = na / n,
            segments = DoubleArray(6) { seg[it] / n },
            nextMinute = if (more > 0) nextSum / more else null,
            avgHome = sumH / n, avgAway = sumA / n
        )
    }

    /** Gyors végeredmény-sorsoló a szelvény-szimulációhoz: [home]/[away] a lefújáskori gólszám. */
    class Sampler(private val input: Input) {
        private val lh: Double
        private val la: Double
        init { val l = lambdas(input); lh = l.first; la = l.second }
        var home = 0
            private set
        var away = 0
            private set
        fun next(rnd: Random) {
            home = input.homeGoals + poisson(rnd, lh)
            away = input.awayGoals + poisson(rnd, la)
        }
    }

    /** Egy lehetséges meccs eseményekkel (gólok és lapok) a visszajátszáshoz. */
    fun sample(input: Input, seed: Long = System.nanoTime()): Replay {
        val rnd = Random(seed)
        val (lh, la) = lambdas(input)
        val gh = poisson(rnd, lh)
        val ga = poisson(rnd, la)
        val from = input.minute
        val ev = ArrayList<Event>()
        repeat(gh) { ev += Event(minuteOf(rnd, from), true, Kind.GOAL) }
        repeat(ga) { ev += Event(minuteOf(rnd, from), false, Kind.GOAL) }
        val rest = remaining(from)
        repeat(poisson(rnd, 1.9 * rest)) { ev += Event(from + 1 + rnd.nextInt((FULL - from).coerceAtLeast(1)), true, Kind.YELLOW) }
        repeat(poisson(rnd, 2.1 * rest)) { ev += Event(from + 1 + rnd.nextInt((FULL - from).coerceAtLeast(1)), false, Kind.YELLOW) }
        if (rnd.nextDouble() < 0.10 * rest) ev += Event(from + 1 + rnd.nextInt((FULL - from).coerceAtLeast(1)), rnd.nextBoolean(), Kind.RED)
        return Replay(ev.sortedBy { it.minute }, input.homeGoals + gh, input.awayGoals + ga)
    }

    // ---- Várható gólok a szorzókból ----

    private fun pois(l: Double, k: Int): Double {
        var p = exp(-l)
        for (i in 1..k) p *= l / i
        return p
    }

    private fun overProb(total: Double, line: Double): Double {
        var under = 0.0
        for (k in 0..line.toInt()) under += pois(total, k)
        return 1.0 - under
    }

    private fun homeMinusAway(lh: Double, la: Double): Double {
        val ph = DoubleArray(13) { pois(lh, it) }
        val pa = DoubleArray(13) { pois(la, it) }
        var d = 0.0
        for (h in 0..12) for (a in 0..12) if (h > a) d += ph[h] * pa[a] else if (a > h) d -= ph[h] * pa[a]
        return d
    }

    /**
     * Visszafejti a várható gólokat az 1X2 (és ha van, a 2,5 gólvonal) szorzóiból.
     * [overOdd]/[underOdd] a 2,5 felett/alatt szorzója.
     */
    fun fromOdds(home: Double, draw: Double, away: Double, overOdd: Double?, underOdd: Double?): Pair<Double, Double>? {
        if (home <= 1.0 || draw <= 1.0 || away <= 1.0) return null
        val s = 1 / home + 1 / draw + 1 / away
        val p1 = 1 / home / s
        val p2 = 1 / away / s
        val pOver = when {
            overOdd != null && underOdd != null && overOdd > 1 && underOdd > 1 -> (1 / overOdd) / (1 / overOdd + 1 / underOdd)
            overOdd != null && overOdd > 1 -> (1 / overOdd) * 0.95
            else -> null
        }
        var total = 2.6
        if (pOver != null) {
            var lo = 0.4; var hi = 6.5
            repeat(40) { val mid = (lo + hi) / 2; if (overProb(mid, 2.5) < pOver) lo = mid else hi = mid }
            total = (lo + hi) / 2
        }
        val target = p1 - p2
        var lo = 0.03; var hi = 0.97
        repeat(40) {
            val mid = (lo + hi) / 2
            if (homeMinusAway(total * mid, total * (1 - mid)) < target) lo = mid else hi = mid
        }
        val share = (lo + hi) / 2
        return total * share to total * (1 - share)
    }
}
