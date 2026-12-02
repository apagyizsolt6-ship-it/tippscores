package com.example.tippscores.domain

import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.repository.MatchDetailsRepository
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
    val bookmaker: String?,
    /** Igaz, ha a becslés a formát és az egymás elleni meccseket is felhasználta. */
    val enriched: Boolean = false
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
    val leaguesTotal: Int,
    val enrichedMatches: Int = 0,
    /** Diagnosztika: miért lehet kevés a vizsgált meccs. */
    val upcomingMatches: Int = 0,
    val leaguesNoStandings: Int = 0,
    val matchesNoOdds: Int = 0,
    val matchesNoModel: Int = 0,
    val leagueErrors: Int = 0
)

/**
 * A mai, még el nem kezdődött meccseket végignézi: tabella-alapú gyorsbecslést készít,
 * összeveti a legjobb elérhető szorzókkal, majd a legjobb jelölteknél a formát és az
 * egymás elleni meccseket is bevonja (így kevés extra lekérdezéssel pontosabb a becslés).
 */
object ValueTipFinder {

    private const val MAX_LEAGUES = 40
    private const val ENRICH_TOP = 6
    private const val MIN_EDGE = 0.04
    private const val MIN_PROB_GAP = 0.03
    private const val MAX_ODD = 6.0
    private const val MAX_TIPS_PER_MATCH = 2
    private const val MAX_TIPS = 40

    private class Candidate(
        val match: Match,
        val odds: OddsInfo,
        val standings: List<StandingRow>,
        var prediction: ModelPrediction,
        var tips: List<ValueTip>,
        var enriched: Boolean = false
    )

    suspend fun find(
        matches: List<Match>,
        standingsRepository: StandingsRepository,
        previewRepository: PreviewRepository,
        detailsRepository: MatchDetailsRepository? = null,
        /** Minden vizsgált meccs (végleges) jóslata: a naplózáshoz. */
        onPrediction: (Match, ModelPrediction) -> Unit = { _, _ -> },
        /** Minden meccs szorzói: a szorzómozgás-naplóhoz. */
        onOdds: (Match, OddsInfo) -> Unit = { _, _ -> },
        /** Legfeljebb ennyi bajnokságot vizsgál. */
        maxLeagues: Int = MAX_LEAGUES,
        /** Ha nem üres, csak ezeket a bajnokságokat vizsgálja. */
        onlyLeagueIds: Set<String> = emptySet()
    ): ValueScan {
        com.example.tippscores.data.remote.OddsFeedStatus.reset()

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

        val chosen = byLeague
            .filter { onlyLeagueIds.isEmpty() || it.key in onlyLeagueIds }
            .take(maxLeagues)
        val candidates = mutableListOf<Candidate>()
        var noStandings = 0
        var noOdds = 0
        var noModel = 0
        var errors = 0

        // Bajnokságonként egymás után: a szorzók bajnokságonként töltődnek le egyszer.
        for ((leagueId, leagueMatches) in chosen) {
            try {
                // Előbb a szorzók: ha a bajnokságban egyetlen meccsnek sincs, a tabellát sem kérjük le
                // (az API-keret védelmére).
                val oddsList = mutableListOf<Pair<Match, OddsInfo>>()
                for (match in leagueMatches) {
                    val odds = previewRepository.fetchPrematchOdds(
                        match.id, leagueId, match.homeTeam, match.awayTeam
                    )
                    if (odds == null) {
                        noOdds++
                    } else if (!odds.isLive) {
                        oddsList += match to odds
                    }
                }
                if (oddsList.isEmpty()) continue

                val standings = standingsRepository.fetchStandings(leagueId)
                if (standings.isEmpty()) {
                    noStandings++
                    continue
                }

                for ((match, odds) in oddsList) {

                    onOdds(match, odds)

                    val prediction = MatchPredictor.predict(
                        PredictionInput(
                            homeTeam = match.homeTeam,
                            awayTeam = match.awayTeam,
                            homeTeamId = match.homeTeamId,
                            awayTeamId = match.awayTeamId,
                            standings = standings
                        )
                    )
                    if (!prediction.usedStandings) {
                        noModel++
                        continue
                    }

                    candidates += Candidate(
                        match = match,
                        odds = odds,
                        standings = standings,
                        prediction = prediction,
                        tips = evaluate(match, odds, prediction, enriched = false)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Egy bajnokság hibája nem akaszthatja meg a többit.
                errors++
            }
        }

        // --- Pontosítás: a legjobb jelölteknél forma + egymás elleni ---
        var enrichedCount = 0
        if (detailsRepository != null) {
            val top = candidates
                .filter { it.tips.isNotEmpty() }
                .sortedByDescending { c -> c.tips.maxOf { it.edge } }
                .take(ENRICH_TOP)

            for (candidate in top) {
                try {
                    val match = candidate.match
                    val (form, h2h) = detailsRepository.fetchFormAndH2H(
                        match.homeTeamId, match.awayTeamId, match.homeTeam, match.awayTeam
                    )
                    if (form == null && h2h.size < 3) continue

                    val full = MatchPredictor.predict(
                        PredictionInput(
                            homeTeam = match.homeTeam,
                            awayTeam = match.awayTeam,
                            homeTeamId = match.homeTeamId,
                            awayTeamId = match.awayTeamId,
                            standings = candidate.standings,
                            form = form,
                            headToHead = h2h
                        )
                    )

                    candidate.prediction = full
                    candidate.tips = evaluate(match, candidate.odds, full, enriched = true)
                    candidate.enriched = true
                    enrichedCount++
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // marad a gyorsbecslés
                }
            }
        }

        candidates.forEach { onPrediction(it.match, it.prediction) }

        return ValueScan(
            tips = candidates.flatMap { it.tips }.sortedByDescending { it.edge }.take(MAX_TIPS),
            matchesChecked = candidates.size,
            leaguesChecked = chosen.size,
            leaguesTotal = byLeague.size,
            enrichedMatches = enrichedCount,
            upcomingMatches = upcoming.size,
            leaguesNoStandings = noStandings,
            matchesNoOdds = noOdds,
            matchesNoModel = noModel,
            leagueErrors = errors
        )
    }

    private fun evaluate(
        match: Match,
        odds: OddsInfo,
        prediction: ModelPrediction,
        enriched: Boolean
    ): List<ValueTip> {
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
                    bookmaker = outcome.bestBookmaker,
                    enriched = enriched
                )

                if (tip.edge >= MIN_EDGE &&
                    model - outcome.probability >= MIN_PROB_GAP &&
                    outcome.best <= MAX_ODD
                ) {
                    found += tip
                }
            }
        }

        return found.sortedByDescending { it.edge }.take(MAX_TIPS_PER_MATCH)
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
