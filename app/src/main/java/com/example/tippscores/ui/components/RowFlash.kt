package com.example.tippscores.ui.components

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Gól-villanás a meccssoron: aranyzöld fény fut végig a soron és elhalványul.
 * Az érték olvasása csak a rajzolási fázisban történik (nincs recomposition), és 0 értéknél semmit sem rajzol,
 * így a lista görgetése nem lassul.
 */
fun Modifier.goalFlashGlow(flash: State<Float>): Modifier = drawBehind {
    val a = flash.value
    if (a > 0.01f) {
        drawRect(
            Brush.horizontalGradient(
                listOf(Color(0xFFFACC15).copy(alpha = 0.38f * a), Color(0xFF22C55E).copy(alpha = 0.16f * a), Color.Transparent)
            ),
            size = Size(size.width, size.height)
        )
        drawRect(Color(0xFFFACC15).copy(alpha = a), size = Size(4.dp.toPx(), size.height))
    }
}

/** A gól utáni zöld pulzálás hossza (ms). */
const val GOAL_PULSE_MS = 25_000L

/** Mikor esett az utolsó gól meccsenként, hogy a görgetéssel kikerülő és visszatérő sor is folytassa a pulzálást. */
object GoalPulseMemory {
    private val at = HashMap<String, Long>()
    private val sideOf = HashMap<String, Int>()

    /** Minden új gólnál nő; aki olvassa (pl. a liga fejléce), újrarajzolja magát. */
    val version = mutableIntStateOf(0)

    @Synchronized
    fun mark(matchId: String, side: Int = 0) {
        if (at.size > 500) { at.clear(); sideOf.clear() }
        at[matchId] = System.currentTimeMillis()
        sideOf[matchId] = side
        version.intValue = version.intValue + 1
    }

    /** A megadott meccsek közül a legutóbbi gól időpontja (0, ha egyiknél sincs ismert gól). */
    @Synchronized
    fun latestMark(matchIds: List<String>): Long {
        var best = 0L
        for (id in matchIds) {
            val t = at[id] ?: continue
            if (t > best) best = t
        }
        return best
    }

    /** Ki szerzett gólt a legutóbb: 1 = hazai, 2 = vendég, 0 = ismeretlen. */
    @Synchronized
    fun side(matchId: String): Int = sideOf[matchId] ?: 0

    /** A gól óta eltelt idő; ha nincs ismert gól, nagyon nagy szám. */
    @Synchronized
    fun elapsedMs(matchId: String): Long =
        at[matchId]?.let { System.currentTimeMillis() - it } ?: Long.MAX_VALUE
}

/**
 * Gól után az egész sor kerete zölden pulzál ~25 másodpercig, majd elhalványul.
 * [progress]: 0 = most esett a gól, 1 = vége (nyugalmi állapot, ilyenkor nem rajzol semmit).
 * Az érték olvasása csak a rajzolási fázisban történik, így nincs recomposition és a görgetés sem lassul.
 */
fun Modifier.goalPulseFrame(progress: State<Float>): Modifier = drawBehind {
    val t = progress.value
    if (t < 1f) {
        val envelope = ((1f - t) / 0.15f).coerceIn(0f, 1f)
        val ms = t * GOAL_PULSE_MS
        val pulse = 0.5f + 0.5f * kotlin.math.sin(ms / 1000f * 2f * Math.PI.toFloat() * 1.6f)
        val green = Color(0xFF22C55E)
        drawRect(green.copy(alpha = (0.14f + 0.22f * pulse) * envelope))
        val w = 3.dp.toPx()
        drawRect(
            green.copy(alpha = (0.55f + 0.45f * pulse) * envelope),
            topLeft = Offset(w / 2f, w / 2f),
            size = Size(size.width - w, size.height - w),
            style = Stroke(w)
        )
    }
}
