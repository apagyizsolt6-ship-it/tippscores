package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.PitchEventKind
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchStat
import kotlin.math.abs
import kotlin.math.min

/** A gólrobbanás időzítése: ferde sávok söpörnek végig a képen, középen a felirat, végül visszaadják a képet. */
object GoalBlastPlan {
    const val LENGTH_S = 4.4f

    /** Ennyi sáv megy egymás után; az utolsó a csapat színe, az takar. */
    const val BANDS = 4
    private const val STEP = 0.09f
    private const val SWEEP = 0.42f
    const val TITLE = 0.5f
    const val NAME = 0.95f
    const val TURN = 1.6f
    const val LEAVE = 3.5f

    fun out(v: Float): Float {
        val k = 1f - v.coerceIn(0f, 1f)
        return 1f - k * k * k * k
    }

    /** A sáv eleje és vége a szélesség arányában (balról jobbra söpör); ha a kettő egyenlő, nincs mit rajzolni. */
    fun band(i: Int, t: Float): Pair<Float, Float> {
        val head = -0.4f + 1.9f * out((t - i * STEP) / SWEEP)
        val tail = -0.4f + 1.9f * out((t - LEAVE - (BANDS - 1 - i) * STEP) / SWEEP)
        return tail to head
    }

    /** A felirat megjelenése 0–1, és az eltűnése 1–0. */
    fun show(from: Float, t: Float): Float = out((t - from) / 0.35f)
    fun fade(t: Float): Float = 1f - ((t - LEAVE) / 0.25f).coerceIn(0f, 1f)

    /** Az állás átfordulása 0–1. */
    fun turn(t: Float): Float = out((t - TURN) / 0.4f)
}

/** Meccs végi összefoglaló adatai. */
class MatchFinale(
    val homeGoals: Int, val awayGoals: Int,
    /** perc, hazai-e */
    val goals: List<Pair<Int, Boolean>>,
    val homeScorers: String, val awayScorers: String,
    val stats: List<PitchStat>,
    /** Nyertes és összes tipp ezen a meccsen; null, ha nem volt, vagy még nem dőlt el mind. */
    val tips: Pair<Int, Int>?
) {
    /** true = hazai győzelem, null = döntetlen. */
    val winner: Boolean? get() = if (homeGoals == awayGoals) null else homeGoals > awayGoals

    companion object {
        private val TYPES = setOf("Gól", "Öngól", "Tizenegyes gól")

        fun of(frame: PitchFrame, match: Match, events: List<MatchEvent>, slips: List<Slip>): MatchFinale {
            val goals = frame.events.filter { it.kind == PitchEventKind.GOAL }.map { it.minute to it.home }
            val (home, away) = scorers(frame, match, events)
            return MatchFinale(frame.homeGoals, frame.awayGoals, goals, home, away, frame.stats.take(4), tips(frame, match, slips))
        }

        /**
         * „Fodor 14., Halmai 67., 88.” csapatonként. Nevet csak akkor ír, ha a lista góljai csapatonként kiadják a
         * végeredményt; különben csak a perceket.
         */
        private fun scorers(frame: PitchFrame, match: Match, events: List<MatchEvent>): Pair<String, String> {
            val all = events.filter { it.type in TYPES && it.detail?.contains("törölve") != true }
            fun side(name: String) = all.filter { it.team.trim().equals(name.trim(), ignoreCase = true) }
            val home = side(match.homeTeam)
            val away = side(match.awayTeam)
            if (home.size == frame.homeGoals && away.size == frame.awayGoals) return line(home) to line(away)
            fun minutes(h: Boolean) = frame.events.filter { it.kind == PitchEventKind.GOAL && it.home == h }
                .joinToString(", ") { "${it.minute}." }
            return minutes(true) to minutes(false)
        }

        private fun line(goals: List<MatchEvent>): String {
            val byName = LinkedHashMap<String, MutableList<String>>()
            goals.forEach { g ->
                val full = g.player.trim().takeIf { it.isNotEmpty() && it != "Ismeretlen játékos" } ?: "gól"
                val name = ShowGoal.shortName(full) + if (g.type == "Öngól") " (öngól)" else ""
                val minute = Regex("\\d+(\\+\\d+)?").find(g.minute)?.value ?: return@forEach
                byName.getOrPut(name) { ArrayList() } += "$minute."
            }
            return byName.entries.joinToString(", ") { it.key + " " + it.value.joinToString(", ") }
        }

        private fun tips(frame: PitchFrame, match: Match, slips: List<Slip>): Pair<Int, Int>? {
            val legs = slips.filter { !it.isCashedOut }.flatMap { it.legs }
                .filter { it.matchId == match.id && !it.voided && LegMatch.compatible(it, match) }
                .distinctBy { it.market + "|" + it.outcome }
            val results = legs.map { leg ->
                leg.won ?: when (SlipLive.state(leg.market, leg.outcome, frame.homeGoals, frame.awayGoals, true, frame.record)) {
                    LegLive.WON -> true
                    LegLive.LOST -> false
                    else -> null
                }
            }
            return if (results.isEmpty() || results.any { it == null }) null else results.count { it == true } to results.size
        }
    }
}

/** Egy szelvény élő állása a „Szelvény élőben” nézethez. */
class SlipStage(val title: String, val lost: Boolean, val won: Boolean, val legs: List<Leg>) {
    enum class State { WON, LOST, LIVE, WAITING }

    class Leg(
        val leg: SlipLeg,
        val match: Match?,
        val state: State,
        /** „67'” , „Szünet”, „18:30”, „Vége” */
        val clock: String,
        /** Az állás vagy a számolt darab, pl. „2 : 1”. */
        val tracks: List<LivePitch.Track>,
        val note: String?,
        /** 0–1: mennyire van kész a tipp a felső láncban. */
        val part: Float
    )

    companion object {
        private val TIME = Regex("^\\d{1,2}:\\d{2}$")

        /** Van-e mit élőben nézni rajta. */
        fun hasLive(slip: Slip, matches: Map<String, Match>): Boolean =
            slip.status == SlipStatus.OPEN && slip.legs.any { it.won == null && matches[it.matchId]?.isLive == true }

        fun of(
            slip: Slip, matches: Map<String, Match>, chances: List<Double?>, needs: List<String?>,
            counts: (String) -> MatchStatRecord?
        ): SlipStage {
            val legs = slip.legs.mapIndexed { i, leg ->
                val m = matches[leg.matchId]?.takeIf { LegMatch.compatible(leg, it) }
                val h = m?.homeScore
                val a = m?.awayScore
                val done = m != null && ListFilter.isFinished(m)
                val rec = counts(leg.matchId)
                val live = if (m != null && (m.isLive || done) && h != null && a != null) {
                    SlipLive.state(leg.market, leg.outcome, h, a, done, rec)
                } else null
                val tracks = if (h != null && a != null && m != null && (m.isLive || done)) {
                    LivePitch.legTracks(leg, h, a, rec)
                } else emptyList()
                val state = when {
                    leg.won == true || leg.voided -> State.WON
                    leg.won == false -> State.LOST
                    live == LegLive.WON -> State.WON
                    live == LegLive.LOST -> State.LOST
                    // A darabszám nem csökkenhet: ami átlépte a vonalat, az már megvan
                    tracks.isNotEmpty() && tracks.all { it.state == LivePitch.TrackState.WON } -> State.WON
                    m != null && m.isLive -> State.LIVE
                    else -> State.WAITING
                }
                val chance = chances.getOrNull(i)
                val note = when {
                    leg.voided -> "Érvénytelen, 1,00-s szorzóval számít"
                    state == State.WON -> "Bejött"
                    state == State.LOST -> "Ez nem jött be"
                    state == State.LIVE -> {
                        val unknown = tracks.any { it.state == LivePitch.TrackState.UNKNOWN }
                        val minute = m?.status?.let { LiveModel.parseMinute(it) }
                        val ends = CountTracks.of(leg.market, leg.outcome, leg.homeTeam, leg.awayTeam, rec, minute)
                        listOfNotNull(
                            // A számláló sorában már ott van, hány kell még
                            needs.getOrNull(i)?.takeIf { tracks.isEmpty() || tracks.any { t -> t.value == null } },
                            ends.singleOrNull()?.end?.let { "ebben az ütemben a végére kb. $it" },
                            chance?.let { (if (unknown) "feladáskor az esély " else "esély ") + "${Math.round(it * 100)}%" }
                        ).joinToString(", ").ifEmpty { null }?.replaceFirstChar { it.uppercase() }
                    }
                    chance != null -> "Még nem kezdődött el, esély ${Math.round(chance * 100)}%"
                    else -> "Még nem kezdődött el"
                }
                val clock = when {
                    done || (leg.won != null && m == null) -> "Vége"
                    m == null -> ""
                    m.isLive || TIME.matches(m.status.trim()) -> m.status.trim()
                    else -> m.status.trim()
                }
                val part = when (state) {
                    State.WON -> 1f
                    State.LOST -> 1f
                    State.WAITING -> 0f
                    State.LIVE -> (chance ?: 0.5).toFloat().coerceIn(0.04f, 0.96f)
                }
                Leg(leg, m, state, clock, tracks, note, part)
            }
            val won = legs.count { it.state == State.WON }
            val lost = legs.count { it.state == State.LOST }
            val left = legs.size - won - lost
            val title = when {
                slip.isSystem -> "$won/${legs.size} bejött"
                lost > 0 -> "Ez most nem jött be"
                left == 0 -> "Mind bejött!"
                left == 1 -> "Már csak 1 kell"
                else -> "Még $left kell"
            }
            return SlipStage(title, lost > 0 && !slip.isSystem, left == 0 && lost == 0, legs)
        }
    }
}

/** Csapatszínek a címer árnyalatából (0–360), egymástól jól elváló párban. Ismeretlennél semleges szürke. */
object StudioColors {
    val UNKNOWN_HOME = 0xFF56636C.toInt()
    val UNKNOWN_AWAY = 0xFF39434A.toInt()

    fun pair(home: Float?, away: Float?): Pair<Int, Int> {
        val h = home?.let { strong(it) } ?: UNKNOWN_HOME
        if (away == null) return h to UNKNOWN_AWAY
        if (home != null) {
            val d = abs(home - away) % 360f
            // Hasonló árnyalatnál a vendég halvány, világos változatot kap
            if (min(d, 360f - d) < 32f) return h to rgb(away, 0.16f, 0.93f)
        }
        return h to strong(away)
    }

    // Sárgánál és zöldessárgánál sötéten piszkosnak hatna
    private fun strong(hue: Float) = if (hue in 38f..75f) rgb(hue, 0.82f, 0.95f) else rgb(hue, 0.78f, 0.74f)

    fun rgb(hue: Float, s: Float, v: Float): Int {
        val x = ((hue % 360f) + 360f) % 360f / 60f
        val c = v * s
        val m = v - c
        val y = c * (1 - abs(x % 2 - 1))
        val (r, g, b) = when (x.toInt()) {
            0 -> Triple(c, y, 0f)
            1 -> Triple(y, c, 0f)
            2 -> Triple(0f, c, y)
            3 -> Triple(0f, y, c)
            4 -> Triple(y, 0f, c)
            else -> Triple(c, 0f, y)
        }
        fun ch(q: Float) = Math.round((q + m) * 255).coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}
