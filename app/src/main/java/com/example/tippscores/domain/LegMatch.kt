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

    private fun tokens(s: String): List<String> =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in STOP }

    private fun sameTeam(a: String, b: String): Boolean {
        val ta = tokens(a)
        val tb = tokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return true // nincs mit összevetni: nem tekintjük eltérésnek
        val ja = ta.joinToString("")
        val jb = tb.joinToString("")
        if (ja.contains(jb) || jb.contains(ja)) return true
        return ta.any { x -> tb.any { y -> x == y || (x.length >= 4 && y.length >= 4 && x.take(4) == y.take(4) && (x.startsWith(y) || y.startsWith(x))) } }
    }

    /** Igaz, ha a meccs csapatai legalább az egyik oldalon egyeznek a láb csapataival (felcserélve is). */
    fun compatible(leg: SlipLeg, m: Match): Boolean =
        sameTeam(leg.homeTeam, m.homeTeam) || sameTeam(leg.awayTeam, m.awayTeam) ||
            sameTeam(leg.homeTeam, m.awayTeam) || sameTeam(leg.awayTeam, m.homeTeam)

    /** A lábhoz tartozó meccs: azonosító alapján, de csak ha a csapatnevek is stimmelnek. */
    fun find(leg: SlipLeg, matches: List<Match>): Match? {
        val byId = matches.firstOrNull { it.id == leg.matchId }
        if (byId != null && compatible(leg, byId)) return byId
        // Az azonosító hibás vagy hiányzik: ha van olyan meccs, ahol mindkét csapat egyezik, az az övé
        return matches.firstOrNull { sameTeam(leg.homeTeam, it.homeTeam) && sameTeam(leg.awayTeam, it.awayTeam) }
    }
}
