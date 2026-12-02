package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.OddsHistoryStore
import com.example.tippscores.data.local.OddsPoint
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.domain.ValueScan
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Szorzóesés-figyelő: ha az értékes tippek (vagy a kedvenc / követett meccsek 1X2 szorzói)
 * szorzója a korábbi mérésekhez képest jelentősen esett, értesítést küld. A gyors esés
 * többnyire azt jelzi, hogy a piac pénzt tett arra a kimenetelre.
 * Egy kimenetelről naponta legfeljebb egyszer jelez.
 */
object OddsDropAlerts {

    private const val PREFS = "tippscores_odds_drop"
    private const val NOTIFICATION_ID = 9810

    /** Legalább ekkora esés (10%) kell a jelzéshez. */
    private const val MIN_DROP = 0.10
    private const val MIN_ABS_DROP = 0.10
    private const val MIN_ODD = 1.30

    /** A viszonyítási pont legalább ennyi idős, de legfeljebb ennyi órás legyen. */
    private const val MIN_AGE_MS = 40 * 60 * 1000L
    private const val MAX_AGE_MS = 12 * 60 * 60 * 1000L
    private const val MAX_LINES = 5

    private data class Drop(
        val matchId: String,
        val key: String,
        val label: String,
        val before: Double,
        val now: Double
    )

    fun process(
        context: Context,
        matches: List<Match>,
        scan: ValueScan,
        currentOdds: List<Pair<String, OddsInfo>>,
        historyBefore: Map<String, List<OddsPoint>>
    ) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        val sent: MutableSet<String> =
            if (prefs.getString("day", "") == today) {
                HashSet(prefs.getStringSet("sent", emptySet()).orEmpty())
            } else {
                HashSet()
            }

        val now = System.currentTimeMillis()
        val byId = matches.associateBy { it.id }

        // Mit figyelünk: az értékes tippek kimenetelei + kedvenc / követett meccsek 1X2 szorzói
        val watched = HashMap<String, MutableSet<String>>()
        scan.tips.forEach { tip ->
            watched.getOrPut(tip.matchId) { HashSet() } += OddsHistoryStore.key(tip.market, tip.outcome)
        }
        val followedIds = matches
            .filter { it.isFavorite || it.isHomeTeamFollowed || it.isAwayTeamFollowed }
            .map { it.id }
            .toSet()

        val drops = mutableListOf<Drop>()

        for ((matchId, odds) in currentOdds) {
            if (odds.isLive) continue
            val snapshot = OddsHistoryStore.snapshotOf(odds)
            val history = historyBefore[matchId].orEmpty()
            if (history.isEmpty()) continue

            val keys = HashSet<String>(watched[matchId].orEmpty())
            if (matchId in followedIds) {
                snapshot.keys.filter { it.contains("1X2") }.forEach { keys += it }
            }
            if (keys.isEmpty()) continue

            // Viszonyítási pont: a legrégebbi (de legfeljebb 12 órás) mérés, amely legalább 40 perces
            val candidates = history.filter { now - it.at in MIN_AGE_MS..MAX_AGE_MS }

            for (key in keys) {
                val current = snapshot[key] ?: continue
                val reference = candidates.firstOrNull { it.odds.containsKey(key) }?.odds?.get(key) ?: continue
                if (reference <= 0.0 || current < MIN_ODD) continue

                val change = current / reference - 1.0
                if (change <= -MIN_DROP && reference - current >= MIN_ABS_DROP) {
                    val id = "$matchId|$key"
                    if (id in sent) continue
                    drops += Drop(matchId, key, labelOf(key, byId[matchId]), reference, current)
                }
            }
        }

        if (drops.isEmpty()) return

        val top = drops.sortedBy { it.now / it.before }.take(MAX_LINES)
        val title = if (top.size == 1) "📉 Esik a szorzó" else "📉 ${drops.size} szorzó esik"
        val text = top.joinToString("\n") { d ->
            val match = byId[d.matchId]
            val name = if (match != null) "${match.homeTeam} – ${match.awayTeam}" else "Meccs"
            "• $name: ${d.label} " +
                String.format(Locale.US, "%.2f → %.2f", d.before, d.now) +
                " (${Math.round((d.now / d.before - 1.0) * 100)}%)"
        }

        NotificationHelper.showReminderNotification(app, NOTIFICATION_ID, title, text)

        drops.forEach { sent += "${it.matchId}|${it.key}" }
        prefs.edit()
            .putString("day", today)
            .putStringSet("sent", sent)
            .apply()
    }

    /** "1X2|Hazai" → "Hazai győzelem" stb. */
    private fun labelOf(key: String, match: Match?): String {
        val market = key.substringBefore('|')
        val outcome = key.substringAfter('|')
        return when {
            market.contains("1X2") -> when (outcome) {
                "Hazai" -> (match?.homeTeam ?: "Hazai") + " nyer"
                "Vendég" -> (match?.awayTeam ?: "Vendég") + " nyer"
                else -> "Döntetlen"
            }
            market.contains("Gólok") -> "Gólok: $outcome"
            else -> "Mindkét csapat szerez gólt: $outcome"
        }
    }
}
