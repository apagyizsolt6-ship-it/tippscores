package com.example.tippscores.domain

import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.PitchEventKind
import com.example.tippscores.data.model.PitchFrame
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Szabadon mozgatható kamera (méterben): honnan, hova néz, [zoom] képpont/méter 1 méter távolságban. */
class FreeCamera(private val centerX: Float, private val centerY: Float) {
    private val from = FloatArray(3)
    private val ahead = FloatArray(3)
    private val right = FloatArray(3)
    private val up = FloatArray(3)
    private var zoom = 1f

    /** A legutóbbi [see] eredménye a kamera saját terében: jobbra, fel, előre. */
    var sx = 0f
        private set
    var sy = 0f
        private set
    var depth = 0f
        private set

    /** A legutóbbi vetítés eredménye a képen. */
    var x = 0f
        private set
    var y = 0f
        private set
    var scale = 0f
        private set

    /** A kamera jobb iránya a pálya síkjában; ebből látszik, merre néz egy játékos a képen. */
    val rightX get() = right[0]
    val rightY get() = right[1]

    fun look(eye: FloatArray, target: FloatArray, zoom: Float) {
        this.zoom = zoom
        for (i in 0..2) { from[i] = eye[i]; ahead[i] = target[i] - eye[i] }
        val l = sqrt(ahead[0] * ahead[0] + ahead[1] * ahead[1] + ahead[2] * ahead[2])
        for (i in 0..2) ahead[i] /= l
        val flat = hypot(ahead[0], ahead[1])
        right[0] = ahead[1] / flat
        right[1] = -ahead[0] / flat
        up[0] = right[1] * ahead[2]
        up[1] = -right[0] * ahead[2]
        up[2] = right[0] * ahead[1] - right[1] * ahead[0]
    }

    fun see(px: Float, py: Float, pz: Float) {
        val a = px - from[0]
        val b = py - from[1]
        val c = pz - from[2]
        sx = a * right[0] + b * right[1]
        sy = a * up[0] + b * up[1] + c * up[2]
        depth = a * ahead[0] + b * ahead[1] + c * ahead[2]
    }

    fun project(a: Float, b: Float, d: Float) {
        scale = zoom / d
        x = centerX + a * scale
        y = centerY - b * scale
    }

    /** false, ha a pont a kamera mögött vagy túl közel van. */
    fun at(px: Float, py: Float, pz: Float = 0f): Boolean {
        see(px, py, pz)
        if (depth < NEAR) return false
        project(sx, sy, depth)
        return true
    }

    companion object {
        const val NEAR = 0.3f
    }
}

/** Egy gól a visszajátszáshoz és a gólkártyához. A lövő neve később is megérkezhet. */
data class ShowGoal(
    val home: Boolean,
    val minute: Int?,
    val homeGoals: Int,
    val awayGoals: Int,
    val player: String? = null,
    val number: String? = null,
    val own: Boolean = false,
    val penalty: Boolean = false
) {
    val title get() = if (own) "Öngól" else if (penalty) "Tizenegyes gól" else "Gól"

    companion object {
        private val TYPES = setOf("Gól", "Öngól", "Tizenegyes gól")

        /** A legutóbbi gól; null, ha nem volt, vagy nem tudni, ki szerezte. */
        fun latest(frame: PitchFrame, goalSide: Boolean?): ShowGoal? {
            if (frame.homeGoals + frame.awayGoals <= 0) return null
            val event = frame.events.lastOrNull { it.kind == PitchEventKind.GOAL }
            val side = when {
                frame.awayGoals == 0 -> true
                frame.homeGoals == 0 -> false
                else -> goalSide ?: event?.home ?: return null
            }
            // Ha az eseménylista még nem tartalmazza az új gólt, a perc a meccsóráé
            val listed = frame.events.count { it.kind == PitchEventKind.GOAL }
            val minute = if (event != null && listed == frame.homeGoals + frame.awayGoals) event.minute else null
            return ShowGoal(side, minute, frame.homeGoals, frame.awayGoals)
        }

        /**
         * A gólszerző az eseménylistából. Csak akkor ad nevet, ha pont annyi gól van a listában, amennyi az állás,
         * különben könnyen az előző gól szerzőjét írnánk ki.
         */
        fun named(goal: ShowGoal, events: List<MatchEvent>): ShowGoal {
            val goals = events.filter { it.type in TYPES && it.detail?.contains("törölve") != true }
            if (goals.size != goal.homeGoals + goal.awayGoals) return goal
            val last = goals.last()
            val name = last.player.trim().takeIf { it.isNotEmpty() && it != "Ismeretlen játékos" }
            val minute = Regex("\\d+").find(last.minute)?.value?.toIntOrNull()
            return goal.copy(
                player = name, minute = goal.minute ?: minute,
                own = last.type == "Öngól", penalty = last.type == "Tizenegyes gól"
            )
        }

        private val TAILS = setOf("jr", "jr.", "junior", "filho", "neto", "ii", "iii")
        private val JOINS = setOf("van", "von", "de", "da", "di", "del", "der", "den", "dos", "el", "al", "la", "le", "ten", "ter", "mac", "st.")

        /** A mez alá és a kártyára: vezetéknév, az előtagjával együtt ("Virgil van Dijk" → "van Dijk"). */
        fun shortName(full: String): String {
            val w = full.trim().split(" ").filter { it.isNotEmpty() }
            if (w.size < 2) return full.trim()
            // "Kovács A." alak: a rövidítés hátul van
            if (w.last().removeSuffix(".").length == 1) return w.dropLast(1).joinToString(" ")
            var i = w.lastIndex
            if (i > 1 && w[i].lowercase() in TAILS) i--
            while (i > 1 && w[i - 1].lowercase() in JOINS) i--
            return w.drop(i).joinToString(" ")
        }

        /** A gólszerző mezszáma a kezdőcsapatból; cserénél vagy két azonos névnél nincs. */
        fun number(player: String?, names: List<String>, numbers: List<String>): String? {
            if (player == null || names.size != numbers.size) return null
            fun plain(s: String) = shortName(s).lowercase()
            val hits = names.indices.filter { names[it].equals(player, ignoreCase = true) }
                .ifEmpty { names.indices.filter { plain(names[it]) == plain(player) } }
            return if (hits.size == 1) numbers[hits[0]].takeIf { it.isNotBlank() } else null
        }
    }
}

/** Egy szereplő a jelenetben, pályaméterben. */
class Actor(
    val team: Int, val x: Float, val y: Float, val index: Int, val number: String, val pose: Pose,
    val phase: Float, val z: Float = 0f, val facing: Float = 0f
) {
    enum class Pose { STAND, RUN, KICK, DIVE, CHEER }

    companion object {
        const val SCORER = 0
        const val DEFENDER = 1
        const val KEEPER = 2
    }
}

/**
 * A gól-visszajátszás forgatókönyve. A lövés helye a labda utolsó ismert helye (ha volt ilyen), a többi szemléltetés.
 * A támadás mindig x = 105 felé megy; [fromY] 34 fölött a jelenet tükröződik.
 */
class GoalScene(fromX: Float, fromY: Float, private val number: String) {
    private val mirror = fromY > TvMatch.WIDTH / 2
    private val sx = fromX.coerceIn(78f, 97.5f)
    private val sy = (if (mirror) TvMatch.WIDTH - fromY else fromY).coerceIn(17f, 34f)

    private val follow = FloatArray(3)

    private fun my(y: Float) = if (mirror) TvMatch.WIDTH - y else y

    /** 0–1 idő → a labda helye (x, y, z). */
    fun ball(k: Float, out: FloatArray) {
        if (k < SHOT) {
            val q = max(0f, k / SHOT)
            out[0] = sx - 2.9f * (1 - q)
            out[1] = my(sy - 0.6f * (1 - q))
            out[2] = 0f
            return
        }
        val u = ((k - SHOT) / (IN - SHOT)).coerceIn(0f, 1f)
        val after = ((k - IN) / 0.14f).coerceIn(0f, 1f)
        val bow = sin(u * PI).toFloat()
        out[0] = sx + (106.3f - sx) * u
        out[1] = my(sy + (36.6f - sy) * u + bow * 1.9f)
        out[2] = max(0f, 1.75f * u + bow * 1.1f - after * after * 1.6f)
    }

    fun actors(k: Float, time: Float): List<Actor> {
        val goal = k > IN
        val run = time * 4.8f
        val ahead = 103f - sx
        val dive = smooth((k - 0.42f) / 0.28f)
        val fall = ((k - 0.7f) / 0.16f).coerceIn(0f, 1f)
        fun a(team: Int, x: Float, y: Float, i: Int, no: String, pose: Actor.Pose, phase: Float, z: Float = 0f, dx: Float = 1f, dy: Float = 0f) =
            Actor(team, x, my(y), i, no, pose, phase, z, if (dx != 0f) dx else if (mirror) -dy * 2 else dy * 2)
        val cheer = Actor.Pose.CHEER
        val scorer = when {
            goal -> a(Actor.SCORER, sx - 0.6f, sy - 0.4f, 4, number, cheer, time * 6.2f)
            k > SHOT - 0.1f -> a(Actor.SCORER, sx - 0.6f, sy - 0.4f, 4, number, Actor.Pose.KICK, ((k - SHOT + 0.1f) / 0.2f).coerceIn(0f, 1f))
            else -> a(Actor.SCORER, sx - 4.6f + 4f * k / SHOT, sy - 0.4f, 4, number, Actor.Pose.RUN, run)
        }
        fun mate(x: Float, y: Float, i: Int) =
            a(Actor.SCORER, x, y, i, "", if (goal) cheer else Actor.Pose.RUN, if (goal) time * (5.7f + i * 0.1f) else run + i)
        return listOf(
            scorer,
            a(Actor.DEFENDER, sx + 2.7f + k, sy + 3.1f, 1, "", Actor.Pose.RUN, run * 0.7f, dx = -1f),
            a(Actor.DEFENDER, sx + ahead * 0.46f, 39f - k, 6, "", Actor.Pose.RUN, run * 0.8f + 1, dx = -1f),
            a(Actor.DEFENDER, sx + ahead * 0.32f + 2 * k, 45f, 3, "", Actor.Pose.RUN, run + 2),
            mate(sx + ahead * 0.36f + 4 * k, 42.2f, 2),
            mate(sx - 3.5f + 2 * k, 47f, 5),
            a(
                Actor.KEEPER, 103.7f, 33.6f + dive * 1.5f, 8, "1", Actor.Pose.DIVE, dive,
                z = if (dive > 0f) sin(min(1f, dive * 1.05f) * PI * 0.62).toFloat() * 0.55f * (1 - fall * fall) - fall * fall * 0.72f else 0f,
                dx = 0f, dy = 1f
            )
        )
    }

    /** A háló kidudorodása a labda helyén: y, z, mélység. */
    fun bulge(k: Float, out: FloatArray) {
        out[0] = my(36.6f)
        out[1] = 1.6f
        out[2] = if (k <= IN) 0f else (0.75 * Math.exp(-(k - IN) * 7.0) * Math.cos((k - IN) * 30.0) + 0.12).toFloat()
    }

    /** [side]: oldalról, különben a kapu mögül. A nagyítás 390 egység széles képhez értendő. */
    fun camera(k: Float, side: Boolean, eye: FloatArray, target: FloatArray): Float {
        val q = smooth((k - 0.24f) / 0.42f)
        fun set(o: FloatArray, ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float) {
            o[0] = ax + (bx - ax) * q
            o[1] = my(ay + (by - ay) * q)
            o[2] = az + (bz - az) * q
            // A kamera kicsit a labda után fordul, hogy az végig a képen maradjon
            if (o === target) {
                ball(k, follow)
                for (i in 0..1) o[i] += (follow[i] - o[i]) * 0.5f
            }
        }
        if (side) {
            set(eye, sx + 0.5f, sy - 9f, 1.3f, 96.5f, 27f, 1.5f)
            set(target, sx - 0.9f, sy - 0.1f, 1.25f, 104.6f, 35.6f, 1.5f)
            return 680f - 120f * q
        }
        set(eye, 111.5f, 40.5f, 2.1f, 110f, 37.4f, 1.7f)
        set(target, sx, sy + 0.1f, 1.3f, 98f, 34f, 1.5f)
        // Induláskor teleobjektív: a lövő mindig ugyanakkora
        val tele = 50f * hypot(111.5f - sx, 40.5f - sy)
        return tele + (360f - tele) * q
    }

    companion object {
        const val SHOT = 0.34f
        const val IN = 0.72f
        const val LENGTH_S = 7.6f

        fun smooth(v: Float): Float {
            val q = v.coerceIn(0f, 1f)
            return q * q * (3 - 2 * q)
        }

        /** Lejátszási idő (0–1) → a jelenet ideje: a felfutás normál, a lövéstől lassított. */
        fun pace(t: Float): Float = when {
            t < 0.16f -> t / 0.16f * 0.26f
            t < 0.8f -> 0.26f + (t - 0.16f) / 0.64f * 0.54f
            else -> min(1f, t)
        }

        /** A labda utolsó ismert helyéből (0–1, ahogy az adat adja) a lövés helye a támadó csapat szemszögéből. */
        fun of(spot: Pair<Float, Float>?, home: Boolean, goal: ShowGoal): GoalScene {
            val no = goal.number.orEmpty()
            if (goal.penalty) return GoalScene(94f, 34f, no)
            if (spot == null) return GoalScene(86.5f, 25.5f, no)
            val x = spot.first * TvMatch.LENGTH
            val y = (1f - spot.second) * TvMatch.WIDTH
            return if (home) GoalScene(x, y, no) else GoalScene(TvMatch.LENGTH - x, TvMatch.WIDTH - y, no)
        }
    }
}

/** A meccsnyitó jelenetei és kamerái. */
enum class IntroScene(val seconds: Float) {
    TITLE(4.4f), HOME(5.6f), AWAY(5.6f), READY(5f);

    fun next(lineups: Boolean): IntroScene? = when (this) {
        TITLE -> if (lineups) HOME else READY
        HOME -> AWAY
        AWAY -> READY
        READY -> null
    }

    /** A kép közepének magassága (a képmagasság arányában). */
    val horizon get() = when (this) { TITLE -> 0.355f; READY -> 0.39f; else -> 0.31f }

    fun camera(k: Float, eye: FloatArray, target: FloatArray): Float {
        val q = GoalScene.smooth(k)
        fun set(o: FloatArray, ax: Float, ay: Float, az: Float, bx: Float = ax, by: Float = ay, bz: Float = az) {
            o[0] = ax + (bx - ax) * q
            o[1] = ay + (by - ay) * q
            o[2] = az + (bz - az) * q
        }
        return when (this) {
            TITLE -> { set(eye, 14f, -26f, 34f, 52.5f, -8f, 13f); set(target, 52.5f, 44f, 4f); 330f }
            HOME -> { set(eye, 42.4f, 15.6f, 1.75f, 50.4f); set(target, 42.8f, 24f, 1.45f, 50.2f); 520f }
            AWAY -> { set(eye, 56f, 15.6f, 1.75f, 64f); set(target, 55.8f, 24f, 1.45f, 63.4f); 520f }
            READY -> { set(eye, 52.5f, 16.5f, 1.1f, 52.5f, 12f, 1.7f); set(target, 52.5f, 24f, 1.5f); 520f }
        }
    }
}
