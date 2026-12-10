package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.PinnedMatchStore
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.SlipLive
import java.util.Locale

/**
 * A „Nálam” meccsek (nyitott szelvényen vagy kitűzve) felismerése egy értesítés szövegéből,
 * hogy a gól-értesítésben látszódjon, mit jelent az adott gól a szelvényednek.
 */
object MyMatches {

    /** Egy nyitott szelvény-láb rövid szövege: „Hazai @2.10”. */
    fun legText(leg: SlipLeg): String = leg.outcome + " @" + String.format(Locale.US, "%.2f", leg.odd)

    /** A szövegben szereplő csapat(ok) nyitott szelvény-lábai; üres, ha a szöveg egyik csapatot sem említi. */
    fun legsIn(text: String, openLegs: List<SlipLeg>): List<SlipLeg> {
        val low = text.lowercase()
        return openLegs.filter { leg ->
            (leg.homeTeam.isNotBlank() && low.contains(leg.homeTeam.lowercase())) ||
                (leg.awayTeam.isNotBlank() && low.contains(leg.awayTeam.lowercase()))
        }
    }

    /** True, ha a szöveg egy kitűzött meccs valamelyik csapatát említi. */
    fun pinnedIn(text: String, pinned: List<Pair<String, String>>): Boolean {
        val low = text.lowercase()
        return pinned.any { (home, away) ->
            (home.isNotBlank() && low.contains(home.lowercase())) ||
                (away.isNotBlank() && low.contains(away.lowercase()))
        }
    }

    /**
     * Az esemény fajtája, ha a meccs a nyitott szelvényeden szerepel: jó hír, rossz hír vagy semleges.
     * Gólnál / visszavont gólnál a szövegben lévő állásból megnézi a szelvény érintett lábait:
     * ha valamelyik vesztésre áll vagy elbukott, rossz hír; ha mind nyerésre áll vagy bejött, jó hír.
     * Más esemény (pl. piros lap) vagy ismeretlen irány: SLIP. Ha a meccs nincs a szelvényeden: [fallback].
     */
    fun kindFor(context: Context, title: String, text: String, fallback: EventKind): EventKind {
        return try {
            val relevant = title.contains("⚽") || title.contains("🟥") || title.contains("❌")
            if (!relevant) return fallback
            val open = SlipStore(context).slips().filter { it.status == SlipStatus.OPEN }
            val legs = open.flatMap { slip -> legsIn(text, slip.legs.filter { it.won == null }) }
            if (legs.isEmpty()) return fallback
            if (!title.contains("⚽") && !title.contains("❌")) return EventKind.SLIP

            val m = SCORE.find(text) ?: return EventKind.SLIP
            val h = m.groupValues[1].toIntOrNull() ?: return EventKind.SLIP
            val a = m.groupValues[2].toIntOrNull() ?: return EventKind.SLIP
            val states = legs.mapNotNull { SlipLive.state(it.market, it.outcome, h, a, false, null) }
            when {
                states.isEmpty() -> EventKind.SLIP
                states.any { it == LegLive.LOST || it == LegLive.LOSING } -> EventKind.SLIP_BAD
                states.all { it == LegLive.WON || it == LegLive.WINNING } -> EventKind.SLIP_GOOD
                else -> EventKind.SLIP
            }
        } catch (e: Exception) {
            AppLog.warn("MyMatches", e)
            fallback
        }
    }

    private val SCORE = Regex("(\\d+)\\s*[-–]\\s*(\\d+)")

    /** Az értesítés kiegészítése, ha a meccs nálad van; null, ha nem. */
    fun note(context: Context, text: String): String? {
        return try {
            val open = SlipStore(context).slips().filter { it.status == SlipStatus.OPEN }
            val lines = ArrayList<String>()
            for (slip in open) {
                val here = legsIn(text, slip.legs.filter { it.won == null }).distinctBy { it.matchId + it.outcome }
                if (here.isEmpty()) continue
                val good = slip.legs.count { it.won == true }
                val total = slip.legs.size
                val tail = if (total > 1) " · $good/$total láb már jó" else ""
                lines.add(here.take(2).joinToString(", ") { legText(it) } + tail)
            }
            if (lines.isNotEmpty()) {
                "🎟 Szelvényeden: " + lines.take(3).joinToString(" | ")
            } else {
                val pinned = PinnedMatchStore(context).all().map { it.homeTeam to it.awayTeam }
                if (pinnedIn(text, pinned)) "📌 Kitűzött meccsed" else null
            }
        } catch (e: Exception) {
            AppLog.warn("MyMatches", e)
            null
        }
    }
}
