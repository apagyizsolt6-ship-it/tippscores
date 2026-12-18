package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.tippscores.data.local.AlbumStore
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.PitchEventKind
import com.example.tippscores.domain.AlbumCard
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.notifications.AppForeground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Méri, mennyi ideig nézted egy meccs élő képét, és ebből gyűjti a Meccsalbum kártyáit. */
object AlbumKeeper {
    private const val STEP_MS = 15_000L
    private val last = HashMap<String, Long>()
    private val gate = Mutex()

    /** Növekszik, ha változott egy kártya; az album ebből tudja, hogy újra kell olvasnia. */
    var version by mutableStateOf(0)
        private set

    private fun key(m: Match) = m.id + "|" + m.homeTeam

    /** Amíg az élő kép látszik, ez fut mellette. Két egyszerre nyitott nézet sem számol duplán. */
    suspend fun follow(context: Context, match: Match, watch: PitchWatch) {
        val key = key(match)
        while (true) {
            delay(STEP_MS)
            val frame = watch.result?.frame
            if (frame != null && AppForeground.inForeground) {
                val now = System.currentTimeMillis()
                val past = now - (last[key] ?: 0L)
                last[key] = now
                val seconds = if (past in 0..(STEP_MS * 3 / 2)) past.toInt() / 1000 else (STEP_MS / 1000).toInt()
                try {
                    save(context) { store ->
                        val old = store.get(key)
                        if (old?.finished == true) null
                        else {
                            val goals = frame.events.filter { it.kind == PitchEventKind.GOAL }
                                .joinToString(",") { "${it.minute}" + if (it.home) "h" else "a" }
                            (old ?: AlbumCard(
                                key, TeamNames.display(match.homeTeam), TeamNames.display(match.awayTeam), match.homeTeamId, match.awayTeamId,
                                match.homeTeamLogo, match.awayTeamLogo, match.leagueName, match.leagueCountry, now, 0, 0,
                                homeColor = frame.homeColor, awayColor = frame.awayColor
                            )).let {
                                it.copy(
                                    homeGoals = frame.homeGoals, awayGoals = frame.awayGoals, goals = goals,
                                    seconds = it.seconds + if (frame.finished) 0 else seconds, finished = frame.finished
                                )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("AlbumKeeper", e)
                }
                if (frame.finished) return
            }
        }
    }

    /** A közben véget ért meccsek végeredménye a listából. */
    suspend fun settle(context: Context, matches: List<Match>) {
        val done = matches.filter { ListFilter.isFinished(it) && it.homeScore != null && it.awayScore != null }
        if (done.isEmpty()) return
        gate.withLock {
            withContext(Dispatchers.IO) {
                val store = AlbumStore(context)
                done.forEach { m ->
                    val card = store.get(key(m))
                    if (card != null && !card.finished) {
                        store.put(card.copy(homeGoals = m.homeScore ?: 0, awayGoals = m.awayScore ?: 0, finished = true))
                    }
                }
            }
        }
        version++
    }

    private suspend fun save(context: Context, change: (AlbumStore) -> AlbumCard?) {
        gate.withLock {
            withContext(Dispatchers.IO) {
                val store = AlbumStore(context)
                change(store)?.let { store.put(it) }
            }
        }
        version++
    }
}
