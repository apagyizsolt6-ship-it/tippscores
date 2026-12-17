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
 * oldalvonal. A labda célja valódi adat (vagy a helyzetből becsült), a játékosok mozgása viszont csak szemléltetés
 * a felállás alapján.
 */
class TvMatch {

    class Man(val home: Boolean, val index: Int, var baseX: Float, var baseY: Float) {
        val keeper: Boolean get() = index == 0
        var x = 0f
        var y = 0f
        var speed = 0f
        var dir = if (home) 1f else -1f
        var stride = index.toFloat()
        internal var placed = false
    }

    val men: List<Man> = (shape(null).mapIndexed { i, p -> Man(true, i, p.first, p.second) } +
        shape(null).mapIndexed { i, p -> Man(false, i, p.first, p.second) })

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

    private var fromX = ballX
    private var fromY = ballY
    private var toX = ballX
    private var toY = ballY
    private var since = 99f
    private var travel = 1f
    private var attackHome = true
    private var close = false
    private var started = false

    fun formation(home: Boolean, text: String?) {
        val spots = shape(text)
        men.filter { it.home == home }.forEach { it.baseX = spots[it.index].first; it.baseY = spots[it.index].second }
    }

    /** Új adat: hová tart a labda, és ki támad. */
    fun aim(spot: Spot) {
        if (spot.home != null) attackHome = spot.home
        close = spot.close
        if (!started) {
            started = true
            fromX = spot.x; fromY = spot.y; toX = spot.x; toY = spot.y
            ballX = spot.x; ballY = spot.y
            focus = wantedFocus(50f)
        } else if (abs(spot.x - toX) > 0.2f || abs(spot.y - toY) > 0.2f) {
            fromX = ballX; fromY = ballY
            toX = spot.x; toY = spot.y
            since = 0f
            travel = (hypot(toX - fromX, toY - fromY) / 20f).coerceIn(0.8f, 2.8f)
        }
    }

    private fun wantedFocus(view: Float): Float {
        val edge = view * 0.36f
        return (ballX + if (attackHome) 4f else -4f).coerceIn(edge, LENGTH - edge)
    }

    /** [view]: hány méter széles részt mutat a kép (a kamera mozgásához). */
    fun step(dt: Float, view: Float) {
        time += dt
        since += dt
        val f = min(1f, since / travel)
        val g = 1f - (1f - f).pow(2.2f)
        val way = hypot(toX - fromX, toY - fromY)
        // Megérkezés után a labdás játékos kicsit vezeti a labdát
        val carry = if (f >= 1f) sin(time * 1.1f) * 1.3f else 0f
        ballX = (fromX + (toX - fromX) * g + carry).coerceIn(-1f, LENGTH + 1f)
        ballY = fromY + (toY - fromY) * g
        ballZ = if (way > 18f && f < 1f) max(0f, sin(PI.toFloat() * g)) * way * 0.13f else 0f

        val owner = nearest(attackHome)
        val marker = nearest(!attackHome)
        men.forEach { move(it, it === owner, it === marker, dt) }

        focus += (wantedFocus(view) - focus) * min(1f, dt / 0.9f)
        zoom += ((if (close) 1.16f else 1f) - zoom) * min(1f, dt / 1.1f)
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

    private fun move(m: Man, owner: Boolean, marker: Boolean, dt: Float) {
        // A saját kapu felől számolva
        val ball = if (m.home) ballX else LENGTH - ballX
        val attacking = m.home == attackHome
        val i = m.index + if (m.home) 0 else 11
        var x: Float
        var y: Float
        if (m.keeper) {
            x = 2f + ball * 0.06f
            y = 34f + (ballY - 34f) * 0.12f
        } else {
            x = m.baseX + (ball - 40f) * 0.62f + if (attacking) 6f else -3f
            y = m.baseY + (ballY - m.baseY) * 0.22f
        }
        x = (x + sin(time / 1.7f + i * 2.1f) * 1.6f).coerceIn(1.5f, 101f)
        y = (y + cos(time / 1.5f + i * 1.3f) * 1.5f).coerceIn(1.5f, 66.5f)
        if (!m.home) x = LENGTH - x
        val own = if (m.home) 1f else -1f
        if (owner) {
            x = ballX - 0.7f * own
            y = ballY + 0.3f
        } else if (marker) {
            x = ballX - 3f * own
            y = ballY + 1.6f
        }
        if (!m.placed) {
            m.placed = true
            m.x = x
            m.y = y
        }
        val dx = x - m.x
        val dy = y - m.y
        val r = hypot(dx, dy)
        val pace = if (r > 6f) 8.2f else r * 1.4f
        val s = min(r, pace * dt)
        if (r > 0.02f) {
            m.x += dx / r * s
            m.y += dy / r * s
        }
        m.speed += (s / max(dt, 0.001f) - m.speed) * 0.2f
        if (abs(dx) > 0.4f) m.dir = if (dx > 0f) 1f else -1f
        m.stride = (m.stride + m.speed * dt * 2.1f) % 628.3185f
    }

    /** [estimated]: a labda helye most nem érkezett meg, a helyzetből következtettünk. */
    data class Spot(val x: Float, val y: Float, val home: Boolean?, val close: Boolean, val estimated: Boolean)

    companion object {
        const val LENGTH = 105f
        const val WIDTH = 68f

        fun spot(frame: PitchFrame): Spot {
            val close = when (frame.phase) {
                PitchPhase.DANGER, PitchPhase.SHOT, PitchPhase.CORNER, PitchPhase.PENALTY, PitchPhase.GOAL -> true
                else -> false
            }
            val x = frame.ballX
            val y = frame.ballY
            if (frame.phase != PitchPhase.GOAL && x != null && y != null) {
                // Az adatban y = 0 a távoli oldal
                return Spot(x * LENGTH, (1f - y) * WIDTH, frame.homeSide, close, false)
            }
            if (LivePitch.isSummary(frame) || frame.homeSide == null) {
                return Spot(LENGTH / 2, WIDTH / 2, frame.homeSide, false, true)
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
            return Spot((if (frame.homeSide) along else 1f - along) * LENGTH, across, frame.homeSide, close, true)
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
enum class TvSky { NIGHT, DAY, RAIN, SNOW }

object TvWeather {

    /** [localTime]: a kezdés helyi ideje (benne "HH:mm"); ismeretlen időnél esti fények. */
    fun sky(condition: String?, localTime: String?, minute: Int?, month: Int): TvSky {
        val c = condition.orEmpty().lowercase()
        fun has(vararg w: String) = w.any { c.contains(it) }
        if (has("snow", "sleet", "blizzard", "ice pellets")) return TvSky.SNOW
        if (has("rain", "drizzle", "shower", "thunder", "storm")) return TvSky.RAIN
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
