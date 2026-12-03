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
    val worstReturnByWins: List<Double>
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
    const val MAX_LEGS = 8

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

    fun countBets(n: Int, sizes: List<Int>): Int = sizes.sumOf { comb(n, it) }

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

    /** A fogadások: bitmaszkok a lábak indexeivel. */
    fun bets(n: Int, sizes: List<Int>): List<Int> =
        (0 until (1 shl n)).filter { Integer.bitCount(it) in sizes }

    private fun product(mask: Int, odds: List<Double>): Double {
        var p = 1.0
        for (i in odds.indices) if ((mask shr i) and 1 == 1) p *= odds[i]
        return p
    }

    /** A szelvény kifizetése a lábak eredménye alapján (a nyertes fogadások összege). */
    fun payout(odds: List<Double>, won: List<Boolean>, sizes: List<Int>, unitStake: Double): Double {
        val n = odds.size
        var wonMask = 0
        won.forEachIndexed { i, w -> if (w) wonMask = wonMask or (1 shl i) }
        return bets(n, sizes).filter { (it and wonMask) == it }.sumOf { unitStake * product(it, odds) }
    }

    /** Hány fogadás még életben van, azaz egyik lába sem bukott el véglegesen. */
    fun aliveBets(lost: List<Boolean>, sizes: List<Int>): Int {
        val n = lost.size
        var lostMask = 0
        lost.forEachIndexed { i, l -> if (l) lostMask = lostMask or (1 shl i) }
        return bets(n, sizes).count { (it and lostMask) == 0 }
    }

    fun calc(legs: List<SlipLeg>, sizes: List<Int>, totalStake: Double): SystemCalc {
        val n = legs.size
        val bets = bets(n, sizes)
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
            worstReturnByWins = worst.map { if (it == Double.MAX_VALUE) 0.0 else it }
        )
    }
}
