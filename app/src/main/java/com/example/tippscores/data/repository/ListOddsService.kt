package com.example.tippscores.data.repository

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.OddsMove
import com.example.tippscores.domain.OddsMoves
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** A meccslista sorában mutatott 1 / X / 2 szorzók. */
data class ListOdds(val home: Double, val draw: Double, val away: Double) {
    /** A legkisebb szorzó (a favorit) sorszáma: 0 = hazai, 1 = döntetlen, 2 = vendég. */
    val favourite: Int
        get() = when (minOf(home, draw, away)) {
            home -> 0
            draw -> 1
            else -> 2
        }

    /** A három szorzóból számolt, árrés nélküli valószínűségek (hazai, döntetlen, vendég). */
    fun fairProbabilities(): Triple<Double, Double, Double> {
        val h = 1.0 / home
        val d = 1.0 / draw
        val a = 1.0 / away
        val sum = h + d + a
        return Triple(h / sum, d / sum, a / sum)
    }
}

object ListOddsParser {

    /** A mérkőzés kimenetele (1X2) piac legjobb szorzói; null, ha nincs teljes hármas. */
    fun fromOddsInfo(info: OddsInfo?): ListOdds? {
        val market = info?.markets?.firstOrNull { it.title.contains("1X2") } ?: return null
        fun best(label: String): Double? =
            market.outcomes.firstOrNull { it.label == label }?.best?.takeIf { it > 1.0 }
        return build(best("Hazai"), best("Döntetlen"), best("Vendég"))
    }

    /** Egy tárolt pillanatfelvételből ("piac|kimenetel" -> szorzó). */
    fun fromHistory(snapshot: Map<String, Double>): ListOdds? {
        fun find(outcome: String): Double? =
            snapshot.entries.firstOrNull { it.key.contains("1X2") && it.key.endsWith("|$outcome") }
                ?.value?.takeIf { it > 1.0 }
        return build(find("Hazai"), find("Döntetlen"), find("Vendég"))
    }

    private fun build(h: Double?, d: Double?, a: Double?): ListOdds? =
        if (h != null && d != null && a != null) ListOdds(h, d, a) else null
}

/**
 * A listában mutatott szorzók forrása. Először a már tárolt szorzótörténetből tölt (nincs API-hívás),
 * utána a még hiányzó bajnokságokat tölti be egyesével: a StatPal egy bajnokság összes közelgő
 * meccsének szorzóit egy kéréssel adja, és bajnokságonként 15 percig nem kérdezzük újra.
 */
object ListOddsService {

    private const val TTL_MS = 15 * 60 * 1000L

    private val odds = HashMap<String, ListOdds>()
    private val leagueLoadedAt = HashMap<String, Long>()

    /** Az első látott szorzók (a tárolt szorzótörténet első pontja): ehhez képest mutatjuk a mozgást. */
    private val baseline = HashMap<String, ListOdds>()
    private var repo: PreviewRepository? = null

    /** Változáskor nő: a Compose ennek olvasásával frissíti a sorokat. */
    var version by mutableStateOf(0)
        private set

    fun get(matchId: String): ListOdds? = odds[matchId]

    /** A szorzó mozgása az első látott értékhez képest; null, ha nincs érdemi változás. */
    fun move(matchId: String): OddsMove? = OddsMoves.between(baseline[matchId], odds[matchId])

    /** Tárolt szorzótörténetből tölt, API-hívás nélkül. */
    fun seed(context: Context, matches: List<Match>) {
        val needed = matches.filter { ListFilter.isUpcoming(it) && (it.id !in odds || it.id !in baseline) }
        if (needed.isEmpty()) return
        val history = try {
            OddsHistoryStore.all(context)
        } catch (_: Exception) {
            return
        }
        var changed = false
        needed.forEach { m ->
            val points = history[m.id].orEmpty()
            if (m.id !in baseline) {
                points.firstOrNull()?.odds?.let { ListOddsParser.fromHistory(it) }?.let {
                    baseline[m.id] = it
                    changed = true
                }
            }
            if (m.id !in odds) {
                points.lastOrNull()?.odds?.let { ListOddsParser.fromHistory(it) }?.let {
                    odds[m.id] = it
                    changed = true
                }
            }
        }
        if (changed) version++
    }

    /** A hiányzó bajnokságok szorzóinak betöltése egyesével, legfeljebb [maxLeagues] bajnokság. */
    suspend fun load(context: Context, matches: List<Match>, maxLeagues: Int = 25) {
        val app = context.applicationContext
        val repository = repo ?: PreviewRepository { ApiPreferences(app).statpalApiKey }.also { repo = it }

        val groups = matches
            .filter { ListFilter.isUpcoming(it) && !it.leagueId.isNullOrBlank() }
            .groupBy { it.leagueId.orEmpty() }

        var requested = 0
        for ((leagueId, list) in groups) {
            if (requested >= maxLeagues) break
            val now = System.currentTimeMillis()
            if (now - (leagueLoadedAt[leagueId] ?: 0L) < TTL_MS) continue
            requested++

            var changed = false
            val recorded = ArrayList<Pair<String, OddsInfo>>()
            for (m in list) {
                val info = try {
                    ApiCallBreakdown.tag("Szorzók a meccslistán") {
                        repository.fetchPrematchOdds(m.id, leagueId, m.homeTeam, m.awayTeam)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (info != null) recorded.add(m.id to info)
                ListOddsParser.fromOddsInfo(info)?.let {
                    if (m.id !in baseline) baseline[m.id] = it
                    if (odds[m.id] != it) {
                        odds[m.id] = it
                        changed = true
                    }
                }
            }
            // A szorzómozgás-napló is gyarapszik (egyetlen mentés bajnokságonként)
            try {
                OddsHistoryStore.recordAll(app, recorded)
            } catch (_: Exception) {
            }
            leagueLoadedAt[leagueId] = System.currentTimeMillis()
            if (changed) version++
            delay(250)
        }
    }
}
