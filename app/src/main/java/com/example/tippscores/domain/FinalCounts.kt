package com.example.tippscores.domain

/**
 * A lefújás után a statisztika még változhat, ezért egy szám csak akkor végleges, ha két, legalább öt perces különbséggel
 * kért válasz egyezik, vagy a kezdés óta már bőven eltelt az idő.
 */
class FinalCounts {
    private class Seen(val rec: MatchStatRecord, val at: Long)

    private val seen = HashMap<String, Seen>()

    /** Igaz, ha a meccshez már jött egy szám, és a megerősítésére várunk. */
    @Synchronized
    fun waiting(matchId: String): Boolean = seen.containsKey(matchId)

    /** A végleges rekord, vagy null, ha még meg kell erősíteni. */
    @Synchronized
    fun offer(rec: MatchStatRecord, now: Long, kickoff: Long?): MatchStatRecord? {
        val old = seen[rec.matchId]
        val sure = kickoff != null && now - kickoff >= LATE_MS
        if (sure || (old != null && same(old.rec, rec) && now - old.at >= CONFIRM_MS)) {
            seen.remove(rec.matchId)
            return rec
        }
        if (old == null || !same(old.rec, rec)) seen[rec.matchId] = Seen(rec, now)
        return null
    }

    private fun same(a: MatchStatRecord, b: MatchStatRecord): Boolean =
        a.homeCorners == b.homeCorners && a.awayCorners == b.awayCorners && a.homeYellow == b.homeYellow && a.awayYellow == b.awayYellow &&
            a.homeRed == b.homeRed && a.awayRed == b.awayRed && a.htHome == b.htHome && a.htAway == b.htAway && a.facts == b.facts

    companion object {
        const val CONFIRM_MS = 5 * 60_000L
        const val LATE_MS = 180 * 60_000L
    }
}
