package com.example.tippscores.domain

/** Egy automatikusan összeállított szelvényjavaslat. */
data class SuggestedSlip(
    val name: String,
    val description: String,
    val legs: List<ValueTip>
) {
    val combinedOdd: Double get() = legs.fold(1.0) { acc, tip -> acc * tip.odd }

    /** Az összes tipp együttes bejövetelének becsült esélye (a tippek függetlenek). */
    val chance: Double get() = legs.fold(1.0) { acc, tip -> acc * tip.blendedProb }

    /** Várható hozam 1 egység tétre. */
    val edge: Double get() = chance * combinedOdd - 1.0

    /** A lábak átlagos megbízhatósága. */
    val confidence: Int
        get() = if (legs.isEmpty()) 0 else legs.sumOf { it.confidence } / legs.size
}

/**
 * A látható (szűrt) értékes tippekből szelvényjavaslatokat készít:
 *  - meccsenként legfeljebb egy tipp (így a tippek nem függnek egymástól),
 *  - csak közepes vagy erős tipp,
 *  - három változat: biztonságos, kiegyensúlyozott, bátor.
 */
object SlipSuggester {

    private const val POOL = 12

    fun suggest(tips: List<ValueTip>): List<SuggestedSlip> {
        val pool = bestPerMatch(tips).take(POOL)
        if (pool.size < 2) return emptyList()

        val result = mutableListOf<SuggestedSlip>()

        // 🛡 Biztonságos: 2 láb, erős megbízhatóság, kis szorzó, a legnagyobb találati esély
        best(
            pool, 2,
            accept = { slip ->
                slip.legs.all { it.confidence >= ValueTip.STRONG_MIN && it.odd <= 2.6 } &&
                    slip.edge >= 0.05
            },
            score = { slip -> slip.chance }
        )?.let {
            result += it.copy(
                name = "🛡 Biztonságos",
                description = "2 erős tipp, kis szorzókkal: a legnagyobb találati esély."
            )
        }

        // ⚖ Kiegyensúlyozott: 3 láb, megbízhatósággal súlyozott várható érték
        if (pool.size >= 3) {
            best(
                pool, 3,
                accept = { slip ->
                    slip.legs.all { it.confidence >= ValueTip.MEDIUM_MIN } && slip.chance >= 0.15
                },
                score = { slip -> slip.edge * (0.4 + 0.6 * slip.confidence / 100.0) }
            )?.let {
                result += it.copy(
                    name = "⚖ Kiegyensúlyozott",
                    description = "3 tipp: a legjobb várható érték a megbízhatóságot is figyelembe véve."
                )
            }
        }

        // 🚀 Bátor: 4 láb, nagy összszorzó, de még értelmes esély
        if (pool.size >= 4) {
            best(
                pool, 4,
                accept = { slip ->
                    slip.combinedOdd >= 8.0 && slip.chance >= 0.05 && slip.edge > 0.0
                },
                score = { slip -> slip.edge }
            )?.let {
                result += it.copy(
                    name = "🚀 Bátor",
                    description = "4 tipp, nagy szorzó: ritkán jön be, de nagyot fizet."
                )
            }
        }

        return result
    }

    /** Meccsenként a legjobb rangú tipp (csak közepes vagy erős), rang szerint rendezve. */
    fun bestPerMatch(tips: List<ValueTip>): List<ValueTip> =
        tips.filter { it.tier != ValueTier.SUSPICIOUS && it.edge > 0.0 }
            .groupBy { it.matchId }
            .map { (_, list) -> list.maxByOrNull { it.rank }!! }
            .sortedByDescending { it.rank }

    private fun best(
        pool: List<ValueTip>,
        k: Int,
        accept: (SuggestedSlip) -> Boolean,
        score: (SuggestedSlip) -> Double
    ): SuggestedSlip? {
        var bestSlip: SuggestedSlip? = null
        var bestScore = Double.NEGATIVE_INFINITY
        val chosen = IntArray(k)

        fun walk(start: Int, depth: Int) {
            if (depth == k) {
                val slip = SuggestedSlip("", "", chosen.map { pool[it] })
                if (accept(slip)) {
                    val s = score(slip)
                    if (s > bestScore) {
                        bestScore = s
                        bestSlip = slip
                    }
                }
                return
            }
            for (i in start until pool.size) {
                chosen[depth] = i
                walk(i + 1, depth + 1)
            }
        }
        walk(0, 0)
        return bestSlip
    }
}
