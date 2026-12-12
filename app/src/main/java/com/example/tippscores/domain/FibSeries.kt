package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus

/** Egy Fibonacci-sorozat beállítása (a sorozatot a szelvények címkéje azonosítja, # nélkül). */
data class FibConfig(
    val label: String = "",
    /** Egy egység értéke forintban (10–10 000). */
    val unit: Int = 1000,
    /** Kézi szint-felülírás (0 = nincs). Csak az overrideAt utáni szelvényeket számoljuk. */
    val overrideLevel: Int = 0,
    val overrideAt: Long = 0L,
    /** A felülírt szintig addig elveszített összeg (Ft). */
    val overrideLoss: Double = 0.0
)

/** A sorozat jelenlegi állapota a címkézett szelvényekből visszajátszva. */
data class FibState(
    val level: Int,
    /** A legutóbbi nyeremény óta elveszített tétek összege (Ft). */
    val cumLoss: Double,
    /** A sorozat nyitott (még el nem dőlt) szelvénye, ha van. */
    val pending: Slip?,
    val wins: Int,
    val losses: Int,
    /** A legutóbbi szelvény első lábának szorzója (becsléshez), 0 = nincs. */
    val lastOdd: Double
)

object FibSeries {

    const val MIN_UNIT = 10
    const val MAX_UNIT = 10_000
    const val WARN_LEVEL = 15

    /** Szint egységekben: 1, 2, 3, 5, 8, 13 … (a második „1” kimarad). */
    fun units(level: Int): Long {
        if (level <= 1) return 1L
        var a = 1L
        var b = 2L
        for (i in 2 until level) {
            val c = a + b
            a = b
            b = c
        }
        return if (level == 2) 2L else b
    }

    /** A szint tétje a sima Fibonacci-szabály szerint. */
    fun baseStake(level: Int, unit: Int): Long = units(level) * unit

    /** Az addig elveszített tétek összege, ha 1-től (level-1)-ig mind veszített. */
    fun lossBefore(level: Int, unit: Int): Double {
        var s = 0.0
        for (l in 1 until level) s += baseStake(l, unit).toDouble()
        return s
    }

    private fun isVoid(s: Slip): Boolean = s.legs.isNotEmpty() && s.legs.all { it.voided }

    fun matches(slip: Slip, label: String): Boolean =
        slip.tags.any { it.trim().trimStart('#').equals(label.trim().trimStart('#'), ignoreCase = true) }

    fun seriesSlips(all: List<Slip>, cfg: FibConfig): List<Slip> =
        all.filter { matches(it, cfg.label) && it.createdAt >= cfg.overrideAt }
            .sortedBy { it.createdAt }

    /** A sorozat állapota: nyer → 1. szint, veszít → +1, érvénytelen → marad. */
    fun replay(all: List<Slip>, cfg: FibConfig): FibState {
        var level = if (cfg.overrideLevel >= 1) cfg.overrideLevel else 1
        var loss = if (cfg.overrideLevel >= 1) cfg.overrideLoss else 0.0
        var pending: Slip? = null
        var wins = 0
        var losses = 0
        var lastOdd = 0.0
        for (s in seriesSlips(all, cfg)) {
            lastOdd = s.legs.firstOrNull()?.takeIf { !it.voided }?.odd ?: lastOdd
            when {
                s.status == SlipStatus.OPEN -> pending = s
                isVoid(s) -> Unit
                s.status == SlipStatus.WON -> { level = 1; loss = 0.0; wins++ }
                else -> { loss += s.stake; level++; losses++ }
            }
        }
        return FibState(level, loss, pending, wins, losses, lastOdd)
    }

    /** Pénzügyi javaslat a következő szelvényre. */
    data class Advice(
        val stake: Int,
        /** Igaz, ha a tét a visszahozó számítás eredménye (16. szinttől). */
        val recovery: Boolean,
        val warning: String?,
        /** Nettó eredmény, ha a szelvény nyer (a szorzó ismeretében), egyébként null. */
        val netIfWin: Double?
    )

    fun roundUp(value: Double, step: Int = 10): Int {
        if (value <= 0.0) return step
        return (Math.ceil(value / step) * step).toInt()
    }

    fun advice(state: FibState, cfg: FibConfig, odd: Double?): Advice {
        val o = odd?.takeIf { it > 1.0 } ?: state.lastOdd.takeIf { it > 1.0 }
        val level = state.level
        val base = baseStake(level, cfg.unit)
        if (level > WARN_LEVEL) {
            if (o != null) {
                val s = roundUp(state.cumLoss / (o - 1.0))
                return Advice(
                    s, true,
                    "⚠ ${level}. szint: a tét a szorzóból (${fmt(o)}) számolt minimum, hogy az addigi " +
                        "${money(state.cumLoss)} visszajöjjön.",
                    s * (o - 1.0) - state.cumLoss
                )
            }
            return Advice(
                base.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), false,
                "⚠ ${level}. szint: a visszahozó tét számításához szorzó kell (tegyél a szelvényre tippet).",
                null
            )
        }
        val warn = if (level == WARN_LEVEL) "⚠ Elérted a ${WARN_LEVEL}. szintet! A következő vesztésnél a visszahozó számítás lép életbe." else null
        val stake = base.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return Advice(stake, false, warn, o?.let { stake * (it - 1.0) - state.cumLoss })
    }

    fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

    fun money(v: Double): String =
        String.format(java.util.Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"
}
