package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip

/** Egy kategória a fogadáskészítő-statisztikában. */
data class BuilderPartStat(val label: String, val legs: Int, val failed: Int) {
    val failPercent: Double get() = if (legs == 0) 0.0 else failed * 100.0 / legs
}

data class BuilderCountStat(val label: String, val legs: Int, val wins: Int) {
    val hitPercent: Double get() = if (legs == 0) 0.0 else wins * 100.0 / legs
}

data class BuilderStatsResult(
    /** Eldőlt fogadáskészítő-lábak száma (az érvénytelenek nélkül). */
    val total: Int,
    val wins: Int,
    /** A modell átlagos esélye a feladáskor (0–1). */
    val avgModelProb: Double,
    /** A modell szerinti várható hozam a feladáskori szorzókkal (százalék, tétenként): átlag(szorzó × esély) − 1. */
    val expectedRoiPercent: Double,
    /** A tényleges hozam (százalék, tétenként). */
    val actualRoiPercent: Double,
    /** Találati arány a részek száma szerint. */
    val byPartCount: List<BuilderCountStat>,
    /** Részkategóriák: hányszor bukott el a láb egyes kategóriák miatt (a gólalapúaknál, az eredményből). */
    val parts: List<BuilderPartStat>
) {
    val hitPercent: Double get() = if (total == 0) 0.0 else wins * 100.0 / total

    /** Pozitív: a valóságban jobban bejött, mint a modell várta. */
    val gapPoints: Double get() = hitPercent - avgModelProb * 100.0
}

/** A leadott szelvények fogadáskészítő-lábainak összesítése: mennyire pontos a modell, és melyik rész buktat. */
object BuilderStats {

    private val SCORE_RE = Regex("^(\\d+)\\s*[–-]\\s*(\\d+)$")

    fun from(slips: List<Slip>): BuilderStatsResult {
        var total = 0
        var wins = 0
        var probSum = 0.0
        var evSum = 0.0
        var profitSum = 0.0
        val byCount = LinkedHashMap<String, IntArray>()
        val kinds = HashMap<String, IntArray>()

        slips.forEach { slip ->
            slip.legs.forEach { leg ->
                if (leg.market != BetMarkets.BUILDER || leg.voided) return@forEach
                val won = leg.won ?: return@forEach
                total++
                if (won) wins++
                probSum += leg.modelProb
                evSum += leg.odd * leg.modelProb - 1.0
                profitSum += if (won) leg.odd - 1.0 else -1.0

                val parts = BetMarkets.parts(leg.outcome)
                val bucket = when {
                    parts.size <= 2 -> "2 rész"
                    parts.size == 3 -> "3 rész"
                    parts.size == 4 -> "4 rész"
                    else -> "5+ rész"
                }
                val c = byCount.getOrPut(bucket) { IntArray(2) }
                c[0]++
                if (won) c[1]++

                val m = leg.score?.let { SCORE_RE.matchEntire(it.trim()) }
                if (m != null) {
                    val h = m.groupValues[1].toInt()
                    val a = m.groupValues[2].toInt()
                    parts.forEach { p ->
                        val r = BetMarkets.partWins(p, h, a) ?: return@forEach
                        val k = kinds.getOrPut(BetMarkets.kindOf(p)) { IntArray(2) }
                        k[0]++
                        if (!r) k[1]++
                    }
                }
            }
        }

        val order = listOf("2 rész", "3 rész", "4 rész", "5+ rész")
        return BuilderStatsResult(
            total = total,
            wins = wins,
            avgModelProb = if (total == 0) 0.0 else probSum / total,
            expectedRoiPercent = if (total == 0) 0.0 else evSum / total * 100.0,
            actualRoiPercent = if (total == 0) 0.0 else profitSum / total * 100.0,
            byPartCount = order.mapNotNull { k -> byCount[k]?.let { BuilderCountStat(k, it[0], it[1]) } },
            parts = kinds.map { (k, v) -> BuilderPartStat(k, v[0], v[1]) }
                .filter { it.legs >= 3 }
                .sortedByDescending { it.failPercent }
        )
    }
}
