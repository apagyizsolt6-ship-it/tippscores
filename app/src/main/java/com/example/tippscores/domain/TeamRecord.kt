package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip

/** Egy csapat mérlege a szelvények eldőlt lábain (egységprofit: nyertes láb szorzó − 1, vesztes −1). */
data class TeamStat(
    val team: String,
    val legs: Int,
    val wins: Int,
    val units: Double
) {
    val hitRatePercent: Double get() = if (legs > 0) wins * 100.0 / legs else 0.0
}

object TeamRecord {

    /**
     * Csapatonként az eldőlt lábak mérlege. Ha a tipp egy csapatra szól (hazai vagy vendég győzelem),
     * csak annak a csapatnak számít; minden más piacnál (döntetlen, gólok, mindkét csapat lő) a meccs
     * mindkét csapatához. Az érvénytelen lábak kimaradnak. Legalább [minLegs] láb kell.
     */
    fun from(slips: List<Slip>, minLegs: Int = 3): List<TeamStat> {
        val legs = HashMap<String, Int>()
        val wins = HashMap<String, Int>()
        val units = HashMap<String, Double>()

        slips.flatMap { it.legs }
            .filter { it.won != null && !it.voided }
            .forEach { leg ->
                val is1x2 = leg.market.contains("1X2")
                val teams = when {
                    is1x2 && leg.outcome == "Hazai" -> listOf(leg.homeTeam)
                    is1x2 && leg.outcome == "Vendég" -> listOf(leg.awayTeam)
                    else -> listOf(leg.homeTeam, leg.awayTeam)
                }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                val won = leg.won == true
                teams.forEach { t ->
                    legs[t] = (legs[t] ?: 0) + 1
                    if (won) wins[t] = (wins[t] ?: 0) + 1
                    units[t] = (units[t] ?: 0.0) + if (won) leg.odd - 1.0 else -1.0
                }
            }

        return legs.map { (t, n) -> TeamStat(t, n, wins[t] ?: 0, units[t] ?: 0.0) }
            .filter { it.legs >= minLegs }
            .sortedByDescending { it.units }
    }
}
