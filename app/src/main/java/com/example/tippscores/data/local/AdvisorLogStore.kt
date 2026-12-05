package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.AdvisorSettle
import com.example.tippscores.domain.DailyBoardBuilder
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

    /**
     * A napi ajánlat (Top 3–5) tagjainak megjelölése a naplóban, a kiajánláskori tét, óvatos esély és szorzó mellett.
     * Csak még nem lezárt, még nem megjelölt tippet jelöl; naponta legfeljebb [MAX_BOARD_PER_DAY] jelölés, hogy utólag
     * ne lehessen „válogatni”. A táblát a szűrők nélküli, teljes listából számolja, így mindig ugyanaz az ajánlat.
     */
    fun logBoardFrom(
        picks: List<AdvisorPick>,
        marketOdd: (AdvisorPick) -> Double? = { null },
        now: Long = System.currentTimeMillis()
    ) {
        if (picks.isEmpty()) return
        val board = DailyBoardBuilder.build(picks, emptyMap(), marketOdd)
        if (board.entries.isEmpty()) return
        val map = LinkedHashMap<String, LoggedAdvisorPick>()
        all().forEach { map[it.key] = it }
        var flaggedToday = map.values.count { it.board && sameDay(it.boardAt, now) }
        var changed = false
        for (e in board.entries) {
            if (flaggedToday >= MAX_BOARD_PER_DAY) break
            val p = e.pick
            val existing = map[p.fullKey]
            if (existing != null && (existing.board || existing.isSettled)) continue
            val base = existing ?: LoggedAdvisorPick(
                key = p.fullKey, matchId = p.matchId, league = p.leagueLabel, home = p.home, away = p.away,
                group = p.group.key, label = p.label, prob = p.prob, quality = p.quality, createdAt = now
            )
            map[p.fullKey] = base.copy(
                board = true, units = e.stake.units, low = e.low, odds = e.stake.odds ?: 0.0, boardAt = now
            )
            flaggedToday++
            changed = true
        }
        if (changed) save(trim(map.values.toList()))
    }

    private fun sameDay(a: Long, b: Long): Boolean {
        if (a <= 0L) return false
        val ca = java.util.Calendar.getInstance().apply { timeInMillis = a }
        val cb = java.util.Calendar.getInstance().apply { timeInMillis = b }
        return ca.get(java.util.Calendar.YEAR) == cb.get(java.util.Calendar.YEAR) &&
            ca.get(java.util.Calendar.DAY_OF_YEAR) == cb.get(java.util.Calendar.DAY_OF_YEAR)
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
        private const val MAX_BOARD_PER_DAY = 6
    }
}
