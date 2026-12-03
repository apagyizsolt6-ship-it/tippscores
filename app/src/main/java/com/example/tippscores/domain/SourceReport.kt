package com.example.tippscores.domain

import com.example.tippscores.data.local.CalibrationEntry

/** Egy adatforrás: azon meccsek pontossága, ahol felhasználtuk, és ahol nem. */
data class SourceResult(
    val label: String,
    val withCount: Int,
    val withoutCount: Int,
    /** A modell Brier-hibája (kisebb = jobb) a forrással, illetve nélküle. */
    val brierWith: Double,
    val brierWithout: Double,
    /** A modell hibája mínusz a piacé ugyanazokon a meccseken (negatív = a modell jobb a piacnál). */
    val vsMarketWith: Double?,
    val vsMarketWithout: Double?
) {
    /** Pozitív = a forrás javít a becslésen. */
    val improvement: Double get() = brierWithout - brierWith
}

data class SourceReport(val settled: Int, val sources: List<SourceResult>) {
    val isEmpty: Boolean get() = sources.isEmpty()

    companion object {
        const val STANDINGS = 1
        const val FORM = 2
        const val VENUE = 4
        const val H2H = 8
        const val ABSENCE = 16

        private const val MIN_SIDE = 15

        private val LABELS = listOf(
            STANDINGS to "📊 Tabella",
            FORM to "🔥 Forma",
            VENUE to "🏟 Pályán belüli forma",
            H2H to "🤝 Egymás elleni meccsek",
            ABSENCE to "🩹 Hiányzók"
        )

        /** A jóslat adatforrásainak bitmaszkja. */
        fun mask(p: ModelPrediction): Int {
            var m = 0
            if (p.usedStandings) m = m or STANDINGS
            if (p.usedForm) m = m or FORM
            if (p.usedVenueForm) m = m or VENUE
            if (p.usedHeadToHead) m = m or H2H
            if (p.absenceHome > 0.0 || p.absenceAway > 0.0) m = m or ABSENCE
            return m
        }

        private fun brier(pH: Double, pD: Double, pA: Double, h: Int, a: Int): Double {
            val yH = if (h > a) 1.0 else 0.0
            val yD = if (h == a) 1.0 else 0.0
            val yA = if (a > h) 1.0 else 0.0
            return (pH - yH) * (pH - yH) + (pD - yD) * (pD - yD) + (pA - yA) * (pA - yA)
        }

        fun build(entries: List<CalibrationEntry>): SourceReport {
            // Csak lezárt, ismert forrású, érvényes 1X2 jóslattal rendelkező meccsek
            val usable = entries.filter {
                it.isSettled && it.src != null && it.pH >= 0.0 && it.pD >= 0.0 && it.pA >= 0.0
            }

            class Row(val src: Int, val model: Double, val market: Double?)

            val rows = usable.map { e ->
                val h = e.finalHome ?: 0
                val a = e.finalAway ?: 0
                val market = if (e.qH > 0.0 && e.qD > 0.0 && e.qA > 0.0) brier(e.qH, e.qD, e.qA, h, a) else null
                Row(e.src ?: 0, brier(e.pH, e.pD, e.pA, h, a), market)
            }

            val results = mutableListOf<SourceResult>()
            for ((bit, label) in LABELS) {
                val with = rows.filter { it.src and bit != 0 }
                val without = rows.filter { it.src and bit == 0 }
                if (with.size < MIN_SIDE || without.size < MIN_SIDE) continue

                fun vsMarket(list: List<Row>): Double? {
                    val paired = list.filter { it.market != null }
                    if (paired.size < MIN_SIDE) return null
                    return paired.map { it.model - it.market!! }.average()
                }

                results += SourceResult(
                    label = label,
                    withCount = with.size,
                    withoutCount = without.size,
                    brierWith = with.map { it.model }.average(),
                    brierWithout = without.map { it.model }.average(),
                    vsMarketWith = vsMarket(with),
                    vsMarketWithout = vsMarket(without)
                )
            }
            return SourceReport(rows.size, results.sortedByDescending { it.improvement })
        }
    }
}
