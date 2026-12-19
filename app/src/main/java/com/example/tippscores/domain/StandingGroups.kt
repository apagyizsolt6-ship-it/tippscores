package com.example.tippscores.domain

import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.repository.StandingsParser

/** Több csoportos bajnokság tabellájának szétválasztása. Egycsoportosnál a nevek listája üres. */
object StandingGroups {
    fun names(rows: List<StandingRow>?): List<String> = rows.orEmpty().mapNotNull { it.group }.distinct()

    fun only(rows: List<StandingRow>, group: String?): List<StandingRow> = if (group == null) rows else rows.filter { it.group == group }

    /** A bajnokság nevében jelölt csoport („Tercera RFEF - 1 csoport”), ha van ilyen tabella. */
    fun ofLeague(rows: List<StandingRow>?, leagueName: String): String? = StandingsParser.groupLabel(leagueName)?.takeIf { it in names(rows) }

    /** Egy csapat csoportja: azonosító, aztán a bajnokság neve, végül a csapat neve alapján. */
    fun ofTeam(rows: List<StandingRow>?, leagueName: String, team: String, id: String?): String? {
        if (names(rows).isEmpty()) return null
        if (!id.isNullOrBlank()) rows.orEmpty().firstOrNull { it.teamId == id }?.let { return it.group }
        return ofLeague(rows, leagueName) ?: MatchPreviewText.findRow(rows, team, id)?.group
    }

    /** A meccs közös tabellája; ha a két csapat más csoportban játszik, üres, mert a helyezésük nem összevethető. */
    fun shared(rows: List<StandingRow>?, leagueName: String, home: String, homeId: String?, away: String, awayId: String?): List<StandingRow>? {
        if (rows == null || names(rows).isEmpty()) return rows
        val h = ofTeam(rows, leagueName, home, homeId)
        val a = ofTeam(rows, leagueName, away, awayId)
        return if (h != null && a != null && h != a) emptyList() else (h ?: a)?.let { only(rows, it) } ?: emptyList()
    }

    /** A bajnokság neve a csoport nélkül. */
    fun baseName(leagueName: String): String =
        if (StandingsParser.groupLabel(leagueName) == null) leagueName
        else leagueName.replace(TAIL, "").trim().ifEmpty { leagueName }

    /** A modellnek: a közös csoport sorai, különböző csoportnál az összes. */
    fun forModel(rows: List<StandingRow>, leagueName: String, home: String, homeId: String?, away: String, awayId: String?): List<StandingRow> =
        shared(rows, leagueName, home, homeId, away, awayId).orEmpty().ifEmpty { rows }

    private val TAIL = Regex("""[\s,:–—-]+(?:(?:\d{1,2}|[a-z])\.?\s*csoport|(?:group|grupo|gruppe|girone|groupe|csoport)\s*[-:]?\s*(?:\d{1,2}|[a-z]))\s*$""", RegexOption.IGNORE_CASE)
}
