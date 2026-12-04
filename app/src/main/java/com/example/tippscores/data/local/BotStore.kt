package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.domain.BotConfig
import com.example.tippscores.domain.BotEngine
import com.example.tippscores.domain.BotPlan
import com.example.tippscores.domain.StrategyRule
import com.google.gson.Gson

/** A Bot beállításai és a jóváhagyásra váró napi javaslat. */
class BotStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    /** A Gson a konstruktort megkerüli: a hiányzó mezőket biztonságos értékkel pótoljuk. */
    fun config(): BotConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return BotConfig()
        return try {
            val c = gson.fromJson(raw, BotConfig::class.java) ?: return BotConfig()
            @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
            val rule: StrategyRule = (c.rule as StrategyRule?) ?: StrategyRule()
            @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
            val markets: Set<String> = (rule.markets as Set<String>?) ?: emptySet()
            c.copy(rule = rule.copy(markets = markets), legs = c.legs.coerceIn(1, 4))
        } catch (_: Exception) {
            BotConfig()
        }
    }

    fun saveConfig(config: BotConfig) {
        prefs.edit().putString(KEY_CONFIG, gson.toJson(config)).apply()
    }

    /** Az utolsó nap (éééé-hh-nn), amelyen a Bot javaslatot készített. */
    var lastDay: String
        get() = prefs.getString("last_day", "") ?: ""
        set(value) = prefs.edit().putString("last_day", value).apply()

    fun plan(): BotPlan? {
        val raw = prefs.getString(KEY_PLAN, null) ?: return null
        return try {
            val p = gson.fromJson(raw, BotPlan::class.java) ?: return null
            @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
            val legs: List<SlipLeg> = (p.legs as List<SlipLeg>?) ?: emptyList()
            if (legs.isEmpty()) null else p.copy(legs = legs)
        } catch (_: Exception) {
            null
        }
    }

    fun savePlan(plan: BotPlan) {
        prefs.edit().putString(KEY_PLAN, gson.toJson(plan)).apply()
    }

    fun clearPlan() {
        prefs.edit().remove(KEY_PLAN).apply()
    }

    /** A javaslatot leadott szelvénnyé alakítja (a szelvények közé kerül, „🤖 Bot” címkével). */
    fun approve(): Slip? {
        val plan = plan() ?: return null
        if (plan.status != BotEngine.STATUS_PENDING || plan.stake <= 0) return null
        val now = System.currentTimeMillis()
        val slip = Slip(
            id = "slip-$now",
            createdAt = now,
            stake = plan.stake,
            legs = plan.legs,
            name = "🤖 Bot javaslat",
            tags = listOf("🤖 Bot")
        )
        SlipStore(appContext).restore(slip)
        savePlan(plan.copy(status = BotEngine.STATUS_APPROVED))
        return slip
    }

    fun dismiss() {
        val plan = plan() ?: return
        savePlan(plan.copy(status = BotEngine.STATUS_DISMISSED))
    }

    companion object {
        const val PREFS = "tippscores_bot"
        private const val KEY_CONFIG = "config"
        private const val KEY_PLAN = "plan"
    }
}
