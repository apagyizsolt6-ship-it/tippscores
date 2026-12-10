package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.data.local.ValueFilter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Egy kiválasztási szabály az értékes tippekre (a Stratégia-labor és a Bot ezt használja). */
data class StrategyRule(
    /** Legkisebb várható érték százalékban (0 = nincs megszorítás). */
    val minEdgePct: Int = 0,
    /** Legkisebb szorzó (0 = nincs alsó határ). */
    val minOdd: Double = 0.0,
    /** Legnagyobb szorzó (0 = nincs felső határ). */
    val maxOdd: Double = 0.0,
    /** Legkisebb megbízhatósági pontszám (0 = nincs megszorítás). */
    val minConfidence: Int = 0,
    /** Piac-csoportok: "1X2", "Gólok", "BTTS" (üres = mind). */
    val markets: Set<String> = emptySet()
) {
    private fun groupOf(market: String): String = when {
        market.contains("1X2") -> "1X2"
        market.contains("Gólok") -> "Gólok"
        BetMarkets.isExtra(market) -> "Egyéb"
        else -> "BTTS"
    }

    private fun check(market: String, odd: Double, edge: Double, confidence: Int): Boolean {
        if (markets.isNotEmpty() && groupOf(market) !in markets) return false
        if (maxOdd > 0.0 && odd > maxOdd) return false
        if (minOdd > 0.0 && odd < minOdd) return false
        if (minEdgePct > 0 && edge * 100.0 < minEdgePct) return false
        if (minConfidence > 0 && confidence < minConfidence) return false
        return true
    }

    fun accepts(tip: ValueTip): Boolean = check(tip.market, tip.odd, tip.edge, tip.confidence)

    fun acceptsLogged(tip: LoggedValueTip): Boolean = check(tip.market, tip.odd, tip.edge, tip.conf)

    /** Ugyanez a szabály az Értékes tippek fül szűrőjeként. */
    fun toFilter(): ValueFilter = ValueFilter(
        markets = markets,
        maxOdd = maxOdd,
        minEdgePct = minEdgePct,
        minConfidence = minConfidence,
        minOdd = minOdd
    )

    /** Rövid, emberi leírás. */
    fun describe(): String {
        val parts = ArrayList<String>()
        if (minEdgePct > 0) parts.add("érték ≥ $minEdgePct%")
        if (minOdd > 0.0 || maxOdd > 0.0) {
            val lo = if (minOdd > 0.0) String.format(Locale.US, "%.2f", minOdd) else "−"
            val hi = if (maxOdd > 0.0) String.format(Locale.US, "%.2f", maxOdd) else "−"
            parts.add("szorzó $lo – $hi")
        }
        if (minConfidence > 0) parts.add("megbízhatóság ≥ $minConfidence")
        if (markets.isNotEmpty()) parts.add("piac: " + markets.sorted().joinToString(", "))
        return if (parts.isEmpty()) "minden tipp" else parts.joinToString(" • ")
    }
}

enum class StakeMode { FLAT, KELLY }

/** Egy szabály szimulált eredménye a naplózott tippeken (a keret kezdetben 100 egység). */
data class StrategyResult(
    val bets: Int,
    val wins: Int,
    val staked: Double,
    val profit: Double,
    val finalBank: Double,
    /** A legnagyobb visszaesés a keret csúcsától, százalékban. */
    val maxDrawdownPct: Double,
    /** A keret alakulása fogadásonként (az első elem a kezdő 100). */
    val curve: List<Double>,
    /** Az 1 egységes téttel számolt átlagos hozam standard hibája, százalékban (a bizonytalanság mértéke). */
    val roiStdErrPct: Double
) {
    val roiPercent: Double get() = if (staked > 0.0) profit / staked * 100.0 else 0.0
    val hitPercent: Double get() = if (bets > 0) wins * 100.0 / bets else 0.0

    /** Óvatos hozam: az átlag mínusz egy standard hiba (kis mintán büntet). */
    val cautiousRoiPercent: Double get() = roiPercent - roiStdErrPct
}

data class RuleResult(
    val rule: StrategyRule,
    /** Az első 70% (ezen választottuk a szabályt). */
    val train: StrategyResult,
    /** Az utolsó 30%: a szabályválasztás után történt tippek (a valódi próba). */
    val test: StrategyResult,
    val all: StrategyResult
)

data class SearchOutcome(
    val settled: Int,
    val baseline: StrategyResult,
    val results: List<RuleResult>,
    val enoughData: Boolean
)

object StrategyLab {

    const val MIN_SETTLED = 60
    const val MIN_TRAIN_BETS = 20
    private const val TRAIN_SHARE = 0.7

    /** A fogadásonkénti Kelly-tét felső korlátja a keret százalékában. */
    private const val MAX_STAKE_SHARE = 0.03

    fun simulate(
        tips: List<LoggedValueTip>,
        rule: StrategyRule,
        mode: StakeMode = StakeMode.FLAT,
        kellyFraction: Double = 0.25
    ): StrategyResult {
        val chosen = tips.filter { it.isSettled && it.odd > 1.0 && rule.acceptsLogged(it) }
            .sortedBy { it.createdAt }

        var bank = 100.0
        var peak = 100.0
        var maxDd = 0.0
        var staked = 0.0
        var profit = 0.0
        var wins = 0
        var bets = 0
        val curve = ArrayList<Double>()
        curve.add(bank)
        val unitReturns = ArrayList<Double>()

        for (tip in chosen) {
            val won = tip.won ?: continue
            val b = tip.odd - 1.0
            val stake = when (mode) {
                StakeMode.FLAT -> 1.0
                StakeMode.KELLY -> {
                    val f = tip.edge / b
                    if (f <= 0.0) 0.0 else bank * min(f * kellyFraction, MAX_STAKE_SHARE)
                }
            }
            if (stake <= 0.0) continue
            val ret = if (won) stake * b else -stake
            bank += ret
            staked += stake
            profit += ret
            if (won) wins++
            bets++
            unitReturns.add(if (won) b else -1.0)
            peak = max(peak, bank)
            maxDd = max(maxDd, (peak - bank) / peak * 100.0)
            curve.add(bank)
        }

        val se = if (unitReturns.size < 2) {
            0.0
        } else {
            val mean = unitReturns.average()
            val variance = unitReturns.sumOf { (it - mean) * (it - mean) } / (unitReturns.size - 1)
            sqrt(variance / unitReturns.size) * 100.0
        }

        return StrategyResult(
            bets = bets,
            wins = wins,
            staked = staked,
            profit = profit,
            finalBank = bank,
            maxDrawdownPct = maxDd,
            curve = curve,
            roiStdErrPct = se
        )
    }

    /** A kipróbált szabályok rácsa. */
    fun grid(): List<StrategyRule> {
        val edges = listOf(0, 3, 5, 8, 12)
        val bands = listOf(0.0 to 0.0, 1.3 to 2.5, 1.5 to 3.5, 2.0 to 5.0, 0.0 to 2.2)
        val markets = listOf(emptySet<String>(), setOf("1X2"), setOf("Gólok"), setOf("BTTS"))
        val confs = listOf(0, 52, 72)
        val out = ArrayList<StrategyRule>()
        for (e in edges) for ((lo, hi) in bands) for (m in markets) for (c in confs) {
            out.add(StrategyRule(minEdgePct = e, minOdd = lo, maxOdd = hi, minConfidence = c, markets = m))
        }
        return out
    }

    /**
     * Szabálykeresés: az első 70%-on választja ki a legjobb (óvatos hozam szerinti) szabályokat,
     * és az utolsó 30%-on, vagyis a „jövőben” mutatja meg, mit értek volna.
     */
    fun search(tips: List<LoggedValueTip>, top: Int = 5): SearchOutcome {
        val settled = tips.filter { it.isSettled && it.odd > 1.0 }.sortedBy { it.createdAt }
        val baselineRule = StrategyRule()
        val baseline = simulate(settled, baselineRule)
        if (settled.size < MIN_SETTLED) return SearchOutcome(settled.size, baseline, emptyList(), false)

        val cut = (settled.size * TRAIN_SHARE).toInt()
        val train = settled.subList(0, cut)
        val test = settled.subList(cut, settled.size)

        val seen = HashSet<String>()
        val ranked = grid().mapNotNull { rule ->
            val tr = simulate(train, rule)
            if (tr.bets < MIN_TRAIN_BETS) return@mapNotNull null
            // Azonos fogadás-halmazt adó szabályokból egy marad
            val signature = "${tr.bets}|${tr.wins}|${Math.round(tr.profit * 1000)}"
            if (!seen.add(signature)) return@mapNotNull null
            rule to tr
        }.sortedByDescending { it.second.cautiousRoiPercent }
            .take(top)

        val results = ranked.map { (rule, tr) ->
            RuleResult(rule = rule, train = tr, test = simulate(test, rule), all = simulate(settled, rule))
        }
        return SearchOutcome(settled.size, baseline, results, true)
    }
}
