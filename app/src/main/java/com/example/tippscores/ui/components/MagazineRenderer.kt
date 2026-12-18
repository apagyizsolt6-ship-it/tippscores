package com.example.tippscores.ui.components

import android.graphics.Canvas
import android.graphics.Paint
import com.example.tippscores.domain.GoalScene
import com.example.tippscores.domain.IntroScene
import com.example.tippscores.domain.ShowGoal
import kotlin.math.max
import kotlin.math.min

/** A Rendező kapcsolásának és az Esti összefoglalónak a képei; a pályát és a játékosokat a [ShowRenderer] rajzolja. */
internal class MagazineRenderer(private val w: Float, private val h: Float) {
    val show = ShowRenderer(w, h)

    // Fekve a magassághoz igazodik minden
    private val s = min(w / 390f, h / 560f)
    private val fill = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
    private val measure = Paint().apply { isAntiAlias = true; typeface = android.graphics.Typeface.DEFAULT_BOLD }

    private fun out(v: Float): Float {
        val k = 1f - v.coerceIn(0f, 1f)
        return 1f - k * k * k * k
    }

    // ------------------------------------------------------------ kapcsolás

    /**
     * „Kapcsolunk!”: a két csapat színe két oldalról összecsap, felirat, aztán szétnyílik az új képre.
     * [COVER_S]-nál takar teljesen, akkor kell a képet kicserélni alatta.
     */
    fun wipe(c: Canvas, t: Float, look: ShowLook, home: String, away: String, score: String, reason: String, goal: Boolean) {
        val shut = out(t / COVER_S)
        val open = ((t - WIPE_LEAVE) / (WIPE_S - WIPE_LEAVE)).coerceIn(0f, 1f).let { it * it }
        val lean = h * 0.13f
        // Zárva a két lap a kép közepén ferdén találkozik
        val reach = (w / 2 + lean) * (shut - open)
        if (reach <= 1f) return
        val gold = 0xFFFFB020.toInt()
        val edge = 10f * s
        show.slab(c, -w, 0f, reach - lean + edge, h, lean, gold)
        show.slab(c, w - reach + lean - edge, 0f, 2 * w, h, lean, gold)
        show.slab(c, -w, 0f, reach - lean, h, lean, show.dark(look.home, 0.12f))
        show.slab(c, w - reach + lean, 0f, 2 * w, h, lean, show.dark(look.away, 0.12f))
        val pop = out((t - 0.22f) / 0.3f)
        val a = pop * (1f - ((t - WIPE_LEAVE) / 0.18f).coerceIn(0f, 1f))
        if (a <= 0.01f) return
        val mid = h * 0.46f
        val tall = 92f * s
        val push = (1f - pop) * w * 0.4f
        show.slab(c, -lean + push, mid - tall / 2, w + lean + push, mid + tall / 2, 10f * s, show.argb(a, if (goal) gold else 0xFFFFFFFF.toInt()))
        val ink = show.argb(a, 0x0B1A14)
        show.write(c, "KAPCSOLUNK!", w / 2 + push, mid + 2f * s, 46f * s, ink, Paint.Align.CENTER, w - 40f * s)
        show.write(c, reason, w / 2 + push, mid + 31f * s, 22f * s, ink, Paint.Align.CENTER, w - 60f * s)
        // A ferde határ miatt a hazai balra fent, a vendég jobbra lent fér el a saját színén
        val room = w * 0.5f
        show.write(c, home, 22f * s, mid - tall / 2 - 30f * s, 38f * s, show.argb(a, show.ink(look.home)), Paint.Align.LEFT, room)
        val low = mid + tall / 2
        show.write(c, away, w - 22f * s, low + 56f * s, 38f * s, show.argb(a, show.ink(look.away)), Paint.Align.RIGHT, room)
        show.write(c, score, w - 22f * s, low + 112f * s, 48f * s, show.argb(a, show.ink(look.away)), Paint.Align.RIGHT, room)
    }

    // ------------------------------------------------------------ összefoglaló

    private val neutral = ShowLook(0xFFFFB020.toInt(), 0xFFEAF2EE.toInt())

    fun opening(c: Canvas, t: Float, title: String, line: String, date: String) {
        show.intro(c, IntroScene.TITLE, (t / 4.6f).coerceAtMost(1f), t, neutral)
        val y = h * 0.6f
        val words = title.split(" ", limit = 2)
        words.forEachIndexed { i, word ->
            val k = out((t - 0.25f - i * 0.18f) / 0.6f)
            val off = (1f - k) * -w
            val tall = 74f * s
            val top = y + i * (tall + 8f * s)
            val wide = wide(word, 52f * s) + 56f * s
            show.slab(c, off - 20f * s, top, off + min(wide, w - 24f * s), top + tall, 9f * s, if (i == 0) 0xFFFFB020.toInt() else 0xFFFFFFFF.toInt())
            show.write(c, word, off + 20f * s, top + tall * 0.71f, 52f * s, 0xFF0B1A14.toInt(), Paint.Align.LEFT, w - 70f * s)
        }
        val a = ((t - 1.1f) / 0.5f).coerceIn(0f, 1f)
        val under = y + words.size * 82f * s
        show.write(c, line, 22f * s, under + 34f * s, 25f * s, show.argb(a, 0xFFFFFF), Paint.Align.LEFT, w - 44f * s)
        show.write(c, date, 22f * s, under + 64f * s, 18f * s, show.argb(a, 0xC9DAD1), Paint.Align.LEFT, w - 44f * s)
    }

    /** Eredménylap: a két csapat színe, középen az állás. A címereket a képernyő teszi rá ([crests]). */
    fun score(c: Canvas, t: Float, look: ShowLook, home: String, away: String, hg: Int, ag: Int, league: String, mine: Boolean) {
        val k = out(t / 0.55f)
        val cut = h * 0.5f
        val tilt = h * 0.055f
        fun half(top: Boolean, color: Int, shift: Float) {
            val p = android.graphics.Path()
            if (top) {
                p.moveTo(0f, 0f); p.lineTo(w, 0f); p.lineTo(w, cut - tilt + shift); p.lineTo(0f, cut + tilt + shift)
            } else {
                p.moveTo(0f, cut + tilt + shift); p.lineTo(w, cut - tilt + shift); p.lineTo(w, h); p.lineTo(0f, h)
            }
            p.close()
            fill.color = color
            c.drawPath(p, fill)
        }
        fill.color = 0xFF06140F.toInt()
        c.drawRect(0f, 0f, w, h, fill)
        half(true, look.home, -(1f - k) * h * 0.6f)
        half(false, look.away, (1f - k) * h * 0.6f)
        // Lassan úszó csíkok, hogy ne legyen üres a szín
        for (i in 0 until 6) {
            val x = ((i * 0.23f + t * 0.03f) % 1.4f - 0.2f) * w
            show.slab(c, x, 0f, x + 0.05f * w, h, h * 0.1f, show.argb(0.06f, 0xFFFFFF))
        }
        val room = w - 44f * s
        show.write(c, home, w / 2, h * 0.36f, 38f * s, show.argb(k, show.ink(look.home)), Paint.Align.CENTER, room)
        show.write(c, away, w / 2, h * 0.68f, 38f * s, show.argb(k, show.ink(look.away)), Paint.Align.CENTER, room)
        val pop = out((t - 0.35f) / 0.4f)
        if (pop > 0f) {
            val tall = 104f * s * (1.5f - 0.5f * pop)
            val half = 112f * s * (1.5f - 0.5f * pop)
            show.slab(c, w / 2 - half, cut - tall / 2, w / 2 + half, cut + tall / 2, 13f * s, show.argb(pop, 0xFFFFFF))
            show.write(c, "$hg : $ag", w / 2, cut + tall * 0.25f, 72f * s, show.argb(pop, 0x0B1A14), Paint.Align.CENTER, 2 * half - 30f * s)
        }
        show.write(c, if (mine) "$league, a te meccsed" else league, w / 2, h * 0.93f, 17f * s, show.argb(k, show.ink(look.away)), Paint.Align.CENTER, room)
    }

    /** Gól: visszajátszás, alul a felirat. */
    fun goal(c: Canvas, t: Float, length: Float, scene: GoalScene, side: Boolean, goal: ShowGoal, look: ShowLook, home: String, away: String) {
        val k = GoalScene.pace((t / length).coerceAtMost(1f))
        show.replay(c, scene, k, t, side, goal, look)
        val team = if (goal.home) look.home else look.away
        val bar = 96f * s
        val low = 62f * s
        val top = h - bar - low - 26f * s
        val shift = (1f - out((t - 0.15f) / 0.5f)) * w
        fill.color = team
        c.drawRect(-shift, top, w - shift, top + bar, fill)
        val ink = show.ink(team)
        val name = goal.player?.let { ShowGoal.shortName(it) } ?: if (goal.home) home else away
        show.write(c, name, 20f * s - shift, top + 46f * s, 40f * s, ink, Paint.Align.LEFT, w - 40f * s)
        show.write(
            c, if (goal.minute != null) "${goal.title} a ${goal.minute}. percben" else goal.title,
            20f * s - shift, top + 78f * s, 21f * s, ink, Paint.Align.LEFT, w - 40f * s
        )
        fill.color = 0xFF06140F.toInt()
        c.drawRect(0f, top + bar, w, h, fill)
        val line = top + bar + low * 0.68f
        val mid = 62f * s
        show.write(c, "${goal.homeGoals} : ${goal.awayGoals}", w / 2, line + 4f * s, 38f * s, 0xFFFFB020.toInt(), Paint.Align.CENTER, 2 * mid)
        show.write(c, home, 16f * s, line, 20f * s, 0xFFFFFFFF.toInt(), Paint.Align.LEFT, w / 2 - mid - 20f * s)
        show.write(c, away, w - 16f * s, line, 20f * s, 0xFFFFFFFF.toInt(), Paint.Align.RIGHT, w / 2 - mid - 20f * s)
    }

    /** Érdekesség: ünneplő lelátó, nagy felirat. */
    fun fact(c: Canvas, t: Float, title: String, text: String, score: String, look: ShowLook, homeWon: Boolean?) {
        show.party(c, t, homeWon, look, h * 0.62f)
        show.shade(c, h * 0.3f, 0x06140F, 0f, h * 0.56f, 0.94f)
        fill.color = show.argb(0.94f, 0x06140F)
        c.drawRect(0f, h * 0.56f, w, h, fill)
        val k = out((t - 0.2f) / 0.5f)
        val top = h * 0.56f
        val wide = min(wide(title, 30f * s) + 56f * s, w - 24f * s)
        val off = (1f - k) * -w
        show.slab(c, off - 20f * s, top, off + wide, top + 54f * s, 7f * s, 0xFFFFB020.toInt())
        show.write(c, title, off + 20f * s, top + 38f * s, 30f * s, 0xFF0B1A14.toInt(), Paint.Align.LEFT, w - 60f * s)
        val a = ((t - 0.6f) / 0.5f).coerceIn(0f, 1f)
        var y = top + 104f * s
        lines(text, 36f * s, w - 40f * s).take(4).forEach {
            show.write(c, it, 20f * s, y, 36f * s, show.argb(a, 0xFFFFFF), Paint.Align.LEFT, w - 40f * s)
            y += 43f * s
        }
        show.write(c, score, 20f * s, y + 4f * s, 20f * s, show.argb(a, 0xC9DAD1), Paint.Align.LEFT, w - 40f * s)
    }

    fun closing(c: Canvas, t: Float, line: String) {
        show.intro(c, IntroScene.TITLE, 1f - (t / 5f).coerceAtMost(1f) * 0.5f, t, neutral)
        val a = (t / 0.6f).coerceIn(0f, 1f)
        var y = h * 0.66f
        line.split(". ").forEachIndexed { i, sentence ->
            lines(if (i == 0 && line.contains(". ")) "$sentence." else sentence, 34f * s, w - 44f * s).take(3).forEach {
                show.write(c, it, 22f * s, y, 34f * s, show.argb(a, if (i == 0) 0xFFFFFF else 0xFFB020), Paint.Align.LEFT, w - 44f * s)
                y += 42f * s
            }
            y += 14f * s
        }
        val dim = ((t - 4.2f) / 0.8f).coerceIn(0f, 1f)
        if (dim > 0f) {
            fill.color = show.argb(dim, 0x06140F)
            c.drawRect(0f, 0f, w, h, fill)
        }
    }

    private fun wide(words: String, size: Float): Float {
        measure.textSize = size
        return measure.measureText(words)
    }

    private fun lines(text: String, size: Float, room: Float): List<String> {
        measure.textSize = size
        val out = ArrayList<String>()
        var line = ""
        text.split(" ").forEach { word ->
            val next = if (line.isEmpty()) word else "$line $word"
            if (line.isNotEmpty() && measure.measureText(next) > room) {
                out += line
                line = word
            } else line = next
        }
        if (line.isNotEmpty()) out += line
        return out
    }

    companion object {
        const val COVER_S = 0.34f
        const val WIPE_LEAVE = 1.5f
        const val WIPE_S = 1.95f
    }
}
