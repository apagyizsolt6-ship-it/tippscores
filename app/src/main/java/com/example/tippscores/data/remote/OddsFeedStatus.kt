package com.example.tippscores.data.remote

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * A StatPal szorzó-feed (leagues/{id}/odds/prematch) állapota az utolsó keresés alatt.
 * Ebből látszik, hogy a hiányzó szorzók oka a szolgáltatónál (üres / régi / hibás feed)
 * vagy a meccsek hiányában keresendő.
 */
object OddsFeedStatus {

    private val okLeagues = HashSet<String>()
    private val emptyLeagues = HashSet<String>()
    private val errorLeagues = HashSet<String>()
    private val notInFeed = HashSet<String>()
    private val noMarkets = HashSet<String>()

    @Volatile
    var newestUpdatedMillis: Long = 0L
        private set

    @Volatile
    var lastError: String? = null
        private set

    @Synchronized
    fun reset() {
        okLeagues.clear()
        emptyLeagues.clear()
        errorLeagues.clear()
        notInFeed.clear()
        noMarkets.clear()
        newestUpdatedMillis = 0L
        lastError = null
    }

    @Synchronized
    fun leagueOk(leagueId: String, updatedRaw: String?) {
        okLeagues.add(leagueId)
        FeedStatus.parseTime(updatedRaw)?.let {
            if (it > newestUpdatedMillis) newestUpdatedMillis = it
        }
    }

    @Synchronized
    fun leagueEmpty(leagueId: String) {
        emptyLeagues.add(leagueId)
    }

    @Synchronized
    fun leagueError(leagueId: String, e: Exception) {
        errorLeagues.add(leagueId)
        val code = (e as? retrofit2.HttpException)?.code()
        lastError = if (code != null) "HTTP $code" else (e.message ?: e.javaClass.simpleName)
    }

    /** Egy korábban hibás bajnokság (a gyorsítótárazott hiba miatt nem kérdeztük újra). */
    @Synchronized
    fun leagueFailedCached(leagueId: String) {
        errorLeagues.add(leagueId)
    }

    @Synchronized
    fun matchNotInFeed(matchId: String) {
        notInFeed.add(matchId)
    }

    @Synchronized
    fun matchNoMarkets(matchId: String) {
        noMarkets.add(matchId)
    }

    /** A hibás, illetve üres feedű bajnokságok azonosítói (diagnosztikához). */
    @Synchronized
    fun problemLeagues(): Pair<List<String>, List<String>> =
        errorLeagues.sorted() to emptyLeagues.sorted()

    @Synchronized
    fun okCount(): Int = okLeagues.size

    /** Hány bajnokságnál volt használható, üres illetve hibás a szorzó-feed. */
    @Synchronized
    fun summary(now: Long = System.currentTimeMillis()): String? {
        if (okLeagues.isEmpty() && emptyLeagues.isEmpty() && errorLeagues.isEmpty()) return null

        val sb = StringBuilder()
        sb.append("Szorzó-feed: ${okLeagues.size} bajnokságnál van adat, ${emptyLeagues.size} üres, ${errorLeagues.size} hibás.")

        if (newestUpdatedMillis > 0) {
            val f = SimpleDateFormat("MM.dd. HH:mm", Locale.getDefault())
            f.timeZone = TimeZone.getTimeZone("UTC")
            val ageHours = (now - newestUpdatedMillis) / 3_600_000L
            sb.append(" Legfrissebb adat: ${f.format(java.util.Date(newestUpdatedMillis))} UTC")
            if (ageHours >= 3) sb.append(" ⚠ (${ageHours} órája nem frissült)")
            sb.append(".")
        }
        if (notInFeed.isNotEmpty() || noMarkets.isNotEmpty()) {
            sb.append(" A feedben nem szereplő meccs: ${notInFeed.size}, használható piac nélkül: ${noMarkets.size}.")
        }
        lastError?.let { sb.append(" Utolsó hiba: $it.") }
        return sb.toString()
    }
}
