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
            // név nélküli (régi) bejegyzés nem elég: az azonosítót a StatPal más meccsnek is kiadhatja
            idHit && e.home.isNotBlank() && sameTeams(e.home, e.away, home, away)
        }
    }

    /** Igaz, ha a szövegben (pl. egy szerver-értesítés címe és szövege) egy figyelt meccs mindkét csapata szerepel. */
    fun mentions(text: String): Boolean {
        val t = squash(text)
        fun has(name: String): Boolean = squash(name) in t ||
            squash(com.example.tippscores.data.localization.TeamNames.display(name)) in t
        return entries.any { e -> e.home.isNotBlank() && e.away.isNotBlank() && has(e.home) && has(e.away) }
    }

    private fun squash(s: String): String =
        Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]"), "")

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
            val fromDb: Map<String, String> = if (!favorites) emptyMap() else try {
                val prefs = ApiPreferences(app)
                val missing = prefs.favoriteMatchIds.filter { it !in prefs.favoriteMatchPairs }
                if (missing.isEmpty()) emptyMap() else AppDatabase.getDatabase(app).matchDao().getAllMatchesSnapshot()
                    .filter { it.id in missing }.associate { it.id to (it.homeTeam + "|" + it.awayTeam) }
            } catch (_: Exception) { emptyMap() }
            return build(app, favorites, pinned, slips, fromDb)
        }

        /**
         * Ugyanaz, mint [load], adatbázis nélkül (azonnal, a fő szálon is hívható). A névvel még nem mentett régi
         * kedvenceket a [known] térkép (azonosító → „hazai|vendég”) pótolhatja; ami így sem ismert, kimarad.
         */
        fun build(context: Context, favorites: Boolean = true, pinned: Boolean = true, slips: Boolean = true, known: Map<String, String> = emptyMap()): NotifyScope {
            val app = context.applicationContext
            val out = ArrayList<Entry>()
            if (favorites) {
                try {
                    val prefs = ApiPreferences(app)
                    val pairs = prefs.favoriteMatchPairs
                    prefs.favoriteMatchIds.forEach { id ->
                        val p = pairs[id] ?: known[id] ?: "|"
                        out += Entry(id, p.substringBefore("|"), p.substringAfter("|"))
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

        /**
         * Ugyanaz a párosítás: MINDKÉT csapatnév egyezik (kis írásmódbeli eltérés megengedett, pl. „Man Utd” /
         * „Manchester Utd”). Csak az egyik csapat egyezése kevés: „Ghaz Al Shamal” ≠ „Al Shamal – …”.
         */
        fun sameTeams(h1: String, a1: String, h2: String, a2: String): Boolean =
            (near(h1, h2) && loose(a1, a2)) || (loose(h1, h2) && near(a1, a2))

        private val GENERIC = setOf(
            "fc", "cf", "sc", "ac", "afc", "club", "city", "united", "utd", "town", "real", "sporting", "athletic",
            "atletico", "deportivo", "al", "el", "de", "la", "the", "fk", "sk", "nk", "bk", "if", "cd", "ud", "sd",
            "women", "ladies", "reserves", "u19", "u20", "u21", "u23", "ii", "b"
        )

        private fun tokens(s: String): Set<String> =
            Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 4 && it !in GENERIC }
                .toSet()

        /** Lazább egyezés a másik csapatra: hasonló név, vagy közös jellegzetes szó (pl. „Man Utd” / „Manchester United”: nem; „Bayern München” / „Bayern”: igen). */
        private fun loose(a: String, b: String): Boolean = near(a, b) || tokens(a).intersect(tokens(b)).isNotEmpty()
    }
}
