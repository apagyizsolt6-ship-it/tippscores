package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.Match
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** A Bot papír-szelvényeinek eredménye (valódi pénz nélkül, a stratégia próbájához). */
data class PaperStats(
    val total: Int,
    val settled: Int,
    val won: Int,
    val open: Int,
    val staked: Double,
    val profit: Double
) {
    val roiPercent: Double get() = if (staked > 0.0) profit / staked * 100.0 else 0.0
    val hitPercent: Double get() = if (settled > 0) won * 100.0 / settled else 0.0
}

/**
 * A Bot minden javaslatát papír-szelvényként is rögzíti, jóváhagyástól függetlenül. Így látszik,
 * mit hozott volna a stratégia, még mielőtt valódi pénzt tennél rá.
 */
class PaperStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<Slip> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<Slip?>>() {}.type
            gson.fromJson<List<Slip?>>(raw, type).orEmpty().filterNotNull().map { normalizeSlip(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(slip: Slip) {
        val list = (all().filter { it.id != slip.id } + slip).sortedByDescending { it.createdAt }.take(MAX)
        write(list)
    }

    /** Van-e olyan nyitott papír-szelvény, amely már régen elkezdődhetett (lezárásra vár). */
    fun hasStale(now: Long = System.currentTimeMillis()): Boolean =
        all().any { it.status == SlipStatus.OPEN && now - it.createdAt > 2 * HOUR_MS }

    /**
     * A lejátszott meccsek alapján lezárja a lábakat. Ha egy meccsről [VOID_AFTER_MS] után sincs
     * eredmény (elhalasztott, törölt), a láb érvénytelen lesz (szorzó 1,00).
     * @return true, ha változott valami
     */
    fun settleFrom(finished: List<Match>, now: Long = System.currentTimeMillis()): Boolean {
        val slips = all()
        if (slips.none { it.status == SlipStatus.OPEN }) return false
        val byId = finished.associateBy { it.id }
        var changed = false
        val updated = slips.map { slip ->
            if (slip.status != SlipStatus.OPEN) return@map slip
            val legs = slip.legs.map { leg ->
                if (leg.won != null) return@map leg
                val m = byId[leg.matchId]
                val h = m?.homeScore
                val a = m?.awayScore
                val result = if (h != null && a != null) SlipStore.evaluate(leg.market, leg.outcome, h, a) else null
                when {
                    result != null -> {
                        changed = true
                        leg.copy(won = result, score = "$h–$a")
                    }
                    now - slip.createdAt > VOID_AFTER_MS -> {
                        changed = true
                        leg.copy(won = true, odd = 1.0, originalOdd = leg.odd, voided = true)
                    }
                    else -> leg
                }
            }
            slip.copy(legs = legs)
        }
        if (changed) write(updated)
        return changed
    }

    fun stats(): PaperStats {
        val slips = all()
        val settled = slips.filter { it.status != SlipStatus.OPEN }
        return PaperStats(
            total = slips.size,
            settled = settled.size,
            won = settled.count { it.status == SlipStatus.WON },
            open = slips.size - settled.size,
            staked = settled.sumOf { it.stake.toDouble() },
            profit = settled.sumOf { it.profit ?: 0.0 }
        )
    }

    private fun write(list: List<Slip>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    companion object {
        const val PREFS = "tippscores_paper"
        private const val KEY = "slips"
        private const val MAX = 200
        private const val HOUR_MS = 60L * 60 * 1000
        private const val VOID_AFTER_MS = 72L * HOUR_MS
    }
}
