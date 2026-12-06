package com.example.tippscores.domain

import java.util.Locale

/** A nap ajánlatának összképe: érdemes-e ma játszani. */
enum class BoardVerdict(val label: String, val icon: String) {
    GO("Erős nap", "🟢"),
    CAUTION("Óvatosan", "🟡"),
    SKIP("Ma inkább pihenj", "⚪")
}

/** A napi ajánlat egy tétele: tipp + szimulált esély-sáv + tét + kockázatok. */
data class BoardEntry(
    val pick: AdvisorPick,
    /** A kalibrált esély körüli sáv (a szimuláció szóródásával). */
    val low: Double,
    val high: Double,
    val simulated: Boolean,
    val stake: StakeAdvice,
    val score: Double,
    val risks: List<String>,
    /** Az odds mozgása a legkorábbi mérés óta (negatív = esett, a piac mellénk áll); null, ha nincs mérés. */
    val trend: Double? = null
)

/** A napi tételek együttes kimenetele (függetlenséget feltételezve). */
data class BoardPortfolio(
    /** hitDist[k] = pontosan k tipp jön be. */
    val hitDist: List<Double>,
    val expectedHits: Double,
    val pAll: Double,
    val pAtLeastHalf: Double,
    val pNone: Double,
    val totalUnits: Double,
    val comboProb: Double,
    val comboFairOdds: Double
)

data class DailyBoard(
    val entries: List<BoardEntry>,
    val combo: List<BoardEntry>,
    val portfolio: BoardPortfolio?,
    val verdict: BoardVerdict,
    val verdictText: String,
    val considered: Int
)

object DailyBoardBuilder {

    const val MAX_ENTRIES = 5
    private const val MIN_LOW = 0.55
    private const val MAX_PER_LEAGUE = 2
    private const val MAX_DOUBLE = 2
    private const val MAX_CANDIDATES = 60

    private fun pct(p: Double) = String.format(Locale.US, "%.0f%%", p * 100)

    /** Az esély-sáv: a kalibrált esély ± a szimuláció szóródása (szimuláció nélkül a minőségből becsülve). */
    fun band(pick: AdvisorPick, sim: PickBand?): Pair<Double, Double> {
        val down = if (sim != null) (sim.mean - sim.low).coerceAtLeast(0.0) else 0.04 + 0.12 * (1.0 - pick.quality / 100.0)
        val up = if (sim != null) (sim.high - sim.mean).coerceAtLeast(0.0) else down
        return (pick.prob - down).coerceIn(0.01, 0.99) to (pick.prob + up).coerceIn(0.01, 0.99)
    }

    /** A tipp kockázati pontjai szövegben. [sidelined]: a hiányzók szövege, ha ismert. */
    fun risks(pick: AdvisorPick, low: Double, high: Double, sidelined: String? = null, trend: Double? = null): List<String> {
        val out = ArrayList<String>()
        if (pick.quality < 45) out += "Kevés adat áll a becslés mögött (${pick.quality}/100)"
        else if (pick.quality < 65) out += "Közepes adatminőség (${pick.quality}/100)"
        if (pick.leagueTier == LeagueTier.MINOR) out += "Alsóbb ligás vagy utánpótlás-meccs: a modell kevésbé megbízható"
        if (high - low > 0.24) out += "Nagy a modell bizonytalansága: az esély ${pct(low)} és ${pct(high)} között mozoghat"
        if (pick.group == AdvisorGroup.CORNERS || pick.group == AdvisorGroup.CARDS) {
            out += "Szöglet/lap: erősen szóró piac, a gólmodell nem szimulálja"
        }
        if (pick.group == AdvisorGroup.DOUBLE) out += "Kétesély: alacsony szorzó, kicsi a tényleges érték"
        if (pick.prob > 0.85) out += "Nagyon magas esély: az irodák ezt jellemzően nagyon alacsony szorzóval árazzák"
        if (pick.reasons.any { it.contains("Tabella nélkül") }) out += "Nincs tabella-adat a meccshez"
        if (!sidelined.isNullOrBlank()) out += "Hiányzók: $sidelined"
        if (trend != null && trend >= 0.05) out += "A szorzó ${pct(trend)}-kal emelkedett a mérések óta: a piac ellenünk mozog"
        return out
    }

    /**
     * A nap Top 3–5 ajánlata. Szabályok: meccsenként egy tipp, bajnokságonként legfeljebb kettő, legfeljebb két kétesély,
     * az óvatos (alsó sávú) esély legalább 55%. A tét az óvatos esélyből jön, a napi összeg korlátos.
     * [marketOdd]: a tipphez ismert piaci szorzó (null, ha nincs).
     */
    fun build(
        picks: List<AdvisorPick>,
        factors: Map<String, Double> = emptyMap(),
        marketOdd: (AdvisorPick) -> Double? = { null },
        kellyFraction: Double = 0.25,
        /** Az odds mozgása a tippre (lásd [ProSignals.oddsTrend]); null, ha nincs adat. */
        trend: (AdvisorPick) -> Double? = { null }
    ): DailyBoard {
        val candidates = picks
            .filter { it.prob >= 0.58 && it.quality >= 40 && it.leagueTier != LeagueTier.MINOR }
            .sortedByDescending { it.rank }
            .take(MAX_CANDIDATES)

        // Meccsenként egyszer szimulálunk, a meccs összes jelöltjének kulcsával
        val simByMatch = HashMap<String, MatchSimulation?>()
        candidates.groupBy { it.matchId }.forEach { (id, list) ->
            val first = list.first()
            simByMatch[id] = try {
                if (first.expHome > 0.0 && first.expAway > 0.0) {
                    ScoreSim.simulate(
                        first.expHome, first.expAway,
                        list.maxOf { it.quality }, first.leagueTier,
                        seed = id.hashCode().toLong() * 31L + 7L,
                        keys = list.map { it.key }
                    )
                } else null
            } catch (_: Exception) {
                null
            }
        }

        val scored = candidates.map { p ->
            val simBand = simByMatch[p.matchId]?.picks?.get(p.key)
            val (low, high) = band(p, simBand)
            val score = low * (0.6 + p.quality / 250.0) * p.leagueTier.rankWeight * p.group.rankWeight *
                (factors[p.group.key] ?: 1.0) * ProSignals.trendScoreFactor(trend(p))
            Triple(p, Triple(low, high, simBand != null), score)
        }.filter { it.second.first >= MIN_LOW }.sortedByDescending { it.third }

        val chosen = ArrayList<BoardEntry>()
        val usedMatches = HashSet<String>()
        val leagueCount = HashMap<String, Int>()
        var doubles = 0
        for ((p, b, score) in scored) {
            if (chosen.size >= MAX_ENTRIES) break
            if (p.matchId in usedMatches) continue
            val league = p.leagueId ?: p.leagueLabel
            if ((leagueCount[league] ?: 0) >= MAX_PER_LEAGUE) continue
            if (p.group == AdvisorGroup.DOUBLE && doubles >= MAX_DOUBLE) continue
            usedMatches += p.matchId
            leagueCount[league] = (leagueCount[league] ?: 0) + 1
            if (p.group == AdvisorGroup.DOUBLE) doubles++
            chosen += BoardEntry(
                pick = p, low = b.first, high = b.second, simulated = b.third,
                stake = Staking.advise(b.first, p.quality, marketOdd(p), kellyFraction),
                score = score, risks = risks(p, b.first, b.second, trend = trend(p)),
                trend = trend(p)
            )
        }

        // A napi összes tét korlátja
        val scaled = Staking.scaleToCap(chosen.map { it.stake.units })
        val entries = chosen.mapIndexed { i, e ->
            if (scaled[i] == e.stake.units) e
            else e.copy(stake = e.stake.copy(units = scaled[i], fraction = scaled[i] * Staking.UNIT))
        }

        val pf = portfolio(entries)
        val (vd, vText) = verdict(entries)
        val combo = entries.sortedByDescending { it.low }.take(3).let { if (it.size >= 2) it else emptyList() }
        return DailyBoard(entries, combo, pf, vd, vText, candidates.size)
    }

    /** A tételek együttes kimenetele: pontosan k találat eloszlása (DP), és a legjobb 3-ból álló kombi. */
    fun portfolio(entries: List<BoardEntry>): BoardPortfolio? {
        if (entries.isEmpty()) return null
        var dist = doubleArrayOf(1.0)
        for (e in entries) {
            val p = e.pick.prob
            val next = DoubleArray(dist.size + 1)
            for (k in dist.indices) {
                next[k] += dist[k] * (1.0 - p)
                next[k + 1] += dist[k] * p
            }
            dist = next
        }
        val n = entries.size
        val half = (n + 1) / 2
        val combo = entries.sortedByDescending { it.low }.take(3)
        val comboProb = combo.fold(1.0) { acc, e -> acc * e.pick.prob }
        return BoardPortfolio(
            hitDist = dist.toList(),
            expectedHits = dist.indices.sumOf { it * dist[it] },
            pAll = dist[n],
            pAtLeastHalf = (half..n).sumOf { dist[it] },
            pNone = dist[0],
            totalUnits = entries.sumOf { it.stake.units },
            comboProb = comboProb,
            comboFairOdds = 1.0 / comboProb.coerceAtLeast(0.001)
        )
    }

    fun verdict(entries: List<BoardEntry>): Pair<BoardVerdict, String> {
        if (entries.size < 2) {
            return BoardVerdict.SKIP to "Ma nincs elég erős, független ajánlat. A kihagyott nap is jó döntés."
        }
        val avgLow = entries.map { it.low }.average()
        return when {
            entries.size >= 3 && avgLow >= 0.64 ->
                BoardVerdict.GO to "${entries.size} erős ajánlat, az óvatos átlagesély ${pct(avgLow)}."
            avgLow >= 0.58 ->
                BoardVerdict.CAUTION to "Közepes nap: ${entries.size} ajánlat, óvatos átlagesély ${pct(avgLow)}. Kisebb tétekkel érdemes."
            else ->
                BoardVerdict.SKIP to "Az ajánlatok óvatos átlagesélye csak ${pct(avgLow)}: ma nem éri meg erőltetni."
        }
    }
}

/** A szöveges elemzés: a számokból összeállított, mondatokban megfogalmazott összefoglaló (helyi, hálózat nélkül). */
object ProText {

    private fun pct(p: Double) = String.format(Locale.US, "%.0f%%", p * 100)
    private fun odds(v: Double) = String.format(Locale.US, "%.2f", v).replace('.', ',')

    /**
     * „Miért ezt?”: rövid, pontokba szedett indoklás a számokból (helyi, hálózat nélkül): a modell esélye és sávja,
     * a forma, a hiányzók, az oddsmozgás és az adatminőség. A forma/hiányzó sorokat a tipp indokaiból veszi.
     */
    fun why(pick: AdvisorPick, low: Double, high: Double, trend: Double?, sim: MatchSimulation?): List<String> {
        val out = ArrayList<String>()
        out += "A modell ${pct(pick.prob)} esélyt ad (óvatos érték ${pct(low)}, felső ${pct(high)}), a reális szorzó ${odds(pick.fairOdds)}."
        if (pick.expHome > 0.0 && pick.expAway > 0.0) {
            val g = String.format(Locale.US, "%.1f – %.1f", pick.expHome, pick.expAway).replace('.', ',')
            out += "Várható gólok: $g" + (sim?.topScores?.firstOrNull()?.let { ", a leggyakoribb végeredmény ${it.home}–${it.away}" } ?: "") + "."
        }
        pick.reasons.firstOrNull { it.startsWith(ProSignals.TAG_FORM) }?.let { out += it.removePrefix(ProSignals.TAG_FORM).trim().let { t -> "Forma: $t" } }
        pick.reasons.firstOrNull { it.startsWith(ProSignals.TAG_ABSENCE) }?.let { out += "Hiányzók: " + it.removePrefix(ProSignals.TAG_ABSENCE).trim() }
        ProSignals.trendLine(trend)?.let { out += "Oddsmozgás: " + it.removePrefix(ProSignals.TAG_ODDS).trim() }
        out += when {
            pick.quality >= 65 -> "Az adatminőség jó (${pick.quality}/100): tabella, előző szezonok és forma is a becslés mögött áll."
            pick.quality >= 45 -> "Az adatminőség közepes (${pick.quality}/100): a becslést óvatosan kezeld."
            else -> "Az adatminőség gyenge (${pick.quality}/100): ezért a modell visszahúzza az esélyt, és kisebb tét javasolt."
        }
        return out
    }

    fun summary(pick: AdvisorPick, low: Double, high: Double, stake: StakeAdvice, sim: MatchSimulation?): String {
        val sb = StringBuilder()
        sb.append("A modell ${pct(pick.prob)} eséllyel látja ezt a tippet (sáv: ${pct(low)}–${pct(high)}). ")
        if (sim != null) {
            val goals = String.format(Locale.US, "%.1f – %.1f", sim.expHome, sim.expAway).replace('.', ',')
            sb.append("A szimulált meccsekben a várható gólok $goals, ")
            val top = sim.topScores.firstOrNull()
            if (top != null) sb.append("a leggyakoribb végeredmény ${top.home}–${top.away} (${pct(top.prob)}). ")
        }
        sb.append("A reális szorzó ${odds(pick.fairOdds)}, a belépő szint ${odds(stake.minOdds)} – ez alatt nem éri meg. ")
        sb.append(
            when {
                stake.units <= 0.0 && stake.odds != null -> "A megadott szorzónál nincs előny, ezért tét: 0."
                stake.units <= 0.0 -> "Az óvatos esély alapján tét nem javasolt."
                else -> "Javasolt tét: ${String.format(Locale.US, "%.1f", stake.units).replace('.', ',')} egység (a keret ${String.format(Locale.US, "%.1f", stake.units)}%-a)."
            }
        )
        return sb.toString()
    }
}
