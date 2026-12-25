package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.PressureSample
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchStatistic
import com.example.tippscores.data.model.PitchEvent
import com.example.tippscores.data.model.PitchEventKind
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

    /** A fekete / nagyon sötét mez helyett: a sötét festéstől a pálya elsötétültnek látszana. */
    private const val SILVER = 0xFFDDE5EF.toInt()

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

    /** Az összes élő meccs listájából a megadott meccsek pályaadata, azonosító szerint. */
    fun parseAll(root: JsonObject, matches: List<Match>): Map<String, PitchFrame> {
        val rows = candidates(root)
        val out = HashMap<String, PitchFrame>()
        matches.forEach { m ->
            // Azonosító nélkül is csak a név számít: a listában egyedül maradt meccs nem biztos, hogy ez
            val row = pick(rows, m.homeTeamId?.ifBlank { null } ?: "-", m.awayTeamId?.ifBlank { null } ?: "-", m.homeTeam, m.awayTeam)
            if (row != null) parse(root, row, m.id)?.let { out[m.id] = it }
        }
        return out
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
        // Kiírt hosszabbítás, ha az adatfolyam közli
        runCatching { AddedTime.report(matchId, minute, { k -> JsonX.text(info, k) ?: JsonX.text(status, k) }, raw) }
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

        val dangerous = table["dangerousattacks"]
        val share = dangerous?.takeIf { it.first + it.second > 0 }
            ?.let { it.first.toFloat() / (it.first + it.second) }
        fun stat(label: String, v: Pair<Int, Int>?) = v?.let { MatchStatistic(label, it.first.toString(), it.second.toString()) }
        val pressure = listOfNotNull(
            if (on != null && off != null) stat("Lövések", on.first + off.first to on.second + off.second) else null,
            stat("Kaput eltaláló lövések", on),
            stat("Szögletek", table["corner"]),
            stat("Veszélyes támadások", dangerous),
            stat("Támadások", table["attacks"])
        )

        // A meccsóra a meccs saját időbélyegéhez tartozik: a válaszig eltelt időt hozzáadjuk
        val stopped = JsonX.text(status, "stopped") == "1"
        val ended = JsonX.text(status, "finished") == "1"
        val ticking = phase != PitchPhase.PAUSE && !stopped && !ended
        val lag = if (rootTs > 0L && matchTs > 0L) ((rootTs - matchTs) / 1000L).coerceIn(0L, 120L).toInt() else 0
        val clockSeconds = clockToSeconds(JsonX.text(info, "seconds"))?.let { if (ticking) it + lag else it }

        val firstHalf = JsonX.text(info, "period").orEmpty().startsWith("1st", true)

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
            finished = ended,
            clockSeconds = clockSeconds,
            ticking = ticking,
            // Az első félidő ráadása ne csússzon át a második félidő perceibe
            minute = if (firstHalf) minute?.coerceAtMost(45) else minute,
            events = events(match, JsonX.text(home, "name"), JsonX.text(away, "name"), hg, ag),
            pressure = pressure,
            homeShare = share,
            market = market(match)
        )
    }

    /** A "Fulltime Result" piac esélyei; felfüggesztett vagy hiányos piacnál null. */
    private fun market(match: JsonObject): List<Float>? {
        val m = JsonX.objects(match.get("odds")).firstOrNull {
            JsonX.text(it, "market_name").orEmpty().trim().lowercase() in RESULT_MARKETS && JsonX.text(it, "suspended") != "1"
        } ?: return null
        val odds = arrayOfNulls<Double>(3)
        val lines = JsonX.objects(m.get("lines"))
        if (lines.size != 3) return null
        lines.forEachIndexed { i, l ->
            val slot = when (JsonX.text(l, "name").orEmpty().trim().lowercase()) {
                "home", "1" -> 0
                "draw", "x" -> 1
                "away", "2" -> 2
                else -> i
            }
            if (JsonX.text(l, "suspended") != "1") odds[slot] = JsonX.toDouble(JsonX.text(l, "odd"))?.takeIf { it > 1.0 }
        }
        val all = odds.filterNotNull()
        return if (all.size == 3) OddsMath.devigPower(all).map { it.toFloat() } else null
    }

    private val RESULT_MARKETS = setOf("fulltime result", "full time result", "match result", "match winner", "1x2")

    /** "67:15" → 4035 */
    fun clockToSeconds(raw: String?): Int? {
        val p = raw?.split(":") ?: return null
        if (p.size != 2) return null
        val m = p[0].trim().toIntOrNull() ?: return null
        val s = p[1].trim().toIntOrNull() ?: return null
        return m * 60 + s
    }

    fun formatClock(seconds: Int): String =
        (seconds / 60).toString() + ":" + (seconds % 60).toString().padStart(2, '0')

    // pl. "14' - 1st Goal - (Yala FC)"; a többi sor (időszakok, "Race to 3 Corners") nem esemény
    private val EVENT_RE = Regex(
        "^(\\d{1,3})(?:\\+(\\d{1,2}))?' - (\\d{1,2})(?:st|nd|rd|th) (Goal|Corner|Yellow Card|Red Card) - \\((.+)\\)$",
        RegexOption.IGNORE_CASE
    )

    /** Az események időrendben (gól, szöglet, lap). */
    private fun events(match: JsonObject, home: String?, away: String?, hg: Int, ag: Int): List<PitchEvent> {
        class Raw(val min: Int, val extra: Int, val n: Int, val kind: PitchEventKind, val home: Boolean)

        val raws = JsonX.objects(match.get("match_events")).mapNotNull { o ->
            val m = EVENT_RE.matchEntire(JsonX.text(o, "event").orEmpty()) ?: return@mapNotNull null
            val side = when {
                sameName(m.groupValues[5], home.orEmpty()) -> true
                sameName(m.groupValues[5], away.orEmpty()) -> false
                else -> return@mapNotNull null
            }
            val kind = when (m.groupValues[4].lowercase()) {
                "goal" -> PitchEventKind.GOAL
                "corner" -> PitchEventKind.CORNER
                "red card" -> PitchEventKind.RED
                else -> PitchEventKind.YELLOW
            }
            Raw(m.groupValues[1].toInt(), m.groupValues[2].toIntOrNull() ?: 0, m.groupValues[3].toInt(), kind, side)
        }.sortedWith(compareBy({ it.min }, { it.extra }, { it.n }))

        // Az állást csak akkor írjuk a gólok mellé, ha a lista hiánytalan
        val goals = raws.filter { it.kind == PitchEventKind.GOAL }
        val complete = goals.count { it.home } == hg && goals.count { !it.home } == ag
        var h = 0
        var a = 0
        return raws.map { r ->
            val label = when (r.kind) {
                PitchEventKind.GOAL -> {
                    if (r.home) h++ else a++
                    if (complete) "Gól, $h : $a" else "Gól"
                }
                PitchEventKind.CORNER -> "${r.n}. szöglet"
                PitchEventKind.YELLOW -> "Sárga lap"
                PitchEventKind.RED -> "Piros lap"
            }
            PitchEvent("${r.min}${if (r.extra > 0) "+${r.extra}" else ""}'", r.min, r.kind, r.home, label)
        }
    }

    /** Szünetben és a meccs végén a pálya az addigi összképet mutatja. */
    fun isSummary(frame: PitchFrame): Boolean =
        frame.phase == PitchPhase.PAUSE && (frame.title == "Szünet" || frame.title == "Vége")

    /** Mi változott két adat között: gól, visszavont gól vagy szöglet ([goals], [corners]: -1 = még nem ismert). */
    fun news(lastGoals: Int, goals: Int, lastCorners: Int, corners: Int): String? = when {
        lastGoals in 0 until goals -> "Gól!"
        // Egyszerre több gól eltűnése adathiba, nem visszavonás
        goals >= 0 && goals == lastGoals - 1 -> GOAL_CANCELLED
        lastCorners in 0 until corners -> "Szöglet"
        else -> null
    }

    const val GOAL_CANCELLED = "Gól visszavonva"

    /** Játékhelyzet-e: cserénél, lapnál, lesnél a pálya nem festődik be, csak a sáv írja ki. */
    fun paints(frame: PitchFrame): Boolean =
        frame.homeSide != null && frame.phase != PitchPhase.OTHER &&
            frame.phase != PitchPhase.CARD && frame.phase != PitchPhase.PAUSE

    // ------------------------------------------------------------------
    // Nyomásgrafikon
    // ------------------------------------------------------------------

    /** Egy oszlop: [value] -1..1 (pozitív = hazai fölény). [average]: a megnyitás előtti, csak átlagból ismert rész. */
    data class Bar(val start: Int, val end: Int, val value: Float, val average: Boolean)

    /**
     * Az összesített mutatók mintáiból [step] perces oszlopok. Két minta között egyenletesen oszlik el a
     * nyomás; az első minta előtti rész ezért lapos átlag.
     */
    fun momentum(samples: List<PressureSample>, step: Int = 3): List<Bar> {
        val points = samples.filter { it.minute > 0 }.groupBy { it.minute }.map { it.value.last() }.sortedBy { it.minute }
        if (points.isEmpty()) return emptyList()
        val all = listOf(PressureSample(0, 0f, 0f)) + points
        val first = points.first().minute
        val last = points.last().minute

        fun at(t: Int): Pair<Float, Float> {
            val i = all.indexOfLast { it.minute <= t }
            val p = all[i]
            val q = all.getOrNull(i + 1) ?: return p.home to p.away
            val f = (t - p.minute).toFloat() / (q.minute - p.minute)
            return (p.home + (q.home - p.home) * f) to (p.away + (q.away - p.away) * f)
        }

        val raw = ArrayList<Triple<Int, Int, Float>>()
        var t = 0
        while (t < last) {
            val e = minOf(t + step, last)
            val x = at(t)
            val y = at(e)
            val net = maxOf(0f, y.first - x.first) - maxOf(0f, y.second - x.second)
            // A még le nem telt utolsó szakasz nincs felszorozva: az oszlop fokozatosan nő, nem ugrál
            raw += Triple(t, e, net)
            t = e
        }
        val scale = maxOf(1.5f, raw.maxOf { abs(it.third) })
        return raw.map { Bar(it.first, it.second, (it.third / scale).coerceIn(-1f, 1f), it.second <= first) }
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
            homeRed = m(fresh.homeRed, old.homeRed), awayRed = m(fresh.awayRed, old.awayRed),
            facts = old.facts ?: fresh.facts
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

    private fun dark(c: Int): Boolean = rgb(c).max() < 80

    private fun light(c: Int): Boolean = rgb(c).min() > 190

    /** Sárgás szín: áttetszően a füvön zöldesnek látszana, ezért erősebb festést kap. */
    fun yellowish(c: Int): Boolean {
        val (r, g, b) = rgb(c).toList()
        return r > 180 && g > 140 && b < 130
    }

    /** A csapatszín a kártya hátterén (a grafikonhoz, listához): fehér kártyán a fehér mez szürkéskék lesz. */
    fun onCard(color: Int, darkMode: Boolean): Int {
        if (!darkMode) return if (light(color)) 0xFF7C8DA6.toInt() else color
        // Sötét kártyán a mély színek (pl. sötétkék) annyit világosodnak, hogy elváljanak a háttértől
        var mix = 0.0
        var c = rgb(color).toList()
        while (0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2] < 115 && mix < 0.8) {
            mix += 0.05
            c = rgb(color).map { (it + (255 - it) * mix).toInt() }
        }
        return (0xFF shl 24) or (c[0] shl 16) or (c[1] shl 8) or c[2]
    }

    /** A mezszínek (a lista első eleme); fekete helyett ezüst; ha zöldes vagy a két csapaté túl hasonló, jól elváló kék / piros lép a helyére. */
    fun kitColors(homeRaw: String?, awayRaw: String?): Pair<Int, Int> {
        fun clean(raw: String?) = hex(raw)?.takeUnless { greenish(it) }?.let { if (dark(it)) SILVER else it }
        val h = clean(homeRaw) ?: BLUE
        val a = clean(awayRaw) ?: RED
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
        val under: Boolean = false,
        /** Ha a végső szám becsülhető (szöglet, lappont, gól): mihez viszonyítunk. */
        val count: Count? = null
    )

    /** Egy számolható mutató meccsenkénti átlaga és szórása a becsléshez. */
    data class Count(val prior: Double, val dispersion: Double, val usesPace: Boolean)

    /** Szöglet / lap átlaga; [unit]: 'T' = a meccs, 'H' = hazai, 'A' = vendég csapat. */
    fun countOf(kind: String, unit: Char): Count? {
        val corner = kind == BetMarkets.CORNER
        val d = BetMarkets.Counts.DEFAULT
        val e = (if (corner) d.corners else d.cards) ?: return null
        val prior = when (unit) { 'T' -> e.total; 'H' -> e.home; else -> e.away }
        return Count(prior, if (corner) CountModel.CORNER_DISPERSION else CountModel.CARD_DISPERSION, true)
    }

    private fun goalsOf(unit: Char): Count =
        Count(when (unit) { 'T' -> 2.7; 'H' -> 1.5; else -> 1.2 }, 1.0, false)

    private val GOALS_RE = Regex("^(Hazai gól: |Vendég gól: )?(Több|Kevesebb) mint (\\d{1,2}),5$")

    /** A nyitott szelvények erre a meccsre szóló tippjei, ismétlés nélkül. */
    fun tracks(slips: List<Slip>, matchId: String, h: Int, a: Int, rec: MatchStatRecord?): List<Track> =
        slips.filter { it.status == SlipStatus.OPEN }
            .flatMap { it.legs }
            .filter { it.matchId == matchId && !it.voided }
            .flatMap { legTracks(it, h, a, rec) }
            .distinctBy { it.label }

    fun legTracks(leg: SlipLeg, h: Int, a: Int, rec: MatchStatRecord?): List<Track> {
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
            val count = BetMarkets.countKindUnit(p)?.let { (kind, unit) -> countOf(kind, unit) } ?: BetMarkets.countOf(p)
            return counted(label, v, over, line.toInt(), count)
        }
        GOALS_RE.matchEntire(p)?.let { g ->
            val v = when (g.groupValues[1]) {
                "Hazai gól: " -> h
                "Vendég gól: " -> a
                else -> h + a
            }
            val unit = when (g.groupValues[1]) { "Hazai gól: " -> 'H'; "Vendég gól: " -> 'A'; else -> 'T' }
            return counted(label, v, g.groupValues[2] == "Több", g.groupValues[3].toInt(), goalsOf(unit))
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
    private fun counted(label: String, v: Int, over: Boolean, whole: Int, count: Count? = null): Track =
        if (over) {
            val need = whole + 1
            if (v >= need) Track(label, "Bejött", TrackState.WON, need, need)
            else Track(label, "$v, még ${need - v} kell", TrackState.OPEN, v, need, count = count)
        } else {
            when {
                v > whole -> Track(label, "Elbukott", TrackState.LOST, whole, whole, under = true)
                v == whole -> Track(label, "$v, több nem fér bele", TrackState.OPEN, v, whole, under = true, count = count)
                else -> Track(label, "$v, még ${whole - v} belefér", TrackState.OPEN, v, whole, under = true, count = count)
            }
        }

    private fun label(p: String, home: String, away: String): String {
        val text = BetMarkets.describePart(p, home, away)
        return when {
            p.startsWith("${BetMarkets.CORNER}: ") -> "Szöglet " + text.substringAfter(": ").lowercase()
            p.startsWith("${BetMarkets.CARD}: ") -> "Lappont " + text.substringAfter(": ").lowercase()
            BetMarkets.countOverLine(p) != null -> text.substringBeforeLast(": ") + " " + text.substringAfterLast(": ").lowercase()
            GOALS_RE.matches(p) && !p.contains("gól:") -> "Gól " + p.lowercase()
            else -> text
        }
    }

    // ------------------------------------------------------------------
    // Több élő pálya egyszerre
    // ------------------------------------------------------------------

    /** Egyszerre ennyi meccset követ az "Élő pályák" képernyő. */
    const val MAX_PITCHES = 6

    /**
     * A követett élő meccsek: elöl, amelyekre nyitott szelvény van, majd a csillagosak és a követett csapatoké.
     * [all] esetén a maradék helyekre a többi élő meccs kerül; a pályaadat nélküliek ([noData]) csak a végére.
     */
    fun choose(matches: List<Match>, slips: List<Slip>, all: Boolean, noData: Set<String> = emptySet()): List<Match> {
        val legs = slips.filter { it.status == SlipStatus.OPEN }.flatMap { it.legs }.filter { !it.voided }.groupBy { it.matchId }
        val live = matches.filter { it.isLive }.distinctBy { it.id }
        fun rank(m: Match) = when {
            legs[m.id].orEmpty().any { LegMatch.compatible(it, m) } -> 0
            m.isFavorite -> 1
            m.isHomeTeamFollowed || m.isAwayTeamFollowed -> 2
            m.id !in noData -> 3
            else -> 4
        }
        return live.map { it to rank(it) }.filter { all || it.second < 3 }
            .sortedBy { it.second }.map { it.first }.take(MAX_PITCHES)
    }

    /**
     * A képernyőn lévő meccsek frissítése: a sorrend nem ugrál, az új meccs a végére kerül, és a közben véget ért
     * meccs ott marad a képernyő bezárásáig.
     */
    fun keep(shown: List<String>, chosen: List<Match>, matches: List<Match>): List<String> {
        val wanted = chosen.map { it.id }
        val ended = matches.filter { !it.isLive }.map { it.id }.toSet()
        val stay = shown.filter { it in wanted || it in ended }
        return (stay + wanted.filter { it !in stay }).take(MAX_PITCHES)
    }

    private val CODE_SKIP = setOf("fc", "fk", "sc", "ac", "cf", "sk", "bk", "if", "afc", "club")

    /** Rövid csapatkód a váltósávba: "Thanh Hoa" → "THA", "FC Porto" → "POR". */
    fun code(name: String): String {
        val words = name.split(" ", "-", ".").filter { it.isNotBlank() }
        val w = words.firstOrNull { it.length > 2 && it.lowercase() !in CODE_SKIP } ?: words.firstOrNull().orEmpty()
        return w.take(3).uppercase()
    }

    /** A legfontosabb tipp egy sorban a kis pálya alá; null, ha nincs tipp erre a meccsre. */
    fun brief(tracks: List<Track>): Track? {
        val t = tracks.firstOrNull { it.state == TrackState.OPEN && it.value != null }
            ?: tracks.firstOrNull { it.state == TrackState.OPEN }
            ?: tracks.firstOrNull { it.state == TrackState.LOST }
            ?: tracks.firstOrNull { it.state == TrackState.UNKNOWN }
            ?: return tracks.firstOrNull()?.copy(
                label = if (tracks.size > 1) "${tracks.size} tipp" else shortLabel(tracks.first().label)
            )
        return t.copy(label = shortLabel(t.label))
    }

    private fun shortLabel(label: String): String = when {
        label.startsWith("Mindkét csapat szerez") -> "G/G"
        else -> label.substringBefore(" több mint").substringBefore(" kevesebb mint")
            .substringBefore(": Több mint").substringBefore(": Kevesebb mint")
    }

    /** Az adat frissülésének üteme másodpercben (az egymás utáni időbélyegek különbségeinek mediánja). */
    fun rhythmSeconds(timestamps: List<Long>): Int? {
        val gaps = timestamps.distinct().zipWithNext { x, y -> abs(y - x) }.filter { it > 0 }.sorted()
        return if (gaps.size < 3) null else Math.round(gaps[gaps.size / 2] / 1000.0).toInt()
    }
}
