package com.example.tippscores.domain

import kotlin.math.exp

/**
 * Élő esélyek: egy tipp (vagy egy egész szelvény) esélye a meccs pillanatnyi állásából.
 *
 * Gólos rész: a hátralévő időre jutó várható gólokból (Poisson) a lehetséges végeredményeken számol, a mostani állást
 * hozzáadva ([BetMarkets.partWins]). Darabszámos rész (szöglet, lap, szabálytalanság, les): a meccs eddigi tempóját és a
 * csapatok szokásos tempóját keveri, a hátralévő időre negatív binomiálissal ([CountEngine.pmf]).
 */
object LiveChance {

    /** A rendes játékidő percei a ráadással együtt (átlagosan). */
    const val FULL = 94.0
    private const val MAX_ADD = 8

    /** A gólvárakozás a meccs hátralévő részére. */
    fun remaining(minute: Int, total: Double): Double = (total * ((FULL - minute.coerceIn(0, 93)) / FULL)).coerceAtLeast(0.0)

    private fun pois(l: Double): DoubleArray {
        val o = DoubleArray(MAX_ADD + 1)
        var p = exp(-l); o[0] = p
        for (k in 1..MAX_ADD) { p = p * l / k; o[k] = p }
        return o
    }

    /** A gólos részek együttes esélye a mostani állásból; null, ha valamelyik nem dönthető el a végeredményből. */
    fun goals(parts: List<String>, home: Int, away: Int, minute: Int, lambdaHome: Double, lambdaAway: Double): Double? {
        val ph = pois(remaining(minute, lambdaHome))
        val pa = pois(remaining(minute, lambdaAway))
        var sum = 0.0
        for (i in 0..MAX_ADD) for (j in 0..MAX_ADD) {
            var all = true
            for (p in parts) {
                val w = BetMarkets.partWins(p, home + i, away + j) ?: return null
                if (!w) { all = false; break }
            }
            if (all) sum += ph[i] * pa[j]
        }
        return sum.coerceIn(0.0, 1.0)
    }

    /** A meccs végére várható darabszám és a „felett” esély egy vonalra. */
    class Pace(val now: Int, val minute: Int, val perMinute: Double, val expectedEnd: Double, val line: Double, val prob: Double) {
        val fair: Double get() = if (prob > 0) 1.0 / prob else 99.0
        /** Hány kell még a vonal átlépéséhez. */
        val missing: Int get() = (line + 0.5 - now).toInt().coerceAtLeast(0)
    }

    /**
     * [pre]: a meccs előtti várható összesen (például 24,9 szabálytalanság); [now]: az eddigi darabszám a [minute]. percben.
     * A meccs tempója annál nagyobb súlyt kap, minél több idő telt el (legfeljebb 70%).
     */
    fun pace(now: Int, minute: Int, pre: Double, line: Double, dispersion: Double, over: Boolean = true): Pace {
        val m = minute.coerceIn(1, 93)
        val matchRate = now.toDouble() / m
        val preRate = pre / 90.0
        val w = (m / 90.0).coerceAtMost(0.7)
        val rate = matchRate * w + preRate * (1 - w)
        val rest = rate * (FULL - m).coerceAtLeast(0.0)
        val need = (line + 0.5 - now).toInt()
        val prob = when {
            need <= 0 -> 1.0
            else -> {
                val p = CountEngine.pmf(need + 1, rest, dispersion)
                (1.0 - p.take(need).sum()).coerceIn(0.0, 1.0)
            }
        }
        return Pace(now, m, rate, now + rest, line, if (over) prob else 1.0 - prob)
    }

    /**
     * Élő jelzés egy darabszámos piacra: a meccs előtti szokásos vonalon (ahol legalább 58% volt az esély) a tempó szerint
     * most legalább [MIN_PROB] az esély, és még nem jött be. null, ha nincs ilyen.
     */
    fun signal(now: Int, minute: Int, pre: CountExpectation, kind: MoreMarkets.Kind, dispersion: Double): Pace? {
        if (minute < MIN_MINUTE || minute > 80) return null
        val lines = CountEngine.lines(pre.total).map { CountEngine.line(kind, pre, it, true, dispersion) }
        val base = lines.filter { it.prob >= 0.58 }.maxByOrNull { it.line } ?: return null
        if (now > base.line) return null
        val p = pace(now, minute, pre.total, base.line, dispersion)
        // Csak ha a meccs tempója is a csapatok szokásosa fölött van
        if (p.prob < MIN_PROB || now.toDouble() / minute < pre.total / 90.0) return null
        return p
    }

    const val MIN_PROB = 0.80
    const val MIN_MINUTE = 30

    /** Egy láb élő állapota a kiszállás-számításhoz. */
    class Leg(
        /** true / false: már eldőlt; null: még fut vagy nem kezdődött el. */
        val decided: Boolean?,
        /** A végeredményből eldönthető részek (gólos tipp); null, ha nem ilyen. */
        val goalParts: List<String>?,
        /** A darabszámos rész vonala és iránya; null, ha nem ilyen. */
        val countLine: Double? = null, val countOver: Boolean = true, val countNow: Int? = null, val countPre: Double? = null, val dispersion: Double = 1.3,
        val home: Int = 0, val away: Int = 0,
        /** A meccs perce; null = még nem kezdődött el. */
        val minute: Int? = null,
        val lambdaHome: Double = 1.4, val lambdaAway: Double = 1.1,
        /** Ha egyik módszer sem alkalmazható: a tipp eredeti esélye. */
        val fallback: Double = 0.5
    )

    fun leg(l: Leg): Double {
        l.decided?.let { return if (it) 1.0 else 0.0 }
        val min = l.minute ?: 0
        l.goalParts?.let { parts -> goals(parts, l.home, l.away, min, l.lambdaHome, l.lambdaAway)?.let { return it } }
        if (l.countLine != null && l.countNow != null && l.countPre != null) {
            return pace(l.countNow, min.coerceAtLeast(1), l.countPre, l.countLine, l.dispersion, l.countOver).prob
        }
        return l.fallback.coerceIn(0.0, 1.0)
    }

    /** A szelvény most: a nyerés esélye és a valós (levonás nélküli) értéke forintban. */
    class Value(val chance: Double, val fair: Double, val payout: Double)

    fun slip(stake: Double, combinedOdd: Double, legs: List<Leg>): Value {
        val chance = legs.fold(1.0) { a, l -> a * leg(l) }
        val payout = stake * combinedOdd
        return Value(chance, payout * chance, payout)
    }

    /** A kiszállás tanácsa: az ajánlat és a valós érték összevetése (5%-os sávval). */
    fun advise(offer: Double, v: Value): CashOutAdvice? = CashOutAdvice.evaluate(offer, v.fair)
}
