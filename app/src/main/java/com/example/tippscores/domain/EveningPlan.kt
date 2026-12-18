package com.example.tippscores.domain

import com.example.tippscores.data.model.Match

/** Az Esti műsor: a mai meccsek idősávon, a kijelöltekből összeálló est, az ütközések és az automatikus ajánlat. */
object EveningPlan {
    /** Egy meccs hossza percben, szünettel és ráadással. */
    const val LENGTH = 115

    /** [start] a mai nap éjfélétől számolt perc; hajnali (tegnap kezdődött) élő meccsnél negatív is lehet. */
    class Slot(val match: Match, val start: Int, val weight: Int) {
        val end get() = start + LENGTH
        val live get() = match.isLive
    }

    private val TIME = Regex("^(\\d{1,2}):(\\d{2})$")

    /** A még hátralévő és az élő meccsek. [now]: a mostani perc éjféltől, [slipIds]: a nyitott szelvények meccsei. */
    fun slots(matches: List<Match>, now: Int, slipIds: Set<String>): List<Slot> = matches.distinctBy { it.id }.mapNotNull { m ->
        val start = when {
            m.isLive -> now - elapsed(m.status)
            !ListFilter.isUpcoming(m) -> null
            else -> TIME.matchEntire(m.status.trim())?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
                // Ami már rég elkezdődött volna, arról nincs adat
                ?.takeIf { it < 24 * 60 && it > now - 60 }
        } ?: return@mapNotNull null
        Slot(m, start, weight(m, slipIds))
    }.sortedWith(compareBy({ it.start }, { -it.weight }, { it.match.homeTeam }))

    /** Mióta megy: a második félidőnél a szünettel együtt. */
    fun elapsed(status: String): Int {
        val minute = KickoffTime.liveMinute(status)
        return when {
            minute == null -> if (status.contains("szünet", true) || status.trim().equals("HT", true)) 52 else 60
            minute <= 45 -> minute
            else -> minute + 17
        }
    }

    fun weight(m: Match, slipIds: Set<String>): Int = when {
        m.id in slipIds -> 10
        m.isFavorite -> 8
        m.isHomeTeamFollowed || m.isAwayTeamFollowed -> 7
        m.presetOrder in 0..9 -> 5
        else -> 0
    }

    /** Az idősáv meccsei: minden kiválasztott, és a legfontosabb kiemeltek, összesen legfeljebb [most]; időrendben. */
    fun onLine(slots: List<Slot>, chosen: Set<String>, most: Int): List<Slot> {
        val picked = slots.filter { it.match.id in chosen }
        val main = slots.filter { it.weight > 0 && it.match.id !in chosen }.sortedByDescending { it.weight }
        return (picked + main.take((most - picked.size).coerceAtLeast(0))).sortedBy { it.start }
    }

    fun clock(minute: Int): String {
        val m = Math.floorMod(minute, 24 * 60)
        return "${m / 60}:${(m % 60).toString().padStart(2, '0')}"
    }

    fun overlaps(a: Slot, b: Slot) = a.start < b.end && b.start < a.end

    /**
     * Ajánlott est: a legfontosabb meccsek, legfeljebb [most] darab. Új meccs csak akkor kerül be, ha legalább egy órát
     * önmagában is lehet nézni, vagy a saját meccsed.
     */
    fun suggest(slots: List<Slot>, most: Int = 5): List<Slot> {
        val out = ArrayList<Slot>()
        slots.filter { it.weight > 0 && it.end > it.start }.sortedWith(compareBy({ -it.weight }, { it.start })).forEach { s ->
            if (out.size < most) {
                val covered = out.maxOfOrNull { minOf(it.end, s.end) - maxOf(it.start, s.start) } ?: 0
                if (s.weight >= 7 || covered <= LENGTH - 60) out += s
            }
        }
        return out.sortedBy { it.start }
    }

    /** A legtöbb egyszerre futó meccs: darab és az időpont, amikor először annyi. */
    fun peak(chosen: List<Slot>): Pair<Int, Int> {
        var best = 0
        var at = 0
        chosen.sortedBy { it.start }.forEach { s ->
            val n = chosen.count { it.start <= s.start && it.end > s.start }
            if (n > best) { best = n; at = s.start }
        }
        return best to at
    }

    fun summary(chosen: List<Slot>): String {
        if (chosen.isEmpty()) return "Koppints a meccsekre, és összeáll az estéd."
        val from = clock(chosen.minOf { it.start })
        val to = clock(chosen.maxOf { it.end })
        val (n, at) = peak(chosen)
        val head = "${chosen.size} meccs, $from és $to között."
        return if (n > 1) "$head ${clock(at)}-kor $n megy egyszerre, ott a Rendező kapcsolgat." else "$head Nincs ütközés."
    }
}
