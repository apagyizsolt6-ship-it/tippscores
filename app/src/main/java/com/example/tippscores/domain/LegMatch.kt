package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.Match
import java.text.Normalizer

/**
 * A szelvény-láb és a meccslista összekötése. Az azonosító az elsődleges, de ha a láb csapatnevei és a
 * találat csapatnevei egyáltalán nem hasonlítanak (egyik oldalon sem), akkor az azonosító hibás, és a lábat
 * nem szabad másik meccs állásával értékelni.
 */
object LegMatch {
    private val STOP = setOf("fc", "cf", "ac", "as", "cd", "ud", "sd", "sc", "fk", "sk", "if", "bk", "ca", "cb", "de", "la", "el", "the", "club")

    private val MARKS = Regex("\\p{M}+")
    private val SPLIT = Regex("[^a-z0-9]+")

    /** Egy csapatnév előre kiszámolt tokenjei (a normalizálás drága, ezért gyorsítótárazzuk). */
    private class Tk(val list: List<String>, val joined: String)

    private val tokCache = java.util.concurrent.ConcurrentHashMap<String, Tk>()

    private fun tk(s: String): Tk {
        tokCache[s]?.let { return it }
        val list = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(MARKS, "")
            .split(SPLIT)
            .filter { it.length >= 3 && it !in STOP }
        val r = Tk(list, list.joinToString(""))
        if (tokCache.size > 6000) tokCache.clear()
        tokCache[s] = r
        return r
    }

    private fun sameTeam(a: String, b: String): Boolean {
        val ta = tk(a)
        val tb = tk(b)
        if (ta.list.isEmpty() || tb.list.isEmpty()) return true // nincs mit összevetni: nem tekintjük eltérésnek
        if (ta.joined.contains(tb.joined) || tb.joined.contains(ta.joined)) return true
        return ta.list.any { x -> tb.list.any { y -> x == y || (x.length >= 4 && y.length >= 4 && x.take(4) == y.take(4) && (x.startsWith(y) || y.startsWith(x))) } }
    }

    /** Igaz, ha a meccs csapatai legalább az egyik oldalon egyeznek a láb csapataival (felcserélve is). */
    fun compatible(leg: SlipLeg, m: Match): Boolean =
        sameTeam(leg.homeTeam, m.homeTeam) || sameTeam(leg.awayTeam, m.awayTeam) ||
            sameTeam(leg.homeTeam, m.awayTeam) || sameTeam(leg.awayTeam, m.homeTeam)

    private class FallbackCache(val list: List<Match>) {
        val map = java.util.concurrent.ConcurrentHashMap<String, Any>()
    }

    private val NONE = Any()

    @Volatile
    private var fb: FallbackCache? = null

    /**
     * A lábhoz tartozó meccs: azonosító alapján, de csak ha a csapatnevek is stimmelnek.
     * A csapatnév szerinti keresés eredményét a meccslista adott példányára megjegyezzük,
     * így a (régi, már nem listázott) lábak nem pörgetik végig újra és újra az egész listát.
     */
    fun find(leg: SlipLeg, matches: List<Match>): Match? {
        val byId = matches.firstOrNull { it.id == leg.matchId }
        if (byId != null && compatible(leg, byId)) return byId
        // Az azonosító hibás vagy hiányzik: ha van olyan meccs, ahol mindkét csapat egyezik, az az övé
        var c = fb
        if (c == null || c.list !== matches) {
            c = FallbackCache(matches)
            fb = c
        }
        val key = leg.homeTeam + "|" + leg.awayTeam
        val v = c.map.getOrPut(key) {
            matches.firstOrNull { sameTeam(leg.homeTeam, it.homeTeam) && sameTeam(leg.awayTeam, it.awayTeam) } ?: NONE
        }
        return v as? Match
    }
}
