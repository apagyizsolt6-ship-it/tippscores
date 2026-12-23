package com.example.tippscores.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.tippscores.domain.SplashPlan
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin

/** Az indító kép rajzolója: a régi stadionos és az új, rövid jelenetek is ezt tudják. */
internal interface SplashPainter {
    var today: SplashPlan.Today?

    /** Mikor kezdődjön a nyitás (ezredmásodperc). */
    val openAt: Float

    /** Meddig tart a nyitás (ezredmásodperc). */
    val openMs: Float

    /** [t]: ezredmásodperc; [open]: 0 zárt, 1 teljesen nyitva. A vászon legyen üres. */
    fun draw(c: Canvas, t: Float, open: Float)
}

/** Az indító animációk listája; a 0. a régi stadionos jelenet. */
internal object SplashScenes {
    val NAMES = listOf(
        "Stadion", "Csempék", "Pattogó labda", "Fibonacci", "Szelvénynyomtató", "Eredményjelző", "Kezdőkör", "Szorzó-eső",
        "Taktikatábla", "Radar", "Kártyapakli", "Neon", "Kapuháló", "Színes buborékok", "Tűzijáték", "Mexikói hullám", "VAR",
        "Pénzfeldobás", "Szurkolói sál", "Trófea", "Mez", "Papírrepülő", "Tizenegyes", "Visszaszámlálás", "Hosszabbítás-tábla",
        "Retró 8-bit", "Kirakós", "Glitch", "Napfelkelte", "Dominó"
    )
    val COUNT get() = NAMES.size

    fun painter(id: Int, width: Float, height: Float): SplashPainter =
        if (id <= 0 || id >= COUNT) SplashRenderer(width, height) else SceneRenderer(width, height, id)
}

/** A nyitás módja: elhalványul, körben kinyílik, vagy sávonként tűnik el. */
private const val FADE = 0
private const val CIRCLE = 1
private const val ROWS = 2
private const val GLITCHY = 3

private fun C(v: Long) = v.toInt()
private val LEAGUE = intArrayOf(C(0xFF1A73E8), C(0xFF7B2CBF), C(0xFFE63946), C(0xFFFF7A00), C(0xFF2A9D8F), C(0xFFF25C9A), C(0xFF12B76A), C(0xFFB23CF0))
private val HEAD = intArrayOf(C(0xFF5B3DF5), C(0xFFB23CF0), C(0xFFFF5C8A))
private val INK = C(0xFF141B34)
private val SOFT = C(0xFF5F6782)
private val PAGE = C(0xFFF4F5FB)
private val NAVY = C(0xFF10122B)
private val WHITE = C(0xFFFFFFFF)
private const val W = 390f
private const val H = 844f

private fun clamp(v: Float, a: Float = 0f, b: Float = 1f) = max(a, min(b, v))
private fun seg(t: Float, a: Float, b: Float) = clamp((t - a) / (b - a))
private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
private fun out(k: Float) = 1f - (1f - k).pow(3)
private fun inout(k: Float) = if (k < 0.5f) 4f * k * k * k else 1f - (-2f * k + 2f).pow(3) / 2f
private fun spring(k: Float) = if (k <= 0f || k >= 1f) k else 2f.pow(-9f * k) * sin((k * 9f - 0.75f) * 2.094f) + 1f
private fun deg(rad: Float) = rad * 180f / PI.toFloat()
private val PIf = PI.toFloat()
private fun alpha(c: Int, a: Float): Int = (clamp(((c ushr 24) and 255) / 255f * a) * 255f).toInt() shl 24 or (c and 0xFFFFFF)

/**
 * Az új, kb. 3–4 másodperces jelenetek. 390 × 844-es rajzlapra készülnek, ezt fedőn nagyítja a kijelzőre.
 * A végén a kép átlátszóvá válik (elhalványul, körben kinyílik vagy sávonként eltűnik), alatta a főképernyő.
 */
internal class SceneRenderer(width: Float, height: Float, private val id: Int) : SplashPainter {
    @Volatile
    override var today: SplashPlan.Today? = null

    private val zoom = max(width / W, height / H)
    private val dx = (width - W * zoom) / 2f
    private val dy = (height - H * zoom) / 2f

    // A nyitás kezdete és hossza másodpercben, a módja és a kör közepe
    private val plan: FloatArray = when (id) {
        1 -> floatArrayOf(2.2f, 0.7f, 0f)
        2 -> floatArrayOf(3.0f, 0.6f, 1f, W / 2f, 380f)
        3 -> floatArrayOf(3.3f, 0.7f, 0f)
        4, 5, 8 -> floatArrayOf(3.2f, 0.7f, 0f)
        6, 7, 10, 11, 13 -> floatArrayOf(2.9f, 0.7f, 0f)
        9 -> floatArrayOf(3.1f, 0.7f, 1f, W / 2f, H / 2f - 20f)
        12 -> floatArrayOf(3.0f, 0.7f, 0f)
        17 -> floatArrayOf(3.0f, 0.7f, 1f, W / 2f, 420f)
        23 -> floatArrayOf(3.2f, 0.7f, 1f, W / 2f, H / 2f - 30f)
        25 -> floatArrayOf(3.5f, 0.7f, 2f)
        27 -> floatArrayOf(3.0f, 0.6f, 3f)
        15, 18, 20 -> floatArrayOf(3.3f, 0.7f, 0f)
        24, 29 -> floatArrayOf(3.5f, 0.7f, 0f)
        else -> floatArrayOf(3.4f, 0.7f, 0f)
    }
    override val openAt: Float = plan[0] * 1000f
    override val openMs: Float = plan[1] * 1000f

    private lateinit var cv: Canvas
    private var ga = 1f
    private val gaStack = FloatArray(32)
    private var depth = 0
    private val pf = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ps = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val pt = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val add = PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val heavy: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val bold: Typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    private val mono: Typeface = Typeface.MONOSPACE
    private val path = Path()
    private val rect = RectF()

    override fun draw(c: Canvas, t: Float, open: Float) {
        cv = c
        ga = 1f
        depth = 0
        val s = t / 1000f
        c.save()
        c.translate(dx, dy)
        c.scale(zoom, zoom)
        try {
            scene(s)
        } catch (e: Exception) {
            // egy hibás képkocka ne állítsa meg az indulást
        }
        c.restore()
        if (open > 0f) reveal(c, open)
    }

    /** Átlátszóvá teszi a képet a nyitás módja szerint. */
    private fun reveal(c: Canvas, k: Float) {
        val mode = plan[2].toInt()
        when (mode) {
            CIRCLE -> {
                cut.color = WHITE
                c.save(); c.translate(dx, dy); c.scale(zoom, zoom)
                c.drawCircle(plan[3], plan[4], inout(k) * 980f, cut)
                c.restore()
            }
            ROWS -> {
                cut.color = WHITE
                val n = floor(k * 12f).toInt()
                val hh = c.height / 12f
                for (i in 0 until min(12, n + 1)) {
                    if (i < n || k >= 1f) c.drawRect(0f, i * hh, c.width.toFloat(), (i + 1) * hh + 1f, cut)
                }
                if (k >= 1f) c.drawColor(0, PorterDuff.Mode.CLEAR)
            }
            GLITCHY -> {
                cut.color = WHITE
                val hh = c.height / 14f
                for (i in 0 until 14) if (rnd(i + 40, 7) < k * 1.3f) c.drawRect(0f, i * hh, c.width.toFloat(), (i + 1) * hh + 1f, cut)
                if (k >= 1f) c.drawColor(0, PorterDuff.Mode.CLEAR)
            }
            else -> {
                cut.color = alpha(WHITE, out(k))
                c.drawPaint(cut)
            }
        }
    }

    private fun scene(t: Float) {
        when (id) {
            1 -> tiles(t); 2 -> bouncy(t); 3 -> fibo(t); 4 -> slip(t); 5 -> board(t); 6 -> kickoff(t); 7 -> rain(t)
            8 -> tactics(t); 9 -> radar(t); 10 -> deck(t); 11 -> neon(t); 12 -> net(t); 13 -> blobs(t); 14 -> fireworks(t)
            15 -> wave(t); 16 -> vcheck(t); 17 -> coin(t); 18 -> scarf(t); 19 -> trophy(t); 20 -> jersey(t); 21 -> plane(t)
            22 -> penalty(t); 23 -> countdown(t); 24 -> led(t); 25 -> retro(t); 26 -> puzzle(t); 27 -> glitch(t); 28 -> sunrise(t)
            29 -> domino(t)
        }
    }

    // ================= rajzoló segédek =================

    private fun save() { gaStack[depth++] = ga; cv.save() }
    private fun restore() { ga = gaStack[--depth]; cv.restore() }
    private fun translate(x: Float, y: Float) = cv.translate(x, y)
    private fun rotate(rad: Float) = cv.rotate(deg(rad))
    private fun scale(x: Float, y: Float = x) = cv.scale(x, y)

    private fun fill(color: Int, a: Float = 1f): Paint { pf.shader = null; pf.xfermode = null; pf.color = alpha(color, a * ga); return pf }
    private fun shade(s: Shader, a: Float = 1f): Paint { pf.xfermode = null; pf.shader = s; pf.color = alpha(WHITE, a * ga); return pf }
    private fun line(color: Int, width: Float, a: Float = 1f): Paint { ps.shader = null; ps.pathEffect = null; ps.strokeWidth = width; ps.color = alpha(color, a * ga); return ps }
    private fun grad(x0: Float, y0: Float, x1: Float, y1: Float, cols: IntArray) = LinearGradient(x0, y0, x1, y1, cols, null, Shader.TileMode.CLAMP)
    private fun hex(c: Int, a: Float) = alpha(c, a)

    private fun box(x: Float, y: Float, w: Float, h: Float, p: Paint) { cv.drawRect(x, y, x + w, y + h, p) }
    private fun rr(x: Float, y: Float, w: Float, h: Float, r: Float, p: Paint) {
        if (w <= 0f || h <= 0f) return
        val q = min(r, min(w, h) / 2f)
        rect.set(x, y, x + w, y + h); cv.drawRoundRect(rect, q, q, p)
    }
    private fun clipRR(x: Float, y: Float, w: Float, h: Float, r: Float) {
        val q = min(r, min(abs(w), abs(h)) / 2f)
        path.reset(); rect.set(x, y, x + max(w, 0.1f), y + max(h, 0.1f)); path.addRoundRect(rect, q, q, Path.Direction.CW); cv.clipPath(path)
    }
    private fun dot(x: Float, y: Float, r: Float, p: Paint) = cv.drawCircle(x, y, r, p)
    private fun seg2(x0: Float, y0: Float, x1: Float, y1: Float, p: Paint) = cv.drawLine(x0, y0, x1, y1, p)

    /** Szöveg; [mid]: függőlegesen középre igazít. */
    private fun text(s: String, x: Float, y: Float, size: Float, color: Int, face: Typeface = heavy, align: Paint.Align = Paint.Align.CENTER, mid: Boolean = true, a: Float = 1f, shader: Shader? = null) {
        pt.typeface = face; pt.textSize = size; pt.textAlign = align; pt.shader = shader; pt.color = alpha(color, a * ga); pt.style = Paint.Style.FILL
        if (shader != null) pt.alpha = (255 * clamp(a * ga)).toInt()
        val fm = pt.fontMetrics
        cv.drawText(s, x, if (mid) y - (fm.ascent + fm.descent) / 2f else y, pt)
        pt.shader = null
    }
    private fun measure(s: String, size: Float, face: Typeface = heavy): Float { pt.typeface = face; pt.textSize = size; return pt.measureText(s) }

    private fun ball(x: Float, y: Float, r: Float, rot: Float) {
        save(); translate(x, y); rotate(rot)
        dot(0f, 0f, r, fill(WHITE))
        dot(0f, 0f, r, line(INK, max(1f, r * 0.09f)))
        val p = fill(INK)
        pent(0f, 0f, r * 0.36f, p)
        for (i in 0 until 5) { val a = -PIf / 2f + i * 2f * PIf / 5f; pent(cos(a) * r * 0.86f, sin(a) * r * 0.86f, r * 0.22f, p) }
        restore()
    }
    private fun pent(cx: Float, cy: Float, rad: Float, p: Paint) {
        path.reset()
        for (i in 0 until 5) { val a = -PIf / 2f + i * 2f * PIf / 5f; val px = cx + cos(a) * rad; val py = cy + sin(a) * rad; if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }
        path.close(); cv.drawPath(path, p)
    }

    /** A TippScores felirat labdával; [dark]: sötét betű világos alapon. */
    private fun logo(x: Float, y: Float, s: Float, a: Float, dark: Boolean) {
        if (a <= 0f || s <= 0f) return
        save(); ga *= clamp(a); translate(x, y); scale(s)
        val tw = measure("TippScores", 46f)
        text("TippScores", 16f, 0f, 46f, if (dark) INK else WHITE)
        ball(16f - tw / 2f - 22f, 0f, 16f, 0f)
        restore()
    }

    /** Átmenetes, kerek kártya a logóval. */
    private fun logoPill(cx: Float, cy: Float, k: Float, a: Float = 1f) {
        val s = spring(k)
        if (s <= 0f) return
        save(); ga *= a
        rr(cx - 172f * s, cy - 46f, 344f * s, 92f, 46f, shade(grad(cx - 172f, 0f, cx + 172f, 0f, HEAD)))
        restore()
        logo(cx, cy, s, min(1f, k * 2f) * a, false)
    }

    private fun bgHead() { cv.drawRect(0f, 0f, W, H, shade(grad(0f, 0f, W * 0.4f, H, HEAD))) }
    private fun rnd(i: Int, f: Int): Float { val v = sin(f * 12.9898f + i * 78.233f) * 43758.547f; return v - floor(v) }

    // ================= 1: csempék =================
    private fun tiles(t: Float) {
        box(0f, 0f, W, H, fill(NAVY, 1f - out(seg(t, 2.2f, 2.9f))))
        val leave = seg(t, 2.2f, 2.9f)
        for (i in 0 until 8) {
            val k = seg(t, 0.05f + i * 0.09f, 0.65f + i * 0.09f); if (k <= 0f) continue
            val y = mix(-120f, 40f + i * 100f, spring(k))
            val ddx = (if (i % 2 == 1) 1f else -1f) * W * 1.2f * inout(leave)
            val col = LEAGUE[(i * 3) % 8]
            save(); translate(ddx, 0f)
            rr(18f, y, W - 36f, 86f, 26f, fill(col, 0.22f)); rr(18f, y, W - 36f, 86f, 26f, line(col, 2f, 0.55f))
            rr(30f, y + 26f, 60f, 34f, 17f, fill(col))
            rr(108f, y + 22f, 130f + (i * 37) % 70, 12f, 6f, fill(WHITE, 0.55f))
            rr(108f, y + 46f, 100f + (i * 53) % 80, 12f, 6f, fill(WHITE, 0.35f))
            for (k2 in 0 until 3) rr(W - 150f + k2 * 42f, y + 28f, 36f, 30f, 15f, fill(WHITE, 0.14f))
            restore()
        }
        val sw = seg(t, 1.0f, 1.6f)
        if (sw > 0f && sw < 1f) {
            save(); ga = 0.85f * sin(sw * PIf); translate(mix(-W, W, inout(sw)), 0f); rotate(-0.35f)
            box(-100f, -200f, 260f, 1400f, shade(grad(-200f, 0f, 300f, 0f, HEAD))); restore()
        }
        val pop = seg(t, 1.25f, 1.9f)
        if (pop > 0f) {
            val s = spring(pop); val cy = mix(H / 2f, 66f, inout(leave)); val sc = mix(1f, 0.62f, inout(leave))
            save(); ga = 1f - leave
            rr(W / 2f - 172f * s, cy - 48f * s, 344f * s, 96f * s, 48f * s, shade(grad(0f, cy - 50f, W, cy + 50f, HEAD)))
            restore()
            logo(W / 2f, cy, s * sc, min(1f, pop * 2f) * (1f - out(leave)), false)
        }
    }

    // ================= 2: pattogó labda =================
    private val conf = Array(46) { i -> floatArrayOf((i * 137.5f) * PIf / 180f, 180f + (i * 71) % 160, 6f + (i % 4) * 2f, (i % 8).toFloat(), (i % 2).toFloat()) }
    private fun bouncy(t: Float) {
        bgHead()
        val floor = 640f
        rr(30f, floor + 40f, W - 60f, 6f, 3f, fill(WHITE, 0.12f))
        val times = floatArrayOf(0f, 0.55f, 1.05f, 1.5f, 1.9f)
        val xs = floatArrayOf(-40f, 70f, 170f, 270f, W / 2f)
        var bx = W / 2f; var by = floor; var squash = 0f; var rot = 0f
        for (i in 0 until 4) if (t >= times[i] && t < times[i + 1]) {
            val k = seg(t, times[i], times[i + 1])
            bx = mix(xs[i], xs[i + 1], k); by = floor - sin(k * PIf) * (if (i == 0) 300f else mix(240f, 160f, i / 3f)); rot = t * 8f
        }
        if (t >= times[4]) { bx = W / 2f; by = floor; squash = sin(seg(t, 1.9f, 2.15f) * PIf) }
        val odds = arrayOf("1,85", "3,40", "2,10")
        for (i in 1 until 4) {
            val k = seg(t, times[i], times[i] + 0.7f)
            if (k > 0f && k < 1f) { rect.set(xs[i] - 20f - k * 80f, floor + 34f - 6f - k * 18f, xs[i] + 20f + k * 80f, floor + 34f + 6f + k * 18f); cv.drawOval(rect, line(LEAGUE[i * 2], 6f * (1f - k) + 1f, 1f - k)) }
            val kk = seg(t, times[i], times[i] + 1.0f)
            if (kk > 0f && t < 2.3f) {
                val y = floor - 60f - out(kk) * 230f + i * 10f; val x = xs[i]
                save(); ga = min(1f, kk * 4f) * (1f - seg(t, 2.0f, 2.3f))
                rr(x - 34f, y - 17f, 68f, 34f, 17f, fill(WHITE)); text(odds[i - 1], x, y + 1f, 15f, LEAGUE[i * 2]); restore()
            }
        }
        if (t < 2.15f) { val r = 34f; save(); translate(bx, by + r); scale(1f + squash * 0.35f, 1f - squash * 0.3f); ball(0f, -r, r, rot); restore() }
        val burst = seg(t, 2.05f, 3.0f)
        if (burst > 0f && burst < 1f) for (p in conf) {
            val d = out(burst) * p[1]; val x = W / 2f + cos(p[0]) * d; val y = floor - 40f + sin(p[0]) * d + burst * burst * 160f
            save(); ga = 1f - burst; translate(x, y); rotate(p[0] + burst * 6f)
            val f = fill(LEAGUE[p[3].toInt()]); if (p[4] > 0f) rr(-p[2] / 2f, -p[2], p[2], p[2] * 2f, p[2] / 2f, f) else dot(0f, 0f, p[2] / 2f, f)
            restore()
        }
        val pop = seg(t, 2.1f, 2.7f)
        if (pop > 0f) { logo(W / 2f, 380f, spring(pop), min(1f, pop * 3f), false); text("Tippelj okosabban", W / 2f, 436f, 17f, WHITE, bold, a = seg(t, 2.5f, 2.9f)) }
    }

    // ================= 3: Fibonacci =================
    private val fib = intArrayOf(1, 1, 2, 3, 5, 8, 13)
    private val sq: List<IntArray> = run {
        val out = ArrayList<IntArray>(); var x0 = 0; var y0 = 0; var x1 = 1; var y1 = 1
        out.add(intArrayOf(0, 0, 1, 3))
        for (i in 1 until fib.size) {
            val s = fib[i]; val d = (i - 1) % 4; var x: Int; var y: Int
            when (d) { 0 -> { x = x1; y = y0; x1 += s }; 1 -> { x = x0; y = y1; y1 += s }; 2 -> { x = x0 - s; y = y0; x0 -= s }; else -> { x = x0; y = y0 - s; y0 -= s } }
            out.add(intArrayOf(x, y, s, d))
        }
        out
    }
    private val u = 25f
    private val ox = (W - 13 * u) / 2f + 3 * u
    private val oy = (H - 21 * u) / 2f + 5 * u + 10f
    private fun fibo(t: Float) {
        box(0f, 0f, W, H, fill(PAGE))
        val up = seg(t, 3.3f, 4.0f)
        save(); translate(0f, -inout(up) * H * 1.05f)
        sq.forEachIndexed { i, q ->
            val k = seg(t, 0.1f + i * 0.18f, 0.5f + i * 0.18f); if (k <= 0f) return@forEachIndexed
            val px = ox + q[0] * u; val py = oy + q[1] * u; val w = q[2] * u; val s = spring(k)
            save(); translate(px + w / 2f, py + w / 2f); scale(s)
            val col = LEAGUE[i % 8]
            rr(-w / 2f + 2f, -w / 2f + 2f, w - 4f, w - 4f, min(18f, w * 0.28f), fill(col, 0.16f))
            rr(-w / 2f + 2f, -w / 2f + 2f, w - 4f, w - 4f, min(18f, w * 0.28f), line(col, 2f, 0.6f))
            text(fib[i].toString(), 0f, 1f, max(11f, min(54f, w * 0.36f)), col, a = min(1f, k * 2f))
            restore()
        }
        val sp = seg(t, 1.4f, 2.9f); val done = sp * sq.size
        var bx = Float.NaN; var by = 0f
        val p = line(C(0xFF5B3DF5), 5f)
        for (i in sq.indices) {
            val part = clamp(done - i); if (part <= 0f) break
            val q = sq[i]; val x = q[0].toFloat(); val y = q[1].toFloat(); val s = q[2].toFloat()
            val cx: Float; val cy: Float; val ax: Float; val ay: Float; val bx2: Float; val by2: Float
            when (q[3]) {
                0 -> { cx = x; cy = y + s; ax = x; ay = y; bx2 = x + s; by2 = y + s }
                1 -> { cx = x; cy = y; ax = x + s; ay = y; bx2 = x; by2 = y + s }
                2 -> { cx = x + s; cy = y; ax = x + s; ay = y + s; bx2 = x; by2 = y }
                else -> { cx = x + s; cy = y + s; ax = x; ay = y + s; bx2 = x + s; by2 = y }
            }
            val a0 = atan2(ay - cy, ax - cx); val a1 = atan2(by2 - cy, bx2 - cx)
            var dd = a1 - a0; while (dd > PIf) dd -= 2 * PIf; while (dd <= -PIf) dd += 2 * PIf
            val ccx = ox + cx * u; val ccy = oy + cy * u; val r = s * u
            rect.set(ccx - r, ccy - r, ccx + r, ccy + r)
            cv.drawArc(rect, deg(a0), deg(dd * part), false, p)
            val e = a0 + dd * part; bx = ccx + cos(e) * r; by = ccy + sin(e) * r
        }
        if (!bx.isNaN() && t < 3.3f) ball(bx, by, mix(8f, 24f, sp), t * 7f)
        val lg = seg(t, 2.8f, 3.3f)
        if (lg > 0f) {
            val lx = ox + 3.5f * u; val ly = oy + 9.5f * u
            save(); ga = min(1f, lg * 2f); rr(lx - 150f * spring(lg), ly - 44f, 300f * spring(lg), 88f, 44f, shade(grad(lx - 150f, 0f, lx + 150f, 0f, HEAD))); restore()
            logo(lx, ly, 0.8f * spring(lg), min(1f, lg * 2f), false)
        }
        restore()
    }

    // ================= 4: szelvénynyomtató =================
    private val legs = arrayOf(arrayOf("Arbroath – Inverness", "X", "3,55"), arrayOf("Ross County – Montrose", "1", "1,06"), arrayOf("FAR Rabat – Amal Tiznit", "1", "1,27"), arrayOf("Ayr – Morton", "1", "1,66"))
    private val legCol = intArrayOf(C(0xFF7B2CBF), C(0xFFF25C9A), C(0xFFE63946), C(0xFF1A73E8))
    private fun slip(t: Float) {
        val up = seg(t, 3.2f, 3.9f)
        box(0f, 0f, W, H, fill(NAVY))
        save(); translate(0f, -inout(up) * H)
        logo(W / 2f, 96f, 0.72f, seg(t, 1.8f, 2.3f), false)
        rr(30f, 150f, W - 60f, 26f, 13f, fill(C(0xFF2A2E55)))
        val len = out(seg(t, 0.1f, 1.6f)) * 470f
        save(); clipRR(48f, 163f, W - 96f, len, 18f)
        rr(48f, 163f, W - 96f, 480f, 18f, fill(WHITE))
        text("Kötési szelvény", 68f, 200f, 18f, INK, align = Paint.Align.LEFT)
        text("4 esemény · 2 000 Ft", 68f, 222f, 12f, C(0xFF9AA0B8), bold, Paint.Align.LEFT)
        legs.forEachIndexed { i, l ->
            val y = 262f + i * 62f
            text(l[0], 68f, y, 14f, INK, bold, Paint.Align.LEFT)
            text("Tipp: " + l[1], 68f, y + 20f, 12f, SOFT, bold, Paint.Align.LEFT)
            rr(W - 128f, y - 6f, 62f, 28f, 14f, fill(legCol[i])); text(l[2], W - 97f, y + 8f, 13f, WHITE)
            val dl = line(C(0xFFE3E6F0), 1.5f); dl.pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f, 5f), 0f); seg2(68f, y + 38f, W - 66f, y + 38f, dl); dl.pathEffect = null
        }
        val tot = mix(1f, 9.42f, out(seg(t, 1.3f, 2.1f)))
        text("Eredő szorzó", 68f, 530f, 15f, INK, bold, Paint.Align.LEFT)
        text(String.format(java.util.Locale("hu", "HU"), "%.2f", tot), W - 66f, 530f, 26f, C(0xFF5B3DF5), align = Paint.Align.RIGHT)
        text("Nyeremény: " + String.format(java.util.Locale("hu", "HU"), "%,d", round(tot * 2000f).toInt()) + " Ft", W - 66f, 560f, 14f, SOFT, bold, Paint.Align.RIGHT)
        restore()
        val st = seg(t, 2.2f, 2.6f)
        if (st > 0f) {
            save(); translate(W - 120f, 420f); rotate(-0.22f); scale(mix(2.2f, 1f, out(st))); ga = min(1f, st * 2f) * 0.92f
            rr(-80f, -32f, 160f, 64f, 32f, line(C(0xFF12B76A), 5f)); text("NYERT ✓", 0f, 2f, 26f, C(0xFF12B76A)); restore()
        }
        restore()
    }

    // ================= 5: eredményjelző =================
    private val letters = "ABCDEFGHIJKLMNOPRSTUVZ0123456789"
    private fun flap(x: Float, y: Float, w: Float, h: Float, ch: String, flip: Float, col: Int) {
        save(); translate(x + w / 2f, y + h / 2f); scale(1f, max(0.08f, abs(cos(flip * PIf))))
        rr(-w / 2f, -h / 2f, w, h, 8f, fill(col)); text(ch, 0f, 2f, h * 0.62f, WHITE); restore()
        box(x, y + h / 2f - 1f, w, 2f, fill(C(0xFF000000), 0.35f))
    }
    private fun board(t: Float) {
        val rev = seg(t, 3.2f, 3.9f)
        box(0f, 0f, W, H, fill(INK, 1f - rev))
        val word = "TIPPSCORES"; val cw = 33f; val gap = 3f; val x0 = (W - (cw * 10 + gap * 9)) / 2f
        for (i in 0 until 10) {
            val settle = 0.4f + i * 0.13f
            val ch = if (t >= settle) word[i].toString() else letters[((t * 22f).toInt() + i * 7) % letters.length].toString()
            val flip = if (t >= settle) 0f else (t * 22f) % 1f
            val drop = seg(rev, i * 0.05f, i * 0.05f + 0.5f); if (drop >= 1f) continue
            save(); translate(0f, drop * drop * H)
            flap(x0 + i * (cw + gap), 300f, cw, 54f, ch, flip * 0.35f, if (t >= settle) LEAGUE[i % 8] else C(0xFF2A2E55))
            restore()
        }
        val score = arrayOf(if (t < 2.0f) "0" else "2", ":", if (t < 2.5f) "0" else "1")
        for (i in 0 until 3) {
            val fl = if (i == 0) seg(t, 1.9f, 2.1f) else if (i == 2) seg(t, 2.4f, 2.6f) else 0f
            val drop = seg(rev, 0.3f + i * 0.05f, 0.8f + i * 0.05f); if (drop >= 1f) continue
            save(); translate(0f, drop * drop * H)
            if (i == 1) text(":", W / 2f, 452f, 70f, WHITE)
            else flap(W / 2f + (if (i == 0) -110f else 30f), 404f, 80f, 100f, score[i], if (fl > 0f && fl < 1f) fl else 0f, C(0xFF5B3DF5))
            restore()
        }
        text("Hazai", W / 2f - 70f, 540f, 15f, C(0xFF9AA0C3), bold, a = 1f - rev)
        text("Vendég", W / 2f + 70f, 540f, 15f, C(0xFF9AA0C3), bold, a = 1f - rev)
        text("Tippelj okosabban", W / 2f, 600f, 17f, WHITE, bold, a = seg(t, 2.6f, 3.0f) * (1f - rev))
    }

    // ================= 6: kezdőkör =================
    private fun kickoff(t: Float) {
        val zoomK = seg(t, 2.9f, 3.6f)
        save(); translate(W / 2f, H / 2f); scale(1f + inout(zoomK) * 3f); translate(-W / 2f, -H / 2f)
        for (i in 0 until 9) box(0f, i * H / 9f, W, H / 9f + 1f, fill(if (i % 2 == 1) C(0xFF5B3DF5) else C(0xFF6A4CFF)))
        val p = line(WHITE, 4f, 0.9f)
        val l1 = out(seg(t, 0.15f, 0.7f)); seg2(W / 2f - l1 * W / 2f, H / 2f, W / 2f + l1 * W / 2f, H / 2f, p)
        val l2 = seg(t, 0.45f, 1.2f); rect.set(W / 2f - 92f, H / 2f - 92f, W / 2f + 92f, H / 2f + 92f); cv.drawArc(rect, -90f, 360f * l2, false, p)
        val l3 = out(seg(t, 0.9f, 1.5f))
        for ((y, d) in listOf(40f to 1f, H - 40f to -1f)) {
            path.reset(); path.moveTo(W / 2f - 130f * l3, y); path.lineTo(W / 2f - 130f * l3, y + d * 120f * l3); path.lineTo(W / 2f + 130f * l3, y + d * 120f * l3); path.lineTo(W / 2f + 130f * l3, y); cv.drawPath(path, p)
        }
        dot(W / 2f, H / 2f, 5f, fill(WHITE))
        val kick = seg(t, 1.6f, 2.2f)
        if (t > 1.1f && kick < 1f) { val k = out(kick); ball(W / 2f + k * 60f, H / 2f - k * 330f, mix(26f, 10f, k), t * 10f) }
        val lg = seg(t, 1.9f, 2.5f)
        if (lg > 0f) { dot(W / 2f, H / 2f, 92f * spring(lg), shade(grad(W / 2f - 92f, 0f, W / 2f + 92f, 0f, HEAD))); logo(W / 2f, H / 2f, 0.5f * spring(lg), min(1f, lg * 2f), false) }
        restore()
    }

    // ================= 7: szorzó-eső =================
    private fun rain(t: Float) {
        box(0f, 0f, W, H, fill(NAVY))
        val slow = 1f - 0.8f * seg(t, 1.6f, 2.4f); val fade = 1f - seg(t, 2.0f, 2.8f)
        for (ci in 0 until 9) {
            val x = 22f + ci * 43f; val v = 260f + (ci * 97) % 190; val o = ((ci * 131) % 800).toFloat(); val col = LEAGUE[ci % 8]
            for (j in 0 until 10) {
                val y = (((o + t * v * slow - j * 46f) % (H + 200f)) + H + 200f) % (H + 200f) - 100f
                val n = String.format(java.util.Locale("hu", "HU"), "%.2f", 1f + ((ci * 7 + j * 13 + floor(t * 3f).toInt()) % 40) / 10f)
                text(n, x, y, 15f, if (j == 0) WHITE else col, bold, a = fade * (if (j == 0) 1f else 0.75f - j * 0.07f))
            }
        }
        val lg = seg(t, 1.5f, 2.2f)
        if (lg > 0f) logoPill(W / 2f, H / 2f, lg)
    }

    // ================= 8: taktikatábla =================
    private val form = arrayOf(floatArrayOf(195f, 760f), floatArrayOf(60f, 650f), floatArrayOf(150f, 670f), floatArrayOf(240f, 670f), floatArrayOf(330f, 650f), floatArrayOf(100f, 520f), floatArrayOf(195f, 545f), floatArrayOf(290f, 520f), floatArrayOf(80f, 380f), floatArrayOf(195f, 350f), floatArrayOf(310f, 380f))
    private fun tactics(t: Float) {
        val rev = seg(t, 3.2f, 3.9f)
        save(); translate(0f, inout(rev) * H)
        box(0f, 0f, W, H, fill(INK))
        val p = line(WHITE, 2f, 0.35f)
        rr(20f, 100f, W - 40f, H - 140f, 18f, p); seg2(20f, H / 2f + 30f, W - 20f, H / 2f + 30f, p); dot(W / 2f, H / 2f + 30f, 60f, p); box(W / 2f - 90f, 100f, 180f, 90f, p)
        val m = spring(seg(t, 0.1f, 1.1f))
        form.forEachIndexed { i, f ->
            val sx = 40f + (i * 83) % 310; val sy = 140f + (i * 151) % 600
            val x = mix(sx, f[0], m); val y = mix(sy, f[1], m)
            dot(x, y, 15f, fill(LEAGUE[i % 8])); dot(x, y, 15f, line(WHITE, 3f))
        }
        val chain = intArrayOf(0, 2, 6, 8, 9); val dr = seg(t, 1.1f, 1.9f)
        val dl = line(C(0xFFFFD166), 3f); dl.pathEffect = android.graphics.DashPathEffect(floatArrayOf(8f, 8f), 0f)
        for (i in 0 until chain.size - 1) {
            val k = clamp(dr * (chain.size - 1) - i); if (k <= 0f) break
            val a = form[chain[i]]; val b = form[chain[i + 1]]
            seg2(a[0], a[1], mix(a[0], b[0], k), mix(a[1], b[1], k), dl)
        }
        dl.pathEffect = null
        val pts = chain.map { form[it] } + listOf(floatArrayOf(W / 2f, 120f))
        val pb = seg(t, 1.6f, 2.5f); val pos = pb * (pts.size - 1); val si = min(pts.size - 2, floor(pos).toInt()); val sk = pos - si
        if (t > 1.6f && t < 2.7f) ball(mix(pts[si][0], pts[si + 1][0], sk), mix(pts[si][1], pts[si + 1][1], sk), 11f, t * 9f)
        val lg = seg(t, 2.4f, 2.9f)
        if (lg > 0f) { rr(W / 2f - 150f * spring(lg), 210f, 300f * spring(lg), 80f, 40f, shade(grad(0f, 0f, W, 0f, HEAD))); logo(W / 2f, 250f, 0.75f * spring(lg), min(1f, lg * 2f), false) }
        restore()
    }

    // ================= 9: radar =================
    private val blips = arrayOf(floatArrayOf(0.6f, 120f, 67f), floatArrayOf(2.1f, 190f, 12f), floatArrayOf(3.4f, 90f, 85f), floatArrayOf(4.5f, 220f, 0f), floatArrayOf(5.4f, 160f, 44f), floatArrayOf(1.3f, 240f, 0f), floatArrayOf(3.9f, 250f, 0f))
    private fun radar(t: Float) {
        box(0f, 0f, W, H, fill(C(0xFF0E1030)))
        val cx = W / 2f; val cy = H / 2f - 20f
        val ring = line(C(0xFF8B7BFF), 1.5f, 0.35f)
        for (r in floatArrayOf(60f, 130f, 200f, 270f)) dot(cx, cy, r, ring)
        seg2(cx - 270f, cy, cx + 270f, cy, ring); seg2(cx, cy - 270f, cx, cy + 270f, ring)
        val ang = t * 2.6f; val merge = seg(t, 1.9f, 2.5f)
        if (merge < 1f) for (k in 0 until 24) { val a = ang - k * 0.03f; seg2(cx, cy, cx + cos(a) * 270f, cy + sin(a) * 270f, line(C(0xFFB23CF0), 6f, 0.5f * (1f - k / 24f) * (1f - merge))) }
        blips.forEachIndexed { i, b ->
            if (t <= b[0] / 2.6f) return@forEachIndexed
            val seen = (((ang - b[0]) % (2 * PIf)) + 2 * PIf) % (2 * PIf)
            val x = mix(cx + cos(b[0]) * b[1], cx, inout(merge)); val y = mix(cy + sin(b[0]) * b[1], cy, inout(merge))
            val pulse = 1f - seen / (2 * PIf); val a = 1f - merge * 0.6f
            dot(x, y, 7f, fill(LEAGUE[i % 8], a)); dot(x, y, 7f + pulse * 18f, line(LEAGUE[i % 8], 2f, pulse * 0.8f * a))
            if (b[2] > 0f && merge == 0f) { rr(x + 12f, y - 11f, 44f, 22f, 11f, fill(C(0xFFFF3B5C))); text(b[2].toInt().toString() + "'", x + 34f, y + 1f, 12f, WHITE) }
        }
        val lg = seg(t, 2.4f, 2.9f)
        if (lg > 0f) { ball(cx, cy, 28f * spring(lg), 0f); logo(W / 2f, cy + 330f, 0.8f * spring(lg), min(1f, lg * 2f), false) }
    }

    // ================= 10: kártyapakli =================
    private val deckCol = intArrayOf(C(0xFFFFD23F), C(0xFFFF3B5C), C(0xFF12B76A), C(0xFF1A73E8), WHITE)
    private fun deck(t: Float) {
        bgHead()
        val fan = spring(seg(t, 0.15f, 1.1f)); val gather = inout(seg(t, 1.6f, 2.1f)); val grow = inout(seg(t, 2.9f, 3.6f))
        if (grow == 0f) for (i in 0 until 5) {
            val a = (i - 2) * 0.32f * fan * (1f - gather)
            save(); translate(W / 2f, H * 0.72f); rotate(a); translate(0f, -180f * fan * (1f - gather) - 60f * gather)
            rr(-55f, -80f, 110f, 160f, 16f, fill(deckCol[i])); if (i == 4) text("1 · X · 2", 0f, 0f, 14f, C(0xFF5B3DF5))
            restore()
        }
        val big = seg(t, 2.0f, 2.5f)
        if (big > 0f) {
            val w = mix(110f, 320f, spring(big)) + grow * (W - 320f); val h = mix(160f, 180f, spring(big)) + grow * (H - 180f)
            val x = W / 2f - w / 2f; val y = mix(H * 0.72f - 220f, H / 2f - 90f, spring(big)) * (1f - grow)
            rr(x, y, w, h, mix(26f, 0f, grow), fill(WHITE))
            logo(W / 2f, y + h / 2f - 10f, 0.82f * min(1f, spring(big)), 1f - grow, true)
            text("Tippelj okosabban", W / 2f, y + h / 2f + 34f, 15f, SOFT, bold, a = 1f - grow)
        }
    }

    // ================= 11: neon =================
    private fun flick(t: Float, a: Float, b: Float): Float { if (t < a) return 0f; if (t > b) return 1f; val k = (t - a) / (b - a); return floatArrayOf(1f, 0f, 1f, 1f, 0f, 1f, 0.4f, 1f)[min(7, floor(k * 8f).toInt())] }
    private fun neon(t: Float) {
        box(0f, 0f, W, H, fill(C(0xFF07071A)))
        val b = flick(t, 0.2f, 0.9f); val w = flick(t, 0.7f, 1.5f); val s = flick(t, 1.3f, 1.9f); val fl = seg(t, 1.9f, 2.4f)
        val cyan = C(0xFF48E5FF); val pink = C(0xFFFF5C8A); val lime = C(0xFFB9FF66)
        if (b > 0f) {
            val p = line(cyan, 4f, b); p.setShadowLayer(18f, 0f, 0f, cyan)
            dot(W / 2f, 300f, 54f, p)
            for (i in 0 until 5) { val a = -PIf / 2f + i * 2f * PIf / 5f; seg2(W / 2f, 300f, W / 2f + cos(a) * 54f, 300f + sin(a) * 54f, p) }
            p.clearShadowLayer()
        }
        if (w > 0f) {
            pt.typeface = heavy; pt.textSize = 54f; pt.textAlign = Paint.Align.CENTER; pt.shader = null; pt.style = Paint.Style.STROKE; pt.strokeWidth = 3f
            pt.color = alpha(pink, w); pt.setShadowLayer(18f, 0f, 0f, pink)
            val fm = pt.fontMetrics; cv.drawText("TippScores", W / 2f, 420f - (fm.ascent + fm.descent) / 2f, pt)
            pt.clearShadowLayer(); pt.style = Paint.Style.FILL
            if (fl > 0f) text("TippScores", W / 2f, 420f, 54f, WHITE, a = fl, shader = grad(60f, 0f, W - 60f, 0f, HEAD))
        }
        if (s > 0f) { pt.setShadowLayer(14f, 0f, 0f, lime); text("Tippelj okosabban", W / 2f, 480f, 20f, lime, bold, a = s); pt.clearShadowLayer() }
        val fx = seg(t, 2.9f, 3.25f)
        if (fx > 0f && fx < 1f) box(0f, 0f, W, H, fill(WHITE, sin(fx * PIf) * 0.9f))
    }

    // ================= 12: kapuháló =================
    private fun net(t: Float) {
        box(0f, 0f, W, H, shade(grad(0f, 0f, 0f, H, intArrayOf(C(0xFF2B1D8F), C(0xFF5B3DF5)))))
        val hit = 1.2f; val hx = W / 2f; val hy = H / 2f - 40f
        val amp = if (t < hit) 0f else 70f * exp(-(t - hit) * 2.2f) * cos((t - hit) * 11f)
        val end = seg(t, 3.0f, 3.7f)
        save(); translate(0f, inout(end) * H * 0.6f)
        val p = line(WHITE, 1.5f, 0.7f * (1f - seg(t, 1.9f, 2.6f) * 0.65f))
        var dir = -1
        while (dir <= 1) {
            var k = -H
            while (k < W + H) {
                path.reset(); var y = -20f; var first = true
                while (y <= H + 20f) {
                    val x = k + dir * y * 0.6f; val ddx = x - hx; val ddy = y - hy; val d = hypot(ddx, ddy); val f = amp * exp(-d * d / 26000f); val dd = if (d == 0f) 1f else d
                    val px = x + ddx / dd * f * 0.6f; val py = y + ddy / dd * f * 0.6f + f * 0.2f
                    if (first) path.moveTo(px, py) else path.lineTo(px, py); first = false; y += 20f
                }
                cv.drawPath(path, p); k += 34f
            }
            dir += 2
        }
        restore()
        if (t < hit) { val k = seg(t, 0.1f, hit); ball(mix(W * 0.8f, hx, k), mix(H + 80f, hy, k), mix(120f, 26f, out(k)), t * 6f) }
        else if (t < 1.9f) ball(hx, hy, 26f * (1f + amp / 300f), t * 2f)
        val lg = seg(t, 1.8f, 2.4f)
        if (lg > 0f) logoPill(W / 2f, hy, lg)
    }

    // ================= 13: színes buborékok =================
    private val blobCol = intArrayOf(C(0xFF5B3DF5), C(0xFFB23CF0), C(0xFFFF5C8A), C(0xFF1A73E8), C(0xFF12B76A), C(0xFFFF7A00))
    private val blobPh = floatArrayOf(0f, 1.1f, 2.3f, 3.1f, 4.2f, 5.0f)
    private fun blobs(t: Float) {
        box(0f, 0f, W, H, fill(NAVY))
        val conv = inout(seg(t, 1.2f, 2.0f)); val end = seg(t, 2.9f, 3.6f)
        for (i in 0 until 6) {
            val x = mix(W / 2f + cos(t * 1.3f + blobPh[i]) * 130f, W / 2f, conv); val y = mix(H / 2f + sin(t * 1.1f + blobPh[i] * 1.7f) * 260f, H / 2f, conv); val r = mix(170f, 90f, conv)
            val g = RadialGradient(x, y, r, intArrayOf(alpha(blobCol[i], 0.85f), alpha(blobCol[i], 0f)), null, Shader.TileMode.CLAMP)
            val p = shade(g); p.xfermode = add; dot(x, y, r, p); p.xfermode = null
        }
        val lg = seg(t, 1.8f, 2.4f)
        if (lg > 0f) {
            val s = spring(lg); val e = inout(end)
            val x = mix(W / 2f - 172f * s, 0f, e); val y = mix(H / 2f - 46f, 0f, e); val w = mix(344f * s, W, e); val h = mix(92f, 132f, e)
            rr(x, y, w, h, mix(46f, 0f, e), shade(grad(0f, 0f, W, 0f, HEAD)))
            logo(W / 2f, mix(H / 2f, 66f, e), mix(1f, 0.62f, e), min(1f, lg * 2f) * (1f - e), false)
        }
    }

    // ================= 14: tűzijáték =================
    private val rockets = arrayOf(floatArrayOf(0.1f, 90f, 250f), floatArrayOf(0.4f, 300f, 210f), floatArrayOf(0.7f, 170f, 330f), floatArrayOf(1.0f, 330f, 360f), floatArrayOf(1.3f, 60f, 400f), floatArrayOf(1.8f, W / 2f, 300f))
    private fun fireworks(t: Float) {
        box(0f, 0f, W, H, fill(C(0xFF0B0C24)))
        path.reset(); path.moveTo(0f, H); path.lineTo(0f, H - 150f); path.quadTo(W / 2f, H - 240f, W, H - 150f); path.lineTo(W, H); path.close(); cv.drawPath(path, fill(C(0xFF161942)))
        for (i in 0 until 60) dot(((i * 53) % W.toInt()).toFloat(), H - 120f + (i * 29) % 90, 4f, fill(LEAGUE[i % 8], 0.5f))
        rockets.forEachIndexed { ri, r ->
            val col = if (ri == 5) C(0xFFFF5C8A) else LEAGUE[(ri * 3 + 1) % 8]; val n = if (ri == 5) 70 else 42
            val up = seg(t, r[0], r[0] + 0.6f)
            if (up > 0f && up < 1f) { val yy = mix(H - 140f, r[2], out(up)); seg2(r[1], yy, r[1], yy + 40f, line(col, 3f, 0.8f)) }
            val b = seg(t, r[0] + 0.6f, r[0] + 1.9f)
            if (b > 0f && b < 1f) for (k in 0 until n) {
                val a = k / n.toFloat() * 2f * PIf + (ri % 2) * 0.07f; val v = (if (ri == 5) 120f + (k * 31) % 110 else 90f + (k * 37 + ri * 11) % 70)
                val d = out(b) * v; dot(r[1] + cos(a) * d, r[2] + sin(a) * d + b * b * 70f, 2.8f, fill(col, 1f - b))
            }
        }
        val lg = seg(t, 2.4f, 3.0f)
        if (lg > 0f) logo(W / 2f, 300f, spring(lg), min(1f, lg * 2f), false)
    }

    // ================= 15: mexikói hullám =================
    private fun wave(t: Float) {
        box(0f, 0f, W, H, shade(grad(0f, 0f, 0f, H, HEAD)))
        val wx = mix(-60f, W + 60f, seg(t, 0.2f, 1.8f))
        for (r in 0 until 11) for (k in 0 until 13) {
            val x = 18f + k * 29f + (r % 2) * 14f; val y0 = 330f + r * 44f; val d = x - wx; val lift = exp(-d * d / 2200f) * 26f
            val col = LEAGUE[(r + k) % 8]
            dot(x, y0 - lift, 9f, fill(col)); rr(x - 11f, y0 - lift + 9f, 22f, 18f, 8f, fill(col))
            if (lift > 8f) { val p = line(col, 4f); seg2(x - 9f, y0 - lift + 12f, x - 14f, y0 - lift - 14f, p); seg2(x + 9f, y0 - lift + 12f, x + 14f, y0 - lift - 14f, p) }
        }
        val ban = out(seg(t, 1.7f, 2.4f))
        if (ban > 0f) {
            rr(24f, 120f, W - 48f, 170f * ban, 18f, fill(WHITE))
            save(); clipRR(24f, 120f, W - 48f, 170f * ban, 18f); logo(W / 2f, 190f, 0.9f, 1f, true); text("Tippelj okosabban", W / 2f, 240f, 16f, SOFT, bold); restore()
        }
    }

    // ================= 16: VAR =================
    private fun vcheck(t: Float) {
        box(0f, 0f, W, H, fill(NAVY))
        val grow = inout(seg(t, 3.4f, 4.1f))
        val x = mix(24f, 0f, grow); val y = mix(200f, 0f, grow); val w = mix(W - 48f, W, grow); val h = mix(300f, H, grow)
        save(); clipRR(x, y, w, h, mix(22f, 0f, grow))
        for (i in 0 until 6) box(x + i * w / 6f, y, w / 6f + 1f, h, fill(if (i % 2 == 1) C(0xFF1B7046) else C(0xFF22844F)))
        val gl = x + w * 0.62f
        seg2(gl, y, gl, y + h, line(WHITE, 5f))
        val roll = out(seg(t, 0.2f, 1.6f)); val bx = mix(x + 40f, gl + 26f, roll)
        if (grow < 0.3f) ball(bx, y + h / 2f + 40f, 22f, roll * 14f)
        val scan = (t * 0.9f) % 1f; box(x, y + scan * h, w, 14f, fill(WHITE, 0.08f))
        val ln = seg(t, 1.6f, 2.0f)
        if (ln > 0f && grow < 0.3f) { val p = line(C(0xFF48E5FF), 2f); p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f, 6f), 0f); seg2(bx - 22f, y, bx - 22f, y + h * ln, p); p.pathEffect = null }
        restore()
        if (grow < 0.2f) {
            rr(40f, 214f, 70f, 30f, 15f, fill(if (floor(t * 3f).toInt() % 2 == 1) C(0xFFFF3B5C) else C(0xFFC21F3F))); text("● VAR", 75f, 230f, 15f, WHITE)
            text(if (t < 2.1f) "Gól ellenőrzése…" else "Ellenőrizve", W / 2f, 160f, 15f, C(0xFF9AA0C3), bold)
        }
        val ok = seg(t, 2.1f, 2.5f)
        if (ok > 0f && grow < 0.2f) {
            save(); translate(W / 2f, 350f); scale(spring(ok)); rr(-110f, -40f, 220f, 80f, 40f, fill(C(0xFF12B76A))); text("GÓL ✓", 0f, 2f, 34f, WHITE); restore()
            logo(W / 2f, 600f, 0.85f * spring(seg(t, 2.5f, 3.0f)), seg(t, 2.5f, 2.8f), false)
        }
    }

    // ================= 17: pénzfeldobás =================
    private fun coin(t: Float) {
        bgHead()
        val fly = seg(t, 0.2f, 1.6f); val y = mix(620f, 420f, fly) - sin(fly * PIf) * 300f
        val spin = if (fly < 1f) fly * PIf * 9f else PIf * 9f; val sx = cos(spin)
        val land = seg(t, 1.6f, 1.9f); val r = 70f * (1f + 0.5f * spring(seg(t, 1.7f, 2.3f)))
        val sw = mix(30f, 70f, 1f - sin(fly * PIf)); rect.set(W / 2f - sw, 678f, W / 2f + sw, 702f); cv.drawOval(rect, fill(C(0xFF000000), 0.18f * (1f - land)))
        save(); translate(W / 2f, y); scale(max(0.06f, abs(sx)), 1f)
        dot(0f, 0f, r, fill(if (sx > 0f) C(0xFFFFD166) else C(0xFFF4B942))); dot(0f, 0f, r, line(C(0xFFE09E1B), 6f))
        if (fly >= 1f) ball(0f, 0f, r * 0.55f, 0f) else text(if (sx > 0f) "1" else "2", 0f, 4f, r, C(0xFF8A5A00))
        restore()
        val lg = seg(t, 2.0f, 2.5f)
        if (lg > 0f) { logo(W / 2f, y + r + 70f, 0.95f * spring(lg), min(1f, lg * 2f), false); text("Fej vagy írás? Inkább tipp.", W / 2f, y + r + 118f, 16f, WHITE, bold, a = seg(t, 2.3f, 2.7f)) }
    }

    // ================= 18: szurkolói sál =================
    private fun band(y: Float, ang: Float, c1: Int, c2: Int, ddx: Float, word: Boolean, show: Float) {
        save(); translate(W / 2f + ddx, y); rotate(ang)
        val l = W * 1.5f
        for (i in 0 until 30) box(-l / 2f + i * l / 30f, -46f, l / 30f + 1f, 92f, fill(if (i % 2 == 0) c1 else c2))
        val p = line(WHITE, 2f, 0.18f)
        for (i in 0 until 60) { val x = -l / 2f + i * l / 60f; seg2(x, -40f, x + 6f, -34f, p); seg2(x + 6f, -34f, x + 12f, -40f, p) }
        for (i in 0 until 9) { box(-l / 2f - 12f, -42f + i * 10f, 14f, 4f, fill(c1)); box(l / 2f - 2f, -42f + i * 10f, 14f, 4f, fill(c1)) }
        if (word) {
            val s = "TIPPSCORES"; val n = floor(show * s.length + 0.001f).toInt(); val tw = measure(s, 46f); var x = -tw / 2f
            for (i in 0 until n) { val ch = s[i].toString(); val w = measure(ch, 46f); text(ch, x + w / 2f, 3f, 46f, WHITE); x += w }
        }
        restore()
    }
    private fun scarf(t: Float) {
        val end = seg(t, 3.3f, 4.0f)
        box(0f, 0f, W, H, fill(PAGE))
        val away = inout(end) * W * 1.6f; val s2 = out(seg(t, 1.8f, 2.5f))
        if (s2 > 0f) { band(250f, -0.18f, C(0xFF1A73E8), C(0xFF48E5FF), mix(-W * 1.6f, 0f, s2) + away, false, 0f); band(640f, -0.18f, C(0xFF12B76A), C(0xFFB9FF66), mix(W * 1.6f, 0f, s2) + away, false, 0f) }
        band(H / 2f - 10f, -0.18f, C(0xFF5B3DF5), C(0xFFFF5C8A), mix(-W * 1.6f, 0f, out(seg(t, 0.1f, 1.0f))) + away, true, seg(t, 0.8f, 1.8f))
    }

    // ================= 19: trófea =================
    private fun trophy(t: Float) {
        val cx = W / 2f
        box(0f, 0f, W, H, shade(RadialGradient(cx, 380f, 520f, intArrayOf(C(0xFF5B3DF5), NAVY), null, Shader.TileMode.CLAMP)))
        save(); translate(cx, 360f); rotate(t * 0.3f)
        for (i in 0 until 12) { rotate(PIf / 6f); path.reset(); path.moveTo(0f, 0f); path.lineTo(-40f, -600f); path.lineTo(40f, -600f); path.close(); cv.drawPath(path, fill(WHITE, 0.05f)) }
        restore()
        val rise = out(seg(t, 0.2f, 1.3f)); val y = mix(H + 260f, 360f, rise)
        val gold = grad(cx - 90f, 0f, cx + 90f, 0f, intArrayOf(C(0xFFB8860B), C(0xFFFFE27A), C(0xFFD4A017)))
        save(); translate(0f, y - 360f)
        path.reset(); path.moveTo(cx - 95f, 250f); path.lineTo(cx + 95f, 250f); path.quadTo(cx + 95f, 420f, cx + 18f, 450f); path.lineTo(cx + 14f, 500f); path.lineTo(cx - 14f, 500f); path.lineTo(cx - 18f, 450f); path.quadTo(cx - 95f, 420f, cx - 95f, 250f); path.close()
        cv.drawPath(path, shade(gold))
        ps.shader = gold; ps.strokeWidth = 14f; ps.color = WHITE; ps.pathEffect = null
        rect.set(cx - 142f, 278f, cx - 58f, 362f); cv.drawArc(rect, 90f, 180f, false, ps)
        rect.set(cx + 58f, 278f, cx + 142f, 362f); cv.drawArc(rect, -90f, 180f, false, ps)
        ps.shader = null
        rr(cx - 60f, 498f, 120f, 22f, 6f, shade(gold)); rr(cx - 90f, 520f, 180f, 64f, 12f, fill(C(0xFF2A2E55)))
        val sh = seg(t, 1.3f, 1.9f)
        if (sh > 0f && sh < 1f) {
            save(); path.reset(); path.moveTo(cx - 95f, 250f); path.lineTo(cx + 95f, 250f); path.lineTo(cx + 18f, 450f); path.lineTo(cx - 18f, 450f); path.close(); cv.clipPath(path)
            translate(mix(cx - 160f, cx + 160f, sh), 0f); rotate(0.4f); box(-14f, 150f, 28f, 420f, fill(WHITE, 0.7f)); restore()
        }
        text("TippScores", cx, 552f, 24f, C(0xFFFFE27A), a = seg(t, 2.0f, 2.5f))
        restore()
        val cf = seg(t, 1.6f, 3.4f)
        if (cf > 0f) for (i in 0 until 50) {
            val x = ((i * 67) % W.toInt()) + sin(t * 3f + i) * 10f; val yy = -20f + ((cf * 900f + i * 83f) % (H + 40f))
            save(); translate(x, yy); rotate(t * 4f + i); box(-4f, -7f, 8f, 14f, fill(LEAGUE[i % 8])); restore()
        }
        text("Tippelj okosabban", cx, 700f, 18f, WHITE, bold, a = seg(t, 2.4f, 2.8f))
    }

    // ================= 20: mez =================
    private fun shirtPath() {
        path.reset(); path.moveTo(-60f, -120f); path.quadTo(0f, -95f, 60f, -120f); path.lineTo(140f, -80f); path.lineTo(115f, -10f); path.lineTo(80f, -25f); path.lineTo(80f, 140f)
        path.lineTo(-80f, 140f); path.lineTo(-80f, -25f); path.lineTo(-115f, -10f); path.lineTo(-140f, -80f); path.close()
    }
    private fun jersey(t: Float) {
        bgHead()
        val end = seg(t, 3.3f, 4.0f)
        val rot = inout(seg(t, 0.4f, 1.6f)) * PIf; val sx = cos(rot); val back = sx < 0f; val drop = spring(seg(t, 0f, 0.6f))
        save(); translate(W / 2f, mix(-200f, 400f, drop)); scale(max(0.05f, abs(sx)) * (1f + inout(end) * 2f), 1f + inout(end) * 2f)
        shirtPath(); cv.drawPath(path, fill(INK))
        save(); shirtPath(); cv.clipPath(path); box(-150f, -130f, 60f, 130f, fill(C(0xFFFF5C8A))); box(90f, -130f, 60f, 130f, fill(C(0xFFFF5C8A)))
        for (i in -3..3) box(i * 24f - 6f, -120f, 12f, 260f, fill(WHITE, 0.05f)); restore()
        if (!back) { ball(40f, -50f, 14f, 0f); text("TS", -40f, -50f, 13f, WHITE, bold) }
        else {
            text("TIPPSCORES", 0f, -62f, 24f, WHITE)
            val n = min(10, max(1, round(mix(1f, 10f, seg(t, 1.6f, 2.2f))).toInt()))
            text(n.toString(), 0f, 50f, 120f, WHITE, shader = grad(-70f, 0f, 70f, 0f, intArrayOf(C(0xFFB9FF66), C(0xFF48E5FF))))
        }
        restore()
        text("A 10-es mezben: te", W / 2f, 640f, 18f, WHITE, bold, a = seg(t, 2.3f, 2.7f) * (1f - end))
    }

    // ================= 21: papírrepülő =================
    private val sheet = arrayOf(floatArrayOf(-90f, -120f), floatArrayOf(90f, -120f), floatArrayOf(90f, 120f), floatArrayOf(-90f, 120f))
    private val plane = arrayOf(floatArrayOf(-70f, 30f), floatArrayOf(90f, 0f), floatArrayOf(-70f, -30f), floatArrayOf(-40f, 0f))
    private fun cloud(x: Float, y: Float, r: Float) { val p = fill(WHITE); dot(x, y, r, p); dot(x + r * 0.9f, y + 6f, r * 0.75f, p); dot(x - r * 0.9f, y + 8f, r * 0.7f, p) }
    private fun flightX(k: Float) = mix(W / 2f, W + 120f, k) - sin(k * PIf * 2f) * 120f
    private fun flightY(k: Float) = H / 2f - sin(k * PIf) * 260f + k * 40f
    private fun plane(t: Float) {
        box(0f, 0f, W, H, fill(C(0xFFEEF0FF)))
        val cl = arrayOf(floatArrayOf(80f, 180f, 40f), floatArrayOf(290f, 260f, 52f), floatArrayOf(170f, 640f, 46f), floatArrayOf(330f, 720f, 34f))
        cl.forEachIndexed { i, q -> cloud(q[0] + (t * 14f * (i + 1)) % 60f, q[1], q[2]) }
        val fold = inout(seg(t, 0.7f, 1.4f)); val fl = seg(t, 1.5f, 2.7f)
        val px = if (fl > 0f) flightX(fl) else W / 2f; val py = if (fl > 0f) flightY(fl) else H / 2f
        val ang = if (fl > 0f) -0.5f + cos(fl * PIf * 2f) * 0.9f else 0f
        if (fl > 0f) {
            val p = line(C(0xFFB23CF0), 3f); p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(8f, 10f), 0f)
            path.reset(); var k = 0f; var first = true
            while (k <= fl) { if (first) path.moveTo(flightX(k), flightY(k)) else path.lineTo(flightX(k), flightY(k)); first = false; k += 0.02f }
            cv.drawPath(path, p); p.pathEffect = null
        }
        if (fl < 1f) {
            save(); translate(px, py); rotate(ang); scale(spring(seg(t, 0f, 0.5f)))
            path.reset()
            for (i in 0 until 4) { val x = mix(sheet[i][0], plane[i][0], fold); val y = mix(sheet[i][1], plane[i][1], fold); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
            path.close(); cv.drawPath(path, fill(WHITE)); cv.drawPath(path, line(C(0xFFC9CEE6), 2f))
            if (fold < 0.5f) { save(); ga *= 1f - fold * 2f; for (i in 0 until 5) rr(-66f, -90f + i * 36f, if (i % 2 == 1) 90f else 120f, 10f, 5f, fill(if (i % 2 == 1) C(0xFFE3E6F0) else LEAGUE[i])); restore() }
            else seg2(mix(sheet[3][0], plane[3][0], fold), mix(sheet[3][1], plane[3][1], fold), mix(sheet[1][0], plane[1][0], fold), mix(sheet[1][1], plane[1][1], fold), line(C(0xFFC9CEE6), 2f))
            restore()
        }
        val lg = seg(t, 2.4f, 2.9f)
        if (lg > 0f) {
            logo(W / 2f, H / 2f - 30f, spring(lg), min(1f, lg * 2f), true)
            path.reset(); path.moveTo(W / 2f - 120f, H / 2f + 10f); path.quadTo(W / 2f, H / 2f + 30f, W / 2f + 120f * lg, H / 2f + 6f); cv.drawPath(path, line(C(0xFF5B3DF5), 5f, lg))
        }
    }

    // ================= 22: tizenegyes =================
    private fun penalty(t: Float) {
        box(0f, 0f, W, H, shade(grad(0f, 0f, 0f, H, intArrayOf(NAVY, C(0xFF2B1D8F)))))
        box(0f, 430f, W, H - 430f, fill(C(0xFF1E7A4C)))
        val lp = line(WHITE, 3f, 0.6f); seg2(-40f, H - 80f, 70f, 430f, lp); seg2(W + 40f, H - 80f, W - 70f, 430f, lp)
        dot(W / 2f, 700f, 5f, fill(WHITE))
        val shot = seg(t, 0.9f, 1.35f); val hit = if (t > 1.35f) exp(-(t - 1.35f) * 4f) * cos((t - 1.35f) * 18f) else 0f
        val np = line(WHITE, 1f, 0.35f)
        for (i in 0..14) { val x = 60f + i * 19f; seg2(x, 230f, x + (if (x > 270f) hit * 8f else 0f), 430f, np) }
        for (j in 0..10) { val y = 230f + j * 20f; seg2(60f, y, 330f + (if (y < 300f) hit * 10f else 0f), y, np) }
        val gp = line(WHITE, 7f); gp.strokeCap = Paint.Cap.SQUARE
        path.reset(); path.moveTo(60f, 432f); path.lineTo(60f, 226f); path.lineTo(330f, 226f); path.lineTo(330f, 432f); cv.drawPath(path, gp); gp.strokeCap = Paint.Cap.ROUND
        val dive = out(seg(t, 1.0f, 1.45f))
        save(); translate(mix(W / 2f, 110f, dive), mix(380f, 350f, dive)); rotate(-dive * 1.25f)
        rr(-22f, -40f, 44f, 70f, 18f, fill(C(0xFFFFB020))); dot(0f, -56f, 15f, fill(C(0xFFF2C9A0)))
        val arm = line(C(0xFFFFB020), 12f); seg2(-18f, -30f, -50f, -70f + dive * 20f, arm); seg2(18f, -30f, 50f, -70f - dive * 10f, arm)
        restore()
        if (t < 0.9f) ball(W / 2f, 700f, 34f, 0f)
        else if (shot < 1f) ball(mix(W / 2f, 300f, shot), mix(700f, 262f, out(shot)), mix(34f, 12f, shot), shot * 12f)
        else if (t < 2.2f) ball(300f + hit * 6f, 262f, 12f, 0f)
        val gl = seg(t, 1.5f, 1.9f)
        if (gl > 0f && t < 2.4f) { save(); ga = 1f - seg(t, 2.1f, 2.4f); translate(W / 2f, 150f); scale(spring(gl)); text("GÓÓÓL!", 0f, 0f, 58f, C(0xFFFFD166)); restore() }
        val lg = seg(t, 2.3f, 2.8f)
        if (lg > 0f) logoPill(W / 2f, 150f, lg)
    }

    // ================= 23: visszaszámlálás =================
    private fun countdown(t: Float) {
        bgHead()
        val cy = H / 2f - 30f; val ring = seg(t, 0.1f, 1.9f)
        dot(W / 2f, cy, 130f, line(WHITE, 14f, 0.2f))
        rect.set(W / 2f - 130f, cy - 130f, W / 2f + 130f, cy + 130f); cv.drawArc(rect, -90f, 360f * ring, false, line(WHITE, 14f))
        for (i in 0 until 3) {
            val k = seg(t, 0.1f + i * 0.6f, 0.7f + i * 0.6f); if (k <= 0f || k >= 1f) continue
            save(); ga = 1f - k * k; translate(W / 2f, cy); scale(mix(1.8f, 0.9f, out(k))); text((3 - i).toString(), 0f, 8f, 140f, WHITE); restore()
        }
        val go = seg(t, 1.9f, 2.3f)
        if (go > 0f) { ball(W / 2f, cy, 70f * spring(go), t * 3f); text("Kezdés!", W / 2f, cy + 200f, 30f, WHITE, a = seg(t, 1.9f, 2.1f) * (1f - seg(t, 2.35f, 2.6f))) }
        val lg = seg(t, 2.65f, 3.1f)
        if (lg > 0f) logo(W / 2f, cy + 215f, 0.95f * spring(lg), min(1f, lg * 2f), false)
    }

    // ================= 24: hosszabbítás-tábla =================
    private class Dots(val pts: IntArray, val w: Int, val h: Int)
    private val dotCache = HashMap<String, Dots>()
    private fun ledDots(s: String, size: Int): Dots = dotCache.getOrPut(s) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = heavy; textSize = size.toFloat(); color = WHITE }
        val w = p.measureText(s).toInt() + 4; val h = size + 4
        val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bm).drawText(s, 2f, size.toFloat(), p)
        val px = IntArray(w * h); bm.getPixels(px, 0, w, 0, 0, w, h); bm.recycle()
        val list = ArrayList<Int>()
        for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 120) { list.add(x); list.add(y) }
        Dots(list.toIntArray(), w, h)
    }
    private fun led(t: Float) {
        box(0f, 0f, W, H, fill(NAVY))
        for (i in 0 until 40) dot(((i * 61) % W.toInt()).toFloat(), 90f + (i * 43) % 160, 2f, fill(WHITE, 0.25f))
        val up = out(seg(t, 0.2f, 0.8f)); val by = mix(H + 60f, 330f, up)
        box(W / 2f - 8f, by + 170f, 16f, 400f, fill(C(0xFF2A2E55)))
        rr(30f, by, W - 60f, 170f, 18f, fill(C(0xFF05060F))); rr(30f, by, W - 60f, 170f, 18f, line(C(0xFF5B3DF5), 6f))
        save(); clipRR(40f, by + 10f, W - 80f, 150f, 12f)
        if (t < 1.7f) {
            val m = ledDots("+3", 22); val cell = 6f; val x0 = W / 2f - m.w * cell / 2f; val y0 = by + 85f - m.h * cell / 2f
            val p = fill(if (floor(t * 4f).toInt() % 2 == 1 || t < 1.2f) C(0xFFFF3B5C) else C(0xFF7A1A2A))
            var i = 0; while (i < m.pts.size) { dot(x0 + m.pts[i] * cell, y0 + m.pts[i + 1] * cell, 2.4f, p); i += 2 }
        } else {
            val m = ledDots("TIPPSCORES", 14); val cell = 7.5f; val x0 = W - ((t - 1.7f) * 300f) % (m.w * cell + W); val y0 = by + 85f - m.h * cell / 2f
            var i = 0; while (i < m.pts.size) { dot(x0 + m.pts[i] * cell, y0 + m.pts[i + 1] * cell, 2.8f, fill(LEAGUE[(m.pts[i] / 9) % 8])); i += 2 }
        }
        restore()
        text("Hosszabbítás", W / 2f, by - 24f, 16f, C(0xFF9AA0C3), bold, a = seg(t, 0.5f, 0.9f) * (1f - seg(t, 1.5f, 1.7f)))
        text("Tippelj okosabban, a ráadásban is", W / 2f, by + 230f, 18f, WHITE, bold, a = seg(t, 2.6f, 3.0f))
    }

    // ================= 25: retró 8-bit =================
    private val pw = 98; private val ph = 212
    private val retroBm: Bitmap by lazy { Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888) }
    private val sharp = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val rp = Paint().apply { isAntiAlias = false }
    private fun retro(t: Float) {
        val x = Canvas(retroBm)
        fun r(color: Int, a: Int, b: Int, w: Int, h: Int) { rp.color = color; x.drawRect(a.toFloat(), b.toFloat(), (a + w).toFloat(), (b + h).toFloat(), rp) }
        fun tx(s: String, size: Float, color: Int, y: Float, face: Typeface = mono) { rp.color = color; rp.typeface = face; rp.textSize = size; rp.textAlign = Paint.Align.CENTER; x.drawText(s, pw / 2f, y, rp) }
        r(C(0xFF120A2E), 0, 0, pw, ph); r(C(0xFF1E7A4C), 6, 40, pw - 12, 110); r(WHITE, 6, 94, pw - 12, 1); r(WHITE, 48, 40, 2, 4); r(WHITE, 48, 146, 2, 4)
        val by = round(95f + sin(t * 5f) * 45f).toInt(); val bx = round(49f + sin(t * 3.3f) * 36f).toInt()
        r(C(0xFFFF5C8A), round(49f + sin(t * 3.3f) * 30f).toInt() - 6, 44, 12, 3)
        r(C(0xFF48E5FF), round(49f + sin(t * 3.3f + 0.4f) * 30f).toInt() - 6, 143, 12, 3)
        if (t < 2.0f) r(WHITE, bx, by, 3, 3)
        tx(if (t < 1.2f) "0 - 0" else "1 - 0", 8f, WHITE, 32f)
        if (t > 1.0f && t < 2.0f && floor(t * 4f).toInt() % 2 == 1) tx("GOL!", 8f, C(0xFFFFD166), 168f)
        if (t >= 2.0f) {
            tx("TIPP", 12f, C(0xFFB23CF0), 171f, heavy); tx("SCORES", 12f, C(0xFFFF5C8A), 184f, heavy)
            if (floor(t * 3f).toInt() % 2 == 1) tx("PLAYER 1 READY", 7f, WHITE, 200f)
        }
        rect.set(0f, 0f, W, H); cv.drawBitmap(retroBm, null, rect, sharp)
        val sl = fill(C(0xFF000000), 0.18f); var yy = 0f; while (yy < H) { box(0f, yy, W, 1.5f, sl); yy += 4f }
    }

    // ================= 26: kirakós =================
    private val puzBm: Bitmap by lazy {
        val bm = Bitmap.createBitmap(W.toInt(), H.toInt(), Bitmap.Config.ARGB_8888)
        val keep = cv; cv = Canvas(bm); val g = ga; ga = 1f
        bgHead()
        for (i in 0 until 8) dot(((i * 97) % W.toInt()).toFloat(), ((i * 173) % H.toInt()).toFloat(), 40f + i * 8f, fill(WHITE, 0.07f))
        logo(W / 2f, H / 2f, 1f, 1f, false); text("Tippelj okosabban", W / 2f, H / 2f + 52f, 17f, WHITE, bold)
        cv = keep; ga = g; bm
    }
    private val src = android.graphics.Rect()
    private fun puzzle(t: Float) {
        val img = puzBm
        box(0f, 0f, W, H, fill(PAGE, 1f - seg(t, 0f, 0.3f) * 0f))
        val cols = 3; val rows = 4; val pw2 = W / cols; val ph2 = H / rows; val gap = mix(6f, 0f, seg(t, 1.8f, 2.2f)); val rad = mix(18f, 0f, seg(t, 1.8f, 2.2f))
        for (r in 0 until rows) for (k in 0 until cols) {
            val i = r * cols + k; val f = spring(seg(t, 0.1f + i * 0.1f, 0.7f + i * 0.1f)); if (f <= 0f) continue
            val sx = k * pw2; val sy = r * ph2; val fx = ((i * 137) % W.toInt()) - W / 2f; val fy = ((i * 211) % H.toInt()) - H / 2f; val rot = ((i % 5) - 2) * 0.6f
            save(); translate(mix(sx + pw2 / 2f + fx * 1.6f, sx + pw2 / 2f, f), mix(sy + ph2 / 2f + fy * 1.6f, sy + ph2 / 2f, f)); rotate(rot * (1f - f))
            clipRR(-pw2 / 2f + gap / 2f, -ph2 / 2f + gap / 2f, pw2 - gap, ph2 - gap, rad)
            src.set(sx.toInt(), sy.toInt(), (sx + pw2).toInt(), (sy + ph2).toInt()); rect.set(-pw2 / 2f, -ph2 / 2f, pw2 / 2f, ph2 / 2f)
            cv.drawBitmap(img, src, rect, null)
            restore()
        }
    }

    // ================= 27: glitch =================
    private fun glitch(t: Float) {
        box(0f, 0f, W, H, fill(C(0xFF07071A)))
        val f = floor(t * 24f).toInt(); val noisy = t < 1.9f || t > 3.0f
        val d = if (noisy) (rnd(1, f) - 0.5f) * 24f else 0f; val a = seg(t, 0.15f, 0.5f)
        pt.xfermode = add
        text("TippScores", W / 2f - d, H / 2f, 50f, C(0xFFFF2E88), a = a)
        text("TippScores", W / 2f + d, H / 2f + (if (noisy) (rnd(2, f) - 0.5f) * 6f else 0f), 50f, C(0xFF22E5FF), a = a)
        pt.xfermode = null
        text("TippScores", W / 2f, H / 2f, 50f, WHITE, a = a * (if (noisy) 0.6f else 1f))
        if (noisy) for (i in 0 until 5) {
            val y = rnd(i + 3, f) * H; val h = 4f + rnd(i + 9, f) * 26f
            box((rnd(i + 20, f) - 0.5f) * 60f, y, W, h, fill(if (i % 2 == 1) C(0xFF22E5FF) else C(0xFFFF2E88), 0.25f))
        }
        text("> rendszer kész_", W / 2f, H / 2f + 52f, 15f, C(0xFF22E5FF), mono, a = seg(t, 2.0f, 2.4f))
        val sl = fill(C(0xFF000000), 0.2f); var y = 0f; while (y < H) { box(0f, y, W, 1f, sl); y += 3f }
    }

    // ================= 28: napfelkelte =================
    private fun sunrise(t: Float) {
        val k = seg(t, 0.1f, 2.2f)
        box(0f, 0f, W, H, shade(grad(0f, 0f, 0f, H * 0.7f, intArrayOf(C(0xFF5B3DF5), C(0xFFFF5C8A), C(0xFFFFB37A)))))
        box(0f, 0f, W, H, fill(NAVY, 1f - k))
        val sy = mix(720f, 430f, out(k))
        dot(W / 2f, sy, 170f, shade(RadialGradient(W / 2f, sy, 170f, intArrayOf(C(0xFFFFE696), C(0xCCFFBE6E), C(0x00FF8C78)), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)))
        path.reset(); path.moveTo(0f, H); path.lineTo(0f, 560f); path.lineTo(40f, 560f); path.lineTo(60f, 500f); path.quadTo(W / 2f, 450f, W - 60f, 500f); path.lineTo(W - 40f, 560f); path.lineTo(W, 560f); path.lineTo(W, H); path.close()
        cv.drawPath(path, fill(INK))
        val on = 1f - seg(t, 1.2f, 1.6f)
        for (x in floatArrayOf(40f, W - 40f)) {
            box(x - 3f, 420f, 6f, 140f, fill(INK)); rr(x - 22f, 396f, 44f, 26f, 6f, fill(INK))
            if (on > 0f) for (i in 0 until 4) dot(x - 15f + i * 10f, 409f, 3.5f, fill(C(0xFFFFFFDC), on))
        }
        val bp = line(INK, 2.5f)
        for (i in 0 until 5) {
            val bx = ((t * 60f + i * 70f) % (W + 80f)) - 40f; val by = 220f + i * 24f + sin(t * 4f + i) * 6f
            path.reset(); path.moveTo(bx - 8f, by); path.quadTo(bx - 4f, by - 6f, bx, by); path.quadTo(bx + 4f, by - 6f, bx + 8f, by); cv.drawPath(path, bp)
        }
        val lg = seg(t, 2.2f, 2.8f)
        if (lg > 0f) { logo(W / 2f, 190f, spring(lg), min(1f, lg * 2f), false); text("Új nap, új meccsek", W / 2f, 240f, 17f, WHITE, bold, a = seg(t, 2.6f, 3.0f)) }
    }

    // ================= 29: dominó =================
    private fun domino(t: Float) {
        box(0f, 0f, W, H, fill(PAGE))
        box(0f, 600f, W, 4f, fill(C(0xFFE3E6F0)))
        for (i in 0 until 7) {
            val x = 30f + i * 44f; val fall = inout(seg(t, 0.4f + i * 0.18f, 0.75f + i * 0.18f)); val ang = fall * (if (i < 6) 1.05f else 1.57f)
            save(); translate(x + 16f, 600f); rotate(ang)
            rr(-16f, -150f, 32f, 150f, 8f, fill(WHITE)); rr(-16f, -150f, 32f, 150f, 8f, line(C(0xFFC9CEE6), 2f)); rr(-16f, -150f, 32f, 26f, 8f, fill(LEAGUE[i]))
            for (j in 0 until 4) box(-10f, -110f + j * 22f, 20f, 5f, fill(C(0xFFE3E6F0)))
            restore()
        }
        val flip = seg(t, 1.8f, 2.5f); val sx = cos(flip * PIf)
        if (t > 1.6f) {
            save(); translate(W / 2f, 330f); scale(max(0.05f, abs(sx)), 1f); scale(spring(seg(t, 1.5f, 1.9f)))
            if (sx > 0f) { rr(-150f, -90f, 300f, 180f, 30f, fill(INK)); text("?", 0f, 4f, 46f, WHITE) }
            else { rr(-150f, -90f, 300f, 180f, 30f, shade(grad(-150f, 0f, 150f, 0f, HEAD))); logo(0f, 0f, 0.78f, 1f, false) }
            restore()
        }
        text("Egyik tipp hozza a másikat", W / 2f, 470f, 17f, SOFT, bold, a = seg(t, 2.6f, 3.0f))
    }
}
