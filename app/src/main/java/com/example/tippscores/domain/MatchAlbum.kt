package com.example.tippscores.domain

/** Egy végignézett meccs kártyája a Meccsalbumban. */
data class AlbumCard(
    val key: String,
    val home: String, val away: String,
    val homeId: String?, val awayId: String?,
    val homeLogo: String, val awayLogo: String,
    val league: String, val country: String,
    /** Az első megnézés ideje. */
    val at: Long,
    val homeGoals: Int, val awayGoals: Int,
    /** Gólok: perc, hazai-e, egyszerű alakban ("14h,67a"). */
    val goals: String = "",
    val homeColor: Int, val awayColor: Int,
    /** Ennyit nézted az élő képet. */
    val seconds: Int = 0,
    val finished: Boolean = false
) {
    val tier: Tier? get() = Tier.of(seconds)

    val goalList: List<Pair<Int, Boolean>> get() = goals.split(",").mapNotNull { g ->
        g.dropLast(1).toIntOrNull()?.let { it to g.endsWith("h") }
    }

    enum class Tier(val label: String, val minutes: Int) {
        BRONZE("Bronz", 10), SILVER("Ezüst", 30), GOLD("Arany", 60);

        companion object {
            fun of(seconds: Int): Tier? = values().lastOrNull { seconds >= it.minutes * 60 }
        }
    }
}

/** Az album számai: évad, összegzés, jelvények. */
object MatchAlbum {
    /** A szezon kezdőéve egy (év, hónap 1–12) alapján: júliustól az új évad. */
    fun season(year: Int, month: Int): Int = if (month >= 7) year else year - 1

    fun seasonName(start: Int) = "$start/${((start + 1) % 100).toString().padStart(2, '0')}"

    class Summary(val matches: Int, val goals: Int, val minutes: Int, val teams: Int, val leagues: Int, val favorite: String?)

    fun summary(cards: List<AlbumCard>): Summary {
        val teams = cards.flatMap { listOf(it.home, it.away) }.groupingBy { it }.eachCount()
        val top = teams.maxByOrNull { it.value }?.takeIf { it.value > 1 }
        return Summary(
            cards.size, cards.sumOf { it.homeGoals + it.awayGoals }, cards.sumOf { it.seconds } / 60,
            teams.size, cards.map { it.country + "|" + it.league }.distinct().size, top?.let { "${it.key} (${it.value} meccs)" }
        )
    }

    /** [have] / [need]: hol tart a jelvény. */
    class Badge(val name: String, val text: String, val have: Int, val need: Int) {
        val done get() = have >= need
    }

    fun badges(cards: List<AlbumCard>): List<Badge> {
        val s = summary(cards)
        fun has(test: (AlbumCard) -> Boolean) = if (cards.any(test)) 1 else 0
        return listOf(
            Badge("Gólzápor", "Láttál egy legalább hatgólos meccset", has { it.homeGoals + it.awayGoals >= 6 }, 1),
            Badge("Türelmes néző", "Kitartottál egy 0 : 0 mellett", has { it.finished && it.homeGoals + it.awayGoals == 0 && it.tier != null }, 1),
            Badge("Utolsó perc", "Láttál gólt a 90. percben vagy utána", has { c -> c.goalList.any { it.first >= 90 } }, 1),
            Badge("Világjáró", "Meccsek öt különböző bajnokságból", s.leagues, 5),
            Badge("Csapatgyűjtő", "Húsz különböző csapat az albumban", s.teams, 20),
            Badge("Aranysorozat", "Öt aranykártya", cards.count { it.tier == AlbumCard.Tier.GOLD }, 5),
            Badge("Törzsszurkoló", "Ugyanaz a csapat ötször",
                cards.flatMap { listOf(it.home, it.away) }.groupingBy { it }.eachCount().values.maxOrNull() ?: 0, 5)
        )
    }
}
