package com.example.tippscores.domain

/** Egy naplózott tipp és (a meccs végén) az eredménye. */
data class LoggedAdvisorPick(
    /** „meccsazonosító|tippkulcs” */
    val key: String,
    val matchId: String,
    val league: String,
    val home: String,
    val away: String,
    /** A piaccsoport kulcsa (1X2, DC, OU25, BTTS, COR, CRD). */
    val group: String,
    val label: String,
    val prob: Double,
    val quality: Int,
    val createdAt: Long,
    /** null = még nincs eldöntve */
    val result: Boolean? = null
) {
    val isSettled: Boolean get() = result != null
}

object AdvisorSettle {

    /**
     * Igaz, ha a tipp bejött. null, ha még nem dönthető el (pl. szöglet- vagy lapadat nélkül) vagy a kulcs ismeretlen.
     * [rec] a meccs szöglet- és lapadata, ha ismert.
     */
    fun evaluate(pickKey: String, homeGoals: Int, awayGoals: Int, rec: MatchStatRecord?): Boolean? {
        val parts = pickKey.split(":")
        if (parts.size < 2) return null
        return when (parts[0]) {
            "1X2" -> when (parts[1]) {
                "H" -> homeGoals > awayGoals
                "D" -> homeGoals == awayGoals
                "A" -> homeGoals < awayGoals
                else -> null
            }
            "DC" -> when (parts[1]) {
                "1X" -> homeGoals >= awayGoals
                "X2" -> homeGoals <= awayGoals
                "12" -> homeGoals != awayGoals
                else -> null
            }
            "OU25" -> when (parts[1]) {
                "O" -> homeGoals + awayGoals >= 3
                "U" -> homeGoals + awayGoals <= 2
                else -> null
            }
            "BTTS" -> when (parts[1]) {
                "Y" -> homeGoals > 0 && awayGoals > 0
                "N" -> !(homeGoals > 0 && awayGoals > 0)
                else -> null
            }
            "COR", "CRD" -> {
                val line = parts.getOrNull(2)?.toDoubleOrNull() ?: return null
                val value = (if (parts[0] == "COR") rec?.corners else rec?.cards) ?: return null
                when (parts[1]) {
                    "O" -> value > line
                    "U" -> value < line
                    else -> null
                }
            }
            else -> null
        }
    }
}

/** Egy valószínűségi sáv: hányszor jött be a tipp, a modell által mondott átlagos eséllyel szemben. */
data class BandStat(
    val label: String,
    val count: Int,
    val hits: Int,
    val avgProb: Double
) {
    val hitPercent: Double get() = if (count == 0) 0.0 else hits * 100.0 / count

    /** Pozitív: a valóságban jobban bejött, mint a modell várta; negatív: túl magabiztos volt. */
    val gapPoints: Double get() = hitPercent - avgProb * 100.0
}

data class GroupStat(val group: AdvisorGroup, val count: Int, val hits: Int) {
    val hitPercent: Double get() = if (count == 0) 0.0 else hits * 100.0 / count
}

object AdvisorStats {

    const val MIN_BAND_SAMPLES = 8

    private val BANDS = listOf(
        "50–60%" to (0.50 to 0.60),
        "60–70%" to (0.60 to 0.70),
        "70–80%" to (0.70 to 0.80),
        "80% felett" to (0.80 to 1.01)
    )

    /** Sávonkénti találati arány a lezárt tippekre (csak az adott csoportra, ha [group] meg van adva). */
    fun bands(entries: List<LoggedAdvisorPick>, group: AdvisorGroup? = null): List<BandStat> {
        val settled = entries.filter { it.isSettled && (group == null || it.group == group.key) }
        return BANDS.map { (label, range) ->
            val list = settled.filter { it.prob >= range.first && it.prob < range.second }
            BandStat(
                label = label,
                count = list.size,
                hits = list.count { it.result == true },
                avgProb = if (list.isEmpty()) 0.0 else list.map { it.prob }.average()
            )
        }
    }

    fun byGroup(entries: List<LoggedAdvisorPick>): List<GroupStat> {
        val settled = entries.filter { it.isSettled }
        return AdvisorGroup.values().map { g ->
            val list = settled.filter { it.group == g.key }
            GroupStat(g, list.size, list.count { it.result == true })
        }.filter { it.count > 0 }
    }

    /** A teljes találati arány (lezárt tippek). */
    fun overall(entries: List<LoggedAdvisorPick>): Pair<Int, Int> {
        val settled = entries.filter { it.isSettled }
        return settled.size to settled.count { it.result == true }
    }
}
