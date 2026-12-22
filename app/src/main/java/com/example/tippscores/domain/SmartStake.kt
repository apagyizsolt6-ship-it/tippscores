package com.example.tippscores.domain

/**
 * Okos tétméret: a matematikailag ideális (Kelly) tét, csökkentve a bizonytalansággal és azzal, ha ugyanarra a meccsre
 * már van tipped (a két tipp együtt mozog). A végén kerekít, és nem lépi túl a keret [MAX_SHARE] részét.
 */
object SmartStake {

    const val MAX_SHARE = 0.03
    const val ROUND = 100

    class Advice(
        /** A teljes Kelly a keret arányában (0,029 = 2,9%). */
        val kelly: Double,
        /** A bizonytalanság miatti szorzó (0..1). */
        val uncertainty: Double,
        /** Az azonos meccsre szóló tipp miatti szorzó (0..1). */
        val overlap: Double,
        /** A javasolt tét forintban (0 = ne tedd meg). */
        val stake: Int,
        /** A keret hány százaléka. */
        val share: Double
    )

    /**
     * [sample]: hány meccs adatából jön a becslés; [trust]: a Modell-labor bizalma ezen a piacon (0..1);
     * [sameMatch]: hány tipped van már erre a meccsre.
     */
    fun advise(prob: Double, odd: Double, bankroll: Double, sample: Int, trust: Double, sameMatch: Int = 0, kellyFraction: Double = 0.5): Advice {
        val b = odd - 1.0
        val edge = prob * odd - 1.0
        if (b <= 0.0 || edge <= 0.0 || bankroll <= 0.0) return Advice(0.0, 0.0, 1.0, 0, 0.0)
        val kelly = edge / b
        val uncertainty = ((sample / 40.0).coerceIn(0.25, 1.0) * (0.4 + 0.6 * trust) * kellyFraction).coerceIn(0.05, 1.0)
        val overlap = if (sameMatch > 0) 0.7 else 1.0
        val share = (kelly * uncertainty * overlap).coerceAtMost(MAX_SHARE)
        val raw = bankroll * share
        val stake = if (raw < ROUND / 2) 0 else (Math.round(raw / ROUND) * ROUND).toInt()
        return Advice(kelly, uncertainty, overlap, stake, share)
    }
}
