package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.Match

/** Egy piaccsoport eldőlt tippjeinek mérlege (tippenként 1 egységes téttel számolva). */
data class MarketBalanceRow(
    val label: String,
    val count: Int,
    val wins: Int,
    val avgOdd: Double,
    val profit: Double
) {
    val hitPercent: Double get() = if (count == 0) 0.0 else wins * 100.0 / count
    val roiPercent: Double get() = if (count == 0) 0.0 else profit / count * 100.0
}

/**
 * Saját piac-mérleg: a szelvényeid eldőlt lábai piaccsoportonként (1X2, gólszám, szöglet, lap, fogadáskészítő…).
 * Látszik, melyik piacon vagy erős és melyiken veszítesz. A kombinált szorzójú lábak (fogadáskészítő) egy tippnek számítanak.
 */
object MarketBalance {

    const val MIN_FOR_HIGHLIGHT = 5

    fun categoryOf(leg: SlipLeg): String {
        val m = leg.market
        return when {
            m == BetMarkets.BUILDER || m == BetMarkets.PART_SINGLE -> {
                val parts = BetMarkets.parts(leg.outcome)
                val corner = parts.any { BetMarkets.countKindUnit(it)?.first == BetMarkets.CORNER }
                val card = parts.any { BetMarkets.countKindUnit(it)?.first == BetMarkets.CARD }
                when {
                    corner && card -> "Szöglet + lap"
                    corner -> "Szöglet"
                    parts.any { MoreMarkets.line(it)?.kind == MoreMarkets.Kind.FOUL } -> "Szabálytalanság"
                    parts.any { MoreMarkets.line(it)?.kind == MoreMarkets.Kind.OFFSIDE } -> "Les"
                    card -> "Lap"
                    m == BetMarkets.BUILDER -> "Fogadáskészítő (gól)"
                    else -> "Egyedi piac"
                }
            }
            m == BetMarkets.CORNER_MARKET -> "Szöglet"
            BetMarkets.isCardMarket(m) -> "Lap"
            m.contains("1X2") -> "1X2"
            m.contains("Gólok") || BetMarkets.isLineMarket(m) -> "Gólszám"
            m.contains("Mindkét") -> "Mindkét csapat szerez"
            m == BetMarkets.DOUBLE_CHANCE -> "Dupla esély"
            m == BetMarkets.CORRECT_MARKET -> "Pontos eredmény"
            else -> "Egyéb"
        }
    }

    fun from(slips: List<Slip>): List<MarketBalanceRow> {
        val legs = slips.flatMap { it.legs }.filter { it.won != null && !it.voided }
        return legs.groupBy { categoryOf(it) }
            .map { (label, list) ->
                MarketBalanceRow(
                    label = label,
                    count = list.size,
                    wins = list.count { it.won == true },
                    avgOdd = list.map { it.odd }.average(),
                    profit = list.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 }
                )
            }
            .sortedByDescending { it.count }
    }

    /** (legerősebb, leggyengébb) a legalább [MIN_FOR_HIGHLIGHT] tippes piacok közül, ROI szerint. */
    fun extremes(rows: List<MarketBalanceRow>): Pair<MarketBalanceRow, MarketBalanceRow>? {
        val ok = rows.filter { it.count >= MIN_FOR_HIGHLIGHT }
        if (ok.size < 2) return null
        return ok.maxByOrNull { it.roiPercent }!! to ok.minByOrNull { it.roiPercent }!!
    }
}

/** A meccslistán a sor alatt látszó szöglet-/lap-előrejelzés a letöltött bajnoki statisztikából. */
object CountForecast {

    fun text(match: Match): String? {
        val index = TeamStatPriors.get(match.leagueId) ?: return null
        val corners = index.corners(match.homeTeam, match.awayTeam, match.homeTeamId, match.awayTeamId)
        val cards = index.cards(match.homeTeam, match.awayTeam, match.homeTeamId, match.awayTeamId)
        val parts = ArrayList<String>()
        corners?.let { parts += "📐 ~" + fmt(it.total) }
        cards?.let { parts += "🟨 ~" + fmt(it.total) }
        return if (parts.isEmpty()) null else parts.joinToString(" · ")
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.1f", v).replace('.', ',')
}
