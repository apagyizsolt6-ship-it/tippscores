package com.example.tippscores.domain

import com.example.tippscores.data.util.JsonX
import com.google.gson.JsonObject
import java.util.Calendar
import java.util.TimeZone

/** Egy régebbi, lejátszott meccs a bajnokság szezonjából. [at]: a kezdés pillanata, a gólok a rendes játékidő végén értendők. */
data class PastMatch(
    val id: String, val leagueId: String, val homeId: String, val home: String, val awayId: String, val away: String, val at: Long, val homeGoals: Int, val awayGoals: Int,
    val htHome: Int?, val htAway: Int?
)

object PastParser {
    private val DATE = Regex("(\\d{1,2})[.\\-/](\\d{1,2})[.\\-/](\\d{4})")
    private val TIME = Regex("^(\\d{1,2}):(\\d{2})")

    fun parse(root: JsonObject, leagueId: String): List<PastMatch> {
        val out = ArrayList<PastMatch>()
        JsonX.walkObjects(root) { o ->
            val home = JsonX.obj(o.get("home"))
            val away = JsonX.obj(o.get("away"))
            if (home != null && away != null) one(o, home, away, leagueId)?.let { out += it }
        }
        return out.distinctBy { it.id }
    }

    private fun one(o: JsonObject, home: JsonObject, away: JsonObject, leagueId: String): PastMatch? {
        val h = JsonX.text(home, "name") ?: return null
        val a = JsonX.text(away, "name") ?: return null
        val status = JsonX.text(o, "status").orEmpty().trim().uppercase()
        val late = status.startsWith("AET") || status.startsWith("PEN") || status == "AP"
        if (!late && status != "FT" && status != "FINISHED") return null
        val ft = JsonX.obj(o.get("ft"))
        // Hosszabbításos meccsnél csak a külön megadott 90 perces eredmény jó, mert a fogadás arra szól
        fun goals(key: String, side: JsonObject) = JsonX.toInt(JsonX.text(ft, key)) ?: if (late) null else JsonX.toInt(JsonX.text(side, "goals", "score"))
        val hg = goals("home_goals", home) ?: return null
        val ag = goals("away_goals", away) ?: return null
        val d = DATE.find(JsonX.text(o, "date").orEmpty())?.groupValues ?: return null
        val t = TIME.find(JsonX.text(o, "time").orEmpty().trim())?.groupValues
        val at = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(d[3].toInt(), d[2].toInt() - 1, d[1].toInt(), t?.get(1)?.toInt() ?: 12, t?.get(2)?.toInt() ?: 0, 0)
        }.timeInMillis
        val ht = JsonX.obj(o.get("ht"))
        return PastMatch(
            JsonX.text(o, "main_id", "id") ?: "$leagueId-$at-$h", leagueId, JsonX.text(home, "id").orEmpty(), h, JsonX.text(away, "id").orEmpty(), a, at, hg, ag,
            JsonX.toInt(JsonX.text(ht, "home_goals")), JsonX.toInt(JsonX.text(ht, "away_goals"))
        )
    }

    /** Melyik szezonokban lehet a [day] („2026-05-03”) napja; a legvalószínűbb elöl. A „2025/2026” júliustól júliusig tart. */
    fun seasonsFor(names: List<String>, day: String): List<String> {
        val p = day.split("-").mapNotNull { it.toIntOrNull() }
        if (p.size != 3) return emptyList()
        val at = p[0] * 12 + p[1] - 1
        return names.mapNotNull { n ->
            val y = Regex("\\d{4}").findAll(n).map { it.value.toInt() }.toList()
            val (from, to) = when (y.size) {
                1 -> y[0] * 12 to y[0] * 12 + 11
                2 -> y[0] * 12 + 6 to y[1] * 12 + 6
                else -> return@mapNotNull null
            }
            if (at in from..to) n to (to - at) else null
        }.sortedByDescending { it.second }.map { it.first }
    }

    /** Bajnokságok, amelyekben a két csapat játszik: elöl, ahol mindkettő megvan. [teams]: bajnokság → a csapatai. */
    fun leaguesFor(home: String, away: String, teams: Map<String, Collection<String>>): List<String> = teams.mapNotNull { (id, names) ->
        val h = names.maxOfOrNull { SlipReader.likeness(home, it) } ?: 0.0
        val a = names.maxOfOrNull { SlipReader.likeness(away, it) } ?: 0.0
        if (maxOf(h, a) < 0.8) null else id to (if (minOf(h, a) >= 0.7) 10.0 else 0.0) + h + a
    }.sortedByDescending { it.second }.map { it.first }

    /** Igaz, ha van olyan bajnokság, amelyben mindkét csapat szerepel. */
    fun hasBoth(home: String, away: String, teams: Map<String, Collection<String>>): Boolean =
        teams.values.any { n -> n.any { SlipReader.likeness(home, it) >= 0.7 } && n.any { SlipReader.likeness(away, it) >= 0.7 } }
}
