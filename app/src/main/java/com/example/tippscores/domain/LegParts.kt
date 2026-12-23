package com.example.tippscores.domain

/**
 * Egy szelvényláb részei, ahogy a végeredményből (vagy a darabszámokból) eldönthetők. A félidős, szöglet- és lappiacokat
 * külön kezeli: ezeket nem lehet a végeredményből árazni.
 */
object LegParts {

    /** A végeredményből eldönthető részek; null, ha a láb nem ilyen (például szöglet, félidő, játékos). */
    fun fullTime(market: String, outcome: String): List<String>? {
        if (BetMarkets.isCountMarket(market) || market.contains("félidő", true) || market.contains("félidei", true)) return null
        val parts = if (market == BetMarkets.BUILDER) BetMarkets.parts(outcome) else listOf(outcome)
        if (parts.isEmpty() || parts.any { BetMarkets.partWins(it, 0, 0) == null }) return null
        val known = market == BetMarkets.BUILDER || market.contains("1X2") || market.contains("kimenetel", true) || BetMarkets.isLineMarket(market) ||
            market == BetMarkets.DOUBLE_CHANCE || market.contains("Mindkét csapat", true) || market == BetMarkets.CORRECT_MARKET
        return parts.takeIf { known }
    }

    /** A darabszámos rész (például „Szabálytalanság: Több mint 21,5”); null, ha nem az. */
    fun count(market: String, outcome: String): String? = when {
        BetMarkets.isCountMarket(market) -> BetMarkets.countMarketPart(market, outcome)
        BetMarkets.countOverLine(outcome) != null && (MoreMarkets.line(outcome) != null || outcome.startsWith(BetMarkets.CORNER) || outcome.startsWith(BetMarkets.CARD)) -> outcome
        else -> null
    }
}
