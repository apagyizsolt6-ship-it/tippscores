package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import java.util.Calendar
import kotlin.math.max

/** A havi célnyereség állása. */
data class MonthlyGoalProgress(
    val goal: Int,
    /** Ebben a hónapban leadott, lezárt szelvények eredménye. */
    val profit: Double,
    val dayOfMonth: Int,
    val daysInMonth: Int
) {
    /** A mai napot is beleszámítva ennyi nap van hátra. */
    val daysLeft: Int get() = max(daysInMonth - dayOfMonth + 1, 0)

    val remaining: Double get() = goal - profit
    val reached: Boolean get() = goal > 0 && profit >= goal

    /** A cél hány százaléka teljesült (0–100, a negatív eredmény 0). */
    val percent: Double get() = if (goal > 0) (profit / goal * 100.0).coerceIn(0.0, 100.0) else 0.0

    /** A hónap múlásával arányos várható állás. */
    val paceTarget: Double get() = if (daysInMonth > 0) goal.toDouble() * dayOfMonth / daysInMonth else 0.0
    val onPace: Boolean get() = profit >= paceTarget

    /** Napi átlagos eredmény, ami a cél eléréséhez kell; null, ha már teljesült vagy nincs hátralévő nap. */
    val neededPerDay: Double? get() = if (reached || daysLeft <= 0) null else remaining / daysLeft
}

object MonthlyGoal {
    fun progress(slips: List<Slip>, goal: Int, now: Long = System.currentTimeMillis()): MonthlyGoalProgress {
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH)
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val total = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

        var profit = 0.0
        slips.forEach { slip ->
            val p = slip.profit ?: return@forEach
            val c = Calendar.getInstance()
            c.timeInMillis = slip.createdAt
            if (c.get(Calendar.YEAR) == year && c.get(Calendar.MONTH) == month) profit += p
        }
        return MonthlyGoalProgress(goal, profit, day, total)
    }
}
