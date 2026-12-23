package com.example.tippscores.domain

/**
 * Fibonacci-jelöltkereső: egy sorozat piacához (például „Igen + Több mint 3,5”) a nap meccseiből a legjobbak, a motor
 * esélyével (a teljes eredménymátrixból, mert a részek együtt mozognak), a valós szorzóval, és ha van szorzó, az értékkel
 * és azzal, mennyivel zárná a kört egy nyerés a mostani szinten.
 */
object FibCandidates {

    const val MAX = 6

    class Candidate(
        val matchId: String, val home: String, val away: String, val league: String, val kickoff: String,
        val prob: Double, val odd: Double?, val lambdaHome: Double, val lambdaAway: Double, val sample: Int,
        /** A részek egyenkénti esélye (a „Miért?” részhez). */
        val parts: List<Pair<String, Double>>,
        /** Egy nyerés eredménye a kör elejétől (a tét és az addigi veszteség után); null, ha nincs szorzó. */
        val net: Double?
    ) {
        val fair: Double get() = if (prob > 0) 1.0 / prob else 99.0
        val value: Double? get() = odd?.let { prob * it - 1.0 }
    }

    class Input(val matchId: String, val home: String, val away: String, val league: String, val kickoff: String, val lambdaHome: Double, val lambdaAway: Double, val sample: Int, val odd: Double?)

    /** A sorozat piacának részei; null, ha a sorozat bármilyen szelvényt elfogad (akkor nincs mit keresni). */
    fun parts(cfg: FibConfig): List<String>? = FibSeries.marketOutcome(cfg.market)?.let { BetMarkets.parts(it) }

    fun find(cfg: FibConfig, stake: Long, cumLoss: Double, inputs: List<Input>): List<Candidate> {
        val parts = parts(cfg) ?: return emptyList()
        return inputs.mapNotNull { i ->
            val m = BuilderPricer.matrix(i.lambdaHome, i.lambdaAway)
            val p = BuilderPricer.joint(parts, m) ?: return@mapNotNull null
            Candidate(
                i.matchId, i.home, i.away, i.league, i.kickoff, p, i.odd, i.lambdaHome, i.lambdaAway, i.sample,
                parts.map { it to (BuilderPricer.single(it, m) ?: 0.0) },
                i.odd?.let { stake * (it - 1.0) - cumLoss }
            )
        }
            // Elöl az értékes szorzósak, utánuk a szorzó nélküliek (nézd meg a szorzót), a végén az értéktelenek
            .sortedWith(compareBy<Candidate> { c -> c.value.let { v -> if (v == null) 1 else if (v > 0) 0 else 2 } }.thenByDescending { it.value ?: it.prob })
            .take(MAX)
    }
}
