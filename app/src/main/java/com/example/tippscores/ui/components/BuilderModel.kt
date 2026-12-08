package com.example.tippscores.ui.components

import android.content.Context
import com.example.tippscores.data.local.StandingsDiskCache
import com.example.tippscores.data.local.TeamStatsStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.MatchPredictor
import com.example.tippscores.domain.PredictionInput
import com.example.tippscores.domain.TeamStatPriors

/** Egy meccs várható góljai a közös esély számításához. [fromModel]: a tabellás modellből, különben a piacból illesztve. */
internal class BuilderLambdas(val home: Double, val away: Double, val fromModel: Boolean)

/** A fogadáskészítő és a mentett kombók közös modell-számításai (a letöltött adatokból, új API-hívás nélkül). */
internal object BuilderModel {

    /** Csak a tabellás modellből; null, ha a bajnokság tabellája nincs letöltve. */
    fun modelLambdas(context: Context, match: Match): BuilderLambdas? {
        return try {
            val rows = match.leagueId?.let { StandingsDiskCache.get(context, it) } ?: return null
            val p = MatchPredictor.predict(
                PredictionInput(
                    homeTeam = match.homeTeam,
                    awayTeam = match.awayTeam,
                    homeTeamId = match.homeTeamId,
                    awayTeamId = match.awayTeamId,
                    standings = rows
                )
            )
            if (p.usedStandings) BuilderLambdas(p.expectedHomeGoals, p.expectedAwayGoals, true) else null
        } catch (_: Exception) {
            null
        }
    }

    /** A modellből, ennek híján a piac valószínűségeihez illesztve. */
    fun lambdas(context: Context, match: Match, markets: List<OddsMarket>): BuilderLambdas {
        modelLambdas(context, match)?.let { return it }
        val oneXTwo = markets.firstOrNull { it.title.contains("1X2") }
        val h = oneXTwo?.outcomes?.firstOrNull { it.label == "Hazai" }?.probability
        val d = oneXTwo?.outcomes?.firstOrNull { it.label == "Döntetlen" }?.probability
        val a = oneXTwo?.outcomes?.firstOrNull { it.label == "Vendég" }?.probability
        val over = markets.firstOrNull { it.title.startsWith("Gólok száma") }
            ?.outcomes?.firstOrNull { it.label == "Több mint 2,5" }?.probability
        if (h != null && d != null && a != null) {
            val (lh, la) = BetMarkets.fitLambdas(h, d, a, over)
            return BuilderLambdas(lh, la, false)
        }
        return BuilderLambdas(1.45, 1.15, false)
    }

    /**
     * A fogadáskészítő számára mindig van szöglet-/lapmodell: a letöltött statisztika, ennek híján általános átlagok.
     * Így a szöglet és a lap a statisztika letöltésétől függetlenül is fogadható.
     */
    fun counts(context: Context, match: Match): BetMarkets.Counts =
        realCounts(context, match) ?: BetMarkets.Counts.DEFAULT

    /** A szöglet- és lapszám várható értéke a már letöltött bajnoki statisztikából; null, ha nincs. */
    fun realCounts(context: Context, match: Match): BetMarkets.Counts? {
        return try {
            TeamStatsStore.ensureLoaded(context)
            val idx = TeamStatPriors.get(match.leagueId) ?: return null
            val c = idx.corners(match.homeTeam, match.awayTeam, match.homeTeamId, match.awayTeamId)
            val k = idx.cards(match.homeTeam, match.awayTeam, match.homeTeamId, match.awayTeamId)
            if (c == null && k == null) null else BetMarkets.Counts(c, k)
        } catch (_: Exception) {
            null
        }
    }
}
