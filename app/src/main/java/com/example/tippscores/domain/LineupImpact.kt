package com.example.tippscores.domain

/**
 * Kezdőcsapat-korrekció: a megerősített kezdőből hiányzó kulcsjátékosok (a szezon góljai és gólpasszai alapján) mennyivel
 * csökkentik a csapat várható góljait, és ettől hogyan változik a tippek esélye.
 */
object LineupImpact {

    /** Egy játékos a szezon statisztikájából. */
    class Player(val id: String?, val name: String, val goals: Int, val assists: Int, val appearances: Int)

    class Missing(val name: String, val goals: Int, val assists: Int, val shift: Double)

    class Side(val missing: List<Missing>) {
        val shift: Double get() = missing.sumOf { it.shift }
    }

    class Change(val label: String, val before: Double, val after: Double) {
        val delta: Double get() = after - before
    }

    class Result(val home: Side, val away: Side, val beforeHome: Double, val beforeAway: Double, val afterHome: Double, val afterAway: Double)

    private fun norm(s: String): String = HistoryNames.normalize(s)

    /**
     * A kezdőből hiányzó kulcsemberek: legalább 5 meccsen játszott, és a csapat góljainak (gól + fél gólpassz) legalább
     * 10%-a az övé. [starters]: a kezdők neve és azonosítója.
     */
    fun missing(squad: List<Player>, starters: List<Pair<String?, String>>, expected: Double): Side {
        val teamGoals = squad.sumOf { it.goals }
        if (teamGoals <= 0 || starters.size < 11) return Side(emptyList())
        val ids = starters.mapNotNull { it.first?.takeIf { s -> s.isNotBlank() } }.toSet()
        val names = starters.map { norm(it.second) }
        fun starts(p: Player): Boolean =
            (p.id != null && p.id in ids) || names.any { n -> n == norm(p.name) || n.substringAfterLast(' ') == norm(p.name).substringAfterLast(' ') && n.isNotBlank() }
        val out = squad.filter { it.appearances >= 5 && (it.goals + 0.5 * it.assists) / teamGoals >= 0.10 && !starts(it) }
            .sortedByDescending { it.goals + 0.5 * it.assists }
            .take(4)
            .map { Missing(it.name, it.goals, it.assists, MarketSignal.lineupShift(teamGoals, it.goals, it.assists, expected)) }
        return Side(out)
    }

    fun apply(home: Side, away: Side, lambdaHome: Double, lambdaAway: Double): Result {
        // Ha a vendég kulcsvédője hiányzik, az nem látszik a gólokból: csak a támadók hatását számoljuk, alsó korláttal
        val h = (lambdaHome + home.shift).coerceAtLeast(lambdaHome * 0.6)
        val a = (lambdaAway + away.shift).coerceAtLeast(lambdaAway * 0.6)
        return Result(home, away, lambdaHome, lambdaAway, h, a)
    }

    /** A tipp esélye előtte és utána (gólos részeknél); null, ha nem gólos tipp. */
    fun change(label: String, parts: List<String>, r: Result): Change? {
        val before = BuilderPricer.joint(parts, BuilderPricer.matrix(r.beforeHome, r.beforeAway)) ?: return null
        val after = BuilderPricer.joint(parts, BuilderPricer.matrix(r.afterHome, r.afterAway)) ?: return null
        return Change(label, before, after)
    }

    /** Értesítésre érdemes változás (legalább 3 százalékpont). */
    fun notable(c: Change): Boolean = kotlin.math.abs(c.delta) >= 0.03
}
