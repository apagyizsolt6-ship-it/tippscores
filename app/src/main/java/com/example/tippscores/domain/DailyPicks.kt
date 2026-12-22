package com.example.tippscores.domain

/**
 * A tippmotor napi ajánlata: a különböző forrásokból (érték-tippek, darabszám-motor, fogadáskészítő-árazó) jövő
 * jelöltekből rangsort, tétet és kombót csinál.
 *
 * Egy jelöltből akkor lesz tipp, ha van szorzója és az értéke legalább [MIN_VALUE], és a Modell-labor nem tiltja
 * azt a piacot. Ha nincs szorzója (szöglet, szabálytalanság, les, fogadáskészítő), a valós szorzóval együtt
 * „nézd meg a szorzót” tippként jön, amíg a felhasználó be nem írja.
 */
object DailyPicks {

    const val MIN_VALUE = 0.03
    const val MAX_PICKS = 8
    const val MAX_ASK = 5

    enum class Source(val label: String) { VALUE("Érték-tipp"), COUNT("Darabszám-motor"), BUILDER("Fogadáskészítő-árazó") }

    class Pick(
        val matchId: String, val home: String, val away: String, val league: String, val kickoff: String,
        val market: String, val outcome: String, val label: String,
        /** A motor esélye (a labor bizalmával és a szorzómozgással már igazítva). */
        val prob: Double,
        /** A szorzó; null = nincs letöltve, a felhasználónak kell megnéznie. */
        val odd: Double?,
        val source: Source, val group: String,
        /** Hány meccs adatából jön a becslés. */
        val sample: Int,
        val pros: List<Pair<String, String>> = emptyList(),
        val cons: List<Pair<String, String>> = emptyList(),
        val marketProb: Double? = null,
        /** Rövid magyarázat egy mondatban. */
        val why: String = ""
    ) {
        val fair: Double get() = if (prob > 0) 1.0 / prob else 99.0
        val value: Double? get() = odd?.let { prob * it - 1.0 }
        val key: String get() = "$matchId|$market|$outcome"
    }

    class Ranked(val pick: Pick, val stake: SmartStake.Advice?, val boost: Double, val labOk: Boolean) {
        val score: Double get() = (pick.value ?: 0.0) * boost
    }

    class Day(val picks: List<Ranked>, val ask: List<Ranked>, val skipped: Int)

    /**
     * [trust]: a Modell-labor bizalma piaccsoportonként; [edge]: a „Hol vagy erős” sorai; [bankroll]: a keret forintban.
     */
    fun rank(cands: List<Pick>, trust: (String) -> Double, edge: List<PlayerEdge.Line>, bankroll: Double, matches: Int): Day {
        val byMatch = HashMap<String, Int>()
        val priced = cands.filter { it.odd != null }
            .map { Ranked(it, null, PlayerEdge.boost(edge, it.group), trust(it.group) > 0.0) }
            .filter { it.labOk && (it.pick.value ?: 0.0) >= MIN_VALUE }
            .sortedByDescending { it.score }
            .distinctBy { it.pick.key }
            .distinctBy { it.pick.matchId to it.pick.group }
            .take(MAX_PICKS)
            .map { r ->
                val same = byMatch[r.pick.matchId] ?: 0
                byMatch[r.pick.matchId] = same + 1
                Ranked(r.pick, SmartStake.advise(r.pick.prob, r.pick.odd!!, bankroll, r.pick.sample, trust(r.pick.group), same), r.boost, true)
            }
        val taken = priced.map { it.pick.key }.toSet()
        // Szorzó nélküliek: ahol az esély magas, és a te erős piacod vagy kellően biztos
        val ask = cands.filter { it.odd == null && it.key !in taken && trust(it.group) > 0.0 && it.prob >= 0.5 }
            .map { Ranked(it, null, PlayerEdge.boost(edge, it.group), true) }
            .sortedByDescending { it.pick.prob * it.boost }
            .distinctBy { it.pick.matchId to it.pick.group }
            .take(MAX_ASK)
        val used = (priced + ask).map { it.pick.matchId }.toSet().size
        return Day(priced, ask, (matches - used).coerceAtLeast(0))
    }

    class Combo(val legs: List<Ranked>) {
        val odd: Double get() = legs.fold(1.0) { a, r -> a * r.pick.odd!! }
        val prob: Double get() = legs.fold(1.0) { a, r -> a * r.pick.prob }
        val value: Double get() = prob * odd - 1.0
    }

    /** A legjobb kötés különböző meccsekből (legfeljebb [size] láb); null, ha nincs értékes. */
    fun combo(picks: List<Ranked>, size: Int = 3): Combo? {
        val pool = picks.filter { it.pick.odd != null }.distinctBy { it.pick.matchId }.take(6)
        var best: Combo? = null
        fun go(from: Int, acc: List<Ranked>) {
            if (acc.size >= 2) {
                val c = Combo(acc)
                if (c.value > 0.0 && (best == null || c.value * c.prob > best!!.value * best!!.prob)) best = c
            }
            if (acc.size == size) return
            for (i in from until pool.size) go(i + 1, acc + pool[i])
        }
        go(0, emptyList())
        return best
    }

    /** A legjobb tippekből összerakott kötés, akkor is, ha nem éri meg (hogy a motor meg tudja mutatni, miért nem). */
    fun top(picks: List<Ranked>, size: Int = 3): Combo? = picks.filter { it.pick.odd != null }.distinctBy { it.pick.matchId }.take(size).takeIf { it.size >= 2 }?.let { Combo(it) }
}
