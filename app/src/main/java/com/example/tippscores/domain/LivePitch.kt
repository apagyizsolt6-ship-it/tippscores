package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import com.example.tippscores.data.model.PitchStat
import com.example.tippscores.data.util.JsonX
import com.google.gson.JsonObject
import kotlin.math.abs
import kotlin.math.sqrt

/** Az élő pályanézet adatai: a StatPal odds/live válaszából (tiszta logika, Android nélkül tesztelhető). */
object LivePitch {

    private const val BLUE = 0xFF1F5BFF.toInt()
    private const val RED = 0xFFE0263C.toInt()

    /** A labda helye csak friss adatból látszik: ennél régebbi meccsadatnál inkább elrejtjük. */
    private const val BALL_MAX_AGE_MS = 30_000L

    /** A válaszban lévő meccsek ("live_match" egyetlen objektum vagy "live_matches" lista). */
    fun candidates(root: JsonObject): List<JsonObject> =
        JsonX.objects(root.get("live_match")) + JsonX.objects(root.get("live_matches"))

    /**
     * A keresett meccs kiválasztása. A main_id önmagában nem elég: a StatPal két egyszerre futó meccsnek is adhatja
     * ugyanazt, ezért a csapatok azonosítóját (vagy nevét) is ellenőrizzük.
     */
    fun pick(
        rows: List<JsonObject>,
        homeId: String?,
        awayId: String?,
        homeName: String,
        awayName: String
    ): JsonObject? {
        fun side(m: JsonObject, key: String) = JsonX.obj(JsonX.obj(m.get("team_info"))?.get(key))
        rows.firstOrNull { m ->
            val h = JsonX.text(side(m, "home"), "id")
            val a = JsonX.text(side(m, "away"), "id")
            (h != null && h == homeId) || (a != null && a == awayId)
        }?.let { return it }
        rows.firstOrNull { m ->
            sameName(JsonX.text(side(m, "home"), "name"), homeName) ||
                sameName(JsonX.text(side(m, "away"), "name"), awayName)
        }?.let { return it }
        // Nincs mivel összevetni (hiányzó azonosítók): az egyetlen találat a kért meccs
        return rows.singleOrNull()?.takeIf { homeId.isNullOrBlank() && awayId.isNullOrBlank() }
    }

    private fun sameName(x: String?, y: String): Boolean {
        val a = JsonX.norm(x.orEmpty())
        return a.isNotEmpty() && a == JsonX.norm(y)
    }

    fun parse(root: JsonObject, match: JsonObject, matchId: String): PitchFrame? {
        val info = JsonX.obj(match.get("match_info")) ?: return null
        val status = JsonX.obj(match.get("status"))
        val teams = JsonX.obj(match.get("team_info"))
        val home = JsonX.obj(teams?.get("home"))
        val away = JsonX.obj(teams?.get("away"))

        val score = JsonX.text(info, "score").orEmpty().split(":", "-")
        val hg = JsonX.toInt(JsonX.text(home, "score")) ?: score.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
        val ag = JsonX.toInt(JsonX.text(away, "score")) ?: score.getOrNull(1)?.trim()?.toIntOrNull() ?: 0

        val raw = JsonX.text(info, "state_name").orEmpty()
        val side = when {
            raw.startsWith("Home", true) -> true
            raw.startsWith("Away", true) -> false
            else -> null
        }
        val (phase, title) = describe(raw)

        val rootTs = JsonX.text(root, "updated_ts")?.toLongOrNull() ?: 0L
        val matchTs = JsonX.text(status, "updated_ts")?.toLongOrNull() ?: 0L
        val fresh = rootTs <= 0L || matchTs <= 0L || rootTs - matchTs <= BALL_MAX_AGE_MS
        val ball = JsonX.text(info, "ball_pos")?.split(",")
            ?.mapNotNull { it.trim().toFloatOrNull() }
            ?.takeIf { fresh && it.size == 2 && it.all { v -> v >= -0.05f && v <= 1.05f } }
            ?.map { it.coerceIn(0f, 1f) }

        val table = HashMap<String, Pair<Int, Int>>()
        JsonX.obj(match.get("stats"))?.entrySet()?.forEach { (_, v) ->
            val o = JsonX.obj(v) ?: return@forEach
            val name = JsonX.text(o, "name") ?: return@forEach
            val h = JsonX.toInt(JsonX.text(o, "home")) ?: return@forEach
            val a = JsonX.toInt(JsonX.text(o, "away")) ?: return@forEach
            table[JsonX.norm(name)] = h to a
        }

        val minute = JsonX.toInt(JsonX.text(info, "minute"))
        val record = record(table, minute, matchId)
        val stats = ArrayList<PitchStat>()
        record?.let { r ->
            if (r.homeCorners != null && r.awayCorners != null) stats += PitchStat("Szöglet", r.homeCorners, r.awayCorners)
            val hc = r.homeCards
            val ac = r.awayCards
            if (hc != null && ac != null) stats += PitchStat("Lappont", hc, ac)
        }
        val on = table["ontarget"]
        val off = table["offtarget"]
        if (on != null && off != null) stats += PitchStat("Lövés", on.first + off.first, on.second + off.second)
        table["dangerousattacks"]?.let { stats += PitchStat("Veszélyes", it.first, it.second) }

        val (hCol, aCol) = kitColors(JsonX.text(home, "kit_color"), JsonX.text(away, "kit_color"))

        return PitchFrame(
            clock = JsonX.text(info, "seconds") ?: minute?.let { "$it'" }.orEmpty(),
            homeGoals = hg,
            awayGoals = ag,
            phase = phase,
            homeSide = side,
            title = title,
            ballX = ball?.get(0),
            ballY = ball?.get(1),
            homeColor = hCol,
            awayColor = aCol,
            stats = stats,
            record = record,
            updatedTs = if (matchTs > 0L) matchTs else rootTs,
            finished = JsonX.text(status, "finished") == "1"
        )
    }

    /**
     * Szöglet- és lapszám a statisztikából. Ha a 30. perc után is 0–0 a szöglet, az a tapasztalat szerint többnyire
     * hiányzó adat: ilyenkor inkább nincs érték, mint egy félrevezető nulla a szelvényen.
     */
    private fun record(t: Map<String, Pair<Int, Int>>, minute: Int?, matchId: String): MatchStatRecord? {
        val corner = t["corner"]?.takeUnless { (minute ?: 0) >= 30 && it.first + it.second == 0 }
        val yellow = t["yellowcard"]
        val red = t["redcard"]
        if (corner == null && yellow == null) return null
        return MatchStatRecord(
            matchId = matchId, homeId = "", homeName = "", awayId = "", awayName = "",
            homeCorners = corner?.first, awayCorners = corner?.second,
            homeYellow = yellow?.first, awayYellow = yellow?.second,
            homeRed = if (yellow != null) red?.first ?: 0 else null,
            awayRed = if (yellow != null) red?.second ?: 0 else null
        )
    }

    /** Két forrás összefésülése: csapatonként a nagyobb szám az érvényes (egy késő vagy hiányos forrás ne csökkentse). */
    fun merge(fresh: MatchStatRecord?, old: MatchStatRecord?): MatchStatRecord? {
        if (fresh == null) return old
        if (old == null) return fresh
        fun m(x: Int?, y: Int?): Int? = if (x == null) y else if (y == null) x else maxOf(x, y)
        return old.copy(
            homeCorners = m(fresh.homeCorners, old.homeCorners), awayCorners = m(fresh.awayCorners, old.awayCorners),
            homeYellow = m(fresh.homeYellow, old.homeYellow), awayYellow = m(fresh.awayYellow, old.awayYellow),
            homeRed = m(fresh.homeRed, old.homeRed), awayRed = m(fresh.awayRed, old.awayRed)
        )
    }

    /** A StatPal angol állapotneve → fázis és magyar felirat. Ismeretlen állapotnál az eredeti szöveg marad. */
    fun describe(stateName: String): Pair<PitchPhase, String> {
        val s = stateName.lowercase()
        fun has(vararg w: String) = w.any { s.contains(it) }
        return when {
            s.isBlank() -> PitchPhase.OTHER to "Élő meccs"
            has("goal kick") -> PitchPhase.GOAL_KICK to "Kirúgás"
            has("goal") && has("cancel", "disallow", "no goal") -> PitchPhase.OTHER to "Érvénytelen gól"
            has("penalty") && has("miss", "saved") -> PitchPhase.SHOT to "Kihagyott tizenegyes"
            has("penalty") -> PitchPhase.PENALTY to "Tizenegyes"
            has("dangerous free kick") -> PitchPhase.FREE_KICK to "Veszélyes szabadrúgás"
            has("indirect free kick") -> PitchPhase.FREE_KICK to "Közvetett szabadrúgás"
            has("direct free kick") -> PitchPhase.FREE_KICK to "Közvetlen szabadrúgás"
            has("free kick") -> PitchPhase.FREE_KICK to "Szabadrúgás"
            has("corner") -> PitchPhase.CORNER to "Szöglet"
            has("off target", "wide") -> PitchPhase.SHOT to "Lövés kapu mellé"
            has("on target") -> PitchPhase.SHOT to "Kaput eltaláló lövés"
            has("shot") -> PitchPhase.SHOT to "Lövés"
            has("goal") -> PitchPhase.GOAL to "Gól"
            has("dangerous attack") -> PitchPhase.DANGER to "Veszélyes támadás"
            has("attack") -> PitchPhase.ATTACK to "Támadás"
            has("possession") -> PitchPhase.POSSESSION to "Labdabirtoklás"
            has("throw") -> PitchPhase.THROW_IN to "Bedobás"
            has("red card") -> PitchPhase.CARD to "Piros lap"
            has("yellow card") -> PitchPhase.CARD to "Sárga lap"
            has("offside") -> PitchPhase.OTHER to "Les"
            has("substitution") -> PitchPhase.OTHER to "Csere"
            has("injury time") -> PitchPhase.OTHER to "Hosszabbítás percei"
            has("injury") -> PitchPhase.PAUSE to "Sérülés, áll a játék"
            has("half time", "halftime", "half-time") -> PitchPhase.PAUSE to "Szünet"
            has("full time", "fulltime", "finished", "ended") -> PitchPhase.PAUSE to "Vége"
            has("kick off", "kick-off", "kickoff") -> PitchPhase.OTHER to "Középkezdés"
            has("var") -> PitchPhase.PAUSE to "VAR-vizsgálat"
            else -> PitchPhase.OTHER to stateName.replace(Regex("^(Home|Away) Team ", RegexOption.IGNORE_CASE), "")
        }
    }

    /** Meddig ér a támadó csapat színe a saját kapujától (0–1). */
    fun advance(frame: PitchFrame): Float {
        val x = frame.ballX
        if (x != null && frame.homeSide != null) {
            return (if (frame.homeSide) x else 1f - x).coerceIn(0.14f, 0.94f)
        }
        return when (frame.phase) {
            PitchPhase.GOAL_KICK -> 0.16f
            PitchPhase.POSSESSION -> 0.42f
            PitchPhase.THROW_IN -> 0.55f
            PitchPhase.ATTACK -> 0.64f
            PitchPhase.FREE_KICK -> 0.72f
            PitchPhase.DANGER -> 0.84f
            PitchPhase.SHOT, PitchPhase.GOAL, PitchPhase.CORNER, PitchPhase.PENALTY -> 0.92f
            else -> 0.5f
        }
    }

    // ------------------------------------------------------------------
    // Színek
    // ------------------------------------------------------------------

    private fun rgb(c: Int) = intArrayOf((c shr 16) and 255, (c shr 8) and 255, c and 255)

    private fun distance(x: Int, y: Int): Double {
        val a = rgb(x)
        val b = rgb(y)
        return sqrt((0..2).sumOf { (a[it] - b[it]).toDouble() * (a[it] - b[it]) })
    }

    /** A fűhöz túl közeli (zöldes) szín a pályán nem látszana. */
    private fun greenish(c: Int): Boolean {
        val (r, g, b) = rgb(c).toList()
        return g > r + 25 && g > b + 25
    }

    private fun hex(raw: String?): Int? =
        raw?.split(",")?.firstOrNull()?.trim()?.removePrefix("#")
            ?.takeIf { it.length == 6 }?.toIntOrNull(16)?.let { it or (0xFF shl 24) }

    /** A mezszínek (a lista első eleme); ha zöldes vagy a két csapaté túl hasonló, jól elváló kék / piros lép a helyére. */
    fun kitColors(homeRaw: String?, awayRaw: String?): Pair<Int, Int> {
        val h = hex(homeRaw)?.takeUnless { greenish(it) } ?: BLUE
        val a = hex(awayRaw)?.takeUnless { greenish(it) } ?: RED
        if (distance(h, a) >= 110.0) return h to a
        return h to (if (distance(h, RED) > distance(h, BLUE)) RED else BLUE)
    }

    // ------------------------------------------------------------------
    // A szelvény tippjei a pálya alatt
    // ------------------------------------------------------------------

    enum class TrackState { WON, LOST, OPEN, UNKNOWN }

    /**
     * Egy tipp élő állása. [value] / [target]: számolható tippnél a jelenlegi szám és a csík hossza
     * („több mint 9,5” → 10 kell; „kevesebb mint 4,5” → legfeljebb 4 fér bele).
     */
    data class Track(
        val label: String,
        val status: String,
        val state: TrackState,
        val value: Int? = null,
        val target: Int? = null,
        val under: Boolean = false
    )

    private val GOALS_RE = Regex("^(Hazai gól: |Vendég gól: )?(Több|Kevesebb) mint (\\d{1,2}),5$")

    /** A nyitott szelvények erre a meccsre szóló tippjei, ismétlés nélkül. */
    fun tracks(slips: List<Slip>, matchId: String, h: Int, a: Int, rec: MatchStatRecord?): List<Track> =
        slips.filter { it.status == SlipStatus.OPEN }
            .flatMap { it.legs }
            .filter { it.matchId == matchId && !it.voided }
            .flatMap { legTracks(it, h, a, rec) }
            .distinctBy { it.label }

    private fun legTracks(leg: SlipLeg, h: Int, a: Int, rec: MatchStatRecord?): List<Track> {
        val m = leg.market
        val parts = when {
            m == BetMarkets.BUILDER || m == BetMarkets.PART_SINGLE -> BetMarkets.parts(leg.outcome)
            BetMarkets.isCountMarket(m) -> listOf(BetMarkets.countMarketPart(m, leg.outcome))
            m == BetMarkets.CORRECT_MARKET -> listOf("Pontos eredmény: ${leg.outcome}")
            m == BetMarkets.ASIAN -> return listOf(asian(leg, h, a, rec))
            else -> listOf(leg.outcome)
        }
        return parts.map { part(it, h, a, rec, leg.homeTeam, leg.awayTeam) }
    }

    private fun asian(leg: SlipLeg, h: Int, a: Int, rec: MatchStatRecord?): Track {
        val parts = BetMarkets.asianHalves(leg.outcome, h, a, rec)
        val text = when {
            parts == null -> "nincs adat"
            parts.sum() > 0 -> "most nyer"
            parts.sum() < 0 -> "most veszít"
            else -> "most visszajár"
        }
        return Track(leg.label, text, if (parts == null) TrackState.UNKNOWN else TrackState.OPEN)
    }

    fun part(p: String, h: Int, a: Int, rec: MatchStatRecord?, home: String, away: String): Track {
        val label = label(p, home, away)

        BetMarkets.countOverLine(p)?.let { (over, line) ->
            val v = BetMarkets.countValue(p, rec) ?: return Track(label, "nincs élő adat", TrackState.UNKNOWN)
            return counted(label, v, over, line.toInt())
        }
        GOALS_RE.matchEntire(p)?.let { g ->
            val v = when (g.groupValues[1]) {
                "Hazai gól: " -> h
                "Vendég gól: " -> a
                else -> h + a
            }
            return counted(label, v, g.groupValues[2] == "Több", g.groupValues[3].toInt())
        }
        when (p) {
            "Igen" -> return counted(label, (if (h > 0) 1 else 0) + (if (a > 0) 1 else 0), true, 1)
            BetMarkets.HOME_SCORES -> return counted(label, minOf(h, 1), true, 0)
            BetMarkets.AWAY_SCORES -> return counted(label, minOf(a, 1), true, 0)
        }
        if (BetMarkets.impossibleParts(p, h, a, home, away).isNotEmpty()) {
            return Track(label, "Elbukott", TrackState.LOST)
        }
        return when (BetMarkets.partWins(p, h, a, rec)) {
            null -> Track(label, "nincs élő adat", TrackState.UNKNOWN)
            true -> Track(label, "most nyer", TrackState.OPEN)
            false -> Track(label, "most nem", TrackState.OPEN)
        }
    }

    /** [whole]: a vonal egész része (9,5 → 9). */
    private fun counted(label: String, v: Int, over: Boolean, whole: Int): Track =
        if (over) {
            val need = whole + 1
            if (v >= need) Track(label, "Bejött", TrackState.WON, need, need)
            else Track(label, "$v, még ${need - v} kell", TrackState.OPEN, v, need)
        } else {
            when {
                v > whole -> Track(label, "Elbukott", TrackState.LOST, whole, whole, under = true)
                v == whole -> Track(label, "$v, több nem fér bele", TrackState.OPEN, v, whole, under = true)
                else -> Track(label, "$v, még ${whole - v} belefér", TrackState.OPEN, v, whole, under = true)
            }
        }

    private fun label(p: String, home: String, away: String): String {
        val text = BetMarkets.describePart(p, home, away)
        return when {
            p.startsWith("${BetMarkets.CORNER}: ") -> "Szöglet " + text.substringAfter(": ").lowercase()
            p.startsWith("${BetMarkets.CARD}: ") -> "Lappont " + text.substringAfter(": ").lowercase()
            GOALS_RE.matches(p) && !p.contains("gól:") -> "Gól " + p.lowercase()
            else -> text
        }
    }

    /** Az adat frissülésének üteme másodpercben (az egymás utáni időbélyegek különbségeinek mediánja). */
    fun rhythmSeconds(timestamps: List<Long>): Int? {
        val gaps = timestamps.distinct().zipWithNext { x, y -> abs(y - x) }.filter { it > 0 }.sorted()
        return if (gaps.size < 3) null else Math.round(gaps[gaps.size / 2] / 1000.0).toInt()
    }
}
