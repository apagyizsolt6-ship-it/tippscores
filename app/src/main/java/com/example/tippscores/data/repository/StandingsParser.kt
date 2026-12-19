package com.example.tippscores.data.repository

import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.util.JsonX
import com.google.gson.JsonElement
import com.google.gson.JsonObject

/**
 * A StatPal tabellaválaszának olvasása. Egy bajnokság alatt több tabella is jöhet (pl. a spanyol Tercera RFEF 18 csoportja):
 * ezeket külön tartjuk. A csoport jele lehet a sorokat összefogó lista, a sor saját mezője, vagy az, hogy a helyezés újra 1-ről indul.
 */
object StandingsParser {

    private class Raw(val row: StandingRow, val holder: Any, val own: String?, val above: List<String>)
    private class Table(val rows: MutableList<StandingRow>, val own: String?, val above: List<String>)

    private val GROUP = Regex("""(?:^|[^\p{L}])(?:group|grupo|gruppe|girone|groupe|csoport)\s*[-:]?\s*(\d{1,2}|[a-z])(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
    private val GROUP_HU = Regex("""(\d{1,2}|(?<![\p{L}\d])[a-z])\.?\s*csoport""", RegexOption.IGNORE_CASE)

    /** „Tercera RFEF - Group 1” vagy „… - 1 csoport” → „1. csoport”; más névnél null. */
    fun groupLabel(text: String?): String? {
        val id = text?.let { (GROUP_HU.find(it) ?: GROUP.find(it))?.groupValues?.get(1) } ?: return null
        return if (id[0].isDigit()) "${id.toInt()}. csoport" else "${id.uppercase()} csoport"
    }

    fun parse(root: JsonObject): List<StandingRow> {
        val raws = ArrayList<Raw>()
        walk(root, root, emptyList(), raws)
        val found = tables(raws)
        // Ugyanazok a csapatok még egyszer (pl. hazai tabella, másik szakasz): az első marad
        val seen = HashSet<String>()
        val kept = found.filter { t -> seen.addAll(t.rows.map { keyOf(it) }) }
        if (kept.size <= 1) return kept.flatMap { ordered(it.rows) }
        val names = labels(kept)
        return kept.flatMapIndexed { i, t -> ordered(t.rows).map { it.copy(group = names[i]) } }
    }

    private fun keyOf(r: StandingRow) = r.teamId?.takeIf { it.isNotBlank() } ?: r.team

    private fun walk(e: JsonElement?, holder: Any, above: List<String>, out: MutableList<Raw>) {
        if (e == null || e.isJsonNull) return
        if (e.isJsonArray) {
            val list = Any()
            e.asJsonArray.forEach { walk(it, list, above, out) }
        } else if (e.isJsonObject) {
            val o = e.asJsonObject
            val row = rowOf(o)
            if (row != null) out += Raw(row, holder, JsonX.text(o, "group", "group_name", "group_id"), above)
            // Legközelebbi név elöl
            val name = if (row == null) listOf(JsonX.text(o, "group", "group_name"), JsonX.text(o, "name"), JsonX.text(o, "stage_name", "round", "stage")) else emptyList()
            val next = name.filterNotNull() + above
            val self = Any()
            o.entrySet().forEach { walk(it.value, self, next, out) }
        }
    }

    private fun tables(raws: List<Raw>): List<Table> {
        // Ha minden sor külön „listában” van, az nem csoportosítás
        val single = raws.groupBy { it.holder }.let { g -> g.size > 1 && g.values.all { it.size == 1 } }
        val lists = LinkedHashMap<Pair<Any?, String?>, MutableList<Raw>>()
        raws.forEach { lists.getOrPut((if (single) null else it.holder) to it.own) { ArrayList() } += it }
        return lists.values.flatMap { list ->
            val parts = ArrayList<Table>()
            val restarts = list.first().row.position == 1
            var last = 0
            list.forEach { r ->
                if (parts.isEmpty() || (restarts && r.row.position == 1 && last > 1)) parts += Table(ArrayList(), r.own, r.above)
                last = r.row.position
                parts.last().rows += r.row
            }
            parts.onEach { t ->
                val u = t.rows.distinctBy { keyOf(it) }
                t.rows.clear()
                t.rows += u
            }
        }
    }

    /** A sor „group” mezőjében csak a jel áll: „3” vagy „B”. */
    private fun bare(own: String?): String? = own?.trim()?.takeIf { it.length <= 2 && it.all(Char::isLetterOrDigit) }?.let { groupLabel("$it csoport") }

    private fun labels(tables: List<Table>): List<String> {
        val named = tables.map { t -> groupLabel(t.own) ?: bare(t.own) ?: t.above.firstNotNullOfOrNull { groupLabel(it) } }
        if (named.none { it == null } && named.distinct().size == named.size) return named.map { it!! }
        // Más nevű tabellák, pl. „Eastern Conference”
        for (level in 0 until (tables.minOfOrNull { it.above.size } ?: 0)) {
            val n = tables.map { it.above[level] }
            if (n.distinct().size == n.size) return n
        }
        return tables.indices.map { "${it + 1}. csoport" }
    }

    private fun ordered(rows: List<StandingRow>): List<StandingRow> =
        if (rows.isNotEmpty() && rows.all { it.position > 0 }) rows.sortedBy { it.position }
        else rows.sortedWith(compareByDescending<StandingRow> { it.points }.thenByDescending { it.goalDifference }.thenByDescending { it.goalsFor })
            .mapIndexed { index, row -> row.copy(position = index + 1) }

    private fun rowOf(o: JsonObject): StandingRow? {
        val points = JsonX.toInt(JsonX.deepText(o, 1, "points", "pts")) ?: return null
        val teamObject = JsonX.obj(o.get("team"))
        val name = JsonX.text(o, "team_name", "club", "team")
            ?: JsonX.text(teamObject, "name", "team_name")
            ?: JsonX.text(o, "name")
            ?: return null

        fun number(vararg keys: String): Int = JsonX.toInt(JsonX.deepText(o, 2, *keys)) ?: 0

        return StandingRow(
            position = JsonX.toInt(JsonX.deepText(o, 1, "position", "pos", "rank", "place")) ?: 0,
            team = name,
            teamId = JsonX.text(o, "team_id") ?: JsonX.text(teamObject, "id"),
            played = number("played", "games_played", "gp", "overall_gp", "mp", "matches"),
            won = number("won", "wins", "win", "w", "overall_w"),
            drawn = number("draw", "draws", "drawn", "d", "overall_d"),
            lost = number("lost", "losses", "loss", "l", "overall_l"),
            goalsFor = number("goals_for", "gf", "scored", "goals_scored", "overall_gs", "gs"),
            goalsAgainst = number("goals_allowed", "goals_against", "ga", "conceded", "goals_conceded", "overall_ga"),
            points = points,
            form = JsonX.text(o, "recent_form", "form"),
            description = JsonX.text(JsonX.obj(o.get("description")), "value")
        )
    }
}
