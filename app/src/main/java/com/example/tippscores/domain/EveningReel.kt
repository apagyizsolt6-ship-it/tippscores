package com.example.tippscores.domain

import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchEvent

/** Az Esti összefoglaló forgatókönyve: az este góljai és érdekességei egymás után, nagyjából másfél percben. */
object EveningReel {
    class Game(
        val match: Match, val home: String, val away: String, val homeGoals: Int, val awayGoals: Int,
        val goals: List<ShowGoal>, val mine: Boolean
    )

    sealed class Part(val seconds: Float) {
        class Opening(val title: String, val line: String) : Part(4.6f)
        class Score(val game: Game) : Part(3.4f)
        class Goal(val game: Game, val goal: ShowGoal) : Part(6f)
        class Fact(val title: String, val text: String, val game: Game) : Part(5.2f)
        class Closing(val line: String) : Part(5f)
    }

    private val TYPES = setOf("Gól", "Öngól", "Tizenegyes gól")

    /** A gólok sorban az állással. Üres, ha az eseménylista nem adja ki a végeredményt. */
    fun goals(match: Match, events: List<MatchEvent>): List<ShowGoal> {
        val h = match.homeScore ?: return emptyList()
        val a = match.awayScore ?: return emptyList()
        fun same(x: String, y: String) = x.trim().equals(y.trim(), ignoreCase = true)
        val list = events.filter { it.type in TYPES && it.detail?.contains("törölve") != true }.mapNotNull { e ->
            val home = when {
                same(e.team, match.homeTeam) -> true
                same(e.team, match.awayTeam) -> false
                else -> return@mapNotNull null
            }
            val parts = Regex("(\\d+)(?:\\+(\\d+))?").find(e.minute) ?: return@mapNotNull null
            val extra = parts.groupValues[2].toIntOrNull() ?: 0
            Triple(home, parts.groupValues[1].toInt() to extra, e)
        }.sortedWith(compareBy({ it.second.first }, { it.second.second }))
        if (list.count { it.first } != h || list.count { !it.first } != a) return emptyList()
        var hg = 0
        var ag = 0
        return list.map { (home, at, e) ->
            if (home) hg++ else ag++
            ShowGoal(
                home, at.first, hg, ag, e.player.trim().takeIf { it.isNotEmpty() && it != "Ismeretlen játékos" },
                null, e.type == "Öngól", e.type == "Tizenegyes gól"
            )
        }
    }

    /** Mennyire fontos a gól: a vezetés megszerzése, az egyenlítés és a késői gól ér a legtöbbet. */
    fun value(g: ShowGoal): Float {
        val before = (g.homeGoals - if (g.home) 1 else 0) - (g.awayGoals - if (g.home) 0 else 1)
        val after = g.homeGoals - g.awayGoals
        val turn = if (after == 0) 1f else if (before == 0) 0.9f else 0.2f
        return turn + (g.minute ?: 0) / 90f
    }

    /** A műsor. [games] fontossági sorrendben jön; összesen legfeljebb [most] gól fér bele, meccsenként három. */
    fun build(games: List<Game>, most: Int = 9): List<Part> {
        if (games.isEmpty()) return emptyList()
        val picked = games.flatMap { g -> g.goals.sortedByDescending { value(it) }.take(3).map { g to it } }
            .sortedByDescending { (g, goal) -> value(goal) + if (g.mine) 0.8f else 0f }.take(most)
            .map { it.second }.toSet()
        val all = games.sumOf { it.homeGoals + it.awayGoals }
        val out = ArrayList<Part>()
        out += Part.Opening("Esti összefoglaló", "${games.size} meccs, $all gól")
        games.forEach { g ->
            out += Part.Score(g)
            g.goals.filter { it in picked }.forEach { out += Part.Goal(g, it) }
        }
        out += facts(games)
        out += Part.Closing(closing(games, all))
        return out
    }

    /** Legfeljebb három érdekesség, mindegyik más meccsről. */
    fun facts(games: List<Game>): List<Part.Fact> {
        val out = ArrayList<Part.Fact>()
        fun free(g: Game) = out.none { it.game === g }
        games.mapNotNull { g -> comeback(g)?.let { g to it } }.maxByOrNull { it.second.first }?.let { (g, c) ->
            val drew = g.homeGoals == g.awayGoals
            val team = if (c.second) g.home else g.away
            out += Part.Fact("Az este fordulata", if (drew) "$team ${c.first} gólos hátrányból mentett pontot" else "$team hátrányból fordított", g)
        }
        games.filter { free(it) && it.homeGoals + it.awayGoals >= 4 }.maxByOrNull { it.homeGoals + it.awayGoals }?.let {
            out += Part.Fact("Gólzápor", "${it.homeGoals + it.awayGoals} gól egyetlen meccsen", it)
        }
        games.filter { free(it) }.mapNotNull { g -> g.goals.lastOrNull { (it.minute ?: 0) >= 86 }?.let { g to it } }
            .maxByOrNull { it.second.minute ?: 0 }?.let { (g, goal) ->
                val who = goal.player?.let { ShowGoal.shortName(it) } ?: if (goal.home) g.home else g.away
                out += Part.Fact("Az utolsó pillanatban", "$who a ${goal.minute}. percben", g)
            }
        return out
    }

    /** A legnagyobb hátrány, ahonnan a csapat nyert, vagy legalább kettőről döntetlent ért el; és hogy a hazai-e. */
    private fun comeback(g: Game): Pair<Int, Boolean>? {
        val low = g.goals.minOfOrNull { it.homeGoals - it.awayGoals } ?: return null
        val high = g.goals.maxOf { it.homeGoals - it.awayGoals }
        return when {
            g.homeGoals > g.awayGoals && low < 0 -> -low to true
            g.homeGoals < g.awayGoals && high > 0 -> high to false
            g.homeGoals == g.awayGoals && low <= -2 -> -low to true
            g.homeGoals == g.awayGoals && high >= 2 -> high to false
            else -> null
        }
    }

    private fun closing(games: List<Game>, all: Int): String {
        val average = String.format(java.util.Locale("hu", "HU"), "%.1f", all / games.size.toFloat())
        return if (games.size > 1) "Meccsenként $average gól esett. Jó éjszakát!" else "Jó éjszakát!"
    }

    /** A bemondó szövege. */
    fun speech(p: Part): String = when (p) {
        is Part.Opening -> "Esti összefoglaló. ${p.line}."
        is Part.Score -> "${p.game.home}, ${p.game.away}: ${p.game.homeGoals}, ${p.game.awayGoals}."
        is Part.Goal -> {
            val who = p.goal.player ?: if (p.goal.home) p.game.home else p.game.away
            (p.goal.minute?.let { "A $it. percben " } ?: "") + (if (p.goal.own) "öngól, " else "gól, ") + who + "."
        }
        is Part.Fact -> "${p.title}. ${p.text}."
        is Part.Closing -> p.line
    }
}
