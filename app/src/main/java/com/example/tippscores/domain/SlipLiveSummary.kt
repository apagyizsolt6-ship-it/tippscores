package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip

/** Egy meccs élő állása a követéshez. */
data class LiveScore(
    val home: Int,
    val away: Int,
    val finished: Boolean,
    /** A feed szerinti állapot (perc, "HT", "FT"). */
    val status: String = "",
    /** Épp fut-e (percet vagy félidőt jelez). */
    val live: Boolean = false
)

/** Egy nyitott szelvény élő összefoglalója az értesítéshez. */
data class SlipLiveView(
    val title: String,
    val headline: String,
    val lines: List<String>,
    val anyLive: Boolean
)

/**
 * Élő szelvénykövetés: a láb lehet véglegesen nyert / bukott (✅ / ❌), jelenleg nyerésre / vesztésre
 * álló (🟢 / 🔴) vagy még várakozó (⏳). A szám-összefoglaló és a lábankénti sorok az értesítésbe kerülnek.
 */
object SlipLiveSummary {

    private enum class State { WON, LOST, WINNING, LOSING, WAITING }

    fun build(slip: Slip, scores: Map<String, LiveScore>): SlipLiveView {
        var won = 0
        var lost = 0
        var winning = 0
        var losing = 0
        var waiting = 0
        var anyLive = false
        val lostFlags = mutableListOf<Boolean>()
        val lines = mutableListOf<String>()

        slip.legs.forEachIndexed { index, leg ->
            val score = scores[leg.matchId]
            val state: State
            var detail = ""

            when {
                leg.won == true -> {
                    state = State.WON
                    detail = leg.score?.let { " ($it)" }.orEmpty()
                }
                leg.won == false -> {
                    state = State.LOST
                    detail = leg.score?.let { " ($it)" }.orEmpty()
                }
                score == null -> {
                    state = State.WAITING
                    detail = " (nincs élő adat)"
                }
                else -> {
                    val live = SlipLive.state(leg.market, leg.outcome, score.home, score.away, score.finished, LiveCountsCache.get(leg.matchId))
                    state = when (live) {
                        LegLive.WON -> State.WON
                        LegLive.LOST -> State.LOST
                        LegLive.WINNING -> State.WINNING
                        LegLive.LOSING -> if (!score.finished && CountTracks.open(leg.market, leg.outcome, leg.homeTeam, leg.awayTeam, score.home, score.away, LiveCountsCache.get(leg.matchId), score.status)) State.WAITING else State.LOSING
                        null -> State.WAITING
                    }
                    if (score.live) anyLive = true
                    val time = when {
                        score.finished -> "vége"
                        score.status.isNotBlank() -> score.status.let { if (it.firstOrNull()?.isDigit() == true) "$it'" else it }
                        else -> ""
                    }
                    detail = " (${score.home}–${score.away}" + (if (time.isNotEmpty()) ", $time" else "") + ")"
                }
            }

            when (state) {
                State.WON -> won++
                State.LOST -> lost++
                State.WINNING -> winning++
                State.LOSING -> losing++
                State.WAITING -> waiting++
            }
            lostFlags += (state == State.LOST)

            val icon = when (state) {
                State.WON -> "✅"
                State.LOST -> "❌"
                State.WINNING -> "🟢"
                State.LOSING -> "🔴"
                State.WAITING -> "⏳"
            }
            lines += "$icon ${index + 1}. ${leg.homeTeam} – ${leg.awayTeam}: ${leg.label}$detail"
        }

        val parts = mutableListOf<String>()
        if (won > 0) parts += "$won bejött"
        if (winning > 0) parts += "$winning nyerésre áll"
        if (losing > 0) parts += "$losing vesztésre áll"
        if (lost > 0) parts += "$lost bukott"
        if (waiting > 0) parts += "$waiting vár"

        val head = StringBuilder(parts.joinToString(" • "))
        val title = "🧾 " + (slip.system ?: "Kombi") + " #" + slip.id.takeLast(5).uppercase()
        if (slip.isSystem) {
            val alive = SystemBets.aliveBets(lostFlags, slip.systemSizes, slip.bankerMask)
            head.append(" — életben: $alive/${slip.betCount} fogadás")
        } else if (lost == 0 && losing == 0 && slip.legs.isNotEmpty()) {
            head.append(" — mind nyerésre áll")
        } else if (lost > 0) {
            head.append(" — elbukott")
        }

        return SlipLiveView(title = title, headline = head.toString(), lines = lines, anyLive = anyLive)
    }
}
