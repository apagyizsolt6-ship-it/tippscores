package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.model.Match

/** Az „Új” stílus főoldala: mi kerül a Ma oldalra, és hogyan állnak a bajnokságok. */
object TodayPlan {
    const val LIVE_SHOWN = 6
    const val NEXT_SHOWN = 25

    class Day(
        val live: List<Match>, val liveTotal: Int,
        /** A saját (szelvényen lévő, kedvenc vagy követett) meccsek, amelyek még nem kezdődtek el. */
        val mine: List<Match>,
        val next: List<Match>, val nextTotal: Int,
        val done: List<Match>, val doneTotal: Int
    )

    /** „18:30” → percek éjfél óta; más állapotnál null. */
    fun minuteOf(status: String): Int? {
        val p = status.trim().split(":")
        if (p.size != 2 || p[1].length != 2) return null
        val h = p[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val m = p[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        return h * 60 + m
    }

    /**
     * Mi van még hátra. [midnight]: a megnyitott nap helyi éjfele, [now]: a mostani pillanat, [kickoff]: a pontos kezdés, ha ismert
     * (enélkül a kiírt óra:perc a megnyitott napra értendő).
     */
    class Clock(private val midnight: Long, private val now: Long, private val kickoff: (String) -> Long?) {
        fun at(m: Match): Long? = minuteOf(m.status)?.let { kickoff(m.id) ?: (midnight + it * 60_000L) }

        /** Nem él, nincs vége, nem marad el, és a kezdése még nem múlt el (a mostani perc még belefér). */
        fun isAhead(m: Match): Boolean = ListFilter.isUpcoming(m) && (at(m) ?: 0L) > now - 60_000L
    }

    /** Az időrendi lista: csak a hátralévő meccsek, a legközelebbi elöl. */
    fun ahead(matches: List<Match>, clock: Clock): List<Match> = matches.filter(clock::isAhead).sortedBy { clock.at(it) }

    fun day(matches: List<Match>, mine: (Match) -> Boolean, featured: (Match) -> Boolean, clock: Clock): Day {
        val live = matches.filter { it.isLive }.sortedWith(compareByDescending<Match> { mine(it) }.thenByDescending { featured(it) })
        val ahead = matches.filter { ListFilter.isUpcoming(it) && minuteOf(it.status) != null }.sortedBy { clock.at(it) }
        val own = ahead.filter(mine)
        val rest = ahead.filter { !mine(it) && clock.isAhead(it) }
        // Elöl a kiemelt bajnokságok; ha alig van ilyen, minden meccs jöhet
        val best = rest.filter(featured)
        val done = matches.filter { ListFilter.isFinished(it) && it.homeScore != null }
            .sortedWith(compareByDescending<Match> { mine(it) }.thenByDescending { featured(it) })
        return Day(
            live.take(LIVE_SHOWN), live.size, own, (if (best.size >= 5) best else rest).take(NEXT_SHOWN), own.size + rest.size, done.take(NEXT_SHOWN), done.size
        )
    }

    class Slips(val open: Int, val winning: Int, val playing: Int) {
        val title get() = "$open szelvényed van kint"
        val note get() = when {
            winning > 0 -> "$winning most nyerésre áll"
            playing > 0 -> "$playing élőben megy"
            else -> ""
        }
    }

    /** Nyerésre áll: legalább egy meccse megy, és minden eddig eldőlt vagy futó lába nyerő. */
    fun slips(open: List<Slip>, matches: List<Match>): Slips? {
        if (open.isEmpty()) return null
        val live = matches.filter { it.isLive && it.homeScore != null && it.awayScore != null }.associateBy { it.id }
        var winning = 0
        var playing = 0
        open.forEach { s ->
            val now = s.legs.filter { !it.voided }
            if (now.any { it.won == null && it.matchId in live }) {
                playing++
                val good = now.all { l ->
                    val m = live[l.matchId]
                    when {
                        l.won != null -> l.won == true
                        m == null -> true
                        else -> SlipLive.state(l.market, l.outcome, m.homeScore ?: 0, m.awayScore ?: 0, false).let { it == LegLive.WINNING || it == LegLive.WON }
                    }
                }
                if (good) winning++
            }
        }
        return Slips(open.size, winning, playing)
    }

    class League(val key: String, val name: String, val country: String, val matches: List<Match>, val open: Boolean)

    /** Bajnokságonként; [order]: a kisebb kerül előre. A kiemelt, az élő és a saját meccset tartalmazó bajnokság nyitva indul. */
    fun leagues(matches: List<Match>, key: (Match) -> String, order: (Match) -> Int, mine: (Match) -> Boolean, names: Comparator<String>): List<League> {
        val groups = matches.groupBy(key).map { (k, list) ->
            val first = list.first()
            order(first) to League(
                k, first.leagueName, first.leagueCountry, list.sortedBy { minuteOf(it.status) ?: if (it.isLive) -1 else 9999 },
                order(first) < 200 || list.any { mine(it) || it.isLive }
            )
        }
        return groups.sortedWith(compareBy<Pair<Int, League>> { it.first }.thenBy(names) { it.second.country + it.second.name }).map { it.second }
    }
}
