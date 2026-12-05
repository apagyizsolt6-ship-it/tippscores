package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.KickoffTime
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.LegNow
import com.example.tippscores.domain.SlipLive
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** A szelvény lábainak pillanatnyi állapota a meccslista élő adataiból. */
fun legNowStates(slip: Slip, matches: List<Match>): List<LegNow> =
    slip.legs.map { leg ->
        if (leg.won == true) return@map LegNow.WON
        if (leg.won == false) return@map LegNow.LOST

        val m = matches.firstOrNull { it.id == leg.matchId } ?: return@map LegNow.PENDING
        val h = m.homeScore
        val a = m.awayScore
        val finished = TipStore.isFinishedStatus(m.status)
        if (h == null || a == null || !(m.isLive || finished)) return@map LegNow.PENDING

        when (SlipLive.state(leg.market, leg.outcome, h, a, finished)) {
            LegLive.WON -> LegNow.WON
            LegLive.LOST -> LegNow.LOST
            LegLive.WINNING -> LegNow.WINNING
            LegLive.LOSING -> LegNow.LOSING
            null -> LegNow.PENDING
        }
    }

/** A szelvény következő eseménye: élő lábak, a következő kezdés és a várható lezárulás. */
data class NextEvent(
    val liveCount: Int,
    val nextMinutes: Int?,
    val nextText: String?,
    val endText: String?
)

fun nextEvent(slip: Slip, matches: List<Match>, now: Calendar = Calendar.getInstance()): NextEvent {
    var live = 0
    var nextMin = Int.MAX_VALUE
    var nextName: String? = null
    var endMin = 0
    var endKnown = true
    var anyOpen = false

    slip.legs.filter { it.won == null }.forEach { leg ->
        anyOpen = true
        val m = matches.firstOrNull { it.id == leg.matchId }
        if (m == null) {
            endKnown = false
            return@forEach
        }
        if (m.isLive) {
            live++
            val minute = KickoffTime.liveMinute(m.status)
            val remaining = if (minute != null) (95 - minute).coerceAtLeast(5) else 45
            endMin = maxOf(endMin, remaining)
        } else {
            val mins = KickoffTime.minutesUntil(m.status, now)
            if (mins == null) {
                endKnown = false
            } else {
                if (mins < nextMin) {
                    nextMin = mins
                    nextName = "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}"
                }
                endMin = maxOf(endMin, mins + 110)
            }
        }
    }

    val nextText = nextName?.let { "Következő: $it – ${KickoffTime.format(nextMin)}" }
    val endText = if (anyOpen && endKnown) {
        val end = (now.clone() as Calendar).apply { add(Calendar.MINUTE, endMin) }
        "Várhatóan eldől: kb. " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(end.time)
    } else {
        null
    }

    return NextEvent(
        liveCount = live,
        nextMinutes = if (nextName != null) nextMin else null,
        nextText = nextText,
        endText = endText
    )
}
