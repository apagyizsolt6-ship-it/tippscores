package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus

/** Egy szelvény-láb pillanatnyi állapota (az élő állás alapján). */
enum class LegNow { WON, WINNING, LOSING, LOST, PENDING }

/** A szelvény hangulata: a fejléc színét és feliratát adja. */
enum class SlipMood(val label: String) {
    SAFE("ÁLLÁS JÓ"),
    MIXED("VEGYES"),
    DANGER("VESZÉLYBEN"),
    WAITING("VÁR"),
    WON("NYERT"),
    LOST("VESZTES")
}

data class SlipNowResult(
    /** Kifizetés, ha most lenne vége: a nyerésre álló lábak nyernek, a vesztésre állók és a még nem kezdődöttek buknak. */
    val current: Double,
    /** A még elérhető legtöbb: csak a véglegesen elbukott lábak buknak. */
    val best: Double,
    val won: Int,
    val winning: Int,
    val losing: Int,
    val lost: Int,
    val pending: Int,
    val mood: SlipMood
) {
    /** Legalább egy láb már elkezdődött vagy eldőlt. */
    val started: Boolean get() = won + winning + losing + lost > 0
}

/** „Ha most lenne vége” számolás hagyományos és rendszerszelvényre is. */
object SlipNow {

    private fun payout(slip: Slip, win: List<Boolean>): Double =
        if (slip.isSystem) {
            SystemBets.payout(
                odds = slip.legs.map { it.odd },
                won = win,
                sizes = slip.systemSizes,
                unitStake = slip.unitStake,
                banker = slip.bankerMask
            )
        } else {
            if (win.isNotEmpty() && win.all { it }) slip.stake * slip.legs.fold(1.0) { acc, l -> acc * l.odd } else 0.0
        }

    fun evaluate(slip: Slip, states: List<LegNow>): SlipNowResult {
        val st = if (states.size == slip.legs.size) states else slip.legs.map { LegNow.PENDING }

        val current = payout(slip, st.map { it == LegNow.WON || it == LegNow.WINNING })
        val best = payout(slip, st.map { it != LegNow.LOST })

        val won = st.count { it == LegNow.WON }
        val winning = st.count { it == LegNow.WINNING }
        val losing = st.count { it == LegNow.LOSING }
        val lost = st.count { it == LegNow.LOST }
        val pending = st.count { it == LegNow.PENDING }

        val mood = when {
            slip.status == SlipStatus.WON -> SlipMood.WON
            slip.status == SlipStatus.LOST -> SlipMood.LOST
            won + winning + losing + lost == 0 -> SlipMood.WAITING
            slip.isSystem -> when {
                current >= slip.stake - 0.5 -> SlipMood.SAFE
                current > 0.0 -> SlipMood.MIXED
                else -> SlipMood.DANGER
            }
            losing > 0 || lost > 0 -> SlipMood.DANGER
            else -> SlipMood.SAFE
        }

        return SlipNowResult(current, best, won, winning, losing, lost, pending, mood)
    }
}
