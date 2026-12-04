package com.example.tippscores.domain

/** Az iroda cash-out ajánlatának összevetése az app becslésével. */
enum class CashOutVerdict(val label: String) {
    TAKE("Érdemes elfogadni"),
    FAIR("Nagyjából korrekt"),
    HOLD("Tartsd meg")
}

data class CashOutAdvice(
    val verdict: CashOutVerdict,
    /** Az ajánlat és a becsült érték különbsége Ft-ban (pozitív = az ajánlat jobb). */
    val diff: Double,
    /** A különbség a becsült érték százalékában. */
    val diffPercent: Double
) {
    companion object {
        /** Az ajánlat ennyivel (a becsült érték arányában) jobb / rosszabb, mint „korrekt”. */
        const val BAND = 0.05

        /** null, ha nincs becslés vagy ajánlat. */
        fun evaluate(offer: Double, estimate: Double?): CashOutAdvice? {
            if (estimate == null || estimate <= 0.0 || offer <= 0.0) return null
            val diff = offer - estimate
            val pct = diff / estimate
            val verdict = when {
                pct >= BAND -> CashOutVerdict.TAKE
                pct <= -BAND -> CashOutVerdict.HOLD
                else -> CashOutVerdict.FAIR
            }
            return CashOutAdvice(verdict, diff, pct * 100.0)
        }
    }
}
