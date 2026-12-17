package com.example.tippscores.domain

import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * A "Közvetítés" nézet mozgása, méterben: x = 0 a hazai kapu, x = 105 a vendég kapu, y = 0 a közeli, y = 68 a távoli
 * oldalvonal. Az új adat pontosan a megadott helyre viszi a labdát (a "horgonyhoz"); két adat között a támadó csapat
 * e körül passzolgat. A passzok és a játékosok mozgása csak szemléltetés, a felállás alapján.
 */
class TvMatch(seed: Int = 7) {

    class Man(val home: Boolean, val index: Int, var baseX: Float, var baseY: Float) {
        val keeper: Boolean get() = index == 0
        var x = 0f
        var y = 0f
        var speed = 0f
        var dir = if (home) 1f else -1f
        var stride = index.toFloat()

        /** 1 → 0: a rúgás lendülete. */
        var kick = 0f
        var cheer = false

        /** Dobás: mindkét kéz a fej fölött. */
        var hands = false
        var vx = 0f
            internal set
        var vy = 0f
            internal set

        /** 1 → 0: becsúszás, a kapus vetődése és felugrás (a megcsúsztatott játékosé, fejesnél). */
        var slide = 0f
        var dive = 0f
        var hop = 0f

        /** Vetődés iránya az oldalvonalak között: -1 a közeli, 1 a távoli oldal felé. */
        var diveTo = 1f
        internal var placed = false
    }

    val men: List<Man> = (shape(null).mapIndexed { i, p -> Man(true, i, p.first, p.second) } +
        shape(null).mapIndexed { i, p -> Man(false, i, p.first, p.second) })

    /** A játékvezető (a csapatoktól független, mindig a labda közelében). */
    val referee = Man(true, 1, 0f, 0f)

    var ballX = LENGTH / 2
        private set
    var ballY = WIDTH / 2
        private set
    var ballZ = 0f
        private set
    var focus = LENGTH / 2
        private set
    var zoom = 1f
        private set

    /** Eltelt idő másodpercben. */
    var time = 0f
        private set

    private val random = java.util.Random(seed.toLong())
    private var spot = Spot(LENGTH / 2, WIDTH / 2, null, false, true)
    private var attackHome = true
    private var started = false

    // Repülő labda
    private var flying = false
    private var fromX = 0f
    private var fromY = 0f
    private var toX = 0f
    private var toY = 0f
    private var since = 0f
    private var travel = 1f
    private var lift = 0f

    // Labdás játékos
    private var owner: Man? = null
    private var target: Man? = null
    private var hold = 1f

    /** A labda elért-e már a legutóbbi adat helyére. */
    private var delivered = true
    /** Rúgások és elszalasztott lövések száma; a hang ebből tudja, mikor szóljon. */
    var kicks = 0
        private set
    var misses = 0
        private set

    private var shot = false
    private var shotDone = false
    private var tackleIn = 2f

    fun formation(home: Boolean, text: String?) {
        val spots = shape(text)
        men.filter { it.home == home }.forEach { it.baseX = spots[it.index].first; it.baseY = spots[it.index].second }
    }

    /** Új adat: hol a labda, ki támad, és mi a helyzet. */
    fun aim(next: Spot) {
        if (next == spot && started) return
        spot = next
        if (next.home != null) attackHome = next.home
        shot = false
        shotDone = false
        if (!started) {
            started = true
            ballX = next.x
            ballY = next.y
            focus = wantedFocus(50f)
            hold = stop(next.phase)
        } else {
            delivered = false
            send(next.x, next.y, 32f, if (next.phase == PitchPhase.GOAL) 0.4f else 1f)
            if (next.phase == PitchPhase.GOAL) dive(!attackHome, next.y)
        }
        owner = null
        target = null
    }

    private fun send(x: Float, y: Float, pace: Float, high: Float) {
        kicks++
        flying = true
        fromX = ballX
        fromY = ballY
        toX = x
        toY = y
        since = 0f
        val way = hypot(toX - fromX, toY - fromY)
        travel = (way / pace).coerceIn(0.25f, 2.2f)
        lift = if (way > 20f) way * 0.12f * high else 0f
    }

    /** A [home] csapat kapusa a labda felé veti magát. */
    private fun dive(home: Boolean, y: Float) {
        val keeper = men.first { it.home == home && it.keeper }
        keeper.dive = 1f
        keeper.diveTo = if (y >= keeper.y) 1f else -1f
    }

    /** Pontrúgásnál, bedobásnál a labda egy ideig áll. */
    private fun stop(phase: PitchPhase): Float = when (phase) {
        PitchPhase.CORNER, PitchPhase.FREE_KICK, PitchPhase.PENALTY -> 2.6f
        PitchPhase.THROW_IN, PitchPhase.GOAL_KICK -> 1.8f
        PitchPhase.SHOT -> 0.35f
        else -> 0.5f
    }

    private fun wantedFocus(view: Float): Float {
        val edge = view * 0.36f
        return (ballX + if (attackHome) 4f else -4f).coerceIn(edge, LENGTH - edge)
    }

    /** [view]: hány méter széles részt mutat a kép (a kamera mozgásához). */
    fun step(dt: Float, view: Float) {
        time += dt
        val goal = spot.phase == PitchPhase.GOAL
        if (flying) fly(dt) else if (!goal) play(dt)

        val near = if (goal) null else owner ?: target ?: nearest(attackHome)
        val marker = if (goal) null else nearest(!attackHome)
        men.forEach { it.hands = false }
        if (spot.phase == PitchPhase.THROW_IN && near != null && !flying && owner == null && hold > 0f && delivered) {
            near.hands = true
            ballZ = 2.4f
        } else if (!flying) ballZ = 0f
        tackle(near, marker, dt)
        men.forEach { move(it, it === near, it === marker, goal, dt) }
        spread()
        ref(dt)

        focus += (wantedFocus(view) - focus) * min(1f, dt / 0.4f)
        val wanted = when {
            goal || spot.phase == PitchPhase.SHOT || spot.phase == PitchPhase.PENALTY -> 1.3f
            spot.close -> 1.2f
            else -> 1f
        }
        zoom += (wanted - zoom) * min(1f, dt / 0.5f)
    }

    /** Becsúszó szerelés: a labdás átugorja, mert a labda csak valódi adatra kerül a másik csapathoz. */
    private fun tackle(near: Man?, marker: Man?, dt: Float) {
        tackleIn -= dt
        if (tackleIn > 0f || near == null || marker == null || near !== owner) return
        if (hypot(near.x - marker.x, near.y - marker.y) < 2.8f && marker.speed > 1f) {
            marker.slide = 1f
            near.hop = 1f
            tackleIn = 3.5f + random.nextFloat() * 4f
        }
    }

    private fun fly(dt: Float) {
        since += dt
        val f = min(1f, since / travel)
        val g = 1f - (1f - f).pow(1.5f)
        ballX = fromX + (toX - fromX) * g
        ballY = fromY + (toY - fromY) * g
        ballZ = if (lift > 0f && f < 1f) max(0f, sin(PI.toFloat() * g)) * lift else 0f
        if (f >= 1f) {
            flying = false
            ballZ = 0f
            if (!delivered) {
                delivered = true
                hold = stop(spot.phase)
                owner = null
            } else {
                owner = target
                hold = 0.25f + random.nextFloat() * 0.65f
            }
            target = null
            if (shot) misses++
        }
    }

    private fun play(dt: Float) {
        hold -= dt
        // A lövés után rövid szünet, majd új adatig folytatódik a játék
        if (shot && hold < -1.5f) shot = false
        val man = owner ?: nearest(attackHome)
        val dead = owner == null && hold > 0f
        if (!dead && man != null && !shot) {
            if (owner == null) owner = man
            // Labdavezetés: a labda kicsit a játékos előtt pattog
            val gap = 0.7f + 0.35f * abs(sin(man.stride * 0.5f))
            val px = man.x + man.dir * gap
            val py = man.y - 0.25f
            val pull = min(1f, dt * 9f)
            ballX += (px - ballX) * pull
            ballY += (py - ballY) * pull
        }
        if (hold <= 0f && man != null && !shot) decide(man)
    }

    private fun decide(man: Man) {
        val goalX = if (attackHome) LENGTH else 0f
        man.kick = 1f
        if (!shotDone && (spot.phase == PitchPhase.SHOT || spot.phase == PitchPhase.PENALTY)) {
            shotDone = true
            // Lövés: a kapu mellé vagy a kapushoz; gólt csak valódi adat rajzolhat
            shot = true
            val side = if (random.nextBoolean()) 1f else -1f
            owner = null
            val y = 34f + side * if (spot.wide) 5f + random.nextFloat() * 3f else 1.2f + random.nextFloat() * 1.8f
            val x = if (spot.wide) goalX + (if (attackHome) 2f else -2f) else goalX + if (attackHome) -1.6f else 1.6f
            send(x, y, 34f, 0.5f)
            dive(!attackHome, y)
            return
        }
        // Beadás a szélről vagy szögletből
        val depth = abs(goalX - man.x)
        if (depth < 26f && abs(man.y - 34f) > 13f && random.nextFloat() < 0.65f) {
            val mate = men.filter { it.home == attackHome && it !== man && !it.keeper }
                .minByOrNull { hypot(it.x - (goalX + if (attackHome) -9f else 9f), it.y - 34f) }
            if (mate != null) {
                target = mate
                owner = null
                mate.hop = 1.6f
                send(mate.x, mate.y, 24f, 1.6f)
                return
            }
        }
        // Társ a horgony körül, kényelmes passztávolságra
        val mates = men.filter { m ->
            m.home == attackHome && m !== man && !m.keeper &&
                hypot(m.x - man.x, m.y - man.y) in 5f..26f && hypot(m.x - spot.x, m.y - spot.y) < REACH
        }
        if (mates.isEmpty()) {
            hold = 0.5f + random.nextFloat() * 0.6f
            return
        }
        val mate = mates[random.nextInt(mates.size)]
        target = mate
        owner = null
        val lead = 0.5f
        send(
            (mate.x + mate.vx * lead).coerceIn(1f, LENGTH - 1f), (mate.y + mate.vy * lead).coerceIn(1f, WIDTH - 1f),
            if (spot.close) 25f else 22f, 0.8f
        )
    }

    private fun nearest(home: Boolean): Man? {
        var best: Man? = null
        var dist = Float.MAX_VALUE
        for (m in men) if (m.home == home && !m.keeper) {
            val d = hypot(m.x - ballX, m.y - ballY)
            if (d < dist) { dist = d; best = m }
        }
        return best
    }

    private fun move(m: Man, active: Boolean, marker: Boolean, goal: Boolean, dt: Float) {
        // A saját kapu felől számolva
        val ball = if (m.home) ballX else LENGTH - ballX
        val attacking = m.home == attackHome
        val i = m.index + if (m.home) 0 else 11
        val own = if (m.home) 1f else -1f
        var x: Float
        var y: Float
        var top = 8.4f
        m.cheer = goal && attacking && !m.keeper
        if (m.cheer) {
            // Gólöröm a szögletzászlónál
            x = (if (m.home) LENGTH - 5f else 5f) + cos(i * 2.4f) * (1.2f + i % 3)
            y = 7f + sin(i * 2.4f) * (1.2f + i % 3)
            top = 8f
        } else {
            if (m.keeper) {
                x = 2f + ball * 0.06f
                y = 34f + (ballY - 34f) * 0.12f
            } else {
                // Beindulások: időnként valaki előre vagy oldalra sprintel
                val run = max(0f, sin(time * 0.75f + i * 1.9f)).pow(3) * if (attacking) 11f else 4f
                x = m.baseX + (ball - 40f) * 0.62f + (if (attacking) 5f else -3f) + run
                y = m.baseY + (ballY - m.baseY) * 0.24f + sin(time * 0.6f + i * 1.3f) * 3f
            }
            x = (x + sin(time * 0.9f + i * 2.1f) * 2f).coerceIn(1.5f, 101f)
            y = y.coerceIn(1.5f, 66.5f)
            if (!m.home) x = LENGTH - x
            // Szögletnél, közeli szabadrúgásnál a kapu elé gyűlnek
            val crowd = spot.phase == PitchPhase.CORNER || (spot.phase == PitchPhase.FREE_KICK && spot.close)
            if (crowd && !m.keeper && m.index >= (if (attacking) 5 else 2)) {
                val depth = 6f + (i * 5 % 11)
                x = if (attackHome) LENGTH - depth else depth
                y = 34f + ((i * 7) % 19 - 9f) + sin(time * 1.6f + i) * 1.2f
            }
            if (active) {
                if (flying) {
                    x = toX - 0.5f * own
                    y = toY + 0.3f
                } else if (m === owner) {
                    // Labdavezetés a horgony felé, majd a kapu irányába
                    val off = hypot(spot.x - m.x, spot.y - m.y)
                    x = if (off > 9f) spot.x else m.x + 6f * own
                    // Cselek: hirtelen irányváltások
                    y = if (off > 9f) spot.y else m.y + (if (sin(time * 2.7f + i) > 0f) 6f else -6f)
                    x = x.coerceIn(2f, LENGTH - 2f)
                    y = y.coerceIn(2f, WIDTH - 2f)
                    top = 7.4f
                } else {
                    x = ballX - 0.7f * own
                    y = ballY + 0.3f
                }
                if (m !== owner) top = 10.5f
            } else if (marker) {
                x = ballX + (if (m.home) -2.2f else 2.2f)
                y = ballY + 1.2f
                top = 9.4f
            }
        }
        go(m, x, y, top, dt)
    }

    private fun go(m: Man, x: Float, y: Float, top: Float, dt: Float) {
        if (!m.placed) {
            m.placed = true
            m.x = x
            m.y = y
        }
        val dx = x - m.x
        val dy = y - m.y
        val r = hypot(dx, dy)
        // Becsúszás és vetődés közben nem fut, csak a lendület viszi
        if (m.slide > 0.25f) {
            m.x += m.dir * 5.5f * m.slide * dt
            m.slide -= dt * 1.1f
            m.speed = 2f
            return
        }
        if (m.dive > 0f) {
            if (m.dive > 0.55f) m.y += m.diveTo * 6f * dt
            m.dive = max(0f, m.dive - dt * 0.75f)
            m.speed = 0f
            return
        }
        m.slide = 0f
        m.hop = max(0f, m.hop - dt * 1.7f)
        val pace = min(top, r * 3f)
        val wx = if (r > 0.05f) dx / r * pace else 0f
        val wy = if (r > 0.05f) dy / r * pace else 0f
        // Gyorsulás: senki sem vált irányt egyik pillanatról a másikra
        val grip = min(1f, dt * 8f)
        m.vx += (wx - m.vx) * grip
        m.vy += (wy - m.vy) * grip
        m.x += m.vx * dt
        m.y += m.vy * dt
        m.speed = hypot(m.vx, m.vy)
        if (abs(m.vx) > 0.7f) m.dir = if (m.vx > 0f) 1f else -1f
        m.stride = (m.stride + m.speed * dt * 1.75f) % 628.3185f
        m.kick = max(0f, m.kick - dt * 3.2f)
    }

    /** Két játékos ne álljon egymásban. */
    private fun spread() {
        for (i in men.indices) for (j in i + 1 until men.size) {
            val a = men[i]
            val b = men[j]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val d = hypot(dx, dy)
            if (d < 1.5f) {
                val push = (1.5f - d) * 0.25f
                val ux = if (d > 0.01f) dx / d else 1f
                val uy = if (d > 0.01f) dy / d else 0f
                a.x -= ux * push
                a.y -= uy * push
                b.x += ux * push
                b.y += uy * push
            }
        }
    }

    private fun ref(dt: Float) {
        val x = (ballX - if (attackHome) 9f else -9f).coerceIn(12f, LENGTH - 12f)
        val y = (ballY + if (ballY > 34f) -9f else 9f).coerceIn(8f, 60f)
        go(referee, x, y, 6.5f, dt)
    }

    /** [estimated]: a labda helye most nem érkezett meg, a helyzetből következtettünk. */
    data class Spot(
        val x: Float, val y: Float, val home: Boolean?, val close: Boolean, val estimated: Boolean,
        val phase: PitchPhase = PitchPhase.POSSESSION,
        /** A lövés a kapu mellé ment. */
        val wide: Boolean = false
    )

    companion object {
        const val LENGTH = 105f
        const val WIDTH = 68f

        /** Ennyi méterre távolodhat el a játék a legutóbbi adat helyétől. */
        private const val REACH = 17f

        fun spot(frame: PitchFrame): Spot {
            val close = when (frame.phase) {
                PitchPhase.DANGER, PitchPhase.SHOT, PitchPhase.CORNER, PitchPhase.PENALTY, PitchPhase.GOAL -> true
                else -> false
            }
            val wide = frame.phase == PitchPhase.SHOT && frame.title.contains("mellé")
            val x = frame.ballX
            val y = frame.ballY
            if (frame.phase != PitchPhase.GOAL && x != null && y != null) {
                // Az adatban y = 0 a távoli oldal
                return Spot(x * LENGTH, (1f - y) * WIDTH, frame.homeSide, close, false, frame.phase, wide)
            }
            if (LivePitch.isSummary(frame) || frame.homeSide == null) {
                return Spot(LENGTH / 2, WIDTH / 2, frame.homeSide, false, true, frame.phase)
            }
            val reach = when (frame.phase) {
                PitchPhase.GOAL -> 1.005f
                PitchPhase.PENALTY -> 0.895f
                else -> LivePitch.advance(frame)
            }
            // Oldalsó helyzeteknél a labda nem középen van; az oldal a meccsperctől függ, hogy ne ugráljon
            val side = if ((frame.clockSeconds ?: 0) / 60 % 2 == 0) 1f else -1f
            val across = when (frame.phase) {
                PitchPhase.THROW_IN -> 34f + side * 33f
                PitchPhase.CORNER -> 34f + side * 33.5f
                PitchPhase.ATTACK -> 34f + side * 16f
                PitchPhase.DANGER, PitchPhase.FREE_KICK -> 34f + side * 9f
                else -> 34f
            }
            val along = if (frame.phase == PitchPhase.CORNER) 0.995f else reach
            return Spot((if (frame.homeSide) along else 1f - along) * LENGTH, across, frame.homeSide, close, true, frame.phase, wide)
        }

        /** "4-2-3-1" → 11 hely a saját kaputól (x) és oldalirányban (y); ismeretlen felállásnál 4-3-3. */
        fun shape(text: String?): List<Pair<Float, Float>> {
            val rows = text.orEmpty().split("-").mapNotNull { it.trim().toIntOrNull() }
                .takeIf { r -> r.size in 2..5 && r.sum() == 10 && r.all { it in 1..6 } } ?: listOf(4, 3, 3)
            val out = ArrayList<Pair<Float, Float>>()
            out += 4f to 34f
            rows.forEachIndexed { i, n ->
                val x = 18f + 39f * i / (rows.size - 1)
                for (k in 0 until n) {
                    val t = if (n == 1) 0.5f else k / (n - 1f)
                    val spread = when (n) { 1 -> 0f; 2 -> 18f; 3 -> 42f; else -> 48f }
                    val wide = abs(t - 0.5f) * 2f
                    out += (x + if (n >= 3) wide * 3f else 0f) to (34f + (t - 0.5f) * spread)
                }
            }
            return out
        }
    }
}

/** Tévékamera a közeli lelátóról: méterből képpontba vetít. */
class TvCamera(val width: Float, val height: Float, private val view: Float, horizon: Float) {
    private val centerY = height * horizon
    private val tilt = atan2(UP, 74f)
    private val c = cos(tilt)
    private val s = sin(tilt)
    private val lens = width * (74f * c + UP * s) / view
    private var focus = 52.5f
    private var zoom = 1f

    /** Az utolsó [at] eredménye: képpont és egy méter mérete képpontban. */
    var x = 0f
        private set
    var y = 0f
        private set
    var scale = 0f
        private set

    fun look(focus: Float, zoom: Float) {
        this.focus = focus
        this.zoom = zoom
    }

    fun at(px: Float, py: Float, pz: Float = 0f) {
        val dy = py + BACK
        val dz = pz - UP
        val depth = max(1f, dy * c - dz * s)
        scale = lens * zoom / depth
        x = width / 2f + scale * (px - focus)
        y = centerY - scale * (dy * s + dz * c)
    }

    private companion object {
        const val BACK = 42f
        const val UP = 30f
    }
}

/** Időjárás és napszak a "Közvetítés" képéhez. */
enum class TvSky { NIGHT, DAY, RAIN, SNOW, FOG }

object TvWeather {

    /** [localTime]: a kezdés helyi ideje (benne "HH:mm"); ismeretlen időnél esti fények. */
    fun sky(condition: String?, localTime: String?, minute: Int?, month: Int): TvSky {
        val c = condition.orEmpty().lowercase()
        fun has(vararg w: String) = w.any { c.contains(it) }
        if (has("snow", "sleet", "blizzard", "ice pellets")) return TvSky.SNOW
        if (has("rain", "drizzle", "shower", "thunder", "storm")) return TvSky.RAIN
        if (has("fog", "mist", "haze")) return TvSky.FOG
        val m = Regex("(\\d{1,2}):(\\d{2})").find(localTime.orEmpty()) ?: return TvSky.NIGHT
        var hour = m.groupValues[1].toInt()
        if (localTime.orEmpty().contains("pm", true) && hour < 12) hour += 12
        val played = (minute ?: 0) + if ((minute ?: 0) > 45) 15 else 0
        val now = hour + (m.groupValues[2].toInt() + played) / 60f
        val day = if (month in 4..9) 6f..19.5f else 7.5f..16.5f
        return if (now in day) TvSky.DAY else TvSky.NIGHT
    }

    /** Rövid magyar felirat; ismeretlen szövegnél csak a hőfok. */
    fun label(temperature: String?, condition: String?): String? {
        val c = condition.orEmpty().lowercase()
        fun has(vararg w: String) = w.any { c.contains(it) }
        val word = when {
            has("thunder", "storm") -> "zivatar"
            has("sleet") -> "havas eső"
            has("snow", "blizzard", "ice pellets") -> "havazás"
            has("drizzle") -> "szitálás"
            has("rain", "shower") -> "eső"
            has("fog", "mist", "haze") -> "köd"
            has("overcast") -> "borult"
            has("cloud") -> "felhős"
            has("clear") -> "derült"
            has("sun") -> "napos"
            else -> null
        }
        return listOfNotNull(temperature, word).joinToString(", ").takeIf { it.isNotEmpty() }
    }
}
