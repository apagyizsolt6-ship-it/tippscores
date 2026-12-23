package com.example.tippscores.ui.components

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import com.example.tippscores.domain.SplashPlan
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Az indító animáció képei: reflektorok, lövés, gól, ferde sávok, a TippScores felirat, majd a kettényíló kép.
 * 390 × 844-es rajzlapra készül, ezt nagyítja a kijelzőre. Képkockánként nem foglal memóriát: az ecsetek, az utak és az árnyalatok egyszer készülnek el.
 */
internal class SplashRenderer(width: Float, height: Float) : SplashPainter {
    override val openAt: Float = SplashPlan.OPEN
    override val openMs: Float = SplashPlan.OPEN_MS

    private val zoom = min(width / W, height / H)
    private val left = -(width / zoom - W) / 2f
    private val right = W - left
    private val top = -(height / zoom - H) / 2f
    private val bottom = H - top
    private val span = right - left

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaded = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val heavy: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val path = Path()
    private val half = Path()

    private val sky = LinearGradient(0f, top, 0f, HORIZON, 0xFF020806.toInt(), 0xFF0E3527.toInt(), Shader.TileMode.CLAMP)
    private val night = LinearGradient(left, top, right, bottom, 0xFF0B2A1E.toInt(), DARK, Shader.TileMode.CLAMP)
    private val glow = RadialGradient(0f, 0f, 110f, intArrayOf(0x8CFFF6D6.toInt(), 0x00FFF6D6), null, Shader.TileMode.CLAMP)
    private val beams = floatArrayOf(1f, -1f).map { LinearGradient(0f, 0f, it * 170f, 590f, 0x33E6FFF0, 0x00E6FFF0, Shader.TileMode.CLAMP) }
    private val skin = RadialGradient(-35f, -45f, 150f, intArrayOf(WHITE, 0xFFE3EAE6.toInt(), 0xFF8FA39A.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val shade = RadialGradient(-40f, -50f, 150f, intArrayOf(0x0006140F, 0x0006140F, 0x8C06140F.toInt()), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)

    private val heads = ceil2(span / 13f) + 4
    private val crowd = FloatArray(heads * 2)
    private val net = FloatArray((23 * 9 + 10 * 22) * 4)
    private val netX = FloatArray(23 * 10)
    private val netY = FloatArray(23 * 10)
    private val ribbon = FloatArray((RIBBON + 1) * 4)

    /** A mai nap sora; a felirat előtt bármikor megérkezhet. */
    @Volatile
    override var today: SplashPlan.Today? = null

    // A felirat méretei a telefon betűtípusával; a SCORES sora is kiférjen
    private val tippSize = fit("TIPP", 200f, 92f)
    private val restSize = fit("SCRES", 226f, 73f)
    private val hole = restSize * 0.88f
    private val tippW = width("TIPP", tippSize) + 44f
    private val scW = width("SC", restSize)
    private val scoresW = scW + hole + width("RES", restSize) + 42f

    private fun ceil2(v: Float) = kotlin.math.ceil(v).toInt()

    private fun width(s: String, size: Float): Float {
        text.typeface = heavy
        text.textSize = size
        return text.measureText(s)
    }

    private fun fit(s: String, room: Float, size: Float): Float = min(size, size * room / width(s, size))

    /** [t]: az animáció ideje ezredmásodpercben; [open]: 0 amíg zárt a kép, 1 amikor teljesen kettényílt. A vászon legyen üres. */
    override fun draw(c: Canvas, t: Float, open: Float) {
        c.save()
        c.scale(zoom, zoom)
        c.translate(-left, -top)
        if (open <= 0f) scene(c, t) else if (open < 1f) {
            val away = cube(open) * (span + 240f)
            for (side in -1..1 step 2) {
                val dx = side * away
                c.save()
                half.rewind()
                val a = CENTER + SLIT + dx
                val b = CENTER - SLIT + dx
                val far = if (side < 0) left - 300f + dx else right + 300f + dx
                half.moveTo(far, top)
                half.lineTo(a, top)
                half.lineTo(b, bottom)
                half.lineTo(far, bottom)
                half.close()
                c.clipPath(half)
                c.translate(dx, 0f)
                scene(c, t)
                c.restore()
                line.color = if (side < 0) GOLD else WHITE
                line.strokeWidth = 7f
                c.drawLine(a, top, b, bottom, line)
            }
        }
        c.restore()
    }

    private fun scene(c: Canvas, t: Float) {
        if (t < 6130f) opening(c, t) else backdrop(c, t)
        if (t < 7000f) wipe(c, t)
        confetti(c, t, SplashPlan.GOAL, CENTER + 80f, HORIZON - 60f, 1f)
        if (t > SplashPlan.CLASH - 480f) {
            title(c, t)
            confetti(c, t, SplashPlan.LANDS, X + 18f + scW + hole / 2f + 10f, LOW + 50f, 0.75f)
        }
    }

    // ---- Reflektorok, lövés, gól

    private fun opening(c: Canvas, t: Float) {
        var light = 0f
        for (l in LAMPS) light += seg(t, l[2], l[2] + 120f) * 0.25f
        val travel = smooth(seg(t, 1300f, SplashPlan.KICK)) * 0.25f + cube(seg(t, SplashPlan.KICK, SplashPlan.GOAL)) * 0.75f
        val shake = if (t > SplashPlan.KICK && t < SplashPlan.KICK + 260f) sin(t / 11f) * 5f * (1f - seg(t, SplashPlan.KICK, SplashPlan.KICK + 260f)) else 0f
        c.save()
        c.translate(CENTER + shake, H / 2f + shake * 0.6f)
        c.scale(1.04f, 1.04f)
        c.translate(-CENTER, -H / 2f)
        stadium(c, t, light, travel)
        val hit = if (t > SplashPlan.GOAL) spring(seg(t, SplashPlan.GOAL, SplashPlan.GOAL + 700f)) * (1f - seg(t, SplashPlan.GOAL + 400f, SplashPlan.GOAL + 1200f) * 0.5f) else 0f
        goal(c, 1f + travel * 1.25f, hit, t)
        shot(c, t, light)
        c.restore()
        val flash = 1f - seg(t, SplashPlan.GOAL, SplashPlan.GOAL + 240f)
        if (t > SplashPlan.GOAL && flash > 0f) c.drawRect(left, top, right, bottom, paint(WHITE, flash * 0.85f))
    }

    private fun stadium(c: Canvas, t: Float, light: Float, travel: Float) {
        c.drawRect(left - 12f, top - 20f, right + 12f, HORIZON, shader(sky, 1f))
        val n = 1f + travel * 0.5f
        dots.strokeWidth = 9.2f * n
        for (s in 0 until 7) {
            val y = HORIZON - (14f + s * 19f) * n
            dots.color = color(rgb(18 + s * 3, 58 + s * 5, 44 + s * 4), 0.25f + light * 0.55f)
            for (i in 0 until heads) {
                val k = i - heads / 2 + (s % 2) * 0.5f
                crowd[i * 2] = CENTER + k * 13f * n
                crowd[i * 2 + 1] = y + sin(t / 260f + i * 0.5f + s) * 1.6f * light
            }
            c.drawPoints(crowd, 0, crowd.size, dots)
        }
        if (light > 0.4f) for (i in 0 until 26) {
            val f = sin(t / 170f + i * 2.7f)
            if (f > 0.72f) c.drawCircle(CENTER + (noise(i) - 0.5f) * span * n, HORIZON - (14f + noise(i + 40) * 112f) * n, 1.8f, paint(WHITE, (f - 0.72f) * 3f))
        }
        val board = HORIZON - 12f * n
        c.drawRect(left - 12f, board, right + 12f, HORIZON + 2f, paint(PageInk, 1f))
        val count = ceil2(span / 62f) + 4
        for (i in 0 until count) slant(c, left - 190f + i * 62f + (t / 18f) % 186f, board, 26f, 14f * n, TEAM[i % 3], if (light > 0.5f) 0.9f else 0.33f)
        // A fű sávjai közelednek, ahogy a kamera halad
        c.drawRect(left - 12f, HORIZON, right + 12f, bottom + 20f, paint(rgb((9 + light * 10).toInt(), (47 + light * 57).toInt(), (31 + light * 28).toInt()), 1f))
        val way = travel * 5.2f
        val even = rgb((8 + light * 8).toInt(), (42 + light * 52).toInt(), (28 + light * 26).toInt())
        val odd = rgb((10 + light * 12).toInt(), (52 + light * 62).toInt(), (34 + light * 30).toInt())
        for (i in 44 downTo 0) {
            val near = i - way % 1f
            val y2 = ground(near + 1f)
            c.drawRect(left - 12f, y2, right + 12f, ground(near) + 1f, paint(if ((i + way.toInt()) % 2 == 1) odd else even, 1f))
        }
        for (l in LAMPS) {
            val x = CENTER + (l[0] - CENTER) * n
            val y = l[1] - travel * 40f
            val on = seg(t, l[2], l[2] + 60f) * if (t < l[2] + 190f) (if (sin(t / 14f) > 0f) 1f else 0.35f) else 1f
            c.drawRect(x - 1.5f, y, x + 1.5f, y + 190f, paint(0xFF14352A.toInt(), 1f))
            val bulb = if (on > 0f) paint(0xFFFFFAE4.toInt(), 0.35f + on * 0.65f) else paint(0xFF1B3F31.toInt(), 1f)
            for (i in 0 until 4) for (j in 0 until 3) c.drawCircle(x - 15f + i * 10f, y - 10f + j * 9f, 3.7f, bulb)
            if (on > 0f) {
                val s = if (x < CENTER) 1f else -1f
                c.save()
                c.translate(x, y)
                c.drawCircle(0f, 0f, 110f, shader(glow, on))
                path.rewind()
                path.moveTo(-12f, 0f)
                path.lineTo(12f, 0f)
                path.lineTo(s * 300f, 660f)
                path.lineTo(s * 40f, 660f)
                path.close()
                c.drawPath(path, shader(if (s > 0f) beams[0] else beams[1], on))
                c.restore()
            }
        }
    }

    /** A mezőny [z] mélységének helye a képen. */
    private fun ground(z: Float) = HORIZON + (bottom + 20f - HORIZON) / (1f + max(z, 0f) * 0.42f)

    private fun goal(c: Canvas, k: Float, hit: Float, t: Float) {
        val w = 150f * k
        val h = 62f * k
        val x = CENTER - w / 2f
        val y = HORIZON + 8f + k * 7f - h
        for (j in 0..9) for (i in 0..22) {
            val u = i / 22f
            val v = j / 9f
            val px = x + u * w
            val py = y + v * h
            val d2 = ((u - AIM) * 2.2f).pow(2) + (v - 0.3f).pow(2)
            val b = if (hit == 0f) 0f else hit * exp(-d2 * 7f)
            netX[j * 23 + i] = px - (px - (x + AIM * w)) * b * 0.25f
            netY[j * 23 + i] = py - b * 16f * k + if (b == 0f) 0f else sin(t / 45f + sqrt(d2) * 9f) * b * 2f * k
        }
        var n = 0
        for (j in 0..9) for (i in 0..22) {
            val a = j * 23 + i
            if (i < 22) n = join(n, a, a + 1)
            if (j < 9) n = join(n, a, a + 23)
        }
        line.color = 0x80EBF5F0.toInt()
        line.strokeWidth = max(0.5f, 0.45f * k)
        c.drawLines(net, 0, n, line)
        val p = paint(WHITE, 1f)
        val b = 1.3f * k
        c.drawRect(x - b, y - b, x + b, y + h, p)
        c.drawRect(x + w - b, y - b, x + w + b, y + h, p)
        c.drawRect(x - b, y - b, x + w + b, y + b, p)
    }

    private fun join(n: Int, a: Int, b: Int): Int {
        net[n] = netX[a]
        net[n + 1] = netY[a]
        net[n + 2] = netX[b]
        net[n + 3] = netY[b]
        return n + 4
    }

    // A labda útja: ívben a kapu jobb felső sarka felé
    private val goalX = CENTER - 75f * 2.25f + AIM * 150f * 2.25f
    private val goalY = HORIZON + 8f + 2.25f * 7f - 62f * 2.25f * 0.7f
    private fun near(q: Float) = 1f - (1f - q).pow(1.7f)
    private fun flyX(q: Float) = mix(CENTER, goalX, near(q)) - sin(q * PI.toFloat()) * 120f
    private fun flyY(q: Float) = mix(668f, goalY, near(q)) - sin(q * PI.toFloat()) * 130f
    private fun flyR(q: Float) = mix(62f, 15f, near(q))

    private fun shot(c: Canvas, t: Float, light: Float) {
        val before = t < SplashPlan.KICK
        val come = smooth(seg(t, 1300f, SplashPlan.KICK))
        val q = seg(t, SplashPlan.KICK, SplashPlan.GOAL)
        if (!before) for (k in 0 until 3) {
            val fade = 1f - seg(t, SplashPlan.GOAL, SplashPlan.GOAL + 260f)
            if (fade <= 0f) break
            var n = 0
            for (i in 0..RIBBON) {
                val e = i / RIBBON.toFloat()
                val a = max(0f, q - 0.5f * (1f - e))
                val x = flyX(a)
                val y = flyY(a)
                val dx = flyX(a + 0.004f) - x
                val dy = flyY(a + 0.004f) - y
                val l = max(0.0001f, sqrt(dx * dx + dy * dy))
                val size = flyR(a) / 30f * e
                val off = (k - 1) * 10.5f * size
                val wide = 4.6f * size * fade
                ribbon[n++] = x - dy / l * (off + wide)
                ribbon[n++] = y + dx / l * (off + wide)
                ribbon[n++] = x - dy / l * (off - wide)
                ribbon[n++] = y + dx / l * (off - wide)
            }
            path.rewind()
            path.moveTo(ribbon[0], ribbon[1])
            for (i in 1..RIBBON) path.lineTo(ribbon[i * 4], ribbon[i * 4 + 1])
            for (i in RIBBON downTo 0) path.lineTo(ribbon[i * 4 + 2], ribbon[i * 4 + 3])
            path.close()
            c.drawPath(path, paint(TEAM[k], 0.85f))
        }
        val x = if (before) CENTER else flyX(q)
        val r = if (before) mix(40f, 62f, come) else flyR(q)
        val fall = if (t > SplashPlan.GOAL) min(60f, ((t - SplashPlan.GOAL) / 60f).pow(2)) else 0f
        val y = (if (before) mix(700f, 668f, come) else flyY(q)) + fall
        val sx = if (before) x else mix(CENTER, goalX, q)
        val sy = if (before) y + r * 0.93f else mix(726f, HORIZON + 22f, q)
        c.drawOval(sx - r * 1.05f, sy - r * 0.2f, sx + r * 1.05f, sy + r * 0.2f, paint(0xFF000000.toInt(), 0.42f * (if (before) 1f else 1f - q * 0.7f) * light))
        ball(c, x, y, r, if (before) 0.5f + smooth(seg(t, 600f, SplashPlan.KICK)) * 0.9f else 1.4f + q * 16f, if (before) 0.3f else 0.3f - q * 9f)
        if (light < 1f) c.drawRect(left - 12f, 560f, right + 12f, bottom + 20f, paint(0xFF020806.toInt(), (1f - light) * 0.6f))
        val wave = seg(t, SplashPlan.KICK, SplashPlan.KICK + 420f)
        if (wave > 0f && wave < 1f) {
            line.color = color(WHITE, 1f - wave)
            line.strokeWidth = 7f * (1f - wave)
            c.drawOval(CENTER - 60f - wave * 260f, 718f - 14f - wave * 56f, CENTER + 60f + wave * 260f, 718f + 14f + wave * 56f, line)
        }
    }

    // ---- A varrott labda: 12 ötszög és a köztük futó varrás, valódi gömbön forgatva

    private var sa = 0f
    private var ca = 1f
    private var sb = 0f
    private var cb = 1f
    private var pz = 0f
    private var px = 0f
    private var py = 0f

    private fun turn(a: FloatArray, i: Int) {
        val z = a[i + 2] * ca - a[i] * sa
        px = (a[i] * ca + a[i + 2] * sa) * 100f
        py = (a[i + 1] * cb - z * sb) * 100f
        pz = z * cb + a[i + 1] * sb
    }

    private fun ball(c: Canvas, x: Float, y: Float, r: Float, a: Float, b: Float) {
        sa = sin(a)
        ca = cos(a)
        sb = sin(b)
        cb = cos(b)
        c.save()
        c.translate(x, y)
        c.scale(r / 100f, r / 100f)
        c.drawCircle(0f, 0f, 100f, shader(skin, 1f))
        path.rewind()
        var i = 0
        while (i < SEAMS.size) {
            turn(SEAMS, i)
            val first = pz
            path.moveTo(px, py)
            turn(SEAMS, i + 9)
            if (first > 0f || pz > 0f) {
                turn(SEAMS, i + 3)
                path.lineTo(px, py)
                turn(SEAMS, i + 6)
                path.lineTo(px, py)
                turn(SEAMS, i + 9)
                path.lineTo(px, py)
            }
            i += 12
        }
        line.color = 0xFF5B6E65.toInt()
        line.strokeWidth = 3f
        c.drawPath(path, line)
        path.rewind()
        i = 0
        while (i < PATCHES.size) {
            var depth = 0f
            for (k in 0 until 5) {
                turn(PATCHES, i + k * 3)
                depth += pz
            }
            if (depth > 0.15f) {
                for (k in 0 until 5) {
                    turn(PATCHES, i + k * 3)
                    if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            i += 15
        }
        c.drawPath(path, paint(PageInk, 1f))
        c.drawCircle(0f, 0f, 100f, shader(shade, 1f))
        c.restore()
    }

    // ---- Ferde sávok, konfetti

    private fun wipe(c: Canvas, t: Float) {
        c.save()
        c.translate(CENTER, H / 2f)
        c.rotate(-17f)
        c.translate(-CENTER, -H / 2f)
        val over = max(1f, max(span / W, (bottom - top) / H))
        c.translate(CENTER, H / 2f)
        c.scale(over, over)
        c.translate(-CENTER, -H / 2f)
        val len = W + 420f
        var y = -150f
        for (i in BANDS.indices) {
            val h = BAND_H[i]
            val start = 5420f + abs(y + h / 2f - 330f) * 0.55f + noise(i + 3) * 110f
            val come = out(seg(t, start, start + 430f))
            val go = cube(seg(t, start + 560f, start + 1150f))
            if (come > 0f && go < 1f) {
                val x = if (i % 2 == 0) mix(-len - 260f, -210f, come) + go * (len + 260f) else mix(W + 230f, -210f, come) - go * (len + 260f)
                slant(c, x, y, len, h + 2f, BANDS[i], 1f, h * 0.5f)
            }
            y += h
        }
        c.restore()
    }

    private fun confetti(c: Canvas, t: Float, from: Float, x: Float, y: Float, power: Float) {
        val d = t - from
        if (d < 50f || d > 3400f) return
        val fade = 1f - seg(d, 2300f, 3400f)
        val far = (1f - exp(-d / 420f)) * 1300f * power
        for (k in 0 until 4) {
            path.rewind()
            var i = k
            while (i < 70) {
                val a = noise(i) * 6.28f
                val v = 0.12f + noise(i + 9) * 0.34f
                val s = 5f + noise(i + 31) * 8f
                val fx = x + cos(a) * far * v
                val fy = y + sin(a) * far * v * 0.9f + d * d * 0.000045f
                val f = cos(d / 130f + noise(i + 20) * 6.28f) * s * 0.6f
                path.moveTo(fx + s * 0.3f, fy - f)
                path.lineTo(fx + s * 1.3f, fy - f)
                path.lineTo(fx + s * 0.7f, fy + f)
                path.lineTo(fx - s * 0.3f, fy + f)
                path.close()
                i += 4
            }
            c.drawPath(path, paint(if (k == 3) WHITE else TEAM[k], fade))
        }
    }

    // ---- A felirat

    private fun backdrop(c: Canvas, t: Float) {
        c.drawRect(left, top, right, bottom, shader(night, 1f))
        val round = span + 260f
        for (i in 0 until 9) slant(
            c, left - 200f + (i * 74f + t / 40f * (1f + i % 3 * 0.5f)) % round, top - 10f, 26f + i % 3 * 22f, bottom - top + 20f, WHITE, 0.018f + i % 3 * 0.009f, 190f
        )
    }

    private fun title(c: Canvas, t: Float) {
        val come = out(seg(t, SplashPlan.CLASH - 480f, SplashPlan.CLASH))
        val recoil = sin(seg(t, SplashPlan.CLASH, SplashPlan.CLASH + 420f) * PI.toFloat()) * 9f
        val shake = if (t > SplashPlan.CLASH && t < SplashPlan.CLASH + 240f) sin(t / 9f) * 4f * (1f - seg(t, SplashPlan.CLASH, SplashPlan.CLASH + 240f)) else 0f
        val x1 = mix(left - tippW - 40f, X, come) - recoil
        val x2 = mix(right + 20f, X, come) + recoil
        c.save()
        c.translate(0f, shake)
        slant(c, x1, HIGH, tippW, 104f, WHITE, 1f, 22f)
        slant(c, x2, LOW, scoresW, 104f, GOLD, 1f, 22f)
        word(c, "TIPP", x1 + 24f, HIGH + 52f + tippSize * 0.355f, tippSize)
        val base = LOW + 52f + restSize * 0.355f
        word(c, "SC", x2 + 23f, base, restSize)
        word(c, "RES", x2 + 23f + scW + hole, base, restSize)
        c.restore()

        // A labda felülről esik, a TIPP tetején pattan egyet, és az O helyére ugrik
        val spot = x2 + 23f + scW + hole / 2f + 5f
        val fall = seg(t, 8050f, 8600f)
        val hop = seg(t, 8600f, SplashPlan.LANDS)
        if (fall > 0f) {
            val rest = restSize * 0.41f
            val bx = if (hop <= 0f) mix(330f, 130f, fall) else mix(130f, spot, hop)
            val by = if (hop <= 0f) mix(top - 70f, HIGH - 32f, fall * fall) else mix(HIGH - 32f, LOW + 52f, hop) - sin(hop * PI.toFloat()) * 190f * (1f - hop * 0.25f)
            val sit = seg(t, SplashPlan.LANDS, SplashPlan.LANDS + 500f)
            val bounce = if (sit > 0f && sit < 1f) 1f + sin(sit * 12f) * (1f - sit) * 0.12f else 1f
            val spin = seg(t, 8050f, SplashPlan.LANDS)
            ball(c, bx, by, mix(33f, rest, hop) * bounce, 6.285f * spin, mix(-5f, 0.55f, spin))
        }
        val ring = seg(t, 8600f, 8900f)
        if (ring > 0f && ring < 1f) {
            line.color = color(GOLD, 1f - ring)
            line.strokeWidth = 5f * (1f - ring)
            c.drawOval(100f - ring * 90f, HIGH - 6f - ring * 14f, 160f + ring * 90f, HIGH + 6f + ring * 14f, line)
        }
        val shine = seg(t, SplashPlan.LANDS + 150f, SplashPlan.LANDS + 850f)
        if (shine > 0f && shine < 1f) {
            c.save()
            half.rewind()
            plate(x1, HIGH, tippW)
            plate(x2, LOW, scoresW)
            c.clipPath(half)
            slant(c, mix(-90f, W + 40f, shine), HIGH - 6f, 46f, 230f, WHITE, 0.5f, 49f)
            c.restore()
        }
        slogan(c, "Tippelj okosabban.", LOW + 144f, out(seg(t, 10050f, 10500f)))
        slogan(c, "Nyerj okosabban.", LOW + 176f, out(seg(t, 10350f, 10800f)))
        val day = today
        val show = out(seg(t, SplashPlan.TODAY, SplashPlan.TODAY + 600f))
        if (day != null && show > 0f) {
            val dx = -(1f - show) * 60f
            slant(c, 22f + dx, 690f, 6f, if (day.note.isEmpty()) 30f else 54f, GREEN, show, 11f)
            val n = Math.round(day.count * out(seg(t, SplashPlan.TODAY, SplashPlan.TODAY + 1000f)))
            plain(c, "$n meccs ma", 50f + dx, 713f, 23f, heavy, WHITE, show)
            plain(c, day.note, 50f + dx, 740f, 16.5f, medium, 0xFFC9DAD1.toInt(), show)
        }
    }

    private fun plate(x: Float, y: Float, w: Float) {
        half.moveTo(x + 22f, y)
        half.lineTo(x + w + 22f, y)
        half.lineTo(x + w, y + 104f)
        half.lineTo(x, y + 104f)
        half.close()
    }

    private fun word(c: Canvas, s: String, x: Float, y: Float, size: Float) {
        text.typeface = heavy
        text.textSize = size
        text.textSkewX = -0.212f
        text.color = PageInk
        c.drawText(s, x, y, text)
        text.textSkewX = 0f
    }

    private fun slogan(c: Canvas, s: String, y: Float, show: Float) {
        if (show > 0f) plain(c, s, 26f, y + (1f - show) * 18f, 24f, heavy, WHITE, show)
    }

    private fun plain(c: Canvas, s: String, x: Float, y: Float, size: Float, face: Typeface, color: Int, alpha: Float) {
        text.typeface = face
        text.textSize = size
        text.color = color(color, alpha)
        c.drawText(s, x, y, text)
    }

    // ---- Ecsetek

    private fun slant(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int, alpha: Float, lean: Float = h * 0.22f) {
        path.rewind()
        path.moveTo(x + lean, y)
        path.lineTo(x + w + lean, y)
        path.lineTo(x + w, y + h)
        path.lineTo(x, y + h)
        path.close()
        c.drawPath(path, paint(color, alpha))
    }

    private fun paint(color: Int, alpha: Float): Paint {
        fill.color = color(color, alpha)
        return fill
    }

    private fun shader(s: Shader, alpha: Float): Paint {
        shaded.shader = s
        shaded.color = color(WHITE, alpha)
        return shaded
    }

    private companion object {
        const val W = 390f
        const val H = 844f
        const val CENTER = 195f
        const val HORIZON = 372f
        const val SLIT = 120f
        const val AIM = 0.74f
        const val X = 22f
        const val HIGH = 318f
        const val LOW = 430f
        const val RIBBON = 24
        const val WHITE = -1
        val DARK = 0xFF06140F.toInt()
        val PageInk = 0xFF0B2119.toInt()
        val RED = 0xFFC9323E.toInt()
        val GOLD = 0xFFFFB020.toInt()
        val GREEN = 0xFF2DBF81.toInt()
        val TEAM = intArrayOf(RED, GOLD, GREEN)
        val BANDS = intArrayOf(RED, DARK, GOLD, WHITE, GREEN, DARK, RED, GOLD, DARK, GREEN, WHITE, RED, DARK, GOLD, GREEN)
        val BAND_H = floatArrayOf(120f, 64f, 92f, 12f, 132f, 88f, 34f, 16f, 120f, 58f, 10f, 104f, 70f, 60f, 130f)

        /** x, y, felkapcsolás ideje */
        val LAMPS = arrayOf(floatArrayOf(40f, 120f, 250f), floatArrayOf(350f, 120f, 450f), floatArrayOf(96f, 66f, 750f), floatArrayOf(294f, 66f, 900f))

        private val NOISE = FloatArray(128) { i ->
            val s = sin(i * 127.1 + 11.7) * 43758.5453
            (s - kotlin.math.floor(s)).toFloat()
        }

        fun noise(i: Int) = NOISE[i]
        fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
        fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
        fun out(k: Float) = 1f - cube(1f - k)
        fun cube(k: Float) = k * k * k
        fun smooth(k: Float) = k * k * (3f - 2f * k)
        fun spring(k: Float) = if (k <= 0f || k >= 1f) k else 2f.pow(-9f * k) * sin((k * 9f - 0.75f) * 2.094f) + 1f
        fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        fun color(c: Int, alpha: Float) = ((alpha.coerceIn(0f, 1f) * 255f).toInt() shl 24) or (c and 0xFFFFFF)

        // A labda az ikozaéder csúcsaiból: minden csúcs körül egy ötszög, az élek közepén varrás
        private val CORNERS: List<DoubleArray> = ArrayList<DoubleArray>().apply {
            val f = (1 + sqrt(5.0)) / 2
            for (a in doubleArrayOf(-1.0, 1.0)) for (b in doubleArrayOf(-f, f)) {
                add(doubleArrayOf(0.0, a, b))
                add(doubleArrayOf(a, b, 0.0))
                add(doubleArrayOf(b, 0.0, a))
            }
        }

        private fun length(v: DoubleArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        private fun between(p: DoubleArray, q: DoubleArray, k: Double): DoubleArray {
            val v = DoubleArray(3) { p[it] + (q[it] - p[it]) * k }
            val l = length(v)
            return DoubleArray(3) { v[it] / l }
        }

        private fun neighbours(p: DoubleArray) = CORNERS.filter { q ->
            val d = length(DoubleArray(3) { p[it] - q[it] })
            d > 0.1 && d < 2.1
        }

        val PATCHES: FloatArray = CORNERS.flatMap { p ->
            val c = between(p, p, 0.0)
            val near = neighbours(p)
            val e = between(p, near[0], 1.0 / 3).let { u -> DoubleArray(3) { u[it] - c[it] } }
            val f = doubleArrayOf(c[1] * e[2] - c[2] * e[1], c[2] * e[0] - c[0] * e[2], c[0] * e[1] - c[1] * e[0])
            near.map { between(p, it, 1.0 / 3) }.sortedBy { q ->
                val d = DoubleArray(3) { q[it] - c[it] }
                atan2(d[0] * f[0] + d[1] * f[1] + d[2] * f[2], d[0] * e[0] + d[1] * e[1] + d[2] * e[2])
            }.flatMap { it.map(Double::toFloat) }
        }.toFloatArray()

        val SEAMS: FloatArray = CORNERS.flatMapIndexed { i, p ->
            neighbours(p).filter { CORNERS.indexOf(it) > i }.flatMap { q -> (0..3).flatMap { k -> between(p, q, 1.0 / 3 + k / 9.0).map(Double::toFloat) } }
        }.toFloatArray()
    }
}
