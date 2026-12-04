package com.example.tippscores.domain

import com.google.gson.JsonElement
import com.google.gson.JsonObject

/** A StatPal „Get Matches By League / Season” válaszából kiolvasott szezon. */
data class ParsedSeason(
    val leagueName: String?,
    val seasonName: String?,
    /** A válasz szerint az aktuális (még tartó) szezon-e; null, ha nem derül ki. */
    val isCurrent: Boolean?,
    val matches: List<HistMatch>
)

/**
 * Elnéző feldolgozó: a StatPal a szerkezetet többféleképp adhatja (egy- vagy többszakaszos bajnokság,
 * egyetlen elem objektumként tömb helyett), ezért a fát bejárva minden „home + away” meccs-objektumot kigyűjt.
 */
object SeasonParser {

    private val FINISHED = setOf("FT", "AET", "PEN", "AP", "FINISHED")

    private fun str(o: JsonObject, key: String): String? {
        val e = o.get(key) ?: return null
        return if (e.isJsonPrimitive) e.asString else null
    }

    private fun intOf(e: JsonElement?): Int? {
        if (e == null || !e.isJsonPrimitive) return null
        return e.asString.trim().toIntOrNull()
    }

    private fun objOf(o: JsonObject, key: String): JsonObject? =
        o.get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun toMatch(o: JsonObject): HistMatch? {
        val home = objOf(o, "home") ?: return null
        val away = objOf(o, "away") ?: return null

        val status = str(o, "status")?.trim()?.uppercase().orEmpty()
        if (status.isNotEmpty() && status !in FINISHED) return null

        val ft = objOf(o, "ft")
        val hg = intOf(ft?.get("home_goals")) ?: intOf(home.get("score")) ?: return null
        val ag = intOf(ft?.get("away_goals")) ?: intOf(away.get("score")) ?: return null
        if (hg < 0 || ag < 0) return null

        val homeName = str(home, "name").orEmpty()
        val awayName = str(away, "name").orEmpty()
        if (homeName.isBlank() || awayName.isBlank()) return null

        return HistMatch(
            homeId = str(home, "id").orEmpty(),
            homeName = homeName,
            awayId = str(away, "id").orEmpty(),
            awayName = awayName,
            homeGoals = hg,
            awayGoals = ag
        )
    }

    fun parse(root: JsonObject): ParsedSeason {
        val out = ArrayList<HistMatch>()
        var current: Boolean? = null
        var league: String? = null
        var season: String? = null

        fun walk(e: JsonElement?) {
            if (e == null) return
            when {
                e.isJsonArray -> e.asJsonArray.forEach { walk(it) }
                e.isJsonObject -> {
                    val o = e.asJsonObject
                    if (objOf(o, "home") != null && objOf(o, "away") != null) {
                        toMatch(o)?.let { out.add(it) }
                        return
                    }
                    if (current == null) {
                        str(o, "is_current")?.let { current = it.equals("true", ignoreCase = true) }
                    }
                    if (league == null) league = str(o, "league")
                    if (season == null) season = str(o, "season")
                    o.entrySet().forEach { walk(it.value) }
                }
            }
        }

        walk(root)
        return ParsedSeason(leagueName = league, seasonName = season, isCurrent = current, matches = out)
    }

    /** A „Get Seasons” válaszából: bajnokság-azonosító -> a meccs-szezonok nevei. */
    fun parseSeasons(root: JsonObject): Map<String, List<String>> {
        val result = HashMap<String, List<String>>()
        val leagues = root.get("seasons")?.takeIf { it.isJsonObject }?.asJsonObject?.get("league") ?: return result

        val list: List<JsonElement> = when {
            leagues.isJsonArray -> leagues.asJsonArray.toList()
            leagues.isJsonObject -> listOf(leagues)
            else -> emptyList()
        }
        for (item in list) {
            if (!item.isJsonObject) continue
            val o = item.asJsonObject
            val id = str(o, "id")?.takeIf { it.isNotBlank() } ?: continue
            val seasonNode = objOf(o, "matches")?.get("season") ?: continue
            val names = ArrayList<String>()
            fun add(el: JsonElement) {
                if (el.isJsonObject) str(el.asJsonObject, "name")?.let { names.add(it) }
                else if (el.isJsonPrimitive) names.add(el.asString)
            }
            if (seasonNode.isJsonArray) seasonNode.asJsonArray.forEach { add(it) } else add(seasonNode)
            if (names.isNotEmpty()) result[id] = names.distinct().sortedDescending()
        }
        return result
    }

    /** A szezon-név a lekérdezés formátumára: „2024/2025” -> „2024-2025”. */
    fun queryName(name: String): String = name.trim().replace('/', '-')
}
