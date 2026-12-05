package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.AdvisorSettle
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.LoggedAdvisorPick
import com.example.tippscores.domain.TeamStatPriors
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * A tippajánló naplója: az első látott esélyt megőrzi, és a meccs végén eltárolja, bejött-e.
 * Ebből készül a „saját mérés” (sávonkénti találati arány).
 */
class AdvisorLogStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<LoggedAdvisorPick> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            JsonMemo.get("advisorlog", raw) {
                val type = object : TypeToken<List<LoggedAdvisorPick?>>() {}.type
                val list: List<LoggedAdvisorPick?>? = gson.fromJson(raw, type)
                list.orEmpty().filterNotNull()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(list: List<LoggedAdvisorPick>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    /** Új tippek naplózása (csak a még nem látottak; az első esély marad). */
    fun logNew(picks: List<AdvisorPick>, minProb: Double = 0.55, now: Long = System.currentTimeMillis()) {
        if (picks.isEmpty()) return
        val map = LinkedHashMap<String, LoggedAdvisorPick>()
        all().forEach { map[it.key] = it }
        var changed = false
        for (p in picks) {
            if (p.prob < minProb || map.containsKey(p.fullKey)) continue
            map[p.fullKey] = LoggedAdvisorPick(
                key = p.fullKey,
                matchId = p.matchId,
                league = p.leagueLabel,
                home = p.home,
                away = p.away,
                group = p.group.key,
                label = p.label,
                prob = p.prob,
                quality = p.quality,
                createdAt = now
            )
            changed = true
        }
        if (changed) save(trim(map.values.toList()))
    }

    /** A lejátszott meccsek alapján kiértékeli a nyitott tippeket. @return igaz, ha változott valami */
    fun settle(matches: List<Match>): Boolean {
        val current = all()
        if (current.none { !it.isSettled }) return false
        val finished = matches.filter { ListFilter.isFinished(it) && it.homeScore != null && it.awayScore != null }
            .associateBy { it.id }
        var changed = false
        val updated = current.map { entry ->
            if (entry.isSettled) return@map entry
            val m = finished[entry.matchId] ?: return@map entry
            val rec = TeamStatPriors.recordFor(entry.matchId)
            val result = AdvisorSettle.evaluate(entry.key.substringAfter('|'), m.homeScore!!, m.awayScore!!, rec)
            if (result == null) entry else {
                changed = true
                entry.copy(result = result)
            }
        }
        if (changed) save(updated)
        return changed
    }

    private fun trim(list: List<LoggedAdvisorPick>): List<LoggedAdvisorPick> {
        if (list.size <= MAX_ENTRIES) return list
        // A legrégebbi lezárt tippeket dobjuk el először
        val keepOpen = list.filter { !it.isSettled }
        val settled = list.filter { it.isSettled }.sortedBy { it.createdAt }
        val room = (MAX_ENTRIES - keepOpen.size).coerceAtLeast(0)
        return (settled.takeLast(room) + keepOpen).sortedBy { it.createdAt }
    }

    companion object {
        const val PREFS = "tippscores_advisor"
        private const val KEY = "log"
        private const val MAX_ENTRIES = 3000
    }
}
