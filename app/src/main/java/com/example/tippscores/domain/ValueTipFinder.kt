package com.example.tippscores.domain

import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.PreviewRepository
import com.example.tippscores.data.repository.StandingsRepository
import kotlinx.coroutines.CancellationException

/** Egy "érték-tipp": ahol a modell szerinti esély nagyobb, mint amit a szorzó sugall. */
data class ValueTip(
    val matchId: String,
    val leagueName: String,
    val homeTeam: String,
    val awayTeam: String,
    val kickoff: String,
    val market: String,
    val outcome: String,
    val modelProb: Double,
    val marketProb: Double,
    val odd: Double,
    val bookmaker: String?
) {
    /** A modell és a piac súlyozott átlaga: ezzel számolunk, mert a gyorsbecslés zajos. */
    val blendedProb: Double get() = 0.7 * modelProb + 0.3 * marketProb

    /** Várható hozam 1 egység tétre: pozitív = a modell szerint megéri. */
    val edge: Double get() = blendedProb * odd - 1.0
}

data class ValueScan(
    val tips: List<ValueTip>,
    val matchesChecked: Int,
    val leaguesChecked: Int,
    val leaguesTotal: Int
)

/**
 * A mai, még el nem kezdődött meccseket végignézi: tabella-alapú gyorsbecslést készít,
 * összeveti a legjobb elérhető szorzókkal, és kiszűri, ahol a modell szerint "értékes" a szorzó.
 *
 * A becslés csak a tabellára épül (forma és egymás elleni nélkül), mert meccsenként további
 * lekérdezések az API-keretet felemésztenék.
 */
object ValueTipFinder {

    private const val MAX_LEAGUES = 10
    private const val MIN_EDGE = 0.04
    private const val MIN_PROB_GAP = 0.03
    private const val MAX_ODD = 6.0
    private const val MAX_TIPS_PER_MATCH = 2
    private const val MAX_TIPS = 40

    suspend fun find(
        matches: List<Match>,
        standingsRepository: StandingsRepository,
        previewRepository: PreviewRepository
    ): ValueScan {
        val upcoming = matches.filter {
            !it.isLive &&
                !TipStore.isFinishedStatus(it.status) &&
                it.status != "Elhalasztva" && it.status != "Törölve" &&
                !it.leagueId.isNullOrBlank()
        }

        val byLeague = upcoming
            .groupBy { it.leagueId.orEmpty() }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<Match>>> { entry ->
                    entry.value.any { it.presetOrder >= 0 }
                }.thenByDescending { it.value.size }
            )

        val chosen = byLeague.take(MAX_LEAGUES)
        val tips = mutableListOf<ValueTip>()
        var checked = 0

        // Bajnokságonként egymás után: a szorzók bajnokságonként töltődnek le egyszer.
        for ((leagueId, leagueMatches) in chosen) {
            try {
                val standings = standingsRepository.fetchStandings(leagueId)
                if (standings.isEmpty()) continue

                for (match in leagueMatches) {
                    val odds = previewRepository.fetchPrematchOdds(match.id, leagueId) ?: continue
                    if (odds.isLive) continue

                    val prediction = MatchPredictor.predict(
                        PredictionInput(
                            homeTeam = match.homeTeam,
                            awayTeam = match.awayTeam,
                            homeTeamId = match.homeTeamId,
                            awayTeamId = match.awayTeamId,
                            standings = standings
                        )
                    )
                    if (!prediction.usedStandings) continue

                    checked++

                    val found = mutableListOf<ValueTip>()
                    odds.markets.forEach { market ->
                        market.outcomes.forEach { outcome ->
                            val model = modelProbability(market.title, outcome.label, prediction)
                                ?: return@forEach

                            val tip = ValueTip(
                                matchId = match.id,
                                leagueName = match.leagueName,
                                homeTeam = match.homeTeam,
                                awayTeam = match.awayTeam,
                                kickoff = match.status,
                                market = market.title,
                                outcome = outcome.label,
                                modelProb = model,
                                marketProb = outcome.probability,
                                odd = outcome.best,
                                bookmaker = outcome.bestBookmaker
                            )

                            if (tip.edge >= MIN_EDGE &&
                                model - outcome.probability >= MIN_PROB_GAP &&
                                outcome.best <= MAX_ODD
                            ) {
                                found += tip
                            }
                        }
                    }

                    tips += found.sortedByDescending { it.edge }.take(MAX_TIPS_PER_MATCH)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Egy bajnokság hibája nem akaszthatja meg a többit.
            }
        }

        return ValueScan(
            tips = tips.sortedByDescending { it.edge }.take(MAX_TIPS),
            matchesChecked = checked,
            leaguesChecked = chosen.size,
            leaguesTotal = byLeague.size
        )
    }

    private fun modelProbability(market: String, outcome: String, p: ModelPrediction): Double? =
        when {
            market.contains("1X2") -> when (outcome) {
                "Hazai" -> p.homeWin
                "Döntetlen" -> p.draw
                "Vendég" -> p.awayWin
                else -> null
            }
            market.contains("Gólok") -> when (outcome) {
                "Több mint 2,5" -> p.over25
                "Kevesebb mint 2,5" -> 1.0 - p.over25
                else -> null
            }
            market.contains("Mindkét") -> when (outcome) {
                "Igen" -> p.bothTeamsScore
                "Nem" -> 1.0 - p.bothTeamsScore
                else -> null
            }
            else -> null
        }
}
