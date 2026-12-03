package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipLeg

/** Egy értékes tippből szelvény-lábat készít (ugyanúgy, mint az Értékes tippek fülön a „+ Szelvényhez” gomb). */
fun ValueTip.toSlipLeg(): SlipLeg =
    SlipLeg(
        matchId = matchId,
        homeTeam = homeTeam,
        awayTeam = awayTeam,
        leagueName = leagueName,
        market = market,
        outcome = outcome,
        odd = odd,
        modelProb = modelProb,
        marketProb = marketProb,
        allOdds = marketOdds
    )
