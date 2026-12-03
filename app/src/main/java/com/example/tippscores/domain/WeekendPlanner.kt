package com.example.tippscores.domain

import com.example.tippscores.data.local.BankrollStore
import kotlin.math.max
import kotlin.math.min

/** A csomag egy szelvénye a javasolt téttel. */
data class PlannedSlip(
    val slip: SuggestedSlip,
    val stake: Int
)

data class WeekendPlan(
    val items: List<PlannedSlip>,
    val totalStake: Int,
    /** A csomag összes tétje a keret hány százaléka; null, ha nincs keret. */
    val exposurePercent: Double?,
    val notes: List<String>
) {
    val isEmpty: Boolean get() = items.isEmpty()
}

/**
 * Hétvégi csomag: a [SlipSuggester] változataiból olyan szelvénycsomagot állít össze, amelyben
 * egy meccs csak egyszer szerepel, a tétek a törtrésszel számolt Kelly-szabályból jönnek, és
 * a csomag összes tétje belefér a nyitott kitettségi, valamint a heti tétkorlátba.
 */
object WeekendPlanner {

    fun plan(
        suggestions: List<SuggestedSlip>,
        bankroll: Double,
        kellyFraction: Float,
        openStake: Int,
        weeklyLimit: Int,
        stakedThisWeek: Int
    ): WeekendPlan {
        val notes = mutableListOf<String>()
        if (bankroll <= 0.0) {
            return WeekendPlan(emptyList(), 0, null, listOf("Állítsd be a keretet a Szelvény fülön, hogy tétet is tudjak javasolni."))
        }

        // Mennyi férhet még be: a kitettségi plafon és a heti korlát maradéka
        var room = (bankroll * RiskGuard.MAX_EXPOSURE_SHARE - openStake).toInt()
        if (weeklyLimit > 0) room = min(room, weeklyLimit - stakedThisWeek)
        if (room < 100) {
            return WeekendPlan(emptyList(), 0, null, listOf("A nyitott tétek és a heti korlát miatt most nincs hely új szelvényre."))
        }

        val usedMatches = HashSet<String>()
        val items = mutableListOf<PlannedSlip>()
        var total = 0

        suggestions.sortedByDescending { it.edge * (0.4 + 0.6 * it.confidence / 100.0) }.forEach { slip ->
            val ids = slip.legs.map { it.matchId }
            if (ids.any { it in usedMatches }) return@forEach
            val stake = BankrollStore.suggestedStake(bankroll, slip.combinedOdd, slip.chance, kellyFraction)
            if (stake <= 0) return@forEach
            val allowed = (min(stake, room - total) / 100) * 100
            if (allowed < 100) {
                notes += "„${slip.name}” nem fért bele a korlátba."
                return@forEach
            }
            items += PlannedSlip(slip, allowed)
            total += allowed
            usedMatches.addAll(ids)
        }

        if (items.isEmpty() && notes.isEmpty()) notes += "Most egyik javaslatnál sincs pozitív várható érték a tétszámításhoz."
        val pct = if (total > 0) total * 100.0 / max(bankroll, 1.0) else null
        return WeekendPlan(items, total, pct, notes)
    }
}
