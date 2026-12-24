package com.example.tippscores.domain

import com.example.tippscores.data.model.Match
import java.util.concurrent.ConcurrentHashMap

/**
 * Ráadás-óra: a StatPal a hosszabbításban (45. és 90. perc után) megáll a „45” / „90” percnél.
 * Ettől kezdve az app maga számol tovább: 90+1, 90+2… amíg le nem fújják (a státusz nem változik).
 * A számolás onnan indul, amikor az app először látja a meccset ezen a percen.
 */
object StoppageClock {

    /** A percek, ahol a ráadás kezdődik (a hosszabbításé is), és meddig számolunk legfeljebb. */
    private val BASES = mapOf(45 to 15, 90 to 20, 105 to 10, 120 to 15)
    private val PLAIN = Regex("^(\\d{1,3})('?)$")

    private class Seen(val base: Int, val since: Long)

    private val seen = ConcurrentHashMap<String, Seen>()

    /** Van-e most ráadásban lévő meccs (ilyenkor érdemes sűrűbben frissíteni a kijelzést). */
    @Volatile
    var active: Boolean = false
        private set

    /** A ráadásperc felirata a meccs státuszában („90” → „90+3”). Ha nincs változás, ugyanazt a listát adja vissza. */
    fun apply(list: List<Match>, now: Long = System.currentTimeMillis()): List<Match> {
        var changed = false
        var any = false
        val ids = HashSet<String>(list.size)
        val out = list.map { m ->
            ids += m.id
            val label = label(m, now)
            if (label != null) any = true
            if (label != null && label != m.status) { changed = true; m.copy(status = label) } else m
        }
        // A már nem látott meccsek emléke törlődik
        seen.keys.retainAll(ids)
        active = any
        return if (changed) out else list
    }

    private fun label(m: Match, now: Long): String? {
        if (!m.isLive) { seen.remove(m.id); return null }
        val raw = m.status.trim()
        val hit = PLAIN.matchEntire(raw)
        val minute = hit?.groupValues?.get(1)?.toIntOrNull()
        val cap = minute?.let { BASES[it] }
        if (hit == null || minute == null || cap == null) {
            // Más perc vagy már „90+2” formátum az API-tól: nincs teendő
            seen.remove(m.id)
            return null
        }
        val s = seen[m.id]?.takeIf { it.base == minute } ?: Seen(minute, now).also { seen[m.id] = it }
        val extra = ((now - s.since) / 60_000L).toInt().coerceAtMost(cap)
        return if (extra >= 1) "$minute+$extra${hit.groupValues[2]}" else raw
    }
}
