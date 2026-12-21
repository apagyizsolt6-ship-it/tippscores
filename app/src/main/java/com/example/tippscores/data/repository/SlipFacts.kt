package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.KickoffClock
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.MatchStatRecord
import com.example.tippscores.domain.TeamStatPriors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A nyitott szelvények befejezett meccseihez tartozó adatok (gólok percre, szabálytalanság, szöglet, lap). Bajnokságonként és
 * naponként egy kérés; ami még nem érkezett meg, azt legkorábban negyedóra múlva kéri újra.
 */
object SlipFacts {
    private const val RETRY_MS = 15 * 60_000L
    /** Az első szám után ennyi idővel kéri újra, hogy megerősítse. */
    private const val CONFIRM_MS = 5 * 60_000L + 5_000L
    private const val MAX_CALLS = 4
    private const val MAX_TRIES = 12
    private val records = ConcurrentHashMap<String, MatchStatRecord>()
    private val asked = ConcurrentHashMap<String, Long>()
    private val tries = ConcurrentHashMap<String, Int>()
    private val final = com.example.tippscores.domain.FinalCounts()

    /** A legteljesebb ismert rekord a meccsről. */
    fun get(matchId: String): MatchStatRecord? = com.example.tippscores.domain.RecordMax.of(
        records[matchId] ?: TeamStatPriors.recordFor(matchId)?.takeIf {
            // A frissen véget ért meccs letöltött száma még változhat: arra a megerősítés vonatkozik
            (KickoffClock.get(matchId) ?: 0L) + com.example.tippscores.domain.FinalCounts.LATE_MS <= System.currentTimeMillis()
        },
        // Amit a meccs élő lapja utoljára mutatott: a darabszám nem csökkenhet, így ennél kevesebb nem lehet a vége
        com.example.tippscores.domain.LiveCountsCache.get(matchId)?.takeIf { records.containsKey(matchId) || TeamStatPriors.recordFor(matchId) != null }
    )

    /** Igaz, ha a meccs minden nyitott tippje eldönthető a már meglévő adatból. */
    private fun enough(id: String, open: List<com.example.tippscores.data.local.SlipLeg>, m: Match): Boolean {
        val r = records[id] ?: return false
        val h = m.homeScore ?: return false
        val a = m.awayScore ?: return false
        return open.filter { it.matchId == id }.all { BetMarkets.evaluate(it.market, it.outcome, h, a, r) != null }
    }

    /** Letölti, ami a szelvények lezárásához hiányzik; a lefújás után késve érkező számokért többször is visszanéz. Igaz, ha jött új adat. */
    suspend fun collect(context: Context, store: SlipStore, matches: List<Match>): Boolean {
        // A már vesztes szelvény többi tippje is lezárul, hogy a mérleg piaconként pontos legyen
        val open = store.slips().filter { !it.isCashedOut }.flatMap { it.legs }.filter { it.won == null && !it.voided && BetMarkets.needsRecord(it.market, it.outcome) }
        val legs = open.map { it.matchId }.toSet()
        val now = System.currentTimeMillis()
        val due = matches.filter { it.id in legs && TipStore.isFinishedStatus(it.status) && !it.leagueId.isNullOrBlank() && (tries[it.id] ?: 0) < MAX_TRIES && now - (asked[it.id] ?: 0L) > (if (final.waiting(it.id)) CONFIRM_MS else RETRY_MS) && !enough(it.id, open, it) }
        val key = ApiPreferences(context).statpalApiKey.trim()
        if (due.isEmpty() || key.isEmpty() || ApiUsageStats.overBudget(context)) return false
        val day = SimpleDateFormat("dd.MM.yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val today = day.format(Date(now))
        var got = false
        due.groupBy { it.leagueId!!.trim() to (KickoffClock.get(it.id)?.let { at -> day.format(Date(at)) } ?: today) }.entries.take(MAX_CALLS).forEach { (at, list) ->
            list.forEach { asked[it.id] = now; tries[it.id] = (tries[it.id] ?: 0) + 1 }
            try {
                val fresh = withContext(Dispatchers.IO) {
                    ApiCallBreakdown.tag("Szelvény lezárása") { MatchDetailsRepository { key }.fetchLeagueStatRecords(at.first, at.second.takeIf { it != today }) }
                }.orEmpty().associateBy { it.matchId }
                list.forEach { m -> fresh[m.id]?.let { final.offer(it, System.currentTimeMillis(), KickoffClock.get(m.id)) }?.let { records[m.id] = com.example.tippscores.domain.RecordMax.of(records[m.id], it)!!; got = true } }
            } catch (e: CancellationException) {
                // A képernyő bezárása miatt maradt félbe, legközelebb azonnal újra kérhető
                list.forEach { asked.remove(it.id) }
                throw e
            } catch (e: Exception) {
                AppLog.warn("SlipFacts", e)
            }
        }
        return got
    }
}
