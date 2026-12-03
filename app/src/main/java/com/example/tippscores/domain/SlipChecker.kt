package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipLeg

/** A szelvény-ellenőr eredménye: figyelmeztetések és a lábak közti függőség miatti óvatos esély. */
data class SlipCheck(
    val warnings: List<String>,
    /** A lábak esélyeinek szorzata (függetlenséget feltételezve). */
    val independentChance: Double,
    /** Óvatos becslés: a függő lábpárok miatt csökkentett esély. */
    val cautiousChance: Double
) {
    val hasWarnings: Boolean get() = warnings.isNotEmpty()
}

/**
 * Szelvény-ellenőr: megkeresi a lábak közötti függőséget (ugyanaz a csapat vagy meccs, egy bajnokság
 * azonos típusú piaca). A kötésnél az irodák a függetlenséget feltételezik, a valóságban viszont a
 * közös tényezők (gólszint, játékvezetés, időjárás) miatt a lábak együtt mozognak.
 * A csökkentés egyszerű, óvatos becslés, nem pontos számítás.
 */
object SlipChecker {

    private const val SAME_MATCH_CUT = 0.50
    private const val SAME_TEAM_CUT = 0.20
    private const val SAME_LEAGUE_MARKET_CUT = 0.04
    private const val MAX_TOTAL_CUT = 0.60

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** A piac "iránya": a hasonló kimenetelek (pl. két hazai győzelem, két gólos meccs) együtt mozognak. */
    private fun kind(leg: SlipLeg): String = when {
        leg.market.contains("1X2") -> "1X2:" + leg.outcome
        leg.market.contains("Gólok") -> "Gólok:" + if (leg.outcome.contains("Több")) "több" else "kevesebb"
        else -> "BTTS:" + leg.outcome
    }

    fun check(legs: List<SlipLeg>): SlipCheck {
        val independent = legs.fold(1.0) { acc, leg -> acc * leg.blendedProb }
        if (legs.size < 2) return SlipCheck(emptyList(), independent, independent)

        val warnings = mutableListOf<String>()
        var keep = 1.0

        for (i in legs.indices) {
            for (j in i + 1 until legs.size) {
                val a = legs[i]
                val b = legs[j]

                if (a.matchId == b.matchId) {
                    keep *= 1.0 - SAME_MATCH_CUT
                    warnings += "⚠ Ugyanaz a meccs kétszer szerepel (${a.homeTeam} – ${a.awayTeam}): a két láb szorosan összefügg."
                    continue
                }

                val teamsA = setOf(norm(a.homeTeam), norm(a.awayTeam))
                val teamsB = setOf(norm(b.homeTeam), norm(b.awayTeam))
                val shared = teamsA.intersect(teamsB)
                if (shared.isNotEmpty()) {
                    keep *= 1.0 - SAME_TEAM_CUT
                    val name = if (norm(a.homeTeam) in shared) a.homeTeam else a.awayTeam
                    warnings += "⚠ $name két lábon is szerepel: a két kimenetel nem független."
                    continue
                }

                if (a.leagueName.isNotBlank() && a.leagueName == b.leagueName && kind(a) == kind(b)) {
                    keep *= 1.0 - SAME_LEAGUE_MARKET_CUT
                }
            }
        }

        // Összevont figyelmeztetés a bajnokságon belüli azonos irányú tippekre
        legs.filter { it.leagueName.isNotBlank() }
            .groupBy { it.leagueName + "|" + kind(it) }
            .filter { it.value.size >= 2 }
            .forEach { (_, group) ->
                val first = group.first()
                warnings += "ℹ ${group.size} azonos irányú tipp egy bajnokságból (${first.leagueName}): " +
                    "ha a forduló gólszegény vagy a favoritok kicsúsznak, több láb együtt bukhat."
            }

        keep = keep.coerceAtLeast(1.0 - MAX_TOTAL_CUT)
        return SlipCheck(warnings.distinct(), independent, independent * keep)
    }
}
