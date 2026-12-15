package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.AdvisorPick
import com.example.tippscores.domain.AdvisorSettle
import com.example.tippscores.domain.DtLevel
import com.example.tippscores.domain.DtLogged
import com.example.tippscores.domain.DtTip
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.TeamStatPriors
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Calendar

/**
 * A „Napi tippek” naplója: minden megjelent tipp az első látott esélyével és szorzójával, szintenként külön.
 * Ebből készül a szintek mért találati aránya és hozama, valamint az „új” jelzés és a stabil lista
 * (a ma már megjelent tippek kulcsai).
 */
class DailyTipLogStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<DtLogged> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            JsonMemo.get("dailytiplog", raw) {
                val type = object : TypeToken<List<DtLogged?>>() {}.type
                val list: List<DtLogged?>? = gson.fromJson(raw, type)
                list.orEmpty().filterNotNull()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(list: List<DtLogged>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    private fun logKey(level: DtLevel, tip: DtTip): String = level.name + "|" + tip.key

    /** A mai napon, ezen a szinten már megjelent tippek kulcsai (a motor ezekre enyhébb határt használ). */
    fun keptToday(level: DtLevel, now: Long = System.currentTimeMillis()): Set<String> =
        all().filter { it.level == level.name && sameDay(it.createdAt, now) }
            .map { it.key.substringAfter('|') }
            .toSet()

    /** A mai napon a szinten az első naplózás ideje; 0, ha még nincs. Ennél később jött tipp „új”. */
    fun firstToday(level: DtLevel, now: Long = System.currentTimeMillis()): Long =
        all().filter { it.level == level.name && sameDay(it.createdAt, now) }
            .minOfOrNull { it.createdAt } ?: 0L

    /**
     * Az új tippek naplózása (csak a még nem látottak; az első esély és szorzó marad).
     * @return a most először naplózott tippek
     */
    fun logShown(
        level: DtLevel,
        tips: List<DtTip>,
        now: Long = System.currentTimeMillis(),
        oddKeyOf: (AdvisorPick) -> String? = { null }
    ): List<DtTip> {
        if (tips.isEmpty()) return emptyList()
        val map = LinkedHashMap<String, DtLogged>()
        all().forEach { map[it.key] = it }
        val added = ArrayList<DtTip>()
        for (t in tips) {
            val k = logKey(level, t)
            if (map.containsKey(k)) continue
            val p = t.pick
            map[k] = DtLogged(
                key = k, level = level.name, matchId = p.matchId, league = p.leagueLabel,
                home = p.home, away = p.away, group = p.group.key, label = p.label,
                prob = p.prob, quality = p.quality, odd = t.odd ?: 0.0, valued = t.valued, createdAt = now,
                oddKey = if (t.odd != null) oddKeyOf(p) else null
            )
            added += t
        }
        if (added.isNotEmpty()) save(trim(map.values.toList()))
        return added
    }

    /** A lejátszott meccsek alapján kiértékeli a nyitott tippeket. @return igaz, ha változott valami */
    fun settle(matches: List<Match>): Boolean = settleNew(matches).isNotEmpty()

    /** Mint a [settle], de visszaadja a most lezárt tippeket (az eredmény-értesítéshez). */
    fun settleNew(matches: List<Match>): List<DtLogged> {
        val current = all()
        if (current.none { !it.isSettled }) return emptyList()
        val finished = matches.filter { ListFilter.isFinished(it) && it.homeScore != null && it.awayScore != null }
            .associateBy { it.id }
        if (finished.isEmpty()) return emptyList()
        val newly = ArrayList<DtLogged>()
        val updated = current.map { e ->
            if (e.isSettled) return@map e
            val m = finished[e.matchId] ?: return@map e
            // A naplókulcs: szint|meccsazonosító|tippkulcs
            val pickKey = e.key.split('|', limit = 3).getOrNull(2) ?: return@map e
            val rec = TeamStatPriors.recordFor(e.matchId)
            val result = AdvisorSettle.evaluate(pickKey, m.homeScore!!, m.awayScore!!, rec)
            if (result == null) e else {
                val done = e.copy(result = result)
                newly += done
                done
            }
        }
        if (newly.isNotEmpty()) save(updated)
        return newly
    }

    /**
     * A még el nem kezdődött meccsek nyitott, szorzós tippjeinek zárószorzó-követése: a legutóbbi mért szorzót
     * eltárolja. A kezdés után már nem módosul, így a „záró” a kezdéshez legközelebbi mérés.
     * @return igaz, ha változott valami
     */
    fun updateClosing(
        upcomingIds: Set<String>,
        latest: (matchId: String, oddKey: String) -> Double?,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        val current = all()
        var changed = false
        val updated = current.map { e ->
            val k = e.oddKey
            if (e.isSettled || k == null || e.odd <= 1.0 || e.matchId !in upcomingIds) return@map e
            val l = latest(e.matchId, k)
            if (l == null || l <= 1.0 || l == e.closeOdd) return@map e
            changed = true
            e.copy(closeOdd = l, closeAt = now)
        }
        if (changed) save(updated)
        return changed
    }

    /** A szint lezárt és nyitott tippjei az utolsó [days] napból. */
    fun recent(level: DtLevel, days: Int = 30, now: Long = System.currentTimeMillis()): List<DtLogged> {
        val from = now - days * 24L * 60 * 60 * 1000
        return all().filter { it.level == level.name && it.createdAt >= from }
    }

    private fun trim(list: List<DtLogged>): List<DtLogged> {
        if (list.size <= MAX_ENTRIES) return list
        val keepOpen = list.filter { !it.isSettled }
        val settled = list.filter { it.isSettled }.sortedBy { it.createdAt }
        val room = (MAX_ENTRIES - keepOpen.size).coerceAtLeast(0)
        return (settled.takeLast(room) + keepOpen).sortedBy { it.createdAt }
    }

    private fun sameDay(a: Long, b: Long): Boolean {
        if (a <= 0L) return false
        val ca = Calendar.getInstance().apply { timeInMillis = a }
        val cb = Calendar.getInstance().apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
            ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }

    companion object {
        const val PREFS = "tippscores_dailytips"
        private const val KEY = "log"
        private const val MAX_ENTRIES = 2500
    }
}
