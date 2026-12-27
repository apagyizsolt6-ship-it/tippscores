package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipStore

/** Egy szelvény-láb élő állapota. */
enum class LegLive(val label: String, val definitive: Boolean) {
    WON("✅ bejött", true),
    LOST("❌ elbukott", true),
    WINNING("🟢 jelenleg nyerésre áll", false),
    LOSING("🔴 jelenleg vesztésre áll", false)
}

object SlipLive {

    /**
     * A láb állapota a jelenlegi (vagy végső) állásból.
     * Végleges akkor, ha a meccs véget ért, vagy ha a további gólok sem változtathatnak rajta
     * (pl. mindkét csapat szerzett gólt, vagy már 3 gól esett).
     */
    fun state(
        market: String,
        outcome: String,
        home: Int,
        away: Int,
        finished: Boolean,
        /** Az élő szöglet-/lapszám (ha le van kérve): a szögletre / lapra szóló tippekhez. */
        rec: MatchStatRecord? = null
    ): LegLive? {
        // Fogadáskészítő és egyedi piac (pl. gólsáv): ha egy rész már semmilyen folytatással nem teljesülhet, a láb elbukott
        if ((market == BetMarkets.BUILDER || market == BetMarkets.PART_SINGLE) && BetMarkets.anyImpossible(outcome, home, away, rec)) return LegLive.LOST
        // Önálló szöglet-/lappiac: a „kevesebb mint” vonalat átlépve a láb véglegesen elbukott
        if (BetMarkets.isCountMarket(market) &&
            BetMarkets.anyImpossible(BetMarkets.countMarketPart(market, outcome), home, away, rec)
        ) return LegLive.LOST
        // Bármely gólpiac: ha semmilyen további góllal sem teljesülhet (pl. pontos eredmény 1:1, de már 2-0), elbukott
        if (!finished && DeadLeg.dead(market, outcome, home, away)) return LegLive.LOST
        val current = SlipStore.evaluateWithStats(market, outcome, home, away, rec) ?: return null
        if (finished) return if (current) LegLive.WON else LegLive.LOST

        val bothScored = home > 0 && away > 0
        val total = home + away

        when {
            market.contains("Mindkét") && bothScored ->
                return if (outcome == "Igen") LegLive.WON else LegLive.LOST
            market.contains("Gólok") && total >= 3 ->
                return if (outcome == "Több mint 2,5") LegLive.WON else LegLive.LOST
        }
        return if (current) LegLive.WINNING else LegLive.LOSING
    }
}
