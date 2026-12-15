package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.AdvisorLogStore
import com.example.tippscores.data.local.DailyTipLogStore
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.data.local.OddsPoint
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.AdvisorStats
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.DailyTipsEngine
import com.example.tippscores.domain.DtLevel
import com.example.tippscores.domain.DtResult
import com.example.tippscores.domain.DtTuner
import com.example.tippscores.domain.DtTuning

/**
 * A Napi tippek összerakása az alkalmazásban tárolt adatokból: az Esélyes motor tippjei, a mért szorzók
 * (szorzónapló), a ma már megjelent tippek (stabil lista) és a piaconként mért megbízhatóság.
 * A fül és a háttér-értesítő ugyanezt használja, így mindkettő ugyanazt a listát látja.
 */
object DailyTipsService {

    private const val MARKET_1X2 = "Mérkőzés kimenetele (1X2)"

    /** A kétesély tipp kulcsából a piac kimenetele; null, ha nem kétesély. */
    private fun dcOutcome(key: String): String? = when (key) {
        "DC:1X" -> BetMarkets.DC_HOME
        "DC:X2" -> BetMarkets.DC_AWAY
        "DC:12" -> BetMarkets.DC_NO_DRAW
        else -> null
    }

    /** A tipp piaca és kimenetele a szorzónaplóban: a kétesély külön kulccsal él (az Esélyes motor nem köti piachoz). */
    private fun marketOf(p: AdvisorPick): Pair<String, String>? {
        val dc = dcOutcome(p.key)
        if (dc != null) return BetMarkets.DOUBLE_CHANCE to dc
        val m = p.slipMarket
        val o = p.slipOutcome
        return if (m != null && o != null) m to o else null
    }

    /** A tipp szorzójának kulcsa a szorzónaplóban („piac|kimenetel”); null, ha nincs ilyen piac. */
    fun oddKey(p: AdvisorPick): String? = marketOf(p)?.let { OddsHistoryStore.key(it.first, it.second) }

    /** Egy meccs egy piaci kimenetelének legutóbb mért szorzója; null, ha nincs. */
    fun latestOdd(context: Context, matchId: String, oddKey: String): Double? =
        try {
            OddsHistoryStore.points(context, matchId).asReversed()
                .firstNotNullOfOrNull { it.odds[oddKey] }
                ?.takeIf { it > 1.0 }
        } catch (_: Exception) {
            null
        }

    private fun latestWith(history: List<OddsPoint>, key: String): OddsPoint? =
        history.asReversed().firstOrNull { (it.odds[key] ?: 0.0) > 1.0 }

    /** A piac árrés nélküli esélye: a szorzók reciprokai a piac összes kimenetelén, arányosítva. */
    private fun marketProb(point: OddsPoint, market: String, outcome: String): Double? {
        val prefix = "$market|"
        val inMarket = point.odds.filter { it.key.startsWith(prefix) && it.value > 1.0 }
        if (inMarket.size < 2 || !inMarket.containsKey(prefix + outcome)) return null
        val sum = inMarket.values.sumOf { 1.0 / it }
        val total = if (market == BetMarkets.DOUBLE_CHANCE) 2.0 else 1.0
        return (1.0 / inMarket.getValue(prefix + outcome)) / sum * total
    }

    /** 1X2 szorzókból: a kétesély becsült szorzója és esélye. */
    private fun dcFrom1x2(point: OddsPoint, dcKey: String): Pair<Double, Double>? {
        val h = point.odds["$MARKET_1X2|Hazai"] ?: return null
        val d = point.odds["$MARKET_1X2|Döntetlen"] ?: return null
        val a = point.odds["$MARKET_1X2|Vendég"] ?: return null
        if (h <= 1.0 || d <= 1.0 || a <= 1.0) return null
        val ih = 1.0 / h
        val id = 1.0 / d
        val ia = 1.0 / a
        val sum = ih + id + ia
        val part = when (dcKey) {
            "DC:1X" -> ih + id
            "DC:X2" -> ia + id
            "DC:12" -> ih + ia
            else -> return null
        }
        return (1.0 / part) to (part / sum)
    }

    fun compute(
        context: Context,
        picks: List<AdvisorPick>,
        upcomingIds: Set<String>,
        level: DtLevel
    ): DtResult {
        val app = context.applicationContext
        val history = try {
            OddsHistoryStore.all(app)
        } catch (_: Exception) {
            emptyMap()
        }

        val oddOf: (AdvisorPick) -> Double? = { p ->
            val mo = marketOf(p)
            if (mo == null) null else {
                val key = OddsHistoryStore.key(mo.first, mo.second)
                latestWith(history[p.matchId].orEmpty(), key)?.odds?.get(key)
            }
        }
        val marketProbOf: (AdvisorPick) -> Double? = { p ->
            val mo = marketOf(p)
            if (mo == null) null else {
                val key = OddsHistoryStore.key(mo.first, mo.second)
                val point = latestWith(history[p.matchId].orEmpty(), key)
                if (point != null) {
                    marketProb(point, mo.first, mo.second)
                } else {
                    // Kétesélynél mért piac híján az 1X2-ből
                    val k = p.key
                    history[p.matchId].orEmpty().asReversed()
                        .firstNotNullOfOrNull { dcFrom1x2(it, k) }?.second
                }
            }
        }
        val estimatedOddOf: (AdvisorPick) -> Double? = { p ->
            val k = p.key
            if (dcOutcome(k) == null) null else {
                history[p.matchId].orEmpty().asReversed()
                    .firstNotNullOfOrNull { dcFrom1x2(it, k) }?.first
            }
        }

        val kept = try {
            DailyTipLogStore(app).keptToday(level)
        } catch (_: Exception) {
            emptySet()
        }
        val factors = try {
            AdvisorStats.groupFactors(AdvisorLogStore(app).all())
        } catch (_: Exception) {
            emptyMap()
        }
        // Önhangolás: az elmúlt 45 nap lezárt napi tippjeiből, piaconként (minden szinttel együtt)
        val tuning = try {
            val from = System.currentTimeMillis() - 45L * 24 * 60 * 60 * 1000
            DtTuner.of(DailyTipLogStore(app).all().filter { it.createdAt >= from })
        } catch (_: Exception) {
            DtTuning(emptyMap(), emptyList())
        }
        val built = DailyTipsEngine.build(
            picks = picks,
            level = level,
            upcomingIds = upcomingIds,
            oddOf = oddOf,
            kept = kept,
            groupFactor = { g -> factors[g.key] ?: 1.0 },
            estimatedOddOf = estimatedOddOf,
            marketProbOf = marketProbOf,
            bump = { g -> tuning.bump[g.key] ?: 0.0 }
        )
        return built.copy(notes = tuning.notes)
    }
}
