package com.example.tippscores.domain

import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.SlipLeg

/** A Bot beállításai. */
data class BotConfig(
    val enabled: Boolean = false,
    val rule: StrategyRule = StrategyRule(minEdgePct = 5),
    /** Hány lábas szelvényt építsen (1 = egyes). */
    val legs: Int = 2,
    /** Igaz: a tétet a keretből, törtrésszel számolt Kelly-szabály adja; hamis: fix tét. */
    val kelly: Boolean = true,
    val flatStake: Int = 1000,
    /** Legnagyobb napi tét (0 = nincs korlát). */
    val dailyMaxStake: Int = 3000
)

/** A Bot egy napi szelvényjavaslata. */
data class BotPlan(
    val day: String,
    val createdAt: Long,
    val legs: List<SlipLeg>,
    val stake: Int,
    /** PENDING = jóváhagyásra vár, APPROVED = leadva, DISMISSED = elvetve. */
    val status: String = "PENDING"
) {
    val combinedOdd: Double get() = legs.fold(1.0) { acc, leg -> acc * leg.odd }
    val chance: Double get() = legs.fold(1.0) { acc, leg -> acc * leg.blendedProb }
    val edge: Double get() = chance * combinedOdd - 1.0
}

object BotEngine {

    const val STATUS_PENDING = "PENDING"
    const val STATUS_APPROVED = "APPROVED"
    const val STATUS_DISMISSED = "DISMISSED"

    /** A szabálynak megfelelő, meccsenként legjobb tippek a rangsor elejéről; a láb-szám hiányában üres. */
    fun pick(tips: List<ValueTip>, config: BotConfig): List<ValueTip> {
        val legs = config.legs.coerceIn(1, 4)
        val pool = SlipSuggester.bestPerMatch(tips.filter { config.rule.accepts(it) })
        return if (pool.size < legs) emptyList() else pool.take(legs)
    }

    /** A javasolt tét Ft-ban; 0, ha nincs pozitív várható érték vagy nincs mire alapozni. */
    fun stake(config: BotConfig, bankroll: Double, combinedOdd: Double, chance: Double): Int {
        val raw = if (config.kelly && bankroll > 0.0) {
            BankrollStore.suggestedStake(bankroll, combinedOdd, chance, 0.25f)
        } else if (config.kelly) {
            0
        } else {
            config.flatStake.coerceAtLeast(0)
        }
        return if (config.dailyMaxStake > 0) raw.coerceAtMost(config.dailyMaxStake) else raw
    }

    fun plan(tips: List<ValueTip>, config: BotConfig, bankroll: Double, day: String, now: Long): BotPlan? {
        val picked = pick(tips, config)
        if (picked.isEmpty()) return null
        val legs = picked.map { it.toSlipLeg() }
        val combined = legs.fold(1.0) { acc, leg -> acc * leg.odd }
        val chance = legs.fold(1.0) { acc, leg -> acc * leg.blendedProb }
        if (chance * combined - 1.0 <= 0.0) return null
        val stake = stake(config, bankroll, combined, chance)
        if (stake <= 0) return null
        return BotPlan(day = day, createdAt = now, legs = legs, stake = stake)
    }
}
