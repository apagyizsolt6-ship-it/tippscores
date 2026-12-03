package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import java.util.Locale

/** Egy kockázati figyelmeztetés. severity: 2 = komoly, 1 = tájékoztató. */
data class RiskWarning(val severity: Int, val text: String)

/** A teljes szelvény-portfólió pillanatfelvétele. */
data class RiskSnapshot(
    /** Nyitott szelvényekben lévő tétek összege (Ft). */
    val openStake: Int,
    val openCount: Int,
    /** A nyitott tétek aránya a kerethez (0..1); null, ha nincs keret beállítva. */
    val exposureShare: Double?,
    /** Az utolsó 7 nap lezárt eredménye (Ft). */
    val weekProfit: Double,
    /** Folyamatos vesztes széria hossza (lezárt szelvények a legutolsótól visszafelé). */
    val losingStreak: Int,
    /** A leggyakoribb bajnokság a nyitott szelvények lábai között: név és darabszám. */
    val topLeague: Pair<String, Int>?,
    val warnings: List<RiskWarning>
)

/**
 * Kockázatkezelő: figyelmeztet, ha egy szelvény vagy a teljes nyitott kitettség túl nagy.
 * Nem tiltja le a fogadást, csak jelez. Tiszta, Androidtól független logika.
 */
object RiskGuard {

    const val MAX_STAKE_SHARE = 0.05
    const val MAX_EXPOSURE_SHARE = 0.20
    const val MAX_WEEK_LOSS_SHARE = 0.15
    const val MAX_LEGS = 5
    const val SAME_LEAGUE_LEGS = 3
    const val STREAK_WARN = 4
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Figyelmeztetések egy leadás előtt álló szelvényre. bankroll <= 0: nincs keret beállítva. */
    fun checkDraft(
        legs: List<SlipLeg>,
        stake: Int,
        bankroll: Double,
        allSlips: List<Slip>,
        now: Long = System.currentTimeMillis()
    ): List<RiskWarning> {
        val out = mutableListOf<RiskWarning>()
        if (legs.isEmpty()) return out

        if (bankroll > 0 && stake > 0) {
            val share = stake / bankroll
            if (share > MAX_STAKE_SHARE) {
                out += RiskWarning(
                    2,
                    "A tét a keret " + pct(share) + "-a (ajánlott legfeljebb " + pct(MAX_STAKE_SHARE) + ")."
                )
            }
            val open = allSlips.filter { it.status == SlipStatus.OPEN }.sumOf { it.stake }
            val exposure = (open + stake) / (bankroll + open) // a keret a nyitott tétek nélkül értendő
            if (exposure > MAX_EXPOSURE_SHARE) {
                out += RiskWarning(
                    2,
                    "Ezzel együtt a nyitott tétek a teljes pénz " + pct(exposure) +
                        "-át kötnék le (ajánlott legfeljebb " + pct(MAX_EXPOSURE_SHARE) + ")."
                )
            }
        }

        if (legs.size > MAX_LEGS) {
            out += RiskWarning(1, "${legs.size} tipp van a szelvényen: minden láb hibája szorzódik.")
        }

        val sameLeague = legs.filter { it.leagueName.isNotBlank() }
            .groupBy { it.leagueName }
            .maxByOrNull { it.value.size }
        if (sameLeague != null && sameLeague.value.size >= SAME_LEAGUE_LEGS) {
            out += RiskWarning(
                1,
                "${sameLeague.value.size} tipp ugyanabból a bajnokságból (${sameLeague.key}): " +
                    "a kimenetelek összefügghetnek (pl. játéknap, időjárás, bírók)."
            )
        }

        val openMatchIds = allSlips.filter { it.status == SlipStatus.OPEN }
            .flatMap { it.legs }.map { it.matchId }.toSet()
        val dupes = legs.count { it.matchId in openMatchIds }
        if (dupes > 0) {
            out += RiskWarning(1, "$dupes meccsre már van nyitott szelvényed: a kitettség duplázódik.")
        }

        val streak = losingStreak(allSlips)
        if (streak >= STREAK_WARN) {
            out += RiskWarning(1, "$streak vesztes szelvény egymás után: érdemes lehet szünetet tartani vagy kisebb tétet tenni.")
        }

        if (bankroll > 0) {
            val weekLoss = -weekProfit(allSlips, now)
            if (weekLoss > bankroll * MAX_WEEK_LOSS_SHARE) {
                out += RiskWarning(
                    2,
                    "Az elmúlt 7 nap vesztesége " + String.format(Locale.US, "%.0f", weekLoss) +
                        " Ft, a keret " + pct(weekLoss / bankroll) + "-a."
                )
            }
        }
        return out.sortedByDescending { it.severity }
    }

    fun snapshot(
        slips: List<Slip>,
        initialBankroll: Int,
        now: Long = System.currentTimeMillis()
    ): RiskSnapshot {
        val open = slips.filter { it.status == SlipStatus.OPEN }
        val openStake = open.sumOf { it.stake }

        val settledProfit = slips.mapNotNull { it.profit }.sum()
        val bankrollTotal = initialBankroll + settledProfit // nyitott tétekkel együtt
        val share = if (initialBankroll > 0 && bankrollTotal > 0) openStake / bankrollTotal else null

        val top = open.flatMap { it.legs }
            .filter { it.leagueName.isNotBlank() }
            .groupBy { it.leagueName }
            .maxByOrNull { it.value.size }
            ?.let { it.key to it.value.size }

        val week = weekProfit(slips, now)
        val streak = losingStreak(slips)

        val warnings = mutableListOf<RiskWarning>()
        if (share != null && share > MAX_EXPOSURE_SHARE) {
            warnings += RiskWarning(2, "A nyitott tétek a keret " + pct(share) + "-át kötik le.")
        }
        if (initialBankroll > 0 && -week > bankrollTotal * MAX_WEEK_LOSS_SHARE) {
            warnings += RiskWarning(2, "Az elmúlt 7 nap vesztesége a keret " + pct(-week / bankrollTotal) + "-a.")
        }
        if (streak >= STREAK_WARN) {
            warnings += RiskWarning(1, "$streak vesztes szelvény egymás után.")
        }
        if (top != null && top.second >= SAME_LEAGUE_LEGS) {
            warnings += RiskWarning(1, "${top.second} nyitott tipp ugyanabból a bajnokságból: ${top.first}.")
        }

        return RiskSnapshot(openStake, open.size, share, week, streak, top, warnings)
    }

    /** Az utolsó 7 napban LEADOTT és már lezárt szelvények eredménye. */
    fun weekProfit(slips: List<Slip>, now: Long): Double =
        slips.filter { now - it.createdAt <= 7 * DAY_MS }.mapNotNull { it.profit }.sum()

    fun losingStreak(slips: List<Slip>): Int {
        var streak = 0
        for (slip in slips.filter { it.status != SlipStatus.OPEN }.sortedByDescending { it.createdAt }) {
            if (slip.status == SlipStatus.LOST) streak++ else break
        }
        return streak
    }

    private fun pct(v: Double): String = String.format(Locale.US, "%.0f%%", v * 100.0)
}
