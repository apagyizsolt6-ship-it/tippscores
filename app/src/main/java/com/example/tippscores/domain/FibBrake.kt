package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip

/** Fibonacci-fék: a beállított legnagyobb tét fölött az app nem ajánl újabb lépést. */
object FibBrake {
    /** Alapérték, amíg a felhasználó mást nem állít be. 0 = nincs fék. */
    const val DEFAULT = 50_000
    val CHOICES = listOf(10_000, 20_000, 50_000, 100_000, 0)

    /**
     * Egy futó sorozat. [inside]: a legutóbbi nyerés óta elveszített és a most kint lévő pénz együtt.
     * [next]: a folytatás tétje (ha van kint szelvény: ha az is veszít). [stops]: a folytatás átlépné a plafont.
     */
    class Run(val label: String, val level: Int, val inside: Double, val next: Long, val waiting: Boolean, val stops: Boolean)

    fun over(stake: Long, cap: Int): Boolean = cap > 0 && stake > cap

    fun runs(slips: List<Slip>, cfgs: List<FibConfig>, cap: Int): List<Run> = cfgs.mapNotNull { c ->
        val st = FibSeries.replay(slips, c)
        val odd = st.lastOdd.takeIf { it > 1.0 }
        val p = st.pending
        if (p == null && st.level <= 1) return@mapNotNull null
        val next = if (p == null) FibSeries.stakeForCfg(c, st.level, st.cumLoss, odd) else {
            val nl = FibSeries.nextLevel(c, st.level)
            FibSeries.stakeForCfg(c, nl, if (nl == 1) 0.0 else st.cumLoss + p.stake, odd)
        }
        Run(c.label, st.level, st.cumLoss + (p?.stake ?: 0), next, p != null, over(next, cap))
    }.sortedByDescending { it.inside }
}
