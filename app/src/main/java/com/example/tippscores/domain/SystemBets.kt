package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipLeg

/** Egy rendszerszelvény-típus: hány tippből áll és milyen méretű kombinációkat tartalmaz. */
data class SystemType(
    val name: String,
    val legs: Int,
    /** A kombinációk méretei: pl. a Trixie [2, 3] (kettesek és a hármas). */
    val sizes: List<Int>,
    val description: String
) {
    val betCount: Int get() = SystemBets.countBets(legs, sizes)
}

/** Egy rendszerszelvény kiszámolt adatai egy adott téttel. */
data class SystemCalc(
    val bets: Int,
    /** Egy fogadás tétje (az összes tét egyenlően osztva). */
    val unitStake: Double,
    val totalStake: Double,
    /** Kifizetés, ha minden tipp bejön. */
    val maxReturn: Double,
    /** Várható kifizetés a tippek (modell és piac súlyozott) esélyeivel, függetlenséget feltételezve. */
    val expectedReturn: Double,
    /** Annak az esélye, hogy a kifizetés meghaladja az összes tétet. */
    val profitChance: Double,
    /** Annak az esélye, hogy legalább egy fogadás nyer. */
    val anyWinChance: Double,
    /** A legkevesebb nyerő láb, amely mellett a legrosszabb esetben is jár vissza legalább a tét; null, ha nincs ilyen. */
    val breakEvenWins: Int?,
    /** Nyerő lábak száma szerint a legrosszabb esetben járó kifizetés (0..n). */
    val worstReturnByWins: List<Double>,
    /** Nyerő lábak száma szerint a legjobb esetben járó kifizetés (0..n). */
    val bestReturnByWins: List<Double> = emptyList(),
    /** Annak esélye, hogy pontosan ennyi láb nyer (0..n). */
    val probByWins: List<Double> = emptyList()
) {
    val expectedProfitPercent: Double
        get() = if (totalStake > 0) (expectedReturn / totalStake - 1.0) * 100.0 else 0.0
}

/**
 * Rendszerszelvények (teljes fedésű kötések): Trixie, Patent, Yankee, Lucky 15/31/63, Heinz stb.,
 * valamint az általános "k az n-ből" rendszerek. A tét egyenlően oszlik el a fogadások között.
 * A számítás legfeljebb 8 tippig pontos és gyors (az összes kimenetelt végigszámolja).
 */
object SystemBets {

    const val MIN_LEGS = 3
    const val MAX_LEGS = 10

    private val SIZE_NAMES = mapOf(
        1 to "egyes", 2 to "kettes", 3 to "hármas", 4 to "négyes",
        5 to "ötös", 6 to "hatos", 7 to "hetes", 8 to "nyolcas"
    )

    fun comb(n: Int, k: Int): Int {
        if (k < 0 || k > n) return 0
        var result = 1L
        for (i in 1..k) {
            result = result * (n - k + i) / i
        }
        return result.toInt()
    }

    fun countBets(n: Int, sizes: List<Int>, banker: Int = 0): Int {
        val free = n - Integer.bitCount(banker)
        return sizes.sumOf { comb(free, it) }
    }

    /** A lábak indexeiből bankár-maszk. */
    fun bankerMask(indexes: List<Int>): Int = indexes.fold(0) { m, i -> if (i in 0..30) m or (1 shl i) else m }

    private fun describe(n: Int, sizes: List<Int>): String {
        val parts = sizes.joinToString(" + ") { "${comb(n, it)} ${SIZE_NAMES[it] ?: "$it-es"}" }
        val min = sizes.minOrNull() ?: 1
        val need = if (min == 1) "már 1 nyerő tipp is fizet" else "legalább $min nyerő tipp kell a kifizetéshez"
        return "$parts (${countBets(n, sizes)} fogadás): $need"
    }

    private fun full(n: Int, from: Int) = (from..n).toList()

    private fun named(name: String, n: Int, from: Int) =
        SystemType(name, n, full(n, from), describe(n, full(n, from)))

    /** A hagyományos, névvel ellátott rendszerek. */
    val NAMED: List<SystemType> = listOf(
        named("Trixie", 3, 2),
        named("Patent", 3, 1),
        named("Yankee", 4, 2),
        named("Lucky 15", 4, 1),
        named("Canadian (Super Yankee)", 5, 2),
        named("Lucky 31", 5, 1),
        named("Heinz", 6, 2),
        named("Lucky 63", 6, 1),
        named("Super Heinz", 7, 2),
        named("Lucky 127", 7, 1),
        named("Goliath", 8, 2),
        named("Lucky 255", 8, 1)
    )

    /** Az adott tippszámhoz választható rendszerek: a névvel ellátottak és a "k/n" részrendszerek. */
    fun available(n: Int): List<SystemType> {
        if (n < MIN_LEGS || n > MAX_LEGS) return emptyList()
        val partial = (2 until n).map { k ->
            SystemType(
                name = "Rendszer $k/$n",
                legs = n,
                sizes = listOf(k),
                description = describe(n, listOf(k))
            )
        }
        return NAMED.filter { it.legs == n } + partial
    }

    /**
     * A fogadások: bitmaszkok a lábak indexeivel. Bankárral a bankár-lábak minden fogadásban benne vannak,
     * és a [sizes] a többi (szabad) lábból választott darabszámot jelenti.
     */
    fun bets(n: Int, sizes: List<Int>, banker: Int = 0): List<Int> =
        (0 until (1 shl n)).filter { (it and banker) == banker && Integer.bitCount(it and banker.inv()) in sizes }

    private fun product(mask: Int, odds: List<Double>): Double {
        var p = 1.0
        for (i in odds.indices) if ((mask shr i) and 1 == 1) p *= odds[i]
        return p
    }

    /** A szelvény kifizetése a lábak eredménye alapján (a nyertes fogadások összege). */
    fun payout(odds: List<Double>, won: List<Boolean>, sizes: List<Int>, unitStake: Double, banker: Int = 0): Double {
        val n = odds.size
        var wonMask = 0
        won.forEachIndexed { i, w -> if (w) wonMask = wonMask or (1 shl i) }
        return bets(n, sizes, banker).filter { (it and wonMask) == it }.sumOf { unitStake * product(it, odds) }
    }

    /** Hány fogadás még életben van, azaz egyik lába sem bukott el véglegesen. */
    fun aliveBets(lost: List<Boolean>, sizes: List<Int>, banker: Int = 0): Int {
        val n = lost.size
        var lostMask = 0
        lost.forEachIndexed { i, l -> if (l) lostMask = lostMask or (1 shl i) }
        return bets(n, sizes, banker).count { (it and lostMask) == 0 }
    }

    fun calc(legs: List<SlipLeg>, sizes: List<Int>, totalStake: Double, banker: Int = 0): SystemCalc {
        val n = legs.size
        val bets = bets(n, sizes, banker)
        if (n == 0 || bets.isEmpty()) {
            return SystemCalc(0, 0.0, totalStake, 0.0, 0.0, 0.0, 0.0, null, emptyList())
        }
        val unit = totalStake / bets.size
        val odds = legs.map { it.odd }
        val probs = legs.map { it.blendedProb.coerceIn(0.0, 1.0) }
        val betOdds = bets.map { product(it, odds) }

        var expected = 0.0
        var profitChance = 0.0
        var anyWin = 0.0
        var maxReturn = 0.0
        val worst = DoubleArray(n + 1) { Double.MAX_VALUE }
        val best = DoubleArray(n + 1)
        val byWins = DoubleArray(n + 1)
        val all = (1 shl n) - 1

        for (mask in 0..all) {
            var prob = 1.0
            for (i in 0 until n) prob *= if ((mask shr i) and 1 == 1) probs[i] else 1.0 - probs[i]
            var pay = 0.0
            for (j in bets.indices) if ((bets[j] and mask) == bets[j]) pay += unit * betOdds[j]

            expected += prob * pay
            if (totalStake > 0 && pay > totalStake + 1e-9) profitChance += prob
            if (pay > 0) anyWin += prob
            val wins = Integer.bitCount(mask)
            if (pay < worst[wins]) worst[wins] = pay
            if (pay > best[wins]) best[wins] = pay
            byWins[wins] += prob
            if (mask == all) maxReturn = pay
        }

        val breakEven = if (totalStake > 0) {
            (0..n).firstOrNull { worst[it] != Double.MAX_VALUE && worst[it] >= totalStake - 1e-9 }
        } else null

        return SystemCalc(
            bets = bets.size,
            unitStake = unit,
            totalStake = totalStake,
            maxReturn = maxReturn,
            expectedReturn = expected,
            profitChance = profitChance,
            anyWinChance = anyWin,
            breakEvenWins = breakEven,
            worstReturnByWins = worst.map { if (it == Double.MAX_VALUE) 0.0 else it },
            bestReturnByWins = best.toList(),
            probByWins = byWins.toList()
        )
    }

    /** Egy tervezett rendszer: méretek és bankárok, emberi névvel. */
    data class Plan(val name: String, val sizes: List<Int>, val bankers: List<Int> = emptyList())

    /** A szokásos jelölés: pl. „C + 2/4” vagy „2/5 + 3/5”. */
    fun label(n: Int, sizes: List<Int>, bankers: List<Int>): String {
        val free = n - bankers.size
        val core = sizes.sorted().joinToString(" + ") { if (it == free && free > 1 && sizes.size == 1) "Kötés ($it/$free)" else "$it/$free" }
        return if (bankers.isEmpty()) core else bankers.sorted().joinToString("+") { ('A' + it).toString() } + " + " + core
    }

    /** A szóba jöhető rendszerek a tippszámhoz (kötés, k/n, kombinált, névvel ellátott, egy bankárral). */
    fun candidates(legs: List<SlipLeg>): List<Plan> {
        val n = legs.size
        if (n < MIN_LEGS || n > MAX_LEGS) return emptyList()
        val out = ArrayList<Plan>()
        out += Plan("Kötés", listOf(n))
        for (k in 2 until n) out += Plan("$k/$n", listOf(k))
        for (from in 2 until n) out += Plan((from..n).joinToString(" + ") { "$it/$n" }, (from..n).toList())
        NAMED.filter { it.legs == n }.forEach { out += Plan(it.name, it.sizes) }
        val bankerIdx = legs.indices.maxByOrNull { legs[it].blendedProb } ?: 0
        val free = n - 1
        if (free >= 3) for (k in 2 until free) out += Plan(label(n, listOf(k), listOf(bankerIdx)), listOf(k), listOf(bankerIdx))
        return out.distinctBy { it.sizes.sorted().toString() + it.bankers.sorted() }
    }

    /** Három ajánlás: legbiztosabb, legjobb arányú, nagy nyeremény. */
    fun recommend(legs: List<SlipLeg>, unitStake: Double): List<Pair<String, Plan>> {
        val scored = candidates(legs).map { p ->
            val bets = countBets(legs.size, p.sizes, bankerMask(p.bankers))
            p to calc(legs, p.sizes, unitStake * bets, bankerMask(p.bankers))
        }.filter { it.second.bets in 1..300 }
        if (scored.isEmpty()) return emptyList()
        val safe = scored.maxByOrNull { it.second.profitChance }!!
        val ratio = scored.maxByOrNull { it.second.expectedReturn / it.second.totalStake.coerceAtLeast(1.0) }!!
        val big = scored.filter { it.second.profitChance >= 0.08 }.maxByOrNull { it.second.maxReturn / it.second.totalStake.coerceAtLeast(1.0) } ?: scored.maxByOrNull { it.second.maxReturn }!!
        val picks = listOf("🛡 Legbiztosabb" to safe.first, "⚖️ Legjobb arányú" to ratio.first, "🚀 Nagy nyeremény" to big.first)
        // ugyanaz a rendszer több címmel: egy kártyán, összevont címmel
        return picks.groupBy { it.second }.map { (plan, list) -> list.joinToString(" · ") { it.first } to plan }
    }
}
