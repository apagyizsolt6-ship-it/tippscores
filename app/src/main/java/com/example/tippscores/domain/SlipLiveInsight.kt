package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.exp

/** Egy szelvény-láb élő értelmezése: mi kell még hozzá, mekkora az esélye, kritikus-e. */
data class LegInsight(
    /** Rövid magyarázat arról, mi kell még a tipphez; null, ha nincs értelmezhető élő állás. */
    val need: String?,
    /** A láb esélye (0–1); élő meccsnél az élő állásból, különben a feladáskori becslésből. */
    val probability: Double?,
    /** Igaz, ha a [probability] az élő állásból számolódott. */
    val live: Boolean,
    /** Az a nyitott láb, amelyik a leginkább veszélyezteti a szelvényt (a legalacsonyabb esélyű). */
    val critical: Boolean
)

data class SlipInsight(
    /** Lábanként (a szelvény lábainak sorrendjében). */
    val legs: List<LegInsight>,
    /** Az egész szelvény bejövésének esélye (0–1); null rendszerszelvénynél vagy ha nincs nyitott láb. */
    val chance: Double?,
    /** Van-e legalább egy élő meccs a szelvényen. */
    val anyLive: Boolean,
    /** A kritikus láb sorszáma (0-tól), ha van. */
    val criticalIndex: Int?
)

/**
 * A nyitott szelvény élő kijelzőjének számításai. A várható gólokat a láb feladáskori szorzóiból illeszti
 * (Poisson), majd az élő állás és a hátralévő idő alapján újraszámolja a láb esélyét.
 */
object SlipLiveInsights {

    private val fitCache = ConcurrentHashMap<String, Pair<Double, Double>>()

    fun compute(slip: Slip, matches: List<Match>): SlipInsight {
        val byId by lazy(LazyThreadSafetyMode.NONE) { matches.associateBy { it.id } }
        var anyLive = false

        val raw = slip.legs.map { leg ->
            if (leg.won != null) return@map Raw(leg, null, null, false, settled = true)
            val m = byId[leg.matchId]
            val h = m?.homeScore
            val a = m?.awayScore
            val liveNow = m != null && m.isLive && h != null && a != null
            if (liveNow) {
                anyLive = true
                val minute = LiveModel.parseMinute(m!!.status) ?: if (m.status.contains("HT", true) || m.status.contains("Szünet", true)) 45 else null
                val (fh, fa) = fit(leg)
                val remH = LiveModel.remainingLambda(fh, minute ?: 45)
                val remA = LiveModel.remainingLambda(fa, minute ?: 45)
                val hh = h!!
                val aa = a!!
                val p = liveProbability(leg, hh, aa, remH, remA, LiveCountsCache.get(leg.matchId), minute ?: 45)
                Raw(leg, need(leg, hh, aa), p ?: leg.blendedProb, p != null)
            } else {
                Raw(leg, null, leg.blendedProb, false)
            }
        }

        // A szelvény esélye: a még nyitott lábak esélyének szorzata (a nyertek 1, az elbukottak 0).
        val lostAny = slip.legs.any { it.won == false }
        val open = raw.withIndex().filter { !it.value.settled }
        val chance = when {
            slip.isSystem || slip.isCashedOut -> null
            lostAny -> 0.0
            open.isEmpty() -> null
            else -> open.fold(1.0) { acc, r -> acc * (r.value.prob ?: 0.5) }.coerceIn(0.0, 1.0)
        }

        // Kritikus láb: a legalacsonyabb esélyű nyitott láb (ha egyedül van nyitva, az dönt).
        val critical = if (slip.isSystem || lostAny) null
        else open.minByOrNull { it.value.prob ?: 1.0 }?.index

        val legs = raw.mapIndexed { i, r ->
            LegInsight(
                need = r.need,
                probability = r.prob,
                live = r.live,
                critical = i == critical && !r.settled
            )
        }
        return SlipInsight(legs, chance, anyLive, critical)
    }

    private class Raw(
        val leg: SlipLeg,
        val need: String?,
        val prob: Double?,
        val live: Boolean,
        val settled: Boolean = false
    )

    // ---------------------------------------------------------------
    // Élő esély
    // ---------------------------------------------------------------

    internal fun liveProbability(
        leg: SlipLeg,
        h: Int,
        a: Int,
        remH: Double,
        remA: Double,
        rec: MatchStatRecord? = null,
        minute: Int? = null
    ): Double? {
        val market = leg.market
        return when {
            market.contains("1X2") -> {
                val (ph, pd, pa) = LiveModel.outcomeProbabilities(h, a, remH, remA)
                when (leg.outcome) {
                    "Hazai" -> ph
                    "Döntetlen" -> pd
                    "Vendég" -> pa
                    else -> null
                }
            }
            market.contains("Gólok") -> {
                val over = LiveModel.overProbability(h, a, remH, remA, 2.5)
                when (leg.outcome) {
                    "Több mint 2,5" -> over
                    "Kevesebb mint 2,5" -> 1.0 - over
                    else -> null
                }
            }
            market == BetMarkets.BUILDER || market == BetMarkets.PART_SINGLE ->
                BetMarkets.liveProbability(leg.outcome, h, a, remH, remA, rec, minute)
            BetMarkets.isCountMarket(market) ->
                BetMarkets.liveProbability(BetMarkets.countMarketPart(market, leg.outcome), h, a, remH, remA, rec, minute)
            market.contains("Mindkét") -> {
                val both = WinProbCurveBuilder.bothScore(h, a, remH, remA)
                when (leg.outcome) {
                    "Igen" -> both
                    "Nem" -> 1.0 - both
                    else -> null
                }
            }
            else -> null
        }?.coerceIn(0.0, 1.0)
    }

    // ---------------------------------------------------------------
    // „Mi kell még?"
    // ---------------------------------------------------------------

    internal fun need(leg: SlipLeg, h: Int, a: Int): String? {
        val market = leg.market
        val total = h + a
        val diff = h - a
        return when {
            market.contains("1X2") -> when (leg.outcome) {
                "Hazai" -> when {
                    diff > 0 -> "Nyerésre áll: tartani kell a vezetést (+$diff)"
                    diff == 0 -> "Döntetlen: még 1 hazai gól kell a győzelemhez"
                    else -> "Még ${-diff + 1} hazai gól kell a győzelemhez (a vendég ${-diff} góllal vezet)"
                }
                "Vendég" -> when {
                    diff < 0 -> "Nyerésre áll: tartani kell a vezetést (+${-diff})"
                    diff == 0 -> "Döntetlen: még 1 vendég gól kell a győzelemhez"
                    else -> "Még ${diff + 1} vendég gól kell a győzelemhez (a hazai $diff góllal vezet)"
                }
                "Döntetlen" -> when {
                    diff == 0 -> "Most döntetlen: így kell maradnia"
                    else -> "Még ${abs(diff)} gól kell a lemaradónak az egyenlítéshez"
                }
                else -> null
            }
            market.contains("Gólok") -> when (leg.outcome) {
                "Több mint 2,5" -> if (total >= 3) "Bejött: már $total gól esett"
                else "Még ${3 - total} gól kell (jelenleg $total)"
                "Kevesebb mint 2,5" -> if (total >= 3) "Elbukott: már $total gól esett"
                else if (total == 2) "Nem eshet több gól (jelenleg 2)"
                else "Legfeljebb még ${2 - total} gól eshet (jelenleg $total)"
                else -> null
            }
            market == BetMarkets.BUILDER || (market == BetMarkets.PART_SINGLE && BetMarkets.countOverLine(leg.outcome) == null && !MoreMarkets.byHand(leg.outcome)) ->
                BetMarkets.needText(leg.outcome, h, a, leg.homeTeam, leg.awayTeam, LiveCountsCache.get(leg.matchId))
            BetMarkets.isCountMarket(market) ->
                BetMarkets.needText(
                    BetMarkets.countMarketPart(market, leg.outcome), h, a, leg.homeTeam, leg.awayTeam,
                    LiveCountsCache.get(leg.matchId)
                )
            market.contains("Mindkét") -> {
                val both = h > 0 && a > 0
                when (leg.outcome) {
                    "Igen" -> when {
                        both -> "Bejött: mindkét csapat szerzett gólt"
                        h == 0 && a == 0 -> "Mindkét csapatnak kell még gól"
                        h == 0 -> "A hazai csapatnak kell még gólt szereznie"
                        else -> "A vendég csapatnak kell még gólt szereznie"
                    }
                    "Nem" -> when {
                        both -> "Elbukott: mindkét csapat szerzett gólt"
                        h == 0 && a == 0 -> "Legalább az egyik csapat maradjon gól nélkül"
                        h == 0 -> "A hazai csapat ne szerezzen gólt"
                        else -> "A vendég csapat ne szerezzen gólt"
                    }
                    else -> null
                }
            }
            else -> null
        }
    }

    // ---------------------------------------------------------------
    // Várható gólok illesztése a feladáskori szorzókból
    // ---------------------------------------------------------------

    private fun oddsMap(leg: SlipLeg): Map<String, Double> =
        leg.marketOutcomes.associate { it.first to it.second }

    /** A teljes meccsre várható (hazai, vendég) gólok a láb piacának szorzóiból; hiányában átlagos értékek. */
    internal fun fit(leg: SlipLeg): Pair<Double, Double> {
        val key = leg.market + "|" + leg.allOdds
        return fitCache.getOrPut(key) { fitUncached(leg) }
    }

    private fun fitUncached(leg: SlipLeg): Pair<Double, Double> {
        val odds = oddsMap(leg)
        val default = 1.45 to 1.15
        when {
            leg.market == BetMarkets.BUILDER -> {
                // A fogadáskészítő a létrehozáskor eltárolja a meccs várható góljait (λh, λa)
                val lh = odds["λh"]
                val la = odds["λa"]
                return if (lh != null && la != null) lh to la else default
            }
            leg.market.contains("1X2") -> {
                val h = odds["Hazai"]
                val d = odds["Döntetlen"]
                val a = odds["Vendég"]
                if (h == null || d == null || a == null || h <= 1.0 || d <= 1.0 || a <= 1.0) return default
                val raw = doubleArrayOf(1 / h, 1 / d, 1 / a)
                val sum = raw.sum()
                val target = raw.map { it / sum }
                var best = default
                var bestErr = Double.MAX_VALUE
                var lh = 0.3
                while (lh <= 3.0) {
                    var la = 0.3
                    while (la <= 3.0) {
                        val (ph, pd, pa) = LiveModel.outcomeProbabilities(0, 0, lh, la)
                        val e = sq(ph - target[0]) + sq(pd - target[1]) + sq(pa - target[2]) +
                            0.002 * sq(lh + la - 2.6)
                        if (e < bestErr) {
                            bestErr = e
                            best = lh to la
                        }
                        la += 0.1
                    }
                    lh += 0.1
                }
                return best
            }
            leg.market.contains("Gólok") -> {
                val over = odds["Több mint 2,5"]
                val under = odds["Kevesebb mint 2,5"]
                if (over == null || under == null || over <= 1.0 || under <= 1.0) return default
                val p = (1 / over) / (1 / over + 1 / under)
                var lo = 0.8
                var hi = 6.0
                repeat(30) {
                    val mid = (lo + hi) / 2
                    if (LiveModel.overProbability(0, 0, mid * 0.55, mid * 0.45, 2.5) < p) lo = mid else hi = mid
                }
                val t = (lo + hi) / 2
                return t * 0.55 to t * 0.45
            }
            leg.market.contains("Mindkét") -> {
                val yes = odds["Igen"]
                val no = odds["Nem"]
                if (yes == null || no == null || yes <= 1.0 || no <= 1.0) return default
                val p = (1 / yes) / (1 / yes + 1 / no)
                var lo = 0.8
                var hi = 6.0
                repeat(30) {
                    val mid = (lo + hi) / 2
                    val both = (1 - exp(-mid * 0.55)) * (1 - exp(-mid * 0.45))
                    if (both < p) lo = mid else hi = mid
                }
                val t = (lo + hi) / 2
                return t * 0.55 to t * 0.45
            }
        }
        return default
    }

    private fun sq(x: Double) = x * x

    /** A kritikus láb esélyének szövege és az egyéb megjelenítés közös segédje. */
    fun percent(p: Double): String = "${(p * 100).toInt().coerceIn(0, 100)}%"

    /** Kell-e élő adat a lábhoz (a meccs mehet, nem fejeződött be). */
    fun isFinished(status: String) = TipStore.isFinishedStatus(status)
}
