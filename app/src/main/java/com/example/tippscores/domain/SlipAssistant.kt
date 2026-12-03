package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipLeg

/** A szelvény kockázati szintje a találati esély alapján. */
enum class RiskLevel(val label: String) {
    LOW("Alacsony"),
    MEDIUM("Közepes"),
    HIGH("Magas"),
    VERY_HIGH("Nagyon magas")
}

enum class AdviceKind { WARNING, TIP, INFO, GOOD }

/** Egy észrevétel a készülő szelvényről; a [removeMatchId] kitöltve „Kihagyom” gombot jelent. */
data class SlipAdvice(
    val kind: AdviceKind,
    val text: String,
    val removeMatchId: String? = null
)

/** Egy ajánlott kiegészítés: a szelvényhez adva ez lenne az új szorzó, esély és várható hozam. */
data class AddSuggestion(
    val tip: ValueTip,
    val newOdd: Double,
    val newChance: Double,
    val newEdge: Double
)

/** Rendszerszelvény-javaslat: mekkora eséllyel nyerne legalább egy fogadás. */
data class SystemHint(
    val system: SystemType,
    val anyWinChance: Double,
    val profitChance: Double,
    val combinedChance: Double
)

/**
 * A szelvény-asszisztens: kockázati szint, észrevételek, ajánlott kiegészítések és rendszerjavaslat.
 * Minden számolás a modell és a piac átlagos esélyével történik, és nem garantált érték.
 */
object SlipAssistant {

    fun riskLevel(chance: Double): RiskLevel = when {
        chance >= 0.35 -> RiskLevel.LOW
        chance >= 0.15 -> RiskLevel.MEDIUM
        chance >= 0.05 -> RiskLevel.HIGH
        else -> RiskLevel.VERY_HIGH
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    fun advise(draft: List<SlipLeg>, check: SlipCheck, analysis: SlipAnalysis?): List<SlipAdvice> {
        if (draft.isEmpty()) return emptyList()
        val out = mutableListOf<SlipAdvice>()

        check.warnings.forEach { w ->
            val clean = w.removePrefix("⚠").removePrefix("ℹ️").removePrefix("ℹ").trim()
            out += SlipAdvice(
                if (w.startsWith("⚠")) AdviceKind.WARNING else AdviceKind.INFO,
                clean
            )
        }

        if (check.independentChance > 0 && check.cautiousChance < check.independentChance * 0.85) {
            out += SlipAdvice(
                AdviceKind.INFO,
                "A lábak összefüggése miatt az óvatos esély ${pct(check.cautiousChance)} " +
                    "a számolt ${pct(check.independentChance)} helyett."
            )
        }

        if (analysis != null) {
            val best = analysis.impacts.maxByOrNull { it.edgeWithout }
            if (best != null && best.edgeWithout > analysis.edge + 0.02) {
                out += SlipAdvice(
                    AdviceKind.TIP,
                    "„${best.leg.label}” kihagyásával javulna a várható hozam " +
                        "(${signedPct(analysis.edge)} → ${signedPct(best.edgeWithout)}), " +
                        "és az esély ${pct(best.chanceWithout)} lenne.",
                    removeMatchId = best.leg.matchId
                )
            } else {
                val weakest = analysis.impacts.firstOrNull { it.isWeakest }
                if (weakest != null && weakest.leg.blendedProb < 0.40) {
                    out += SlipAdvice(
                        AdviceKind.INFO,
                        "A leggyengébb láb: ${weakest.leg.label} (esély ${pct(weakest.leg.blendedProb)}). " +
                            "Ez húzza le leginkább a szelvényt."
                    )
                }
            }
        }

        if (draft.size > 4) {
            out += SlipAdvice(
                AdviceKind.INFO,
                "${draft.size} tipp van a szelvényen: minden meccs hibája szorzódik, az esély gyorsan csökken."
            )
        }

        if (out.isEmpty() && draft.size >= 2) {
            out += SlipAdvice(AdviceKind.GOOD, "Nincs észrevétel: a szelvény kiegyensúlyozottnak tűnik.")
        }
        return out
    }

    /**
     * A legjobb értékes tippek közül azok, amelyek a szelvényhez adva nem rontanák le nagyon az esélyt:
     * más meccs, más csapatok, legalább 50%-os esély. A rangsor a tipp saját rangja szerint történik.
     */
    fun suggestAdditions(draft: List<SlipLeg>, tips: List<ValueTip>, limit: Int = 2): List<AddSuggestion> {
        if (draft.isEmpty() || draft.size >= 6) return emptyList()

        val usedMatches = draft.map { it.matchId }.toSet()
        val usedTeams = draft.flatMap { listOf(norm(it.homeTeam), norm(it.awayTeam)) }.toSet()
        val odd = draft.fold(1.0) { acc, leg -> acc * leg.odd }
        val chance = draft.fold(1.0) { acc, leg -> acc * leg.blendedProb }

        return tips
            .filter { it.matchId !in usedMatches }
            .filter { norm(it.homeTeam) !in usedTeams && norm(it.awayTeam) !in usedTeams }
            .filter { it.edge > 0.0 && it.blendedProb >= 0.50 }
            .sortedByDescending { it.rank }
            .take(limit)
            .map { tip ->
                val newOdd = odd * tip.odd
                val newChance = chance * tip.blendedProb
                AddSuggestion(tip, newOdd, newChance, newChance * newOdd - 1.0)
            }
    }

    /** A legnagyobb nyerési esélyű (profitchance) rendszer a szelvény tippjeihez; null, ha nincs ilyen. */
    fun systemHint(draft: List<SlipLeg>): SystemHint? {
        val options = SystemBets.available(draft.size)
        if (options.isEmpty()) return null
        val combined = draft.fold(1.0) { acc, leg -> acc * leg.blendedProb }
        return options
            .map { type -> type to SystemBets.calc(draft, type.sizes, 1000.0) }
            .maxByOrNull { (_, calc) -> calc.anyWinChance }
            ?.let { (type, calc) -> SystemHint(type, calc.anyWinChance, calc.profitChance, combined) }
    }

    private fun pct(v: Double): String = "${Math.round(v * 100)}%"

    private fun signedPct(v: Double): String = (if (v >= 0) "+" else "") + "${Math.round(v * 100)}%"
}
