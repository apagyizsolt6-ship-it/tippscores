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
    val overrideLoss: Double = 0.0,
    /** Mely szelvények számítanak a sorozatba: "" = bármi, "gg35" / "gg25" = csak G/G + 3,5 / 2,5 igen. */
    val market: String = "",
    /** Legfeljebb ennyi tippes szelvény számít (0 = bármennyi, 1 = egy meccses). */
    val maxLegs: Int = 0,
    /** Emlékeztető, ha a sorozat félúton áll és nincs nyitott szelvény. */
    val remind: Boolean = true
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

    val MARKETS: List<Pair<String, String>> = listOf(
        "" to "Bármi",
        "gg35" to "G/G + 3,5 igen",
        "gg25" to "G/G + 2,5 igen"
    )

    fun marketLabel(key: String?): String = MARKETS.firstOrNull { it.first == (key ?: "") }?.second ?: "Bármi"

    /** A piaci szűrő kimenet-szövege (null = nincs szűrő). */
    fun marketOutcome(key: String?): String? = when (key) {
        "gg35" -> "Igen + Több mint 3,5"
        "gg25" -> "Igen + Több mint 2,5"
        else -> null
    }

    fun marketOk(slip: Slip, key: String?): Boolean {
        val want = marketOutcome(key) ?: return true
        return slip.legs.isNotEmpty() && slip.legs.all { it.outcome == want }
    }

    fun accepts(slip: Slip, cfg: FibConfig): Boolean =
        matches(slip, cfg.label) && slip.createdAt >= cfg.overrideAt &&
            marketOk(slip, cfg.market) && (cfg.maxLegs <= 0 || slip.legs.size <= cfg.maxLegs)

    fun seriesSlips(all: List<Slip>, cfg: FibConfig): List<Slip> =
        all.filter { accepts(it, cfg) }.sortedBy { it.createdAt }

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

    /** A tét egy szinten: 15. szintig Fibonacci, fölötte (ha van szorzó) a visszahozó minimum. */
    fun stakeFor(level: Int, cumLoss: Double, unit: Int, odd: Double?): Long {
        if (level > WARN_LEVEL && odd != null && odd > 1.0) return roundUp(cumLoss / (odd - 1.0)).toLong()
        return baseStake(level, unit)
    }

    /** A kalkulátor egy sora: ha a megadott szorzóval a sorozat ezen a szinten nyer. */
    data class CalcRow(val level: Int, val stake: Long, val lossBefore: Double, val netIfWin: Double)

    /** A mostani szinttől kezdve `rows` szintre: a tét, az addigi veszteség és a nettó nyereség. */
    fun levelTable(state: FibState, cfg: FibConfig, odd: Double, rows: Int = 8): List<CalcRow> {
        val out = ArrayList<CalcRow>()
        var loss = state.cumLoss
        var level = state.level
        repeat(rows) {
            val st = stakeFor(level, loss, cfg.unit, odd)
            out.add(CalcRow(level, st, loss, st * (odd - 1.0) - loss))
            loss += st
            level++
        }
        return out
    }

    /** Egy lezárt (vagy folyamatban lévő) kör: az első tételtől a nyerésig. */
    data class Round(
        val startedAt: Long,
        val levels: Int,
        val staked: Double,
        val profit: Double,
        val finished: Boolean
    )

    /** Egy pont a grafikonhoz: a szelvény lezárása utáni szint és az addigi összesített eredmény. */
    data class Point(val at: Long, val level: Int, val balance: Double)

    data class Report(val rounds: List<Round>, val points: List<Point>)

    fun report(all: List<Slip>, cfg: FibConfig): Report {
        var level = if (cfg.overrideLevel >= 1) cfg.overrideLevel else 1
        var balance = 0.0
        val rounds = ArrayList<Round>()
        val points = ArrayList<Point>()
        var start = 0L
        var count = 0
        var staked = 0.0
        var roundProfit = 0.0
        for (sl in seriesSlips(all, cfg)) {
            if (sl.status == SlipStatus.OPEN || isVoid(sl)) continue
            if (count == 0) start = sl.createdAt
            val pr = sl.profit ?: 0.0
            count++
            staked += sl.stake
            roundProfit += pr
            balance += pr
            if (sl.status == SlipStatus.WON) {
                rounds.add(Round(start, count, staked, roundProfit, true))
                level = 1; count = 0; staked = 0.0; roundProfit = 0.0
            } else {
                level++
            }
            points.add(Point(sl.createdAt, level, balance))
        }
        if (count > 0) rounds.add(Round(start, count, staked, roundProfit, false))
        return Report(rounds, points)
    }

    /** Az összes sorozat együttes kockázata. */
    data class Risk(val openStake: Double, val nextIfLose: Double, val totalLoss: Double, val openCount: Int)

    fun risk(all: List<Slip>, cfgs: List<FibConfig>): Risk {
        var open = 0.0
        var next = 0.0
        var loss = 0.0
        var n = 0
        for (c in cfgs) {
            val st = replay(all, c)
            val p = st.pending
            val lastOdd = st.lastOdd.takeIf { it > 1.0 }
            if (p != null) {
                open += p.stake
                n++
                next += stakeFor(st.level + 1, st.cumLoss + p.stake, c.unit, lastOdd).toDouble()
                loss += st.cumLoss + p.stake
            } else {
                next += stakeFor(st.level, st.cumLoss, c.unit, lastOdd).toDouble()
                loss += st.cumLoss
            }
        }
        return Risk(open, next, loss, n)
    }

    fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

    fun money(v: Double): String =
        String.format(java.util.Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"
}
