package com.example.tippscores.domain

import androidx.compose.runtime.mutableStateMapOf
import kotlin.math.roundToInt

/**
 * Hosszabbítás (ráadásidő): a játékvezető által kiírt percek, ha az élő adatfolyam közli,
 * különben becslés a félidő eseményeiből (gól, csere, lap, VAR).
 */
object AddedTime {

    /** Kiírt ráadás: meccsenként a félidő (1 vagy 2) és a perc. */
    class Announced(val half: Int, val minutes: Int, val at: Long)

    private val announced = mutableStateMapOf<String, Announced>()

    private val KEYS = arrayOf("injury_time", "injurytime", "added_time", "addedtime", "additional_time", "extra_time", "stoppage_time", "inj_time", "injury_minutes")
    private val STATE_RE = Regex("""(?i)(injury|added|additional|stoppage)\s*time\D{0,8}(\d{1,2})""")
    private val PLUS_RE = Regex("""\+\s*(\d{1,2})""")

    /** Félidő a játékperc alapján. */
    fun halfOf(minute: Int?): Int = if (minute != null && minute > 45) 2 else 1

    /**
     * Az élő adatfolyamból (élő pálya) kiolvasott ráadás rögzítése.
     * [fields]: a lehetséges mezők értékei (kulcs → szöveg), [stateName]: az állapot neve (pl. „Injury Time 4”).
     */
    fun report(matchId: String, minute: Int?, fields: (String) -> String?, stateName: String) {
        var v: Int? = null
        for (k in KEYS) {
            val raw = fields(k)?.trim() ?: continue
            v = raw.toIntOrNull() ?: PLUS_RE.find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: Regex("""\d{1,2}""").find(raw)?.value?.toIntOrNull()
            if (v != null) break
        }
        if (v == null) v = STATE_RE.find(stateName)?.groupValues?.get(2)?.toIntOrNull()
        val m = v?.takeIf { it in 1..20 } ?: return
        val half = halfOf(minute)
        val old = announced[matchId]
        if (old == null || old.half != half || old.minutes != m) announced[matchId] = Announced(half, m, System.currentTimeMillis())
    }

    /** A meccs kiírt ráadása az aktuális félidőre (a [statusMinute] a státuszból számolt játékperc). */
    fun get(matchId: String, statusMinute: Int?): Announced? {
        val a = announced[matchId] ?: return null
        return a.takeIf { it.half == halfOf(statusMinute) && System.currentTimeMillis() - it.at < 40 * 60_000L }
    }

    /** Becslés a félidő eseményeiből; a tartomány alsó és felső széle percben. */
    fun estimate(half: Int, goals: Int, subs: Int, cards: Int, reds: Int, vars: Int): Pair<Int, Int> {
        val base = if (half == 1) 1.5 else 3.0
        val est = base + goals * 0.75 + subs * 0.45 + cards * 0.3 + reds * 0.8 + vars * 1.2
        val mid = est.roundToInt().coerceIn(1, 12)
        return (mid - 1).coerceAtLeast(1) to (mid + 1)
    }

    /** Jár-e már a ráadás (a státusz 45/90 vagy „45+x”, „90+x”). */
    fun inStoppage(status: String): Boolean {
        val s = status.trim().removeSuffix("'")
        return s.contains('+') || s == "45" || s == "90" || s == "105" || s == "120"
    }
}
