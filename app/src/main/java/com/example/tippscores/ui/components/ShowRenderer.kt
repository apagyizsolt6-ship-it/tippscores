package com.example.tippscores.ui.components

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import com.example.tippscores.domain.Actor
import com.example.tippscores.domain.FreeCamera
import com.example.tippscores.domain.GoalBlastPlan
import com.example.tippscores.domain.GoalScene
import com.example.tippscores.domain.IntroScene
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.MatchFinale
import com.example.tippscores.domain.ShowGoal
import com.example.tippscores.domain.TvMatch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A nyitó, a visszajátszás és a gólkártya színei és feliratai. */
internal class ShowLook(
    val home: Int, val away: Int,
    val homeNumbers: List<String> = emptyList(), val awayNumbers: List<String> = emptyList()
) {
    val homeCrowd = LivePitch.onCard(home, true)
    val awayCrowd = LivePitch.onCard(away, true)
    val homeKeeper = KEEPERS.firstOrNull { far(it, home) && far(it, away) } ?: KEEPERS[0]
    val awayKeeper = KEEPERS.lastOrNull { far(it, home) && far(it, away) } ?: KEEPERS.last()

    private companion object {
        val KEEPERS = listOf(0xFFF2C230.toInt(), 0xFFFF7A1F.toInt(), 0xFFC04BE0.toInt(), 0xFF22C7C0.toInt())
        fun far(a: Int, b: Int): Boolean {
            val r = ((a shr 16) and 255) - ((b shr 16) and 255)
            val g = ((a shr 8) and 255) - ((b shr 8) and 255)
            val l = (a and 255) - (b and 255)
            return r * r + g * g + l * l > 14_000
        }
    }
}

/**
 * A látványos jelenetek rajzolója: szabad kamerával bejárható esti stadion, nagyban is részletes játékosokkal.
 * [w] x [h] képpontos vászonra; minden méret a szélességhez igazodik (390 egység).
 */
internal class ShowRenderer(private val w: Float, private val h: Float) {

    private val u = w / 390f
    private val fill = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
    private val soft = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
    private val line = Paint().apply {
        isAntiAlias = true; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val dots = Paint().apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.SQUARE }
    private val text = Paint().apply { isAntiAlias = true; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val eye = FloatArray(3)
    private val target = FloatArray(3)
    private val ball = FloatArray(3)
    private val bulge = FloatArray(3)
    private var cam = FreeCamera(w / 2, h / 2)
    private var zoom = 1f
    private val noise = FloatArray(8192) { i -> (sin(i * 127.1 + 11.7) * 43758.5453).let { (it - floor(it)).toFloat() } }

    // Nézők szín és méret szerint kötegelve
    private val bags = Array(COLORS * SIZES) { FloatArray(64) }
    private val counts = IntArray(COLORS * SIZES)
    private val palette = IntArray(COLORS)

    private val lamp = RadialGradient(
        0f, 0f, 1f, intArrayOf(argb(0.95f, 0xFFFFF0), argb(0.4f, 0xFFFFE2), argb(0f, 0xDCFFEC)),
        floatArrayOf(0f, 0.12f, 1f), Shader.TileMode.CLAMP
    )
    private val sky = LinearGradient(0f, 0f, 0f, h * 0.5f, 0xFF020A08.toInt(), 0xFF0C2A22.toInt(), Shader.TileMode.CLAMP)
    private var glow: Shader? = null
    private var glowAt = -1f

    private fun n(i: Int) = noise[i and 8191]

    internal fun argb(a: Float, rgb: Int): Int = ((a.coerceIn(0f, 1f) * 255).toInt() shl 24) or (rgb and 0xFFFFFF)

    internal fun mix(a: Int, b: Int, k: Float): Int {
        fun ch(s: Int) = (((a shr s) and 255) + (((b shr s) and 255) - ((a shr s) and 255)) * k).toInt()
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    internal fun dark(c: Int, k: Float = 0.4f) = mix(c, 0xFF000000.toInt(), k)
    internal fun bright(c: Int) = 0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255) > 135f
    internal fun ink(c: Int) = if (bright(c)) 0xFF0A1838.toInt() else 0xFFFFFFFF.toInt()

    // ------------------------------------------------------------ jelenetek

    /** Meccsnyitó: [k] a jelenet állása 0–1 között, [time] másodperc. */
    fun intro(c: Canvas, scene: IntroScene, k: Float, time: Float, look: ShowLook) {
        cam = FreeCamera(w / 2, h * scene.horizon)
        zoom = scene.camera(k, eye, target) * u
        cam.look(eye, target, zoom)
        palette(look.homeCrowd, look.awayCrowd)
        stadium(c, time, scene == IntroScene.TITLE || scene == IntroScene.READY, false) { along, row, wall, q ->
            if (wall != 0) (q * 97).toInt() % 3
            else if (hypot((along - 0.5f) * 133f, (row - 0.5f) * 22f) < 7f) WHITE
            else {
                val stripe = (along * 19f).toInt() % 2 == 0
                if (along < 0.5f) (if (stripe) HOME else HOME_SOFT) else (if (stripe) AWAY else AWAY_SOFT)
            }
        }
        pitch(c)
        glow(c, h * (scene.horizon + 0.31f), 0.2f, 0.5f)
        // A két csapat és a játékvezetők egy sorban; a kamerához közelebbiek kerülnek felülre
        val row = ArrayList<Actor>(25)
        for (i in 0 until 11) {
            row += Actor(0, 50.6f - i * 0.92f, 24f, i, look.homeNumbers.getOrElse(i) { "${i + 1}" }, Actor.Pose.STAND, 0f)
            row += Actor(1, 54.4f + i * 0.92f, 24f, i + 5, look.awayNumbers.getOrElse(i) { "${i + 1}" }, Actor.Pose.STAND, 0f)
        }
        for (i in -1..1) row += Actor(2, 52.5f + i * 0.9f, 24f, i + 2, "", Actor.Pose.STAND, 0f)
        row.sortByDescending { abs(it.x - eye[0]) }
        row.forEach { p ->
            val keeper = p.team < 2 && p.index == (if (p.team == 0) 0 else 5)
            val shirt = when (p.team) {
                0 -> if (keeper) look.homeKeeper else look.home
                1 -> if (keeper) look.awayKeeper else look.away
                else -> 0xFF1B2026.toInt()
            }
            player(c, p, shirt, if (p.team == 2 || keeper || bright(shirt)) 0xFF1C2430.toInt() else 0xFFF3F6F4.toInt(), false)
        }
        ball[0] = 52.5f; ball[1] = 22.6f; ball[2] = 0f
        ball(c)
        if (scene != IntroScene.READY) beams(
            c, time,
            when (scene) {
                IntroScene.HOME -> intArrayOf(look.homeCrowd)
                IntroScene.AWAY -> intArrayOf(look.awayCrowd)
                else -> intArrayOf(look.homeCrowd, 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), look.awayCrowd)
            }
        )
        if (scene == IntroScene.TITLE || scene == IntroScene.READY) {
            shade(c, h * 0.4f, 0x06140F, 0f, h * 0.7f, 0.86f)
            fill.color = argb(0.86f, 0x06140F)
            c.drawRect(0f, h * 0.7f, w, h, fill)
        }
    }

    /** Gól-visszajátszás; [k] a jelenet ideje ([GoalScene.pace] után). */
    fun replay(c: Canvas, scene: GoalScene, k: Float, time: Float, side: Boolean, goal: ShowGoal, look: ShowLook) {
        cam = FreeCamera(w / 2, h * 0.47f)
        zoom = scene.camera(k, side, eye, target) * u
        cam.look(eye, target, zoom)
        goalStadium(c, time, k > GoalScene.IN, goal, look)
        pitch(c)
        glow(c, h * 0.6f, 0.16f, 0.42f)
        goalAction(c, scene, k, time, goal, look)
        if (k > GoalScene.IN) {
            confetti(c, time, if (goal.home) look.homeCrowd else look.awayCrowd, 0f, h)
            val flash = 0.35f * Math.exp(-(k - GoalScene.IN) * 60.0).toFloat()
            if (flash > 0.01f) {
                fill.color = argb(flash, 0xFFFFFF)
                c.drawRect(0f, 0f, w, h, fill)
            }
        }
    }

    internal fun goalStadium(c: Canvas, time: Float, party: Boolean, goal: ShowGoal, look: ShowLook) {
        val team = if (goal.home) look.homeCrowd else look.awayCrowd
        palette(team, team)
        stadium(c, time, party, true) { _, _, _, q ->
            when {
                q > 0.8f -> HOME_SOFT
                q > 0.6f -> HOME
                q > 0.48f -> AWAY_DARK
                else -> (q * 97).toInt() % 3
            }
        }
    }

    private fun goalAction(c: Canvas, scene: GoalScene, k: Float, time: Float, goal: ShowGoal, look: ShowLook) {
        val attack = if (goal.home) look.home else look.away
        val defend = if (goal.home) look.away else look.home
        val keeper = if (goal.home) look.awayKeeper else look.homeKeeper
        scene.ball(k, ball)
        scene.bulge(k, bulge)
        val behind = eye[0] > 104f
        if (!behind) net(c)
        fun depth(x: Float, y: Float): Float { cam.see(x, y, 0f); return cam.depth }
        val near = depth(ball[0], ball[1])
        var done = false
        val bx = ball[0]; val by = ball[1]; val bz = ball[2]
        fun shot() {
            trail(c, scene, k)
            ball[0] = bx; ball[1] = by; ball[2] = bz
            ball(c)
            done = true
        }
        scene.actors(k, time).sortedByDescending { depth(it.x, it.y) }.forEach { p ->
            if (!done && depth(p.x, p.y) < near) shot()
            when (p.team) {
                Actor.SCORER -> player(c, p, attack, shorts(attack), false)
                Actor.DEFENDER -> player(c, p, defend, shorts(defend), false)
                else -> player(c, p, keeper, dark(keeper, 0.3f), true)
            }
        }
        if (!done) shot()
        if (behind) net(c)
    }

    private fun shorts(shirt: Int) = if (bright(shirt)) 0xFF1C2430.toInt() else 0xFFF3F6F4.toInt()

    // ------------------------------------------------------------ gólkártya

    class CardText(
        val home: String, val away: String, val league: String, val code: String
    )

    /** A megosztható kép; 4:5 körüli vászonra. A [crest] a csapat saját címerét rajzolja a megadott négyzetbe, ha van. */
    fun card(
        c: Canvas, scene: GoalScene, goal: ShowGoal, look: ShowLook, words: CardText,
        crest: ((Canvas, Float, Float, Float) -> Unit)?
    ) {
        val team = if (goal.home) look.home else look.away
        // Világos mezű csapatnál éjkék az alap, különben szürke lenne az egész kép
        val tone = if (bright(team)) 0xFF2A4A6E.toInt() else team
        val deep = dark(tone, 0.62f)
        cam = FreeCamera(w / 2, h * 0.47f)
        zoom = 300f * u
        scene.camera(1f, false, eye, target)
        eye[2] = 1.5f
        cam.look(eye, target, zoom)
        goalStadium(c, 0.4f, true, goal, look)
        pitch(c)
        // Az egész kép a csapat színében úszik, csak a szereplők maradnak élesek
        fill.color = argb(0.58f, dark(tone, 0.15f))
        c.drawRect(0f, 0f, w, h, fill)
        goalAction(c, scene, 0.735f, 0.4f, goal, look)
        confetti(c, 1.3f, if (goal.home) look.homeCrowd else look.awayCrowd, 0f, h * 0.8f)
        shade(c, 0f, deep, 0.94f, h * 0.27f, 0f)
        shade(c, h * 0.5f, deep, 0f, h * 0.76f, 0.97f)
        fill.color = argb(0.97f, deep)
        c.drawRect(0f, h * 0.76f, w, h, fill)

        val white = 0xFFFFFFFF.toInt()
        text.textSkewX = -0.2f
        write(c, "GÓL!", 22f * u, 102f * u, 90f * u, white, Paint.Align.LEFT, w * 0.68f)
        text.textSkewX = 0f
        val size = 66f * u
        val left = w - size - 20f * u
        if (crest != null) crest(c, left, 22f * u, size) else shield(c, words.code, team, left, 22f * u, size)

        val base = h - 34f * u
        val bar = 64f * u
        val top = base - bar
        val lean = 7f * u
        val mid = 54f * u
        slab(c, -lean, top, w / 2 - mid, top + bar, lean, look.home)
        slab(c, w / 2 + mid, top, w + 2 * lean, top + bar, lean, look.away)
        slab(c, w / 2 - mid, top, w / 2 + mid, top + bar, lean, white)
        write(c, "${goal.homeGoals} : ${goal.awayGoals}", w / 2, top + bar * 0.71f, 38f * u, 0xFF0B1A14.toInt(), Paint.Align.CENTER, 2 * mid - 20f * u)
        val room = w / 2 - mid - 26f * u
        teamName(c, words.home, (w / 2 - mid) / 2, top, bar, ink(look.home), room)
        teamName(c, words.away, w - (w / 2 - mid) / 2, top, bar, ink(look.away), room)

        val name = goal.player?.let { ShowGoal.shortName(it) } ?: if (goal.home) words.home else words.away
        write(c, name, 20f * u, top - 46f * u, 56f * u, white, Paint.Align.LEFT, w - 40f * u)
        val facts = listOfNotNull(goal.minute?.let { "$it. perc" }, goal.title.takeIf { goal.own || goal.penalty })
        if (facts.isNotEmpty()) write(c, facts.joinToString(", "), 20f * u, top - 16f * u, 22f * u, white, Paint.Align.LEFT, w - 40f * u)
        val pale = mix(tone, white, 0.8f)
        write(c, words.league, 20f * u, h - 12f * u, 14f * u, pale, Paint.Align.LEFT, w * 0.62f)
        write(c, "Tippscores", w - 20f * u, h - 12f * u, 14f * u, pale, Paint.Align.RIGHT, w * 0.3f)
    }

    /** Hosszú csapatnév két sorban. */
    internal fun teamName(c: Canvas, name: String, x: Float, top: Float, bar: Float, color: Int, room: Float, u: Float = this.u) {
        text.textSize = 24f * u
        val cut = name.indices.filter { name[it] == ' ' }.minByOrNull { abs(it - name.length / 2) }
        if (cut != null && text.measureText(name) > room * 1.25f) {
            write(c, name.substring(0, cut), x, top + bar * 0.43f, 19f * u, color, Paint.Align.CENTER, room)
            write(c, name.substring(cut + 1), x, top + bar * 0.78f, 19f * u, color, Paint.Align.CENTER, room)
        } else write(c, name, x, top + bar * 0.64f, 24f * u, color, Paint.Align.CENTER, room)
    }

    /** Felirat; ha nem fér ki a [room] szélességbe, arányosan kisebb lesz, végül rövidül. */
    internal fun write(c: Canvas, words: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align, room: Float) {
        text.textAlign = align
        text.color = color
        text.textSize = size
        var s = words
        val wide = text.measureText(s)
        if (wide > room) text.textSize = max(size * room / wide * 0.985f, size * 0.55f)
        while (s.length > 3 && text.measureText(s) > room) s = s.dropLast(if (s.endsWith("…")) 2 else 1).trimEnd() + "…"
        c.drawText(s, x, y, text)
        text.textAlign = Paint.Align.CENTER
    }

    internal fun slab(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, lean: Float, color: Int) {
        path.rewind()
        path.moveTo(x0 + lean, y0)
        path.lineTo(x1 + lean, y0)
        path.lineTo(x1 - lean, y1)
        path.lineTo(x0 - lean, y1)
        path.close()
        fill.color = color
        c.drawPath(path, fill)
    }

    private fun shield(c: Canvas, code: String, team: Int, x: Float, y: Float, s: Float) {
        path.rewind()
        path.moveTo(x, y + s * 0.07f)
        path.lineTo(x + s / 2, y)
        path.lineTo(x + s, y + s * 0.07f)
        path.lineTo(x + s, y + s * 0.58f)
        path.quadTo(x + s * 0.94f, y + s * 0.95f, x + s / 2, y + s * 1.13f)
        path.quadTo(x + s * 0.06f, y + s * 0.95f, x, y + s * 0.58f)
        path.close()
        fill.color = team
        c.drawPath(path, fill)
        line.color = 0xFFFFFFFF.toInt()
        line.strokeWidth = s * 0.05f
        c.drawPath(path, line)
        write(c, code, x + s / 2, y + s * 0.66f, s * 0.36f, ink(team), Paint.Align.CENTER, s * 0.84f)
    }

    // ------------------------------------------------------------ gólrobbanás

    class BlastText(
        val home: String, val away: String, val name: String, val number: String?, val line: String,
        val homeGoals: Int, val awayGoals: Int
    )

    /** Gól pillanata: ferde sávok söpörnek végig a csapat színében, aztán visszaadják az alattuk lévő képet. */
    fun blast(c: Canvas, t: Float, homeScored: Boolean, look: ShowLook, words: BlastText) {
        // Fekve a magassághoz igazodik minden
        val s = min(w / 390f, h / 560f)
        val team = if (homeScored) look.home else look.away
        val deep = dark(team, 0.45f)
        val lean = h * 0.13f
        val colors = intArrayOf(0xFFFFB020.toInt(), 0xFFFFFFFF.toInt(), deep, team)
        for (i in 0 until GoalBlastPlan.BANDS) {
            val (tail, head) = GoalBlastPlan.band(i, t)
            if (head - tail < 0.002f) continue
            slab(c, tail * w, 0f, head * w, h, lean, colors[i])
        }
        val fade = GoalBlastPlan.fade(t)
        val pop = GoalBlastPlan.show(GoalBlastPlan.TITLE, t)
        if (pop > 0f && fade > 0f) {
            val ink = ink(team)
            // Úszó csíkok a háttérben
            for (i in 0 until 8) {
                val x = ((i * 0.19f - t * 0.12f) % 1.5f + 1.5f) % 1.5f * w - 0.2f * w
                slab(c, x, 0f, x + 0.07f * w, h, lean, argb(0.08f * fade, 0xFFFFFF))
            }
            val mid = w / 2
            text.textAlign = Paint.Align.CENTER
            text.textSkewX = -0.2f
            text.textSize = 170f * s
            val fit = min(1f, 330f * s / text.measureText("GÓL!"))
            text.textSize = 170f * s * fit * (2.4f - 1.4f * pop)
            val alpha = min(1f, (t - GoalBlastPlan.TITLE) * 8f) * fade
            text.color = argb(alpha, deep)
            c.drawText("GÓL!", mid + 7f * s, h * 0.37f + 8f * s, text)
            text.color = argb(alpha, ink)
            c.drawText("GÓL!", mid, h * 0.37f, text)
            text.textSkewX = 0f

            val slide = GoalBlastPlan.show(GoalBlastPlan.NAME, t)
            if (slide > 0f) {
                val a = slide * fade
                if (words.number != null) {
                    text.textSize = 210f * s
                    text.textAlign = Paint.Align.RIGHT
                    text.color = argb(0.2f * a, ink)
                    c.drawText(words.number, w - 22f * s, h * 0.80f, text)
                }
                val off = -(1f - slide) * 150f * s
                write(c, words.name, 24f * s + off, h * 0.67f, 56f * s, argb(a, ink), Paint.Align.LEFT, w - 48f * s)
                write(c, words.line, 25f * s + off, h * 0.67f + 34f * s, 22f * s, argb(a, ink), Paint.Align.LEFT, w - 48f * s)
                if (fade > 0.5f) blastScore(c, t, homeScored, look, words, s, h * 0.43f)
            }
            confetti(c, t, 0xFFFFFFFF.toInt(), 0f, h)
        }
    }

    private fun blastScore(c: Canvas, t: Float, homeScored: Boolean, look: ShowLook, words: BlastText, s: Float, top: Float) {
        val bar = 70f * s
        val half = 60f * s
        val lean = 7f * s
        val mid = w / 2
        slab(c, -2 * lean, top, mid - half, top + bar, lean, look.home)
        slab(c, mid + half, top, w + 2 * lean, top + bar, lean, look.away)
        slab(c, mid - half, top, mid + half, top + bar, lean, 0xFFFFFFFF.toInt())
        val room = mid - half - 20f * s
        teamName(c, words.home, (mid - half) / 2, top, bar, ink(look.home), min(room, 170f * s), s)
        teamName(c, words.away, w - (mid - half) / 2, top, bar, ink(look.away), min(room, 170f * s), s)
        val dark = 0xFF0B1A14.toInt()
        val base = top + bar * 0.72f
        val turn = GoalBlastPlan.turn(t)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 44f * s
        text.color = dark
        c.drawText(":", mid, base - 3f * s, text)
        for (home in listOf(true, false)) {
            val now = if (home) words.homeGoals else words.awayGoals
            val x = if (home) mid - 29f * s else mid + 29f * s
            if (home != homeScored) {
                c.drawText("$now", x, base, text)
            } else {
                // A régi szám lefelé kifordul, az új felülről érkezik
                c.save()
                c.clipRect(x - 27f * s, top, x + 27f * s, top + bar)
                c.drawText("${now - 1}", x, base + turn * bar, text)
                c.drawText("$now", x, base - (1f - turn) * bar, text)
                c.restore()
            }
        }
    }

    // ------------------------------------------------------------ meccs vége

    class FinaleText(val home: String, val away: String, val league: String)

    /** [bars]: perctől, percig, érték (-1..1). Legalább 3 kell, hogy ív rajzolódjon. */
    class FinaleWave(val bars: List<Triple<Int, Int, Float>>, val end: Int)

    /**
     * Meccs végi összefoglaló. A [bottom] egység alul szabadon marad a gomboknak; [share] esetén a liga és az app neve
     * kerül oda, a tippek pedig nem látszanak.
     */
    fun finale(c: Canvas, time: Float, data: MatchFinale, look: ShowLook, words: FinaleText, wave: FinaleWave, bottom: Float, share: Boolean) {
        val white = 0xFFFFFFFF.toInt()
        val night = 0xFF06140F.toInt()
        val pale = 0xFFC9DAD1.toInt()
        val hasWave = wave.bars.size >= 3
        val tips = if (share) null else data.tips
        val statTall = 50f * u
        val names = data.homeScorers.isNotEmpty() || data.awayScorers.isNotEmpty()
        val need = 72f * u + (if (names) 46f * u else 10f * u) + (if (hasWave) 100f * u else 0f) +
            data.stats.size * statTall + (if (tips != null) 72f * u else 0f) + 14f * u
        val sceneTall = (h - bottom * u - need).coerceIn(150f * u, 420f * u)
        party(c, time, data.winner, look, sceneTall)

        fill.color = night
        c.drawRect(0f, sceneTall, w, h, fill)
        slab(c, 14f * u, 14f * u, 96f * u, 46f * u, 4f * u, 0xFFFFB020.toInt())
        write(c, "Vége", 55f * u, 37f * u, 19f * u, 0xFF0B1A14.toInt(), Paint.Align.CENTER, 74f * u)

        val bar = 72f * u
        val top = sceneTall
        val half = 62f * u
        val lean = 7.5f * u
        val mid = w / 2
        slab(c, -2 * lean, top, mid - half, top + bar, lean, look.home)
        slab(c, mid + half, top, w + 2 * lean, top + bar, lean, look.away)
        slab(c, mid - half, top, mid + half, top + bar, lean, white)
        val room = mid - half - 20f * u
        teamName(c, words.home, (mid - half) / 2, top, bar, ink(look.home), room, u)
        teamName(c, words.away, w - (mid - half) / 2, top, bar, ink(look.away), room, u)
        write(c, "${data.homeGoals} : ${data.awayGoals}", mid, top + bar * 0.73f, 46f * u, 0xFF0B1A14.toInt(), Paint.Align.CENTER, 2 * half - 20f * u)

        var y = top + bar
        if (names) {
            scorers(c, data.homeScorers, 14f * u, y, Paint.Align.LEFT, white)
            scorers(c, data.awayScorers, w - 14f * u, y, Paint.Align.RIGHT, white)
            y += 46f * u
        } else y += 10f * u

        val run = if (share) 1f else GoalScene.smooth((time - 0.3f) / 2.4f)
        if (hasWave) {
            waves(c, wave, data.goals, look, y, 88f * u, run)
            y += 100f * u
        }
        data.stats.forEachIndexed { i, st ->
            val k = if (share) 1f else GoalScene.smooth((time - 1.2f - i * 0.25f) / 1f)
            val line = y + 24f * u
            write(c, Math.round(st.home * k).toString(), 18f * u, line, 23f * u, white, Paint.Align.LEFT, 90f * u)
            write(c, Math.round(st.away * k).toString(), w - 18f * u, line, 23f * u, white, Paint.Align.RIGHT, 90f * u)
            write(c, st.label, mid, line, 16f * u, pale, Paint.Align.CENTER, 170f * u)
            val sum = st.home + st.away
            val part = if (sum > 0) st.home / sum.toFloat() else 0.5f
            val cut = 18f * u + (w - 36f * u) * (0.5f + (part - 0.5f) * k).coerceIn(0.02f, 0.98f)
            slab(c, 18f * u, line + 8f * u, cut - 1.5f * u, line + 18f * u, 1.2f * u, look.homeCrowd)
            slab(c, cut + 1.5f * u, line + 8f * u, w - 18f * u, line + 18f * u, 1.2f * u, look.awayCrowd)
            y += statTall
        }
        if (tips != null) {
            y += 8f * u
            slab(c, 18f * u, y, w - 18f * u, y + 52f * u, 5.5f * u, white)
            write(c, "Tippjeid a meccsen", 38f * u, y + 33f * u, 17f * u, 0xFF0B1A14.toInt(), Paint.Align.LEFT, 190f * u)
            val good = tips.first > 0
            write(
                c, "${tips.first}/${tips.second} bejött", w - 38f * u, y + 34f * u, 23f * u,
                if (good) 0xFF0B7A3B.toInt() else 0xFFB3202A.toInt(), Paint.Align.RIGHT, 135f * u
            )
        }
        if (share) {
            write(c, words.league, 18f * u, h - 16f * u, 15f * u, pale, Paint.Align.LEFT, w * 0.62f)
            write(c, "Tippscores", w - 18f * u, h - 16f * u, 15f * u, pale, Paint.Align.RIGHT, w * 0.3f)
        }
    }

    /** A góllövők egy vagy két sorban, a képernyő felén belül. */
    private fun scorers(c: Canvas, words: String, x: Float, top: Float, align: Paint.Align, color: Int) {
        if (words.isNotEmpty()) {
            val room = w / 2 - 24f * u
            text.textSize = 14f * u
            val cuts = words.indices.filter { words[it] == ' ' }
            val cut = if (text.measureText(words) > room) cuts.lastOrNull { text.measureText(words.substring(0, it)) <= room } else null
            if (cut != null) {
                write(c, words.substring(0, cut), x, top + 20f * u, 14f * u, color, align, room)
                write(c, words.substring(cut + 1), x, top + 38f * u, 14f * u, color, align, room)
            } else write(c, words, x, top + 28f * u, 14f * u, color, align, room)
        }
    }

    private fun waves(c: Canvas, wave: FinaleWave, goals: List<Pair<Int, Boolean>>, look: ShowLook, top: Float, tall: Float, run: Float) {
        val mid = top + tall / 2
        val reach = tall / 2 - 4f * u
        fun x(minute: Float) = (minute / wave.end).coerceIn(0f, 1f) * w
        c.save()
        c.clipRect(0f, top - 8f * u, w * run, top + tall + 8f * u)
        for (sign in intArrayOf(1, -1)) {
            path.rewind()
            path.moveTo(0f, mid)
            var lastX = 0f
            var lastY = mid - sign * (wave.bars.first().third * sign).coerceIn(0f, 1f) * reach
            path.lineTo(0f, lastY)
            wave.bars.forEach { (from, to, value) ->
                val nx = x((from + to) / 2f)
                val ny = mid - sign * (value * sign).coerceIn(0f, 1f) * reach
                path.cubicTo((lastX + nx) / 2, lastY, (lastX + nx) / 2, ny, nx, ny)
                lastX = nx
                lastY = ny
            }
            path.lineTo(x(wave.bars.last().second.toFloat()), lastY)
            path.lineTo(x(wave.bars.last().second.toFloat()), mid)
            path.close()
            fill.color = if (sign > 0) look.homeCrowd else look.awayCrowd
            c.drawPath(path, fill)
        }
        fill.color = argb(0.35f, 0xFFFFFF)
        c.drawRect(x(45f) - 0.7f * u, top, x(45f) + 0.7f * u, top + tall, fill)
        goals.forEach { (minute, home) ->
            val gx = x(minute.toFloat()).coerceIn(10f * u, w - 10f * u)
            val gy = if (home) top + 9f * u else top + tall - 9f * u
            fill.color = 0xFFFFFFFF.toInt()
            c.drawCircle(gx, gy, 8.5f * u, fill)
            fill.color = if (home) look.homeCrowd else look.awayCrowd
            c.drawCircle(gx, gy, 4.8f * u, fill)
        }
        c.restore()
    }

    /** A győztesek ünnepelnek; döntetlennél a két csapat kezet fogni gyűlik össze. */
    internal fun party(c: Canvas, time: Float, winner: Boolean?, look: ShowLook, tall: Float) {
        cam = FreeCamera(w / 2, tall * 0.42f)
        zoom = 400f * u * (tall / (320f * u)).coerceIn(0.7f, 1.15f)
        val q = GoalScene.smooth((time % 24f) / 12f).let { if (time % 24f > 12f) GoalScene.smooth(2f - (time % 24f) / 12f) else it }
        eye[0] = 48f + 9f * q; eye[1] = 20f; eye[2] = 1.5f
        target[0] = 50f + 5f * q; target[1] = 30f; target[2] = 1.5f
        cam.look(eye, target, zoom)
        val fans = if (winner == false) look.awayCrowd else look.homeCrowd
        palette(fans, look.awayCrowd)
        stadium(c, time, winner != null, false) { along, _, _, q0 ->
            when {
                q0 > 0.8f -> if (winner == null && along > 0.5f) AWAY_SOFT else HOME_SOFT
                q0 > 0.5f -> if (winner == null && along > 0.5f) AWAY else HOME
                else -> (q0 * 97).toInt() % 3
            }
        }
        pitch(c)
        for (i in 7 downTo 0) {
            val home = winner ?: (i % 2 == 0)
            val shirt = if (home) look.home else look.away
            val jump = if (winner != null) abs(sin(time * 3.8f + i * 1.3f)) * 0.28f else 0f
            player(
                c,
                Actor(
                    0, 47f + i * 1.5f, 29f + (i * 5 % 4) * 1.4f, i, NUMBERS[i],
                    if (winner != null) Actor.Pose.CHEER else Actor.Pose.STAND, time * 6.6f + i, jump
                ),
                shirt, shorts(shirt), false
            )
        }
        if (winner != null) confetti(c, time, fans, 0f, tall)
    }

    // ------------------------------------------------------------ felállás

    /** A kezdőcsapat egy dőlt pályán a ([top], [bottom]) sávban; a játékosok egymás után ugranak be. */
    fun lineup(
        c: Canvas, top: Float, bottom: Float, time: Float, formation: String?, names: List<String>, numbers: List<String>,
        shirt: Int, keeper: Int
    ) {
        val tall = bottom - top
        fill.color = 0xFF0B2119.toInt()
        c.drawRect(0f, top, w, bottom, fill)
        val y0 = top + tall * 0.03f
        val y1 = bottom - tall * 0.035f
        val far = w * 0.17f
        val near = w * 0.02f
        fun edge(y: Float) = far + (near - far) * (y - y0) / (y1 - y0)
        fun at(a: Float, y: Float) = edge(y) + (w - 2 * edge(y)) * a
        for (i in 0 until 5) {
            val a = y0 + (y1 - y0) * i / 5f
            val b = y0 + (y1 - y0) * (i + 1) / 5f
            path.rewind()
            path.moveTo(edge(a), a); path.lineTo(w - edge(a), a); path.lineTo(w - edge(b), b); path.lineTo(edge(b), b); path.close()
            fill.color = if (i % 2 == 0) 0xFF17583A.toInt() else 0xFF1B6542.toInt()
            c.drawPath(path, fill)
        }
        line.color = argb(0.6f, 0xFFFFFF)
        line.strokeWidth = 1.8f * u
        path.rewind()
        path.moveTo(edge(y0), y0); path.lineTo(w - edge(y0), y0); path.lineTo(w - near, y1); path.lineTo(near, y1); path.close()
        c.drawPath(path, line)
        val box = y1 - (y1 - y0) * 0.2f
        path.rewind()
        path.moveTo(at(0.29f, y1), y1); path.lineTo(at(0.29f, box), box); path.lineTo(at(0.71f, box), box); path.lineTo(at(0.71f, y1), y1)
        c.drawPath(path, line)

        val shape = TvMatch.shape(formation)
        for (i in 0 until min(11, names.size)) {
            val k = ((time - 0.25f - i * 0.19f) / 0.42f).coerceIn(0f, 1f)
            if (k <= 0f) continue
            val ease = 1f - (1f - k) * (1f - k) * (1f - k)
            val (px, py) = shape[i]
            val row = if (i == 0) 0.86f else 0.69f - 0.6f * ((px - 18f) / 42f)
            val y = y0 + (y1 - y0) * row
            // A pálya a saját kapu felől látszik: a bal oldali játékos balra kerül
            val x = at((68f - py) / 68f, y).coerceIn(34f * u, w - 34f * u)
            badge(c, x, y - 26f * u * (1 - ease), (0.82f + 0.28f * row) * u, if (i == 0) keeper else shirt, numbers.getOrElse(i) { "" }, ShowGoal.shortName(names[i]))
        }
    }

    private fun badge(c: Canvas, x: Float, y: Float, s: Float, color: Int, no: String, name: String) {
        fill.color = argb(0.45f, 0x06140F)
        c.drawOval(x - 17f * s, y + 15f * s, x + 17f * s, y + 23f * s, fill)
        path.rewind()
        path.moveTo(x - 9f * s, y - 16f * s)
        path.lineTo(x - 21f * s, y - 9f * s)
        path.lineTo(x - 16f * s, y + s)
        path.lineTo(x - 11f * s, y - 2f * s)
        path.lineTo(x - 11f * s, y + 17f * s)
        path.lineTo(x + 11f * s, y + 17f * s)
        path.lineTo(x + 11f * s, y - 2f * s)
        path.lineTo(x + 16f * s, y + s)
        path.lineTo(x + 21f * s, y - 9f * s)
        path.lineTo(x + 9f * s, y - 16f * s)
        path.quadTo(x, y - 10f * s, x - 9f * s, y - 16f * s)
        path.close()
        fill.color = color
        c.drawPath(path, fill)
        line.color = 0xFFFFFFFF.toInt()
        line.strokeWidth = 1.5f * s
        c.drawPath(path, line)
        write(c, no, x, y + 10f * s, 16f * s, ink(color), Paint.Align.CENTER, 21f * s)
        write(c, name, x, y + 35f * s, 13.5f * u, 0xFFFFFFFF.toInt(), Paint.Align.CENTER, 76f * u)
    }

    // ------------------------------------------------------------ stadion

    private fun palette(a: Int, b: Int) {
        palette[0] = 0xFF12241D.toInt(); palette[1] = 0xFF1B3128.toInt(); palette[2] = 0xFF254236.toInt()
        palette[HOME] = a; palette[HOME_SOFT] = mix(a, 0xFFFFFFFF.toInt(), 0.82f)
        palette[AWAY] = b; palette[AWAY_SOFT] = dark(b, 0.78f)
        palette[WHITE] = 0xFFF4F7F5.toInt(); palette[AWAY_DARK] = dark(a, 0.45f)
        palette[9] = 0xFFD9A47C.toInt(); palette[10] = 0xFF8D5B3E.toInt()
    }

    /** Vízszintes vagy függőleges négyszög, a kamera mögé lógó része levágva. */
    private fun quad(
        c: Canvas, color: Int, ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, dz: Float
    ) {
        cam.see(ax, ay, az); corner(0)
        cam.see(bx, by, bz); corner(1)
        cam.see(cx, cy, cz); corner(2)
        cam.see(dx, dy, dz); corner(3)
        path.rewind()
        var open = false
        fun point(a: Float, b: Float, d: Float) {
            cam.project(a, b, d)
            if (open) path.lineTo(cam.x, cam.y) else { path.moveTo(cam.x, cam.y); open = true }
        }
        for (i in 0..3) {
            val j = (i + 1) % 4
            val da = vd[i]
            val db = vd[j]
            if (da >= FreeCamera.NEAR) point(va[i], vb[i], da)
            if ((da >= FreeCamera.NEAR) != (db >= FreeCamera.NEAR)) {
                val k = (FreeCamera.NEAR - da) / (db - da)
                point(va[i] + (va[j] - va[i]) * k, vb[i] + (vb[j] - vb[i]) * k, FreeCamera.NEAR)
            }
        }
        if (open) {
            path.close()
            fill.color = color
            c.drawPath(path, fill)
        }
    }

    private val va = FloatArray(4)
    private val vb = FloatArray(4)
    private val vd = FloatArray(4)
    private fun corner(i: Int) { va[i] = cam.sx; vb[i] = cam.sy; vd[i] = cam.depth }

    private fun flat(c: Canvas, color: Int, x0: Float, y0: Float, x1: Float, y1: Float) =
        quad(c, color, x0, y0, 0f, x1, y0, 0f, x1, y1, 0f, x0, y1, 0f)

    /** [tint]: (hely a lelátó mentén 0–1, sor 0–1, melyik lelátó, véletlen) → színsorszám. */
    private inline fun stadium(c: Canvas, time: Float, party: Boolean, all: Boolean, tint: (Float, Float, Int, Float) -> Int) {
        soft.color = 0xFF000000.toInt()
        soft.shader = sky
        c.drawRect(0f, 0f, w, h, soft)
        flat(c, 0xFF14412A.toInt(), -14f, -12f, 119f, 80f)
        for (wall in 0 until (if (all) 4 else 3)) {
            val count = if (wall == 0 || wall == 3) 133 else 92
            // Rézsű a nézők mögött
            spot(wall, 0f, 0f); val ax = px; val ay = py; val az = pz
            spot(wall, count.toFloat(), 0f); val bx = px; val by = py; val bz = pz
            spot(wall, count.toFloat(), ROWS.toFloat()); val ex = px; val ey = py; val ez = pz
            spot(wall, 0f, ROWS.toFloat())
            quad(c, 0xFF0A1B16.toInt(), ax, ay, az, bx, by, bz, ex, ey, ez, px, py, pz)
            counts.fill(0)
            for (r in ROWS - 1 downTo 0) for (i in 0 until count) {
                val q = n(i * 31 + r * 977 + wall * 5003)
                if (q < 0.06f) continue
                spot(wall, i.toFloat(), r.toFloat())
                val jump = if (party) abs(sin(time * 6.7f + q * 9f)) * 0.55f else abs(sin(time * 1.4f + q * 9f)) * 0.08f
                if (!cam.at(px, py, pz + jump)) continue
                val x = cam.x
                val y = cam.y
                val s = cam.scale
                if (x < -20f || x > w + 20f || y < -20f || y > h + 20f) continue
                put(tint(i / count.toFloat(), r / ROWS.toFloat(), wall, q), s, x, y)
                if (s > 2.4f * u) put(if (q > 0.5f) 9 else 10, s, x, y - s * 0.62f)
            }
            for (k in 0 until COLORS) for (z in 0 until SIZES) {
                val b = k * SIZES + z
                if (counts[b] == 0) continue
                val s = Math.pow(STEP, z.toDouble()).toFloat() * u
                dots.color = if (k >= 9) argb(0.75f, palette[k]) else palette[k]
                dots.strokeWidth = s * (if (k >= 9) 0.32f else 0.74f)
                c.drawPoints(bags[b], 0, counts[b], dots)
            }
        }
        // Tetőperem és fénysor
        for (side in 0..2) {
            val x0 = if (side == 2) 142f else if (side == 1) -37f else -36f
            val x1 = if (side == 1) -37f else if (side == 2) 142f else 141f
            val y0 = if (side == 0) 102f else -30f
            quad(c, 0xFF1B3A31.toInt(), x0, y0, 20.5f, x1, 102f, 20.5f, x1, 102f, 23f, x0, y0, 23f)
            for (i in 0..12) {
                if (!cam.at(x0 + (x1 - x0) * i / 12f, y0 + (102f - y0) * i / 12f, 21.5f)) continue
                val r = (cam.scale * 7f).coerceIn(16f * u, 90f * u)
                if (cam.x < -r || cam.x > w + r || cam.y < -r || cam.y > h + r) continue
                soft.color = 0xFF000000.toInt()
                soft.shader = lamp
                c.save()
                c.translate(cam.x, cam.y)
                c.scale(r, r)
                c.drawRect(-1f, -1f, 1f, 1f, soft)
                c.restore()
            }
        }
        // Reklámtáblák
        quad(c, 0xFF0A1612.toInt(), -14f, 74f, 0f, 119f, 74f, 0f, 119f, 74f, 1.1f, -14f, 74f, 1.1f)
        quad(c, 0xFF0A1612.toInt(), -8f, -8f, 0f, -8f, 74f, 0f, -8f, 74f, 1.1f, -8f, -8f, 1.1f)
        quad(c, 0xFF0A1612.toInt(), 113f, 74f, 0f, 113f, -8f, 0f, 113f, -8f, 1.1f, 113f, 74f, 1.1f)
    }

    private var px = 0f
    private var py = 0f
    private var pz = 0f

    /** Egy szék helye: 0 a távoli, 1 a bal, 2 a jobb, 3 a közeli lelátó. */
    private fun spot(wall: Int, i: Float, r: Float) {
        pz = 1.6f + r * 0.58f
        when (wall) {
            0 -> { px = -14f + i; py = 80f + r * 0.82f }
            1 -> { px = -15f - r * 0.82f; py = -12f + i }
            2 -> { px = 120f + r * 0.82f; py = -12f + i }
            else -> { px = -14f + i; py = -13f - r * 0.82f }
        }
    }

    private fun put(color: Int, scale: Float, x: Float, y: Float) {
        val z = Math.round(ln(max(1f, scale / u)) / LOG_STEP).coerceIn(0, SIZES - 1)
        val b = color * SIZES + z
        val n = counts[b]
        if (n + 1 >= bags[b].size) bags[b] = bags[b].copyOf(bags[b].size * 2)
        bags[b][n] = x
        bags[b][n + 1] = y
        counts[b] = n + 2
    }

    private fun pitch(c: Canvas) {
        for (i in 0 until 20) flat(c, if (i % 2 == 0) 0xFF2C9049.toInt() else 0xFF237A3E.toInt(), i * 5.25f, 0f, (i + 1) * 5.25f, 68f)
        for (j in 0 until 7 step 2) flat(c, argb(0.05f, 0xFFFFFF), 0f, j * 9.71f, 105f, (j + 1) * 9.71f)
        fun mark(x0: Float, y0: Float, x1: Float, y1: Float) {
            val l = hypot(x1 - x0, y1 - y0)
            val nx = -(y1 - y0) / l * 0.06f
            val ny = (x1 - x0) / l * 0.06f
            quad(c, argb(0.88f, 0xFFFFFF), x0 + nx, y0 + ny, 0f, x1 + nx, y1 + ny, 0f, x1 - nx, y1 - ny, 0f, x0 - nx, y0 - ny, 0f)
        }
        fun box(x0: Float, y0: Float, x1: Float, y1: Float) {
            mark(x0, y0, x1, y0); mark(x1, y0, x1, y1); mark(x1, y1, x0, y1); mark(x0, y1, x0, y0)
        }
        fun arc(cx: Float, from: Float, to: Float, steps: Int) {
            for (i in 0 until steps) {
                val a = from + (to - from) * i / steps
                val b = from + (to - from) * (i + 1) / steps
                mark(cx + 9.15f * cos(a), 34f + 9.15f * sin(a), cx + 9.15f * cos(b), 34f + 9.15f * sin(b))
            }
        }
        box(0f, 0f, 105f, 68f)
        mark(52.5f, 0f, 52.5f, 68f)
        box(0f, 13.84f, 16.5f, 54.16f)
        box(88.5f, 13.84f, 105f, 54.16f)
        box(0f, 24.84f, 5.5f, 43.16f)
        box(99.5f, 24.84f, 105f, 43.16f)
        arc(52.5f, 0f, 6.2832f, 40)
        arc(11f, -0.925f, 0.925f, 12)
        arc(94f, 2.217f, 4.066f, 12)
    }

    private fun glow(c: Canvas, y: Float, light: Float, edge: Float) {
        if (glowAt != y) {
            glowAt = y
            glow = RadialGradient(
                w / 2, y, max(w, h) * 0.6f, intArrayOf(argb(light, 0xF0FFDC), argb(edge, 0x000E06)), null, Shader.TileMode.CLAMP
            )
        }
        soft.color = 0xFF000000.toInt()
        soft.shader = glow
        c.drawRect(0f, 0f, w, h, soft)
    }

    /** Függőleges átmenet [y0]-tól [y1]-ig. */
    internal fun shade(c: Canvas, y0: Float, color: Int, a0: Float, y1: Float, a1: Float) {
        soft.color = 0xFF000000.toInt()
        soft.shader = LinearGradient(0f, y0, 0f, y1, argb(a0, color), argb(a1, color), Shader.TileMode.CLAMP)
        c.drawRect(0f, y0, w, y1, soft)
    }

    private fun beams(c: Canvas, time: Float, colors: IntArray) {
        for (i in 0 until 4) {
            val x = (0.08f + 0.28f * i) * w
            val a = sin(time * 0.72f + i * 1.7f) * 0.5f
            val l = h * 0.75f
            val ex = x + sin(a) * l
            val ey = cos(a) * l
            val color = colors[i % colors.size]
            soft.color = 0xFF000000.toInt()
            soft.shader = LinearGradient(x, 0f, ex, ey, argb(0.42f, color), argb(0f, color), Shader.TileMode.CLAMP)
            path.rewind()
            path.moveTo(x - 3f * u, 0f); path.lineTo(x + 3f * u, 0f)
            path.lineTo(ex + 34f * u, ey); path.lineTo(ex - 34f * u, ey)
            path.close()
            c.drawPath(path, soft)
        }
    }

    fun confetti(c: Canvas, time: Float, team: Int, top: Float, bottom: Float) {
        for (i in 0 until 90) {
            val t = (time / (2.6f + n(i) * 2.2f) + n(i + 50)) % 1f
            val x = n(i + 99) * w + sin(t * 8f + i) * 22f * u
            fill.color = when (i % 4) { 0 -> team; 1 -> 0xFFFFFFFF.toInt(); 2 -> 0xFFFFB020.toInt(); else -> mix(team, 0xFFFFFFFF.toInt(), 0.5f) }
            c.save()
            c.translate(x, top + t * (bottom - top))
            c.rotate((t * 9f + i) * 57.3f)
            val thin = (0.5f + 1.7f * abs(cos(t * 20f + i))) * u
            c.drawRect(-4f * u, -thin, 4f * u, thin, fill)
            c.restore()
        }
    }

    // ------------------------------------------------------------ kapu, labda

    private fun wire(c: Canvas, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) {
        if (!cam.at(x0, y0, z0)) return
        val x = cam.x
        val y = cam.y
        if (cam.at(x1, y1, z1)) c.drawLine(x, y, cam.x, cam.y, line)
    }

    private fun net(c: Canvas) {
        fun back(y: Float, z: Float): Float {
            val d = ((y - bulge[0]) * (y - bulge[0]) + (z - bulge[1]) * (z - bulge[1])) / 0.9f
            return 107.1f - z * 0.42f + bulge[2] * Math.exp(-d.toDouble()).toFloat()
        }
        line.color = argb(0.5f, 0xFFFFFF)
        line.strokeWidth = 0.8f * u
        for (i in 0..16) {
            val y = 30.34f + i * 0.4575f
            wire(c, 105f, y, 2.44f, back(y, 2.44f), y, 2.44f)
            for (j in 0 until 6) {
                val a = 2.44f * j / 6f
                val b = 2.44f * (j + 1) / 6f
                wire(c, back(y, a), y, a, back(y, b), y, b)
            }
        }
        for (j in 0..8) {
            val z = 2.44f * j / 8f
            for (i in 0 until 16) {
                val a = 30.34f + i * 0.4575f
                wire(c, back(a, z), a, z, back(a + 0.4575f, z), a + 0.4575f, z)
            }
            wire(c, 105f, 30.34f, z, back(30.34f, z), 30.34f, z)
            wire(c, 105f, 37.66f, z, back(37.66f, z), 37.66f, z)
        }
        line.color = 0xFFFFFFFF.toInt()
        cam.see(105f, 34f, 1f)
        line.strokeWidth = (zoom / max(1f, cam.depth) * 0.12f).coerceIn(2f * u, 22f * u)
        wire(c, 105f, 37.66f, 0f, 105f, 37.66f, 2.44f)
        wire(c, 105f, 37.66f, 2.44f, 105f, 30.34f, 2.44f)
        wire(c, 105f, 30.34f, 2.44f, 105f, 30.34f, 0f)
    }

    private fun trail(c: Canvas, scene: GoalScene, k: Float) {
        if (k <= GoalScene.SHOT) return
        val from = max(GoalScene.SHOT, k - 0.42f)
        val to = min(k, GoalScene.IN)
        if (to <= from) return
        var ok = false
        var x = 0f
        var y = 0f
        for (i in 0..26) {
            scene.ball(from + (to - from) * i / 26f, ball)
            val seen = cam.at(ball[0], ball[1], ball[2] + 0.12f)
            if (ok && seen) {
                line.color = argb(0.1f + 0.8f * i / 26f, 0xFFD046)
                line.strokeWidth = (cam.scale * 0.17f * i / 26f).coerceIn(1.5f * u, 13f * u)
                c.drawLine(x, y, cam.x, cam.y, line)
            }
            ok = seen
            x = cam.x
            y = cam.y
        }
    }

    private fun ball(c: Canvas) {
        if (cam.at(ball[0], ball[1], 0f)) {
            fill.color = argb(0.4f, 0x000E04)
            c.drawOval(cam.x - cam.scale * 0.17f, cam.y - cam.scale * 0.06f, cam.x + cam.scale * 0.17f, cam.y + cam.scale * 0.06f, fill)
        }
        if (!cam.at(ball[0], ball[1], ball[2] + 0.12f)) return
        val r = max(2.4f * u, cam.scale * 0.14f)
        fill.color = 0xFFAEBBB4.toInt()
        c.drawCircle(cam.x, cam.y, r, fill)
        fill.color = 0xFFFFFFFF.toInt()
        c.drawCircle(cam.x - r * 0.1f, cam.y - r * 0.12f, r * 0.87f, fill)
        fill.color = 0xFF14241B.toInt()
        for (i in 0 until 3) {
            val a = ball[0] * 1.6f + i * 2.1f
            c.drawCircle(cam.x + cos(a) * r * 0.55f, cam.y + sin(a) * r * 0.55f, r * 0.22f, fill)
        }
    }

    // ------------------------------------------------------------ játékos

    private val legA = FloatArray(2)
    private val legB = FloatArray(2)
    private val armA = FloatArray(2)
    private val armB = FloatArray(2)

    private fun bone(c: Canvas, color: Int, width: Float, x0: Float, y0: Float, x1: Float, y1: Float) {
        line.color = color
        line.strokeWidth = width
        c.drawLine(x0, y0, x1, y1, line)
    }

    /** Egy alak valódi arányokkal, csípőből felépítve; a szögek lefelé 0, menetirányban pozitívak. */
    private fun player(c: Canvas, p: Actor, shirt: Int, shorts: Int, gloves: Boolean) {
        if (!cam.at(p.x, p.y, 0f)) return
        val m = cam.scale
        val gx = cam.x
        val gy = cam.y
        if (gx < -2 * m || gx > w + 2 * m) return
        // Négy reflektor: négy halvány árnyék
        fill.color = argb(0.16f, 0x001006)
        for (a in floatArrayOf(-1f, 1f)) for (b in floatArrayOf(-0.36f, 0.24f)) {
            path.rewind()
            path.moveTo(gx - m * 0.16f, gy)
            path.lineTo(gx + m * 0.16f, gy)
            path.lineTo(gx + m * (a * 1.2f + 0.18f), gy + m * b)
            path.lineTo(gx + m * (a * 1.2f - 0.18f), gy + m * b)
            path.close()
            c.drawPath(path, fill)
        }
        val skin = SKIN[p.index % 4]
        val hair = HAIR[(p.index * 7) % 4]
        // Merre néz a képen: 1-es oldal a pálya x, 2-es az y tengelye mentén
        val along = if (abs(p.facing) > 1.5f) p.facing * cam.rightY else p.facing * cam.rightX
        val d = if (along < 0f) -1f else 1f
        var lean = 0f
        var front = false
        legA[0] = -0.05f; legB[0] = -0.02f; legA[1] = 0.05f; legB[1] = 0.02f
        armA[0] = -0.17f; armB[0] = -0.1f; armA[1] = 0.17f; armB[1] = 0.1f
        when (p.pose) {
            Actor.Pose.STAND -> front = true
            Actor.Pose.RUN -> {
                for (i in 0..1) {
                    val a = p.phase + i * 3.1416f
                    val hip = sin(a) * 0.8f
                    legA[i] = d * hip
                    legB[i] = d * (hip - 0.15f - 1.3f * max(0f, cos(a + 0.5f)))
                    armA[i] = -d * sin(a) * 0.8f
                    armB[i] = armA[i] + d * 1.4f
                }
                lean = d * 0.16f
            }
            Actor.Pose.KICK -> {
                val s = -1.05f + 2.2f * GoalScene.smooth(p.phase)
                legA[0] = d * 0.12f; legB[0] = -d * 0.05f
                legA[1] = d * s; legB[1] = d * (s - 1.3f + 1.25f * GoalScene.smooth(p.phase * 1.5f))
                armA[0] = d * 0.9f; armB[0] = d * 1.2f; armA[1] = -d * 0.9f; armB[1] = -d * 0.5f
                lean = d * (0.1f - 0.28f * p.phase)
            }
            Actor.Pose.DIVE -> {
                val k = p.phase
                legA[0] = -0.12f * d; legB[0] = -0.3f * d; legA[1] = 0.2f * d; legB[1] = -0.5f * d
                armA[0] = (0.3f + 2.65f * k) * d; armB[0] = (0.5f + 2.6f * k) * d
                armA[1] = (-0.3f + 3f * k) * d; armB[1] = (-0.2f + 3.15f * k) * d
            }
            Actor.Pose.CHEER -> {
                front = true
                val s = sin(p.phase) * 0.12f
                armA[0] = -2.5f + s; armB[0] = -2.8f + s; armA[1] = 2.5f + s; armB[1] = 2.8f + s
                legA[0] = -0.22f; legB[0] = -0.05f; legA[1] = 0.22f; legB[1] = 0.05f
            }
        }
        c.save()
        c.translate(gx, gy - (0.93f + p.z) * m)
        if (p.pose == Actor.Pose.DIVE) c.rotate(d * p.phase * 73f)
        leg(c, p, 0, m, d, front, shirt, shorts, skin)
        leg(c, p, 1, m, d, front, shirt, shorts, skin)
        arm(c, 0, m, lean, shirt, skin, gloves)
        torso(c, m, sin(lean) * 0.54f, shirt)
        if (p.number.isNotEmpty() && m > 9f * u) {
            text.textSize = m * (if (p.pose == Actor.Pose.STAND) 0.19f else 0.3f)
            text.color = ink(shirt)
            c.drawText(p.number, sin(lean) * 0.34f * m, -0.21f * m, text)
        }
        arm(c, 1, m, lean, shirt, skin, gloves)
        head(c, p, m, sin(lean) * 0.6f, skin, hair, front)
        c.restore()
    }

    private fun leg(c: Canvas, p: Actor, i: Int, m: Float, d: Float, front: Boolean, shirt: Int, shorts: Int, skin: Int) {
        val e = if (i == 0) -1f else 1f
        val hx = e * 0.09f * m
        val kx = hx + sin(legA[i]) * 0.43f * m
        val ky = cos(legA[i]) * 0.43f * m
        val fx = kx + sin(legB[i]) * 0.43f * m
        val fy = ky + cos(legB[i]) * 0.43f * m
        bone(c, skin, 0.14f * m, hx, 0.1f * m, kx, ky)
        val sock = if (i == 0 && !front) dark(shirt, 0.25f) else shirt
        bone(c, sock, 0.125f * m, kx + (fx - kx) * 0.16f, ky + (fy - ky) * 0.16f, fx, fy)
        bone(c, mix(sock, 0xFFFFFFFF.toInt(), 0.5f), 0.125f * m, kx + (fx - kx) * 0.15f, ky + (fy - ky) * 0.15f, kx + (fx - kx) * 0.19f, ky + (fy - ky) * 0.19f)
        bone(c, shorts, 0.21f * m, hx * 0.9f, 0.02f * m, hx + (kx - hx) * 0.62f, ky * 0.62f)
        val boot = BOOTS[(p.index * 3) % 4]
        if (front) bone(c, boot, 0.095f * m, fx, fy + 0.02f * m, fx + e * 0.07f * m, fy + 0.035f * m)
        else bone(c, boot, 0.095f * m, fx, fy + 0.01f * m, fx + d * cos(legB[i]) * 0.17f * m, fy + (0.02f - d * sin(legB[i]) * 0.1f) * m)
    }

    private fun arm(c: Canvas, i: Int, m: Float, lean: Float, shirt: Int, skin: Int, gloves: Boolean) {
        val e = if (i == 0) -1f else 1f
        val sx = (sin(lean) * 0.52f + e * 0.205f) * m
        val sy = -0.49f * m
        val ex = sx + sin(armA[i]) * 0.28f * m
        val ey = sy + cos(armA[i]) * 0.28f * m
        val hx = ex + sin(armB[i]) * 0.26f * m
        val hy = ey + cos(armB[i]) * 0.26f * m
        bone(c, skin, 0.088f * m, ex, ey, hx, hy)
        bone(c, skin, 0.088f * m, sx, sy, ex, ey)
        fill.color = if (gloves) 0xFFFFFFFF.toInt() else skin
        c.drawCircle(hx, hy, (if (gloves) 0.085f else 0.052f) * m, fill)
        val k = if (gloves) 1f else 0.62f
        bone(c, if (i == 0) dark(shirt, 0.2f) else shirt, 0.135f * m, sx, sy, sx + (ex - sx) * k, sy + (ey - sy) * k)
    }

    private fun torso(c: Canvas, m: Float, t: Float, shirt: Int) {
        fun body(half: Float) {
            path.rewind()
            path.moveTo((t - 0.24f * half) * m, -0.5f * m)
            path.quadTo((t - 0.16f * half) * m, -0.58f * m, (t - 0.08f * half) * m, -0.59f * m)
            path.lineTo((t + 0.08f * half) * m, -0.59f * m)
            path.quadTo((t + 0.16f * half) * m, -0.58f * m, (t + 0.24f * half) * m, -0.5f * m)
            path.lineTo((t * 0.4f + 0.185f * half) * m, -0.2f * m)
            path.lineTo(0.185f * half * m, 0.07f * m)
            path.quadTo(0f, 0.1f * m, -0.185f * half * m, 0.07f * m)
            path.lineTo((t * 0.4f - 0.185f * half) * m, -0.2f * m)
            path.close()
        }
        body(1f)
        fill.color = dark(shirt, 0.28f)
        c.drawPath(path, fill)
        body(0.8f)
        fill.color = dark(shirt, 0.1f)
        c.drawPath(path, fill)
        body(0.6f)
        fill.color = shirt
        c.drawPath(path, fill)
    }

    private fun head(c: Canvas, p: Actor, m: Float, t: Float, skin: Int, hair: Int, front: Boolean) {
        bone(c, dark(skin, 0.14f), 0.1f * m, t * m, -0.6f * m, t * 1.05f * m, -0.66f * m)
        val x = t * 1.1f * m
        val y = -0.76f * m
        fill.color = skin
        c.drawOval(x - 0.094f * m, y - 0.125f * m, x + 0.094f * m, y + 0.125f * m, fill)
        fill.color = hair
        c.drawArc(x - 0.102f * m, y - 0.143f * m, x + 0.102f * m, y + 0.053f * m, 180f, 180f, true, fill)
        if (p.index % 3 == 0) {
            c.drawRect(x - 0.102f * m, y - 0.05f * m, x - 0.078f * m, y + 0.02f * m, fill)
            c.drawRect(x + 0.078f * m, y - 0.05f * m, x + 0.102f * m, y + 0.02f * m, fill)
        }
        // Közelről arc is van
        if (front && m > 50f * u) {
            fill.color = 0xFF1A120C.toInt()
            c.drawCircle(x - 0.037f * m, y + 0.005f * m, 0.011f * m, fill)
            c.drawCircle(x + 0.037f * m, y + 0.005f * m, 0.011f * m, fill)
            bone(c, argb(0.55f, 0x3C140A), 0.011f * m, x - 0.025f * m, y + 0.07f * m, x + 0.025f * m, y + 0.07f * m)
        }
    }

    private companion object {
        const val ROWS = 27
        val NUMBERS = listOf("9", "10", "7", "4", "11", "8", "5", "3")
        const val COLORS = 11
        const val HOME = 3
        const val HOME_SOFT = 4
        const val AWAY = 5
        const val AWAY_SOFT = 6
        const val WHITE = 7
        const val AWAY_DARK = 8

        /** A nézők mérete lépcsős: 25%-onként egy köteg. */
        const val SIZES = 20
        const val STEP = 1.25
        val LOG_STEP = ln(1.25f)
        val SKIN = intArrayOf(0xFFE0AC84.toInt(), 0xFFB57A52.toInt(), 0xFF7A4A30.toInt(), 0xFFEBC3A0.toInt())
        val HAIR = intArrayOf(0xFF2A1B12.toInt(), 0xFF151515.toInt(), 0xFF6B4423.toInt(), 0xFFC49A52.toInt())
        val BOOTS = intArrayOf(0xFFF4F4F0.toInt(), 0xFFFF6A2B.toInt(), 0xFFD8F032.toInt(), 0xFF111417.toInt())
    }
}
