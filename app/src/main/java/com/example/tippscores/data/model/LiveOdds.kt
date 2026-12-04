package com.example.tippscores.data.model

/** Élő (in-play) szorzók egy meccsre (StatPal odds/live). */
data class LiveOdds(
    val minute: String? = null,
    val score: String? = null,
    val period: String? = null,
    val stateName: String? = null,
    /** A fogadás jelenleg szünetel / le van zárva. */
    val stopped: Boolean = false,
    val finished: Boolean = false,
    val markets: List<LiveOddsMarket> = emptyList()
)

data class LiveOddsMarket(
    val id: String,
    val name: String,
    val suspended: Boolean,
    val lines: List<LiveOddsLine>
)

data class LiveOddsLine(
    val id: String,
    val name: String,
    val odd: Double?,
    val suspended: Boolean,
    val handicap: String? = null,
    val isMain: Boolean = false
)

/** odds = null, error = null: nincs élő szorzó ehhez a meccshez. */
data class LiveOddsResult(
    val odds: LiveOdds?,
    val error: String? = null
)

/** Egy élő meccs szorzói az áttekintő (összes élő meccs) nézethez. */
data class LiveOddsMatch(
    /** A StatPal fő azonosítója (megegyezik a meccslista azonosítójával). */
    val mainId: String,
    val home: String,
    val away: String,
    val leagueId: String?,
    val league: String,
    val odds: LiveOdds
)

data class LiveOddsBoardResult(
    val matches: List<LiveOddsMatch>,
    val error: String?,
    val updatedTs: Long
)
