package com.example.tippscores.domain

/** Olvasható tipp-szöveg (kártyára, értesítésbe, szelvény-összefoglalóba) a piac fajtájától függően. */
fun ValueTip.pickText(home: String = homeTeam, away: String = awayTeam): String = when {
    market.contains("1X2") -> when (outcome) {
        "Hazai" -> "$home nyer"
        "Vendég" -> "$away nyer"
        else -> "Döntetlen"
    }
    market.contains("Gólok") -> "Gólok: $outcome"
    BetMarkets.isLineMarket(market) -> "Gólok: $outcome"
    market == BetMarkets.DOUBLE_CHANCE -> BetMarkets.describe(outcome, home, away)
    market == BetMarkets.CORNER_MARKET -> "Szögletek: $outcome"
    BetMarkets.isCardMarket(market) -> "Lapok (büntetőpont): $outcome"
    else -> "Mindkét csapat szerez gólt: $outcome"
}
