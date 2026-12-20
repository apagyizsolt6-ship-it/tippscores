package com.example.tippscores.domain

import com.google.gson.JsonElement
import com.google.gson.JsonObject

/** Egy meccs góljai, lapjai és csapatszámai a StatPal bajnoki statisztikájából (event_summary és team_stats). */
object FactsParser {
    fun parse(o: JsonObject): MatchFacts? {
        val goals = events(o, "goals")
        val real = goals?.filter { !flag(it.second, "penalty_missed") && !flag(it.second, "var_cancelled") }
        val facts = MatchFacts(
            goals = real?.map { (home, e) ->
                GoalFact(home, minute(e) ?: return@map null, extra(e), text(e, "player_name"), text(e, "assist_player_name"), flag(e, "own_goal"), flag(e, "penalty"))
            }?.let { l -> if (l.any { it == null }) null else l.filterNotNull() },
            cards = cards(o),
            counts = counts(o).takeIf { it.isNotEmpty() },
            missedPenalties = goals?.count { flag(it.second, "penalty_missed") }
        )
        return facts.takeIf { it.goals != null || it.cards != null || it.counts != null }
    }

    private fun cards(o: JsonObject): List<CardFact>? {
        val yellow = events(o, "yellowcards") ?: return null
        val red = events(o, "redcards") ?: return null
        val all = yellow.map { it to false } + red.map { it to true }
        val list = all.map { (e, isRed) -> CardFact(e.first, minute(e.second) ?: return null, isRed, text(e.second, "player_name")) }
        return list.sortedBy { it.minute }
    }

    private fun counts(o: JsonObject): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        fun put(key: String, field: String, vararg names: String) {
            val v = listOf("home", "away").map { side ->
                val s = child(child(o, "team_stats"), side) ?: return
                // A StatPal hol aláhúzással, hol anélkül írja a mezőket
                val e = s.entrySet().firstOrNull { plain(it.key) in names }?.value ?: return
                if (e.isJsonObject) number(e.asJsonObject, field) ?: return else if (field == "total" && e.isJsonPrimitive) e.asString.trim().toDoubleOrNull()?.toInt() ?: return else return
            }
            out[key] = v.joinToString("-")
        }
        fun both(kind: MoreMarkets.Kind, vararg names: String) {
            put(kind.total, "total", *names)
            put(kind.total + "1", "total_h1", *names)
        }
        both(MoreMarkets.Kind.CORNER, "corners", "cornerkicks")
        both(MoreMarkets.Kind.FOUL, "fouls", "foulscommitted")
        both(MoreMarkets.Kind.OFFSIDE, "offsides", "offside")
        both(MoreMarkets.Kind.ON_TARGET, "shotsontarget", "shotsongoal", "shotson", "ontarget")
        both(MoreMarkets.Kind.THROW, "throwins")
        both(MoreMarkets.Kind.GOAL_KICK, "goalkicks")
        return out
    }

    private fun plain(key: String) = key.lowercase().filter { it.isLetterOrDigit() }

    /** Az események oldalukkal (igaz: hazai); null, ha az eseménynapló hiányzik. A StatPal egyetlen eseménynél tömb helyett objektumot ad. */
    private fun events(o: JsonObject, kind: String): List<Pair<Boolean, JsonObject>>? {
        val sum = child(o, "event_summary") ?: return null
        return listOf("home", "away").flatMap { side ->
            val s = child(sum, side) ?: return null
            list(s.get(kind)?.let { if (it.isJsonObject) it.asJsonObject.get("event") else it }).map { (side == "home") to it }
        }
    }

    private fun list(e: JsonElement?): List<JsonObject> = when {
        e == null || e.isJsonNull -> emptyList()
        e.isJsonArray -> e.asJsonArray.mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
        e.isJsonObject -> listOf(e.asJsonObject)
        else -> emptyList()
    }

    private fun child(o: JsonObject?, key: String): JsonObject? = o?.get(key)?.let { if (it.isJsonObject) it.asJsonObject else null }
    private fun text(o: JsonObject, key: String): String? = o.get(key)?.let { if (it.isJsonPrimitive) it.asString.trim().takeIf { s -> s.isNotEmpty() } else null }
    private fun flag(o: JsonObject, key: String): Boolean = text(o, key).equals("true", true)
    private fun number(o: JsonObject, key: String): Int? = text(o, key)?.toDoubleOrNull()?.toInt()

    private val MINUTE = Regex("^(\\d{1,3})(?:\\s*\\+\\s*(\\d{1,2}))?")
    private fun minute(o: JsonObject): Int? = text(o, "minute")?.let { MINUTE.find(it) }?.groupValues?.get(1)?.toIntOrNull()
    private fun extra(o: JsonObject): Int = text(o, "extra_min")?.toIntOrNull() ?: text(o, "minute")?.let { MINUTE.find(it) }?.groupValues?.get(2)?.toIntOrNull() ?: 0
}
