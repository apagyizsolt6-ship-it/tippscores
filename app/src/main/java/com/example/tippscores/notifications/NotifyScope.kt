package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppDatabase
import com.example.tippscores.data.local.PinnedMatchStore
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.MatchIds
import java.text.Normalizer
import java.util.Locale

/**
 * Melyik élő meccsről szólhat értesítés: kedvenc, kitűzött, vagy nyitott / készülő szelvényen lévő.
 *
 * A StatPal ugyanazt az azonosítót néha több különböző meccsnek is kiadja (pl. „Aston Villa – Leeds” és
 * „Kettering – Banbury”). Ezért nem elég az azonosító: a csapatneveknek is stimmelniük kell, különben
 * egy idegen meccsről is jönne értesítés.
 */
class NotifyScope private constructor(private val entries: List<Entry>) {

    private class Entry(val id: String, val home: String, val away: String)

    /** Igaz, ha a hírfolyam meccse ([feedId], csapatok) a figyelt meccsek egyike. */
    fun watches(feedId: String?, localId: String?, home: String, away: String): Boolean {
        val raw = feedId?.takeIf { it.isNotBlank() }
        return entries.any { e ->
            val idHit = (raw != null && MatchIds.feedId(e.id) == raw) || (localId != null && e.id == localId)
            idHit && (if (e.home.isBlank() && e.away.isBlank()) localId != null && e.id == localId && raw != null && !MatchIds.isShared(raw) else sameTeams(e.home, e.away, home, away))
        }
    }

    /** A figyelt meccsek azonosítói (csak ott használd, ahol utána a csapatnevet is ellenőrzöd). */
    val ids: Set<String> get() = entries.map { it.id }.toHashSet()

    val isEmpty: Boolean get() = entries.isEmpty()

    companion object {

        /**
         * Összegyűjti a figyelt meccseket. [favorites]: kedvencek is, [pinned]: kitűzöttek is,
         * [slips]: nyitott szelvények még nyitott lábai (és a készülő szelvény) is.
         */
        suspend fun load(context: Context, favorites: Boolean = true, pinned: Boolean = true, slips: Boolean = true): NotifyScope {
            val app = context.applicationContext
            val out = ArrayList<Entry>()
            if (favorites) {
                try {
                    val prefs = ApiPreferences(app)
                    val ids = prefs.favoriteMatchIds
                    if (ids.isNotEmpty()) {
                        val pairs = prefs.favoriteMatchPairs
                        val missing = ids.filter { it !in pairs }
                        val fromDb = if (missing.isEmpty()) emptyMap() else try {
                            AppDatabase.getDatabase(app).matchDao().getAllMatchesSnapshot()
                                .filter { it.id in missing }.associate { it.id to (it.homeTeam + "|" + it.awayTeam) }
                        } catch (_: Exception) { emptyMap() }
                        ids.forEach { id ->
                            val p = pairs[id] ?: fromDb[id] ?: "|"
                            out += Entry(id, p.substringBefore("|"), p.substringAfter("|"))
                        }
                    }
                } catch (_: Exception) { }
            }
            if (pinned) {
                try { PinnedMatchStore(app).all().forEach { out += Entry(it.id, it.homeTeam, it.awayTeam) } } catch (_: Exception) { }
            }
            if (slips) {
                try {
                    val store = SlipStore(app)
                    store.slips().filter { it.status == SlipStatus.OPEN }.forEach { s ->
                        s.legs.filter { it.won == null && it.matchId.isNotBlank() }.forEach { out += Entry(it.matchId, it.homeTeam, it.awayTeam) }
                    }
                    store.draft().filter { it.matchId.isNotBlank() }.forEach { out += Entry(it.matchId, it.homeTeam, it.awayTeam) }
                } catch (_: Exception) { }
            }
            return NotifyScope(out)
        }

        private fun norm(s: String): String =
            Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
                .replace(Regex("[^a-z0-9]"), "")

        private fun near(a: String, b: String): Boolean {
            val x = norm(a)
            val y = norm(b)
            if (x.isEmpty() || y.isEmpty()) return false
            if (x == y) return true
            val short = if (x.length <= y.length) x else y
            val long = if (x.length <= y.length) y else x
            return short.length >= 4 && long.contains(short)
        }

        /** Ugyanaz a párosítás: legalább az egyik csapat egyezik (a nevek írásmódja kicsit eltérhet). */
        fun sameTeams(h1: String, a1: String, h2: String, a2: String): Boolean = near(h1, h2) || near(a1, a2)
    }
}
