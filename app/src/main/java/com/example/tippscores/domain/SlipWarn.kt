package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg

/** Figyelmeztetések a nyitott szelvényekhez. */
object SlipWarn {

    class Shared(val home: String, val away: String, val slips: Int, val stake: Double)

    /** A több nyitott szelvényen is szereplő meccsek; elöl az, amelyiken a legtöbb tét múlik. A már eldőlt lábak nem számítanak. */
    fun shared(open: List<Slip>): List<Shared> {
        class Acc(val leg: SlipLeg) {
            var slips = 0
            var stake = 0.0
        }
        val acc = LinkedHashMap<String, Acc>()
        open.forEach { s ->
            s.legs.filter { it.won == null && !it.voided }.distinctBy { it.matchId }.forEach { l ->
                val a = acc.getOrPut(l.matchId) { Acc(l) }
                a.slips++
                a.stake += s.stake
            }
        }
        return acc.values.filter { it.slips >= 2 }.sortedWith(compareByDescending<Acc> { it.slips }.thenByDescending { it.stake })
            .map { Shared(it.leg.homeTeam, it.leg.awayTeam, it.slips, it.stake) }
    }

    /** Igaz, ha a láb most nyerésre áll, de a következő gól (bárki lövi) elviszi. */
    fun oneGoalAway(market: String, outcome: String, home: Int, away: Int, rec: MatchStatRecord? = null): Boolean {
        if (SlipLive.state(market, outcome, home, away, false, rec) != LegLive.WINNING) return false
        fun bad(h: Int, a: Int) = SlipLive.state(market, outcome, h, a, false, rec).let { it == LegLive.LOST || it == LegLive.LOSING }
        return bad(home + 1, away) && bad(home, away + 1)
    }
}
