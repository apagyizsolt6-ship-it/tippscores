package com.example.tippscores.domain

import java.util.Locale

/**
 * A „Napi tippek” fül motorja: a nap összes meccsének összes piacából szűri ki a használható tippeket,
 * három kockázati szinten. Tiszta számítás (nincs hálózat, nincs tárolás), ezért egyszerűen tesztelhető.
 */
enum class DtLevel(
    val label: String,
    val icon: String,
    /** Legkisebb (kalibrált) esély. */
    val minProb: Double,
    /** Legnagyobb esély (kizárólagos): efölött a tipp a biztonságosabb szintre tartozik. */
    val maxProb: Double,
    val minQuality: Int,
    /** A mért piaci szorzó sávja: ezen kívül a tipp nem ehhez a szinthez való. */
    val minOdd: Double,
    val maxOdd: Double,
    /** Legkisebb várható hozam (esély × szorzó − 1) mért szorzónál. */
    val minEv: Double,
    val allowCounts: Boolean,
    val allowMinor: Boolean,
    val limit: Int
) {
    SAFE("Biztonságos", "🛡️", 0.70, 1.01, 60, 1.25, 1.90, 0.0, false, false, 8),
    BALANCED("Kiegyensúlyozott", "⚖️", 0.55, 0.70, 45, 1.50, 2.50, 0.0, true, false, 10),
    BOLD("Merész", "🔥", 0.40, 0.58, 35, 2.20, 5.00, 0.05, true, true, 10);

    /** A merész szinten csak mért szorzójú tipp szerepel: szorzó nélkül nincs mit „merésznek” nevezni. */
    val needsOdds: Boolean get() = this == BOLD

    /** A szint szabályai egy sorban, a felületre. */
    val rule: String
        get() = "Legalább " + pct(minProb) + " esély • szorzó " + odd(minOdd) + "–" + odd(maxOdd) +
            (if (minEv > 0.0) " • legalább +" + pct(minEv) + " várható hozam" else " • pozitív várható hozam") +
            (if (!allowCounts) " • csak jó adat" else "") +
            (if (needsOdds) " • csak mért szorzóval" else "")

    companion object {
        fun of(index: Int): DtLevel = values().getOrElse(index) { BALANCED }

        private fun pct(v: Double) = String.format(Locale.US, "%.0f%%", v * 100)
        private fun odd(v: Double) = String.format(Locale.US, "%.2f", v).replace('.', ',')
    }
}

/** Egy napi tipp: az esély-alapú tipp, a mért szorzó (ha van) és az ebből számolt érték. */
data class DtTip(
    val pick: AdvisorPick,
    val level: DtLevel,
    /** A legutóbb mért piaci szorzó; null = nincs mérés (csak esély). */
    val odd: Double?,
    /** Várható hozam egy egységre mért szorzónál: a modell és a piac esélyének átlagával, szorzó nélkül null. */
    val ev: Double?,
    val score: Double,
    /** Becsült szorzó (pl. kétesély az 1X2 szorzókból); csak tájékoztató, értéket nem állítunk róla. */
    val estOdd: Double? = null,
    /** A piac szorzókból (árrés nélkül) számolt esélye; null, ha nincs mérés. */
    val marketProb: Double? = null,
    /** A modell saját esélyével számolt hozam (a piaccal nem korrigálva). */
    val rawEv: Double? = null,
    /** A modell sokkal jobbnak látja a piacnál: óvatosan kezelendő. */
    val suspicious: Boolean = false
) {
    /** Értékes: van mért szorzó, a sávban van, és a várható hozam eléri a szint küszöbét. */
    val valued: Boolean get() = odd != null && ev != null && ev >= level.minEv
    val key: String get() = pick.fullKey
}

/** A napi hármas: három, különböző meccsről választott láb. */
data class DtCombo(val legs: List<DtTip>) {
    val prob: Double get() = legs.fold(1.0) { acc, t -> acc * t.pick.prob }

    /** Az eredő szorzó, ha minden lábhoz van mért szorzó; különben null. */
    val odd: Double? get() = if (legs.all { it.odd != null }) legs.fold(1.0) { acc, t -> acc * t.odd!! } else null
    val fairOdd: Double get() = 1.0 / prob.coerceIn(0.001, 1.0)
}

data class DtResult(val tips: List<DtTip>, val combo: DtCombo?)

object DailyTipsEngine {

    /** Már megjelent tipp: ennyivel enyhébb a határ (hogy a szorzó apró mozgása ne dobja ki és ne hozza vissza). */
    private const val KEEP_PROB_MARGIN = 0.03
    private const val KEEP_ODD_MARGIN = 0.10
    private const val KEEP_EV_MARGIN = 0.02
    private const val MAX_PER_LEAGUE = 3
    private const val COMBO_SIZE = 3

    /** Ennyi (vagy nagyobb) modell-hozam, illetve ekkora esély-eltérés a piactól már gyanús. */
    private const val SUSPICIOUS_EV = 0.30
    private const val SUSPICIOUS_GAP = 0.15

    /**
     * @param picks az Esélyes motor tippjei (meccsenként több piacon)
     * @param upcomingIds a még nem kezdődött meccsek azonosítói (a többi tipp kiesik)
     * @param oddOf a tipp piacának legutóbb mért szorzója (null, ha nincs mérés)
     * @param kept a ma már megjelent tippek kulcsai ezen a szinten (a szélén nem lépnek ki zajra)
     * @param groupFactor mért megbízhatósági szorzó piaconként (1,0 = nem módosít)
     * @param estimatedOddOf becsült szorzó, ha mért nincs (pl. kétesély az 1X2-ből); nem számít értékesnek
     * @param marketProbOf a piac árrés nélküli esélye a mért szorzókból (a hozam a modell és a piac átlagából számolódik)
     */
    fun build(
        picks: List<AdvisorPick>,
        level: DtLevel,
        upcomingIds: Set<String>,
        oddOf: (AdvisorPick) -> Double?,
        kept: Set<String> = emptySet(),
        groupFactor: (AdvisorGroup) -> Double = { 1.0 },
        estimatedOddOf: (AdvisorPick) -> Double? = { null },
        marketProbOf: (AdvisorPick) -> Double? = { null }
    ): DtResult {
        val candidates = ArrayList<DtTip>()
        for (p in picks) {
            if (p.matchId !in upcomingIds) continue
            val isKept = p.fullKey in kept
            val measured = oddOf(p)
            val estimated = if (measured == null) estimatedOddOf(p) else null
            val tip = evaluate(p, level, measured, estimated, marketProbOf(p), isKept, groupFactor(p.group)) ?: continue
            candidates += tip
        }

        // Meccsenként legfeljebb egy tipp: a legjobb pontszámú (így nincs ismétlődő vagy egymásra épülő piac)
        val perMatch = candidates.groupBy { it.pick.matchId }.values
            .map { list -> list.sortedWith(order).first() }
            .sortedWith(order)

        // Bajnokságonként legfeljebb MAX_PER_LEAGUE: ne egy liga töltse meg a listát
        val leagueCount = HashMap<String, Int>()
        val tips = ArrayList<DtTip>()
        for (t in perMatch) {
            val lg = t.pick.leagueId ?: t.pick.leagueLabel
            val n = leagueCount[lg] ?: 0
            if (n >= MAX_PER_LEAGUE) continue
            leagueCount[lg] = n + 1
            tips += t
            if (tips.size >= level.limit) break
        }
        return DtResult(tips, combo(tips))
    }

    private val order: Comparator<DtTip> =
        compareByDescending<DtTip> { it.score }.thenBy { it.key }

    private fun evaluate(
        p: AdvisorPick, level: DtLevel, odd: Double?, est: Double?, marketProb: Double?, kept: Boolean, factor: Double
    ): DtTip? {
        val pm = if (kept) KEEP_PROB_MARGIN else 0.0
        val om = if (kept) KEEP_ODD_MARGIN else 0.0
        val em = if (kept) KEEP_EV_MARGIN else 0.0

        if (p.prob < level.minProb - pm || p.prob >= level.maxProb + pm) return null
        if (p.quality < level.minQuality) return null
        if (p.leagueTier == LeagueTier.MINOR && !level.allowMinor) return null
        val isCount = p.group == AdvisorGroup.CORNERS || p.group == AdvisorGroup.CARDS
        if (isCount && (!level.allowCounts || p.quality < 55)) return null
        if (level.needsOdds && odd == null) return null

        // A mért (vagy ennek hiányában becsült) szorzónál: a sávon kívüli vagy értéktelen tipp nem ehhez a szinthez való
        val useOdd = odd ?: est
        var ev: Double? = null
        var rawEv: Double? = null
        if (useOdd != null && useOdd > 1.0) {
            if (useOdd < level.minOdd - om || useOdd > level.maxOdd + om) return null
            // A hozamot a modell és a piac esélyének átlagából számoljuk: a modell önmagában túlbizakodó lehet
            val effective = if (marketProb != null) (p.prob + marketProb) / 2.0 else p.prob
            val e = effective * useOdd - 1.0
            if (e < level.minEv - em) return null
            ev = e
            rawEv = p.prob * useOdd - 1.0
        }

        val measuredEv = if (odd != null) ev else null
        val suspicious = odd != null &&
            ((rawEv ?: 0.0) >= SUSPICIOUS_EV || (marketProb != null && p.prob - marketProb >= SUSPICIOUS_GAP))
        val valued = odd != null && measuredEv != null && measuredEv >= level.minEv
        val base = p.prob * 10.0 + p.quality / 20.0
        var score = if (valued) 100.0 + measuredEv!!.coerceAtMost(0.30) * 100.0 + base else base
        if (suspicious) score -= 15.0
        score *= factor.coerceIn(0.8, 1.05)
        return DtTip(
            pick = p, level = level, odd = odd, ev = measuredEv, score = score,
            estOdd = if (odd == null && est != null && est > 1.0) est else null,
            marketProb = marketProb, rawEv = rawEv, suspicious = suspicious
        )
    }

    /** Napi hármas: a legjobb három tipp (előbb a mért szorzójúak), különböző meccsekről. */
    private fun combo(tips: List<DtTip>): DtCombo? {
        val withOdd = tips.filter { it.odd != null }
        val legs = (withOdd + tips.filter { it.odd == null }).take(COMBO_SIZE)
        return if (legs.size >= COMBO_SIZE) DtCombo(legs) else null
    }
}

/** Egy tipp a napi tippek naplójában (szintenként külön követve). */
data class DtLogged(
    /** „szint|meccsazonosító|tippkulcs” */
    val key: String,
    val level: String,
    val matchId: String,
    val league: String,
    val home: String,
    val away: String,
    val group: String,
    val label: String,
    val prob: Double,
    val quality: Int,
    /** A kiajánláskori mért szorzó; 0 = nem volt. */
    val odd: Double,
    val valued: Boolean,
    val createdAt: Long,
    val result: Boolean? = null
) {
    val isSettled: Boolean get() = result != null
}

/** A szint mért teljesítménye. */
data class DtTrack(
    val settled: Int,
    val hits: Int,
    val avgProb: Double,
    /** Hány lezárt tippnél volt szorzó (a hozam ezekből számolódik). */
    val oddsCount: Int,
    /** Hozam a feltett tétre (százalék), egységtéttel; null, ha nincs szorzós tipp. */
    val yieldPercent: Double?
) {
    val hitPercent: Double get() = if (settled == 0) 0.0 else hits * 100.0 / settled

    val verdict: String
        get() {
            if (settled < 20) return "Kevés a lezárt tipp: még nem mérvadó"
            val gap = hitPercent - avgProb * 100.0
            return when {
                gap < -8.0 -> "Gyengébben teljesít az ígéretnél: a modell túlbecsli"
                gap < -4.0 -> "Kicsit az ígéret alatt"
                gap > 6.0 -> "Jobban teljesít az ígéretnél"
                else -> "Az ígérettel egyezik"
            }
        }

    companion object {
        fun of(entries: List<DtLogged>): DtTrack {
            val settled = entries.filter { it.isSettled }
            var staked = 0.0
            var profit = 0.0
            var oddsCount = 0
            settled.forEach { e ->
                if (e.odd > 1.0) {
                    oddsCount++
                    staked += 1.0
                    profit += if (e.result == true) e.odd - 1.0 else -1.0
                }
            }
            return DtTrack(
                settled = settled.size,
                hits = settled.count { it.result == true },
                avgProb = if (settled.isEmpty()) 0.0 else settled.map { it.prob }.average(),
                oddsCount = oddsCount,
                yieldPercent = if (staked > 0.0) profit / staked * 100.0 else null
            )
        }
    }
}
