package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.data.local.SuggestionEntry

/** Egy javaslat-változat (pl. "🛡 Biztonságos") utólagos eredménye, 1 egységes téttel. */
data class SuggestionResult(
    val name: String,
    val total: Int,
    val settled: Int,
    val wins: Int,
    val profit: Double,
    val averageOdd: Double
) {
    val hitPercent: Double get() = if (settled == 0) 0.0 else wins * 100.0 / settled
    val roiPercent: Double get() = if (settled == 0) 0.0 else profit / settled * 100.0
}

object SuggestionReport {

    /** null = még nyitott, true = nyert (minden láb), false = vesztett (legalább egy láb). */
    fun outcome(entry: SuggestionEntry, tipsByKey: Map<String, LoggedValueTip>): Boolean? {
        var allWon = true
        for (key in entry.legKeys) {
            val won = tipsByKey[key]?.won
            when (won) {
                false -> return false
                null -> allWon = false
                true -> Unit
            }
        }
        return if (allWon && entry.legKeys.isNotEmpty()) true else null
    }

    fun build(entries: List<SuggestionEntry>, tips: List<LoggedValueTip>): List<SuggestionResult> {
        val byKey = tips.associateBy { it.key }
        return entries.groupBy { it.name }
            .map { (name, list) ->
                var settled = 0
                var wins = 0
                var profit = 0.0
                for (e in list) {
                    when (outcome(e, byKey)) {
                        true -> {
                            settled++; wins++; profit += e.combinedOdd - 1.0
                        }
                        false -> {
                            settled++; profit -= 1.0
                        }
                        null -> Unit
                    }
                }
                SuggestionResult(
                    name = name,
                    total = list.size,
                    settled = settled,
                    wins = wins,
                    profit = profit,
                    averageOdd = list.map { it.combinedOdd }.average()
                )
            }
            .sortedByDescending { it.roiPercent }
    }
}
