package com.example.tippscores.ui.components

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import com.example.tippscores.domain.PitchHeat
import com.example.tippscores.domain.TvCamera
import com.example.tippscores.domain.TvMatch
import com.example.tippscores.domain.TvSky
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Amit a kép az élő adatból mutat. */
internal class TvLook(
    val sky: TvSky,
    val home: Int,
    val away: Int,
    /** A csapatok színe a lelátón és a LED-en (sötét háttéren is látszik). */
    val homeCrowd: Int,
    val awayCrowd: Int,
    val stand: List<PitchHeat.StandColumn>,
    val live: Boolean,
    val attackHome: Boolean?,
    val led: String,
    /** Ki ünnepel gól után; null, ha senki. */
    val party: Boolean?,
    /** Szünetben üres a pálya. */
    val empty: Boolean,
    /** Mezszámok a kezdőcsapat sorrendjében (11-11). */
    val homeNumbers: List<String>,
    val awayNumbers: List<String>
)

/**
 * A "Közvetítés" rajzolása közvetlenül az Android vásznára: képkockánként több ezer néző és 22 játékos készül, ezért
 * a nézők kötegelve mennek ki, és rajzolás közben alig jön létre új objektum.
 */
internal class TvRenderer(private val w: Float, private val h: Float, private val dp: Float, private val view: Float, horizon: Float) {

    private val cam = TvCamera(w, h, view, horizon)
    private val fill = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
    private val line = Paint().apply {
        isAntiAlias = true; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val dots = Paint().apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.SQUARE }
    private val soft = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
    private val text = Paint().apply { isAntiAlias = true; typeface = Typeface.DEFAULT_BOLD }
    private val number = Paint().apply { isAntiAlias = true; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val noise = FloatArray(4096) { rnd(it) }
    private val order = ArrayList<TvMatch.Man>(23)

    // Nézők színenként: 3 ruhaszín, 2-2 csapatárnyalat, 2 arcszín
    private val pack = Array(9) { FloatArray(1200) }
    private val count = IntArray(9)
    private val kneeX = FloatArray(2)
    private val kneeY = FloatArray(2)
    private val footX = FloatArray(2)
    private val footY = FloatArray(2)
    private var skyShader: Shader? = null
    private var glowShader: Shader? = null
    private var edgeShader: Shader? = null
    private var shaderSky: TvSky? = null
    private val mistShader = LinearGradient(
        0f, h * 0.1f, 0f, h * 0.95f, argb(0.62f, 0xC9D3CF), argb(0.06f, 0xC9D3CF), Shader.TileMode.CLAMP
    )
    private val puffShader = RadialGradient(
        0f, 0f, PUFF * dp, intArrayOf(argb(0.2f, 0xD5DEDA), argb(0f, 0xD5DEDA)), null, Shader.TileMode.CLAMP
    )
    private val lampShader = RadialGradient(
        0f, 0f, 46f * dp, intArrayOf(argb(0.8f, 0xFFFFEC), argb(0.24f, 0xFFFFE1), argb(0.07f, 0xFFFFE1), argb(0f, 0xFFFFE1)),
        floatArrayOf(0f, 0.22f, 0.55f, 1f), Shader.TileMode.CLAMP
    )

    private fun rnd(i: Int): Float {
        val s = sin(i * 127.1 + 11.7) * 43758.5453
        return (s - floor(s)).toFloat()
    }

    private fun n(i: Int): Float = noise[i and 4095]

    private fun argb(a: Float, rgb: Int): Int = ((a.coerceIn(0f, 1f) * 255).toInt() shl 24) or (rgb and 0xFFFFFF)

    fun draw(c: Canvas, m: TvMatch, look: TvLook) {
        cam.look(m.focus, m.zoom)
        prepare(look.sky)
        val lamps = look.sky != TvSky.DAY
        // A festék átlátszósága a színátmenetre is hat, ezért előtte teljesen fedőre állítjuk
        fill.color = 0xFF000000.toInt()
        fill.shader = skyShader
        c.drawRect(0f, 0f, w, h, fill)
        fill.shader = null

        ground(c, -60f, 77f, 165f, -24f, when (look.sky) {
            TvSky.SNOW -> 0xFF9DB0A4.toInt(); TvSky.DAY -> 0xFF3F8C40.toInt(); else -> 0xFF1B5A30.toInt()
        })
        stand(c, m, look)
        if (lamps) {
            flashes(c, m)
            lamps(c, m)
        }
        grass(c, look.sky)
        lines(c, look.sky)
        cam.at(0f, 76f)
        soft.color = 0xFF000000.toInt()
        soft.shader = glowShader
        c.drawRect(0f, cam.y, w, h, soft)
        led(c, m, look)
        flags(c, m)
        goal(c, 0f, -1f)
        goal(c, TvMatch.LENGTH, 1f)
        if (look.sky == TvSky.FOG) mist(c, m)
        people(c, m, look)
        weather(c, m, look.sky)
        if (look.party != null) confetti(c, m, if (look.party) look.homeCrowd else look.awayCrowd)
        soft.color = 0xFF000000.toInt()
        soft.shader = edgeShader
        c.drawRect(0f, 0f, w, h, soft)
    }

    private fun prepare(sky: TvSky) {
        if (shaderSky == sky) return
        shaderSky = sky
        val (top, low) = when (sky) {
            TvSky.NIGHT -> 0xFF04100A.toInt() to 0xFF0B2417.toInt()
            TvSky.DAY -> 0xFF6FB2E8.toInt() to 0xFFCFE6F5.toInt()
            TvSky.RAIN -> 0xFF0A1216.toInt() to 0xFF1B2A2E.toInt()
            TvSky.SNOW -> 0xFF1A2430.toInt() to 0xFF3A4856.toInt()
            TvSky.FOG -> 0xFF26302E.toInt() to 0xFF46524E.toInt()
        }
        skyShader = LinearGradient(0f, 0f, 0f, h * 0.4f, top, low, Shader.TileMode.CLAMP)
        val light = when (sky) { TvSky.NIGHT -> 0.16f; TvSky.DAY -> 0f; TvSky.RAIN -> 0.2f; TvSky.SNOW -> 0.1f; TvSky.FOG -> 0.12f }
        glowShader = RadialGradient(
            w / 2f, h * 0.66f, w * 0.75f,
            intArrayOf(argb(light, 0xFFFFE1), argb(if (sky == TvSky.DAY) 0.08f else 0.42f, 0x000C04)), null, Shader.TileMode.CLAMP
        )
        edgeShader = RadialGradient(
            w / 2f, h * 0.55f, max(w, h) * 0.8f, intArrayOf(0, 0, argb(0.28f, 0)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    }

    // ------------------------------------------------------------ környezet

    private fun ground(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, color: Int) {
        path.rewind()
        cam.at(x0, y0); path.moveTo(cam.x, cam.y)
        cam.at(x1, y0); path.lineTo(cam.x, cam.y)
        cam.at(x1, y1); path.lineTo(cam.x, cam.y)
        cam.at(x0, y1); path.lineTo(cam.x, cam.y)
        path.close()
        fill.color = color
        c.drawPath(path, fill)
    }

    private fun put(k: Int, x: Float, y: Float) {
        val a = pack[k]
        val i = count[k]
        if (i + 1 < a.size) {
            a[i] = x
            a[i + 1] = y
            count[k] = i + 2
        }
    }

    /** A lelátó közönsége; 3,5 méterenként a nyomásgrafikon egy-egy oszlopa. */
    private fun stand(c: Canvas, m: TvMatch, look: TvLook) {
        cam.at(m.focus, 76f, 0f)
        val bottom = cam.y
        cam.at(m.focus, 98f, 17f)
        fill.color = if (look.sky == TvSky.DAY) 0xFF48544F.toInt() else 0xFF0E1C15.toInt()
        c.drawRect(0f, cam.y, w, bottom, fill)
        val clothes = when (look.sky) {
            TvSky.NIGHT -> NIGHT_CROWD; TvSky.DAY -> DAY_CROWD; TvSky.RAIN -> RAIN_CROWD; TvSky.SNOW -> SNOW_CROWD; TvSky.FOG -> RAIN_CROWD
        }
        val step = 0.95f
        val half = view * 0.95f
        val first = floor((m.focus - half) / step).toInt()
        val last = floor((m.focus + half) / step).toInt()
        val lastColumn = look.stand.lastIndex
        val party = look.party
        for (r in 0 until 26) {
            count.fill(0)
            cam.at(m.focus, 77f + r * 0.8f, 1.2f + r * 0.6f)
            val s = cam.scale
            val y = cam.y
            val x0 = cam.x - m.focus * s
            val faces = s > 3f * dp
            for (i in first..last) {
                val q = n(i * 31 + r * 977)
                if (q < 0.07f) continue
                val px = i * step
                val column = if (px >= 0f) (px / 3.5f).toInt() else -1
                val col = look.stand.getOrNull(column)
                var bucket = (q * 97).toInt() % 3
                var jump = 0f
                if (party != null) {
                    if (n(i * 5 + r * 131) > 0.16f) bucket = (if (party) 3 else 5) + (if (q > 0.5f) 1 else 0)
                    jump = abs(sin(m.time * 7f + q * 6f)) * 0.5f
                } else if (col != null && r < abs(col.rows) * 2.7f && n(i * 5 + r * 131) > (if (col.average) 0.5f else 0.13f)) {
                    bucket = (if (col.rows > 0) 3 else 5) + (if (n(i * 3 + r * 17) > 0.45f) 1 else 0)
                    if (look.live && column == lastColumn) jump = abs(sin(m.time * 6f + q * 6f)) * 0.45f
                }
                val x = x0 + px * s
                put(bucket, x, y - s * (0.4f + jump))
                if (faces) put(if (q > 0.5f) 7 else 8, x, y - s * (0.92f + jump))
            }
            dots.strokeWidth = s * 0.66f
            for (k in 0 until 7) if (count[k] > 0) {
                dots.color = when (k) {
                    0, 1, 2 -> clothes[k]
                    3 -> argb(0.65f, look.homeCrowd)
                    4 -> look.homeCrowd
                    5 -> argb(0.65f, look.awayCrowd)
                    else -> look.awayCrowd
                }
                c.drawPoints(pack[k], 0, count[k], dots)
            }
            if (faces) {
                dots.strokeWidth = s * 0.32f
                for (k in 7..8) if (count[k] > 0) {
                    dots.color = argb(if (look.sky == TvSky.DAY) 0.9f else 0.6f, if (k == 7) 0xD9A47C else 0x8D5B3E)
                    c.drawPoints(pack[k], 0, count[k], dots)
                }
            }
        }
    }

    /** Villanó telefonok és fényképezők a nézőtéren; gólnál sokkal több. */
    private fun flashes(c: Canvas, m: TvMatch) {
        val many = if (m.men.any { it.cheer }) 40 else 7
        for (i in 0 until many) {
            val cycle = m.time / 0.9f + n(i * 17)
            val k = cycle % 1f
            if (k > 0.22f) continue
            val turn = cycle.toInt()
            val row = n(i * 5 + turn * 31) * 25f
            cam.at(m.focus + (n(i * 3 + turn * 19) - 0.5f) * view * 1.5f, 77f + row * 0.8f, 2f + row * 0.6f)
            val a = 1f - k / 0.22f
            fill.color = argb(a * 0.25f, 0xFFFFFF)
            c.drawCircle(cam.x, cam.y, 5f * dp, fill)
            fill.color = argb(a, 0xFFFFFF)
            c.drawCircle(cam.x, cam.y, 1.5f * dp, fill)
        }
    }

    private fun lamps(c: Canvas, m: TvMatch) {
        val r = 46f * dp
        var x = -10f
        while (x < 120f) {
            cam.at(x, 84f, 26f)
            if (cam.x > -r && cam.x < w + r) {
                soft.color = 0xFF000000.toInt()
                soft.shader = lampShader
                c.save()
                c.translate(cam.x, cam.y)
                c.drawRect(-r, -r, r, r, soft)
                c.restore()
                fill.color = 0xFFFFFFF2.toInt()
                c.drawRect(cam.x - 9f * dp, cam.y - 2.5f * dp, cam.x + 9f * dp, cam.y + 2.5f * dp, fill)
            }
            x += 13f
        }
    }

    private fun grass(c: Canvas, sky: TvSky) {
        val (a, b) = when (sky) {
            TvSky.NIGHT -> 0xFF2C8A45.toInt() to 0xFF256F39.toInt()
            TvSky.DAY -> 0xFF57AE50.toInt() to 0xFF489A45.toInt()
            TvSky.RAIN -> 0xFF236F45.toInt() to 0xFF1C5A3A.toInt()
            TvSky.SNOW -> 0xFFB9CBBE.toInt() to 0xFFA3BAAB.toInt()
            TvSky.FOG -> 0xFF2F7F4A.toInt() to 0xFF286D3F.toInt()
        }
        for (i in 0 until 20) ground(c, i * 5.25f, 68f, (i + 1) * 5.25f + 0.03f, 0f, if (i % 2 == 0) a else b)
        for (j in 0 until 7 step 2) ground(c, 0f, (j + 1) * 9.71f, 105f, j * 9.71f, argb(0.045f, 0xFFFFFF))
        for (i in 0 until 300) {
            cam.at(n(i) * 105f, n(i + 900) * 68f)
            if (cam.x < 0f || cam.x > w) continue
            fill.color = if (i % 2 == 0) argb(0.07f, 0xFFFFFF) else argb(0.10f, 0x001400)
            c.drawRect(cam.x, cam.y, cam.x + cam.scale * 0.5f, cam.y + cam.scale * 0.14f, fill)
        }
        for (x in GOAL_AREAS) {
            cam.at(x, 34f)
            fill.color = argb(0.16f, 0x6E5A32)
            c.drawOval(cam.x - cam.scale * 4f, cam.y - cam.scale * 2f, cam.x + cam.scale * 4f, cam.y + cam.scale * 2f, fill)
        }
    }

    private fun rect(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
        path.rewind()
        cam.at(x0, y0); line.strokeWidth = max(dp, cam.scale * 0.16f); path.moveTo(cam.x, cam.y)
        cam.at(x1, y0); path.lineTo(cam.x, cam.y)
        cam.at(x1, y1); path.lineTo(cam.x, cam.y)
        cam.at(x0, y1); path.lineTo(cam.x, cam.y)
        path.close()
        c.drawPath(path, line)
    }

    private fun arc(c: Canvas, cx: Float, from: Float, to: Float) {
        path.rewind()
        for (i in 0..40) {
            val a = from + (to - from) * i / 40f
            cam.at(cx + 9.15f * cos(a), 34f + 9.15f * sin(a))
            if (i == 0) path.moveTo(cam.x, cam.y) else path.lineTo(cam.x, cam.y)
        }
        c.drawPath(path, line)
    }

    private fun lines(c: Canvas, sky: TvSky) {
        line.color = if (sky == TvSky.SNOW) 0xFFD9482B.toInt() else argb(0.88f, 0xFFFFFF)
        rect(c, 0f, 0f, 105f, 68f)
        rect(c, 52.5f, 0f, 52.5f, 68f)
        rect(c, 0f, 13.84f, 16.5f, 54.16f)
        rect(c, 88.5f, 13.84f, 105f, 54.16f)
        rect(c, 0f, 24.84f, 5.5f, 43.16f)
        rect(c, 99.5f, 24.84f, 105f, 43.16f)
        arc(c, 52.5f, 0f, 6.2832f)
        arc(c, 11f, -0.925f, 0.925f)
        arc(c, 94f, 2.217f, 4.066f)
    }

    private fun led(c: Canvas, m: TvMatch, look: TvLook) {
        cam.at(m.focus, 73f, 0f)
        val bottom = cam.y
        cam.at(m.focus, 73f, 2.3f)
        val top = cam.y
        val size = bottom - top
        val team = when (look.party ?: look.attackHome) {
            true -> look.homeCrowd; false -> look.awayCrowd; null -> 0xFFF4FAF5.toInt()
        }
        val goal = look.party != null
        fill.color = if (goal) team else 0xFF07120C.toInt()
        c.drawRect(0f, top, w, bottom, fill)
        fill.color = team
        c.drawRect(0f, bottom - 1.5f * dp, w, bottom, fill)
        text.textSize = size * 0.82f
        text.color = if (goal && bright(team)) 0xFF0A1838.toInt() else 0xFFF4FAF5.toInt()
        val width = text.measureText(look.led)
        if (width > 1f) {
            cam.at(0f, 73f, 0f)
            var x = (cam.x - m.time * (if (goal) 90f else 38f) * dp) % width
            if (x > 0f) x -= width
            while (x < w) {
                c.drawText(look.led, x, top + size * 0.8f, text)
                x += width
            }
        }
    }

    private fun bright(c: Int) = 0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255) > 150f

    private fun flags(c: Canvas, m: TvMatch) {
        for (x in CORNERS) {
            cam.at(x, 68f, 0f)
            val y = cam.y
            cam.at(x, 68f, 1.9f)
            line.color = 0xFFF2E9B0.toInt()
            line.strokeWidth = dp
            c.drawLine(cam.x, y, cam.x, cam.y, line)
            path.rewind()
            path.moveTo(cam.x, cam.y)
            path.lineTo(cam.x + cam.scale * 1.1f, cam.y + cam.scale * (0.35f + 0.12f * sin(m.time * 6f)))
            path.lineTo(cam.x, cam.y + cam.scale * 0.7f)
            path.close()
            fill.color = 0xFFFFC93C.toInt()
            c.drawPath(path, fill)
        }
    }

    private fun seg(c: Canvas, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) {
        cam.at(x0, y0, z0)
        val x = cam.x
        val y = cam.y
        cam.at(x1, y1, z1)
        c.drawLine(x, y, cam.x, cam.y, line)
    }

    private fun goal(c: Canvas, x: Float, out: Float) {
        cam.at(x, 34f)
        if (cam.x < -w * 0.2f || cam.x > w * 1.2f) return
        line.color = argb(0.3f, 0xFFFFFF)
        line.strokeWidth = 0.6f * dp
        for (k in 0..12) {
            val y = 30.34f + k * 0.61f
            seg(c, x, y, 2.44f, x + out * 0.9f, y, 2.44f)
            seg(c, x + out * 0.9f, y, 2.44f, x + out * 2.2f, y, 0f)
        }
        for (k in 0..5) {
            val z = 2.44f * k / 5f
            val back = x + out * (2.2f - 1.3f * k / 5f)
            seg(c, back, 30.34f, z, back, 37.66f, z)
            seg(c, x, 30.34f, z, back, 30.34f, z)
            seg(c, x, 37.66f, z, back, 37.66f, z)
        }
        line.color = 0xFFFFFFFF.toInt()
        line.strokeWidth = 2f * dp
        seg(c, x, 37.66f, 0f, x, 37.66f, 2.44f)
        seg(c, x, 37.66f, 2.44f, x, 30.34f, 2.44f)
        seg(c, x, 30.34f, 2.44f, x, 30.34f, 0f)
    }

    // ------------------------------------------------------------ játékosok, labda

    private fun people(c: Canvas, m: TvMatch, look: TvLook) {
        if (look.empty) return
        order.clear()
        order.addAll(m.men)
        order.add(m.referee)
        order.sortByDescending { it.y }
        var ballDone = false
        for (p in order) {
            if (!ballDone && p.y < m.ballY) {
                ball(c, m, look)
                ballDone = true
            }
            man(c, p, look, p === m.referee, m.time)
        }
        if (!ballDone) ball(c, m, look)
    }

    private fun ball(c: Canvas, m: TvMatch, look: TvLook) {
        cam.at(m.ballX, m.ballY)
        fill.color = argb(0.45f, 0x000E04)
        c.drawOval(cam.x - cam.scale * 0.42f, cam.y - cam.scale * 0.17f, cam.x + cam.scale * 0.42f, cam.y + cam.scale * 0.17f, fill)
        cam.at(m.ballX, m.ballY, m.ballZ + 0.35f)
        val r = max(2.8f * dp, cam.scale * 0.36f)
        val snow = look.sky == TvSky.SNOW
        fill.color = if (snow) 0xFFE2600F.toInt() else 0xFFB9C4BE.toInt()
        c.drawCircle(cam.x, cam.y, r, fill)
        fill.color = if (snow) 0xFFFF9A3A.toInt() else 0xFFFFFFFF.toInt()
        c.drawCircle(cam.x - r * 0.1f, cam.y - r * 0.12f, r * 0.86f, fill)
        fill.color = 0xFF1B2A22.toInt()
        for (k in 0 until 3) {
            val a = m.ballX * 1.8f + k * 2.1f
            c.drawCircle(cam.x + cos(a) * r * 0.55f, cam.y + sin(a) * r * 0.55f, r * 0.2f, fill)
        }
    }

    private fun shadow(c: Canvas, x: Float, y: Float, s: Float, sky: TvSky) {
        val day = sky == TvSky.DAY
        fill.color = argb(if (day) 0.3f else 0.13f, 0x000E04)
        val set = if (day) DAY_SHADOW else LAMP_SHADOWS
        for (i in set.indices step 2) {
            val ex = x + s * set[i] * 1.5f
            val ey = y - s * set[i + 1] * 1.5f
            path.rewind()
            path.moveTo(x - s * 0.2f, y)
            path.lineTo(x + s * 0.2f, y)
            path.lineTo(ex + s * 0.2f, ey)
            path.lineTo(ex - s * 0.2f, ey)
            path.close()
            c.drawPath(path, fill)
        }
    }

    private fun stick(c: Canvas, color: Int, width: Float, x0: Float, y0: Float, x1: Float, y1: Float) {
        line.color = color
        line.strokeWidth = width
        c.drawLine(x0, y0, x1, y1, line)
    }

    /**
     * Egy futó játékos ízületekkel: csípő, térd, boka, váll, könyök. [p].stride a lépés fázisa; oldalra futásnál teljes
     * a lépéshossz, a kamera felé vagy attól el futva rövidebbnek látszik.
     */
    private fun man(c: Canvas, p: TvMatch.Man, look: TvLook, referee: Boolean, time: Float) {
        cam.at(p.x, p.y)
        val x = cam.x
        val ground = cam.y
        val s = cam.scale
        if (x < -30f * dp || x > w + 30f * dp) return
        val shirt = when {
            referee -> 0xFF15191C.toInt()
            p.keeper -> if (p.home) keeperHome(look) else keeperAway(look)
            p.home -> look.home
            else -> look.away
        }
        val shorts = if (referee || bright(shirt)) 0xFF1C2430.toInt() else 0xFFF3F6F4.toInt()
        val skin = SKIN[(p.index + (if (p.home) 0 else 3)) % 4]
        val hair = HAIR[p.index % 3]
        val u = s * 1.62f
        if (p.slide > 0f || p.dive > 0f) {
            lying(c, p, x, ground, u, shirt, shorts, skin, hair)
            return
        }
        shadow(c, x, ground, s, look.sky)
        val hop = when {
            p.cheer && p.speed < 2.5f -> abs(sin(time * 7f + p.index)) * 0.45f
            p.hop > 0f && p.hop < 1f -> sin(p.hop * 3.1416f) * 0.55f
            else -> 0f
        }
        val run = min(1f, p.speed / 5.5f)
        val side = if (p.speed > 0.5f) max(0.4f, abs(p.vx) / p.speed) else 0.4f
        val d = p.dir * side

        // Lábak: a csípő- és térdszögekből, majd az egész alak a talajra igazodik
        var low = 0f
        for (k in 0..1) {
            val a = p.stride + k * 3.1416f
            val kick = if (k == 0) p.kick else 0f
            val hip = sin(a) * 0.82f * run + kick * 0.9f
            val bend = (0.12f + 1.25f * max(0f, cos(a + 0.5f)) * run) * (1f - kick)
            kneeX[k] = d * sin(hip) * 0.42f
            kneeY[k] = cos(hip) * 0.42f
            footX[k] = kneeX[k] + d * sin(hip - bend) * 0.42f
            footY[k] = kneeY[k] + cos(hip - bend) * 0.42f
            low = max(low, footY[k])
        }
        val hipY = ground - (low + hop) * u
        val lean = d * run * 0.2f * u
        val stance = (1f - run) * 0.09f * u
        for (k in 1 downTo 0) {
            val hx = x + (if (k == 0) stance * 0.6f else -stance * 0.6f)
            val kx = hx + kneeX[k] * u
            val ky = hipY + kneeY[k] * u
            val fx = hx + footX[k] * u + (if (k == 0) stance else -stance)
            val fy = hipY + footY[k] * u
            stick(c, skin, u * 0.17f, hx, hipY + u * 0.06f, kx, ky)
            stick(c, shorts, u * 0.23f, hx, hipY, hx + (kx - hx) * 0.5f, hipY + (ky - hipY) * 0.5f)
            stick(c, if (k == 1) dark(shirt) else shirt, u * 0.14f, kx + (fx - kx) * 0.15f, ky + (fy - ky) * 0.15f, fx, fy)
            stick(c, BOOTS[p.index % 4], u * 0.11f, fx, fy, fx + d * u * 0.13f, fy + u * 0.01f)
        }

        val bodyX = x + lean
        val shoulderY = hipY - u * 0.56f
        arm(c, p, 1, bodyX, shoulderY, u, d, run, dark(shirt), skin)
        // Felsőtest: vállban szélesebb, derékban keskenyebb
        path.rewind()
        path.moveTo(bodyX - u * 0.25f, shoulderY + u * 0.03f)
        path.lineTo(bodyX - u * 0.12f, shoulderY - u * 0.06f)
        path.lineTo(bodyX + u * 0.12f, shoulderY - u * 0.06f)
        path.lineTo(bodyX + u * 0.25f, shoulderY + u * 0.03f)
        path.lineTo(x + lean * 0.2f + u * 0.19f, hipY + u * 0.04f)
        path.lineTo(x + lean * 0.2f - u * 0.19f, hipY + u * 0.04f)
        path.close()
        fill.color = shirt
        c.drawPath(path, fill)
        // Árnyék a test egyik oldalán
        path.rewind()
        path.moveTo(bodyX + u * 0.1f, shoulderY - u * 0.05f)
        path.lineTo(bodyX + u * 0.25f, shoulderY + u * 0.03f)
        path.lineTo(x + lean * 0.2f + u * 0.19f, hipY + u * 0.04f)
        path.lineTo(x + lean * 0.2f + u * 0.06f, hipY + u * 0.04f)
        path.close()
        fill.color = argb(0.16f, 0x000000)
        c.drawPath(path, fill)
        if (!referee) {
            number.textSize = u * 0.36f
            number.color = if (bright(shirt)) 0xFF1C2430.toInt() else 0xFFFFFFFF.toInt()
            val list = if (p.home) look.homeNumbers else look.awayNumbers
            c.drawText(list.getOrElse(p.index) { "" }, x + lean * 0.65f, hipY - u * 0.2f, number)
        }
        arm(c, p, 0, bodyX, shoulderY, u, d, run, shirt, skin)

        val headX = bodyX + lean * 0.25f
        val headY = shoulderY - u * 0.25f
        stick(c, dark(skin), u * 0.11f, bodyX, shoulderY - u * 0.02f, headX, headY + u * 0.08f)
        head(c, headX, headY, u * 0.155f, skin, hair, p.dir)
    }

    private fun head(c: Canvas, x: Float, y: Float, r: Float, skin: Int, hair: Int, dir: Float) {
        fill.color = skin
        c.drawOval(x - r * 0.88f, y - r * 1.08f, x + r * 0.88f, y + r * 1.12f, fill)
        fill.color = hair
        c.drawArc(x - r * 0.98f, y - r * 1.2f, x + r * 0.98f, y + r * 0.75f, 180f, 180f, true, fill)
        // Tarkó: a haj a menetiránnyal ellentétes oldalon lejjebb ér
        c.drawOval(x - dir * r * 0.95f - r * 0.3f, y - r * 0.7f, x - dir * r * 0.95f + r * 0.35f, y + r * 0.45f, fill)
    }

    /** [k] = 0: a kamerához közelebbi kar. */
    private fun arm(
        c: Canvas, p: TvMatch.Man, k: Int, bodyX: Float, shoulderY: Float, u: Float, d: Float, run: Float, sleeve: Int, skin: Int
    ) {
        val out = if (k == 0) 1f else -1f
        val sx = bodyX + out * u * 0.2f
        val sy = shoulderY + u * 0.04f
        val ex: Float
        val ey: Float
        val hx: Float
        val hy: Float
        if (p.cheer || p.hands) {
            ex = sx + out * u * (if (p.hands) 0.05f else 0.14f)
            ey = sy - u * 0.28f
            hx = if (p.hands) bodyX + out * u * 0.08f else ex - out * u * 0.04f
            hy = ey - u * 0.3f
        } else {
            val a = -sin(p.stride + k * 3.1416f) * 0.85f * run
            ex = sx + (d * sin(a) * 0.29f + out * 0.05f) * u
            ey = sy + cos(a) * 0.29f * u
            // Futás közben behajlított könyök
            val b = a + 0.25f + 1.25f * run
            hx = ex + (d * sin(b) * 0.26f) * u
            hy = ey + cos(b) * 0.26f * u
        }
        stick(c, skin, u * 0.1f, ex, ey, hx, hy)
        stick(c, skin, u * 0.11f, sx, sy, ex, ey)
        stick(c, sleeve, u * 0.15f, sx, sy, sx + (ex - sx) * 0.6f, sy + (ey - sy) * 0.6f)
    }

    /** Becsúszó vagy vetődő játékos: a test vízszintes. */
    private fun lying(c: Canvas, p: TvMatch.Man, x: Float, ground: Float, u: Float, shirt: Int, shorts: Int, skin: Int, hair: Int) {
        val diving = p.dive > 0f
        // A kapus az oldalvonal irányába vetődik: a képen ferdén fel (távolodva) vagy le (közeledve)
        val air = if (diving) sin(min(1f, (1f - p.dive) / 0.45f) * 3.1416f) * 0.5f * u else 0f
        val f = p.dir
        val ux = if (diving) f * 0.55f else -f
        val uy = if (diving) -p.diveTo * 0.55f else -0.28f
        val y = ground - u * 0.16f - air
        fill.color = argb(0.25f, 0x000E04)
        c.drawOval(x - u * 0.8f, ground - u * 0.12f, x + u * 0.8f, ground + u * 0.12f, fill)
        fun px(t: Float) = x + ux * t * u
        fun py(t: Float) = y + uy * t * u
        stick(c, skin, u * 0.16f, px(-0.1f), py(-0.1f), px(-0.5f), py(-0.5f) + u * 0.05f)
        stick(c, shirt, u * 0.14f, px(-0.5f), py(-0.5f) + u * 0.05f, px(-0.92f), py(-0.8f) + u * 0.06f)
        stick(c, skin, u * 0.16f, px(-0.1f), py(-0.1f), px(-0.42f), py(-0.3f) - u * 0.12f)
        stick(c, shirt, u * 0.14f, px(-0.42f), py(-0.3f) - u * 0.12f, px(-0.75f), py(-0.5f))
        stick(c, shorts, u * 0.3f, px(-0.2f), py(-0.2f), px(0.02f), py(0.02f))
        stick(c, shirt, u * 0.4f, px(0.12f), py(0.12f), px(0.45f), py(0.45f))
        if (diving) {
            stick(c, skin, u * 0.11f, px(0.5f), py(0.5f), px(1.05f), py(1.05f))
            stick(c, 0xFFF4FAF5.toInt(), u * 0.17f, px(1.05f), py(1.05f), px(1.1f), py(1.1f))
        } else {
            stick(c, skin, u * 0.11f, px(0.45f), py(0.45f), px(0.5f), ground)
        }
        head(c, px(0.78f), py(0.78f), u * 0.155f, skin, hair, p.dir)
    }

    private fun dark(c: Int): Int {
        val r = (((c shr 16) and 255) * 0.74f).toInt()
        val g = (((c shr 8) and 255) * 0.74f).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or ((c and 255) * 0.74f).toInt()
    }

    private fun far(a: Int, b: Int): Boolean {
        val r = ((a shr 16) and 255) - ((b shr 16) and 255)
        val g = ((a shr 8) and 255) - ((b shr 8) and 255)
        val l = (a and 255) - (b and 255)
        return r * r + g * g + l * l > 14_000
    }

    private fun keeperHome(look: TvLook) = KEEPERS.firstOrNull { far(it, look.home) && far(it, look.away) } ?: KEEPERS[0]
    private fun keeperAway(look: TvLook) =
        KEEPERS.lastOrNull { far(it, look.home) && far(it, look.away) } ?: KEEPERS[KEEPERS.lastIndex]

    // ------------------------------------------------------------ időjárás, ünneplés

    private fun weather(c: Canvas, m: TvMatch, sky: TvSky) {
        val t = m.time
        if (sky == TvSky.RAIN) {
            line.color = argb(0.36f, 0xCDE1EB)
            line.strokeWidth = 0.8f * dp
            for (i in 0 until 150) {
                val k = (t / (0.43f + n(i) * 0.26f) + n(i + 50)) % 1f
                val x = n(i + 99) * (w + 60f * dp) - k * 26f * dp
                val y = k * (h + 30f * dp) - 20f * dp
                c.drawLine(x, y, x - 3f * dp, y + 13f * dp, line)
            }
            for (i in 0 until 46) {
                val cycle = t / 0.42f + n(i)
                val k = cycle % 1f
                val turn = cycle.toInt()
                cam.at(m.focus + (n(i + turn * 13) - 0.5f) * view * 1.2f, n(i * 3 + turn * 7) * 68f)
                line.color = argb((1f - k) * 0.6f, 0xDDEBF2)
                line.strokeWidth = 0.7f * dp
                c.drawOval(
                    cam.x - cam.scale * k * 0.5f, cam.y - cam.scale * k * 0.2f,
                    cam.x + cam.scale * k * 0.5f, cam.y + cam.scale * k * 0.2f, line
                )
            }
        } else if (sky == TvSky.SNOW) {
            fill.color = argb(0.85f, 0xFFFFFF)
            for (i in 0 until 130) {
                val k = (t / (4.2f + n(i) * 3.8f) + n(i + 50)) % 1f
                c.drawCircle(
                    n(i + 99) * w + sin(k * 9f + i) * 12f * dp, k * (h + 10f * dp) - 5f * dp, (0.8f + n(i + 7) * 1.4f) * dp, fill
                )
            }
        }
    }

    /** Köd: a távoli rész fehérbe vész, közelebb csak lassan úszó foltok vannak. A játékosok előtte maradnak. */
    private fun mist(c: Canvas, m: TvMatch) {
        soft.color = 0xFF000000.toInt()
        soft.shader = mistShader
        c.drawRect(0f, 0f, w, h, soft)
        soft.shader = puffShader
        for (i in 0 until 7) {
            val wide = view * 1.6f
            val x = ((n(i * 3) * wide + m.time * (0.8f + n(i) * 1.2f)) % wide) - wide / 2
            cam.at(m.focus + x, 6f + n(i * 7) * 66f, 1.5f)
            c.save()
            c.translate(cam.x, cam.y)
            c.scale(1f, 0.42f)
            c.drawRect(-PUFF * dp, -PUFF * dp, PUFF * dp, PUFF * dp, soft)
            c.restore()
        }
    }

    private fun confetti(c: Canvas, m: TvMatch, team: Int) {
        for (i in 0 until 60) {
            val t = (m.time / 3.6f + n(i * 7)) % 1f
            val x = n(i * 11 + 3) * w + sin(t * 9f + i) * 12f * dp
            val y = t * h
            val a = m.time * 5f + i
            // Pörgő papír: a szélessége változik
            val half = (0.6f + 2.4f * abs(cos(a))) * dp
            fill.color = argb(1f - 0.7f * t, when (i % 3) { 0 -> 0xFFFFFF; 1 -> team; else -> 0xFFD94A })
            c.drawRect(x - half, y, x + half, y + 8f * dp, fill)
        }
    }

    private companion object {
        const val PUFF = 110f
        val NIGHT_CROWD = intArrayOf(0xFF22382B.toInt(), 0xFF34483E.toInt(), 0xFF4A5A55.toInt())
        val DAY_CROWD = intArrayOf(0xFF5D6B66.toInt(), 0xFF78857F.toInt(), 0xFF8F9A92.toInt())
        val RAIN_CROWD = intArrayOf(0xFF1C2A2C.toInt(), 0xFF2A3A3D.toInt(), 0xFF38494C.toInt())
        val SNOW_CROWD = intArrayOf(0xFF2B3944.toInt(), 0xFF3C4B57.toInt(), 0xFF4D5D69.toInt())
        val SKIN = intArrayOf(0xFFE0AC84.toInt(), 0xFFB57A52.toInt(), 0xFF7A4A30.toInt(), 0xFFEBC3A0.toInt())
        val HAIR = intArrayOf(0xFF2A1B12.toInt(), 0xFF151515.toInt(), 0xFF6B4423.toInt())
        val KEEPERS = intArrayOf(0xFFF2C230.toInt(), 0xFFFF7A1F.toInt(), 0xFFC04BE0.toInt(), 0xFF22C7C0.toInt())
        val LAMP_SHADOWS = floatArrayOf(0.9f, 0.32f, -0.9f, 0.32f, 0.8f, -0.28f, -0.8f, -0.28f)
        val DAY_SHADOW = floatArrayOf(1.3f, -0.4f)
        val BOOTS = intArrayOf(0xFF111417.toInt(), 0xFFF4F4F0.toInt(), 0xFFFF6A2B.toInt(), 0xFFD8F032.toInt())
        val GOAL_AREAS = floatArrayOf(4f, 101f)
        val CORNERS = floatArrayOf(0f, 105f)
    }
}
