package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.KickoffTime
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.LegNow
import com.example.tippscores.domain.LiveCountsCache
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

        when (SlipLive.state(leg.market, leg.outcome, h, a, finished, LiveCountsCache.get(leg.matchId))) {
            LegLive.WON -> LegNow.WON
            LegLive.LOST -> LegNow.LOST
            LegLive.WINNING -> LegNow.WINNING
            // Darabszámnál menet közben nincs „vesztésre áll”: amíg tartja az ütemet, csak nyitott
            LegLive.LOSING -> if (!finished && com.example.tippscores.domain.CountTracks.open(leg.market, leg.outcome, leg.homeTeam, leg.awayTeam, h, a, LiveCountsCache.get(leg.matchId), m.status)) LegNow.PENDING else LegNow.LOSING
            null -> LegNow.PENDING
        }
    }

/** A szelvény következő eseménye: élő lábak, a következő kezdés és a várható lezárulás. */
data class NextEvent(
    val liveCount: Int,
    val nextMinutes: Int?,
    val nextText: String?,
    val endText: String?,
    /** Mai meccs, aminek a kezdése rég elmúlt, de az eredménye nem érkezett meg (késik a szolgáltató adata). */
    val overdueText: String? = null
)

fun nextEvent(slip: Slip, matches: List<Match>, now: Calendar = Calendar.getInstance(), dayOffset: Int = 0): NextEvent {
    var live = 0
    var nextMin = Int.MAX_VALUE
    var nextName: String? = null
    var endMin = 0
    var endKnown = true
    var anyOpen = false
    var overdueName: String? = null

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
            // A mai napon: ha a kezdés óta 2,5 óránál több telt el, de még nincs eredmény, az adat késik.
            val since = if (dayOffset == 0) KickoffTime.minutesSinceKickoff(m.status, now) else null
            if (since != null && since > 150) {
                if (overdueName == null) {
                    overdueName = "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}"
                }
                endKnown = false
                return@forEach
            }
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
        endText = endText,
        overdueText = overdueName?.let {
            "Az eredmény még nem érkezett meg: $it. Ha már tudod, a lábnál megadhatod kézzel."
        }
    )
}
