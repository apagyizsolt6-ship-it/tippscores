package com.example.tippscores.domain

import com.example.tippscores.data.local.OddsPoint
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.Match
import java.util.Calendar

/** A szelvény lábainak élő állása egy meccsen, egy színre összevonva. */
enum class LegTone { NONE, GOOD, BAD, MIXED }

/** Egy meccssor saját jelzései: szelvényen van, értékes tipp, kitűzött, és az élő láb-állapotok. */
data class RowMarks(
    val onSlip: Boolean = false,
    val valueTip: Boolean = false,
    val pinned: Boolean = false,
    val legStates: List<LegLive> = emptyList(),
    /** A meccs nyitott szelvény-lábai (a jelvényre koppintva látszanak). */
    val legs: List<SlipLeg> = emptyList(),
    /** A szelvény-lábak zárószorzó-értéke (csak elkezdődött meccsnél): kapott / záró − 1. */
    val clv: Double? = null
) {
    val any: Boolean get() = onSlip || valueTip || pinned || clv != null

    val legTone: LegTone
        get() = when {
            legStates.isEmpty() -> LegTone.NONE
            legStates.all { it == LegLive.WON || it == LegLive.WINNING } -> LegTone.GOOD
            legStates.all { it == LegLive.LOST || it == LegLive.LOSING } -> LegTone.BAD
            else -> LegTone.MIXED
        }
}

object ListMarks {

    /** Meccs-azonosító szerint a jelzések; csak azok a meccsek szerepelnek, amelyeken van valami. */
    fun compute(
        matches: List<Match>,
        openSlips: List<Slip>,
        valueMatchIds: Set<String>,
        pinnedIds: Set<String>,
        /** A szorzótörténet (meccs-azonosító szerint): a CLV-hez. */
        history: Map<String, List<OddsPoint>> = emptyMap(),
        /** Az összes szelvény (a CLV-hez a lezártak is számítanak). */
        allSlips: List<Slip> = openSlips
    ): Map<String, RowMarks> {
        val legsByMatch = openSlips.flatMap { slip -> slip.legs.filter { it.won == null } }.groupBy { it.matchId }
        val allLegsByMatch = allSlips.flatMap { it.legs }.groupBy { it.matchId }
        val out = HashMap<String, RowMarks>()
        matches.forEach { m ->
            val legs = legsByMatch[m.id].orEmpty()
            val h = m.homeScore
            val a = m.awayScore
            val states = if (m.isLive && h != null && a != null) {
                legs.mapNotNull { SlipLive.state(it.market, it.outcome, h, a, false) }
            } else {
                emptyList()
            }
            val started = m.isLive || ListFilter.isFinished(m)
            val clv = if (started) {
                LegClv.average(allLegsByMatch[m.id].orEmpty(), history[m.id].orEmpty())
            } else {
                null
            }
            val marks = RowMarks(
                onSlip = legs.isNotEmpty(),
                valueTip = m.id in valueMatchIds,
                pinned = m.id in pinnedIds,
                legStates = states,
                legs = legs,
                clv = clv
            )
            if (marks.any) out[m.id] = marks
        }
        return out
    }
}

/** A Meccslista állapot-szűrői. */
enum class ListStatus(val label: String) {
    ALL("Mind"),
    LIVE("🔴 Élő"),
    SOON("⏱ Hamarosan"),
    DONE("🏁 Befejezett"),
    MINE("🎟 Nálam")
}

object ListFilter {

    /** Ennyi percen belül kezdődő meccs számít „hamarosan”-nak. */
    const val SOON_MINUTES = 120

    private val FINISHED = setOf(
        "FT", "AET", "PEN", "AP", "FINISHED", "VÉGE", "HOSSZ.", "HOSSZABBÍTÁS", "TIZENEGYESEK", "11-ESEK"
    )
    private val OFF = setOf(
        "POSTP", "POSTP.", "POSTPONED", "CANCELLED", "CANC", "ABD", "ELHALASZTVA", "TÖRÖLVE", "FÉLBESZAKADT"
    )

    /** Lejátszott meccs (a nyers és a magyarra fordított állapot-szöveget is ismeri). */
    fun isFinished(m: Match): Boolean = !m.isLive && m.status.trim().uppercase() in FINISHED

    /** Még nem kezdődött, és nincs elhalasztva vagy törölve. */
    fun isUpcoming(m: Match): Boolean =
        !m.isLive && !isFinished(m) && m.status.trim().uppercase() !in OFF

    private fun finished(m: Match): Boolean = isFinished(m)

    /** Hány perc a kezdésig; csak a mai napon értelmezhető, az élő és lejátszott meccsnél null. */
    fun minutesToStart(m: Match, now: Calendar, isToday: Boolean): Int? =
        if (!isToday || m.isLive || finished(m)) null else KickoffTime.minutesUntil(m.status, now)

    fun matches(
        m: Match,
        status: ListStatus,
        marks: RowMarks?,
        now: Calendar,
        isToday: Boolean
    ): Boolean = when (status) {
        ListStatus.ALL -> true
        ListStatus.LIVE -> m.isLive
        ListStatus.DONE -> finished(m)
        ListStatus.SOON -> minutesToStart(m, now, isToday)?.let { it <= SOON_MINUTES } ?: false
        ListStatus.MINE -> marks != null || m.isFavorite || m.isHomeTeamFollowed || m.isAwayTeamFollowed
    }

    fun apply(
        list: List<Match>,
        status: ListStatus,
        marks: Map<String, RowMarks>,
        now: Calendar,
        isToday: Boolean
    ): List<Match> =
        if (status == ListStatus.ALL) list else list.filter { matches(it, status, marks[it.id], now, isToday) }

    /** Meccsek száma állapotonként (a chipek számlálójához). */
    fun counts(
        list: List<Match>,
        marks: Map<String, RowMarks>,
        now: Calendar,
        isToday: Boolean
    ): Map<ListStatus, Int> =
        ListStatus.values().associateWith { s ->
            if (s == ListStatus.ALL) list.size else list.count { matches(it, s, marks[it.id], now, isToday) }
        }
}

/** Az Élő fül rendezése. */
enum class LiveSort(val label: String) {
    LEAGUE("Liga"),
    MINE("Szelvényem"),
    MINUTE("Perc"),
    GOALS("Gólok")
}

data class LiveSummary(val live: Int, val goals: Int)

object LiveOverview {

    private fun goals(m: Match): Int = (m.homeScore ?: 0) + (m.awayScore ?: 0)

    /** Élő meccsek száma és az összes mai gól (élő és lejátszott meccsekből). */
    fun summary(matches: List<Match>): LiveSummary = LiveSummary(
        live = matches.count { it.isLive },
        goals = matches.filter { it.isLive || ListFilter.isFinished(it) }.sumOf { goals(it) }
    )

    /** Az élő perc; a félidő 45, ismeretlen 0. */
    fun minute(m: Match): Int =
        KickoffTime.liveMinute(m.status) ?: if (m.status.contains("HT", ignoreCase = true) || m.status.contains("Félidő", ignoreCase = true)) 45 else 0

    /** A [LiveSort.LEAGUE] nem rendez át (a lista bajnokságonként marad). */
    fun sort(list: List<Match>, mode: LiveSort, marks: Map<String, RowMarks>): List<Match> = when (mode) {
        LiveSort.LEAGUE -> list
        LiveSort.MINE -> list.sortedWith(
            compareByDescending<Match> { marks[it.id]?.onSlip == true }.thenByDescending { minute(it) }
        )
        LiveSort.MINUTE -> list.sortedByDescending { minute(it) }
        LiveSort.GOALS -> list.sortedWith(compareByDescending<Match> { goals(it) }.thenByDescending { minute(it) })
    }
}

/** Az „Ugrás a következőre” gomb célja. */
object ListJump {

    /** Az első élő meccs; ha nincs, a legközelebb kezdődő (mai napon), különben az első még nem kezdődött meccs. */
    fun target(list: List<Match>, now: Calendar, isToday: Boolean): Match? =
        list.firstOrNull { it.isLive }
            ?: list.filter { ListFilter.isUpcoming(it) }
                .minByOrNull { ListFilter.minutesToStart(it, now, isToday) ?: Int.MAX_VALUE }
}
