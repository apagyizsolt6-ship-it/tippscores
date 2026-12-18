package com.example.tippscores.domain

import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import kotlin.math.abs

/**
 * A Rendező mód vágója: a követett élő meccsek közül mindig azt adja képbe, ahol történik valami. Gólnál azonnal
 * kapcsol, különben csak akkor, ha a másik meccs jóval izgalmasabb, és az adásban lévő már ment egy ideje.
 */
class Director {
    /** Egy követett meccs pillanatnyi állapota. [rate]: a forróság percenkénti támadóértéke. */
    class Feed(val id: String, val frame: PitchFrame?, val rate: Float = 0f, val mine: Boolean = false)

    /** [goal]: gól miatt kapcsolunk (vagy maradunk); ilyenkor jön a visszajátszás. */
    data class Cut(val id: String, val reason: String, val goal: Boolean = false)

    var current: String? = null
        private set
    private var since = 0L
    private var holdUntil = 0L
    private val goals = HashMap<String, Int>()
    private val seenAt = HashMap<String, Long>()
    private val waiting = LinkedHashMap<String, Long>()

    /**
     * Megnézi, kell-e kapcsolni; null, ha marad minden. [locked]: a néző ennél a meccsnél akar maradni, ilyenkor csak a
     * saját góljára jön jelzés.
     */
    fun step(now: Long, feeds: List<Feed>, locked: Boolean = false): Cut? {
        val ids = feeds.map { it.id }.toSet()
        waiting.keys.retainAll(ids)
        feeds.forEach { f ->
            val frame = f.frame ?: return@forEach
            val sum = frame.homeGoals + frame.awayGoals
            val old = goals.put(f.id, sum)
            if (old != null && sum > old) waiting[f.id] = now
            // Visszavont gólra már ne kapcsoljunk
            if (old != null && sum < old) waiting.remove(f.id)
        }
        waiting.values.removeAll { now - it > GOAL_FRESH_MS }

        val on = feeds.firstOrNull { it.id == current && it.frame != null }
        if (on != null) seenAt[on.id] = now

        if (locked && on != null) {
            waiting.keys.retainAll(setOf(on.id))
            return if (waiting.remove(on.id) != null) cut(now, on.id, "Gól!", true) else null
        }

        // A saját gól mindig az első, aztán a többi sorban
        if (on != null && waiting.remove(on.id) != null) return cut(now, on.id, "Gól!", true)
        if (now >= holdUntil || on == null) {
            val next = waiting.entries.firstOrNull()
            if (next != null) {
                val late = now - next.value > LATE_MS
                waiting.remove(next.key)
                return cut(now, next.key, if (late) "Közben gól esett itt is" else "Gól!", true)
            }
        }
        if (on != null && now < holdUntil) return null

        val others = feeds.filter { it.id != on?.id && it.frame != null }
        val best = others.maxByOrNull { interest(it) } ?: return null
        val bestValue = interest(best)
        if (on == null) return cut(now, best.id, if (current == null) "Kezdődik az adás" else reason(best.frame), false)

        val value = interest(on)
        val run = now - since
        if (value < 0f) {
            // Szünet vagy vége: továbbmegyünk, ha van hova
            if (bestValue < 0f || run < PAUSE_HOLD_MS) return null
            val why = if (on.frame?.finished == true) "Itt vége, megyünk tovább" else "Itt szünet van, megyünk tovább"
            return cut(now, best.id, why, false)
        }
        if (run >= MIN_HOLD_MS && bestValue >= value + MARGIN) return cut(now, best.id, reason(best.frame), false)
        if (run >= ROUND_MS) {
            // Ha sokáig semmi, körbenézünk: az jön, amelyiket a legrégebben láttuk
            val next = others.filter { interest(it) >= 0f && interest(it) >= value - MARGIN }.minByOrNull { seenAt[it.id] ?: 0L }
            if (next != null) return cut(now, next.id, "Nézzük, mi a helyzet itt", false)
        }
        return null
    }

    /** A néző maga választott. */
    fun pick(now: Long, id: String) {
        current = id
        since = now
        holdUntil = now + PICK_HOLD_MS
        seenAt[id] = now
    }

    private fun cut(now: Long, id: String, reason: String, goal: Boolean): Cut {
        current = id
        since = now
        holdUntil = now + if (goal) GOAL_HOLD_MS else MIN_HOLD_MS
        seenAt[id] = now
        return Cut(id, reason, goal)
    }

    companion object {
        const val MIN_HOLD_MS = 12_000L
        const val GOAL_HOLD_MS = 24_000L
        private const val PICK_HOLD_MS = 45_000L
        private const val PAUSE_HOLD_MS = 4_000L
        private const val ROUND_MS = 75_000L
        private const val GOAL_FRESH_MS = 120_000L
        private const val LATE_MS = 8_000L
        private const val MARGIN = 2f

        /** Mennyire érdemes most ezt mutatni; negatív, ha áll a játék. */
        fun interest(f: Feed): Float {
            val frame = f.frame ?: return -2f
            if (PitchHeat.paused(frame)) return if (frame.finished) -2f else -1f
            val act = when (frame.phase) {
                PitchPhase.GOAL -> 10f
                PitchPhase.PENALTY -> 9f
                PitchPhase.SHOT -> 6f
                PitchPhase.DANGER -> 5f
                PitchPhase.CORNER -> 3.5f
                PitchPhase.FREE_KICK -> 2.2f
                PitchPhase.ATTACK -> 2f
                PitchPhase.CARD -> 1.5f
                else -> 0.5f
            }
            val tense = (frame.minute ?: 0) >= 80 && abs(frame.homeGoals - frame.awayGoals) <= 1
            return act + f.rate.coerceIn(0f, 3f) * 0.6f + (if (f.mine) 0.8f else 0f) + (if (tense) 1f else 0f)
        }

        fun reason(frame: PitchFrame?): String = when (frame?.phase) {
            PitchPhase.GOAL -> "Gól!"
            PitchPhase.PENALTY -> "Tizenegyes!"
            PitchPhase.SHOT -> "Lövés!"
            PitchPhase.DANGER -> "Veszélyes támadás!"
            PitchPhase.CORNER -> "Szöglet jön"
            PitchPhase.FREE_KICK -> "Szabadrúgás"
            PitchPhase.ATTACK -> "Támadás épül"
            else -> "Itt pörög a meccs"
        }
    }
}
