package com.example.tippscores.domain

/** Fotózott papír kitisztítása: az árnyék és a fényfolt kiegyenlítése, a betűk kiemelése. A képpontok 0 és 255 közti szürkék. */
object PixelFix {
    private const val CELL = 24

    /** Helyenként megkeresi a papír fényességét, és ehhez méri a betűket. */
    fun flatten(gray: IntArray, w: Int, h: Int): IntArray {
        val cw = (w + CELL - 1) / CELL
        val ch = (h + CELL - 1) / CELL
        val paper = FloatArray(cw * ch)
        val hist = IntArray(256)
        for (cy in 0 until ch) for (cx in 0 until cw) {
            hist.fill(0)
            var n = 0
            for (y in cy * CELL until minOf(h, (cy + 1) * CELL)) for (x in cx * CELL until minOf(w, (cx + 1) * CELL)) {
                hist[gray[y * w + x]]++
                n++
            }
            // A cella világosabb ötöde a papír, a többi lehet betű is
            var left = n / 5
            var v = 255
            while (v > 0 && left - hist[v] >= 0) left -= hist[v--]
            paper[cy * cw + cx] = v.toFloat()
        }
        val soft = blur(blur(paper, cw, ch), cw, ch)
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val fy = ((y + 0.5f) / CELL - 0.5f).coerceIn(0f, ch - 1f)
            val y0 = fy.toInt()
            val y1 = minOf(ch - 1, y0 + 1)
            val ty = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) / CELL - 0.5f).coerceIn(0f, cw - 1f)
                val x0 = fx.toInt()
                val x1 = minOf(cw - 1, x0 + 1)
                val tx = fx - x0
                val p = (soft[y0 * cw + x0] * (1 - tx) + soft[y0 * cw + x1] * tx) * (1 - ty) + (soft[y1 * cw + x0] * (1 - tx) + soft[y1 * cw + x1] * tx) * ty
                val v = gray[y * w + x] / maxOf(p, 48f)
                out[y * w + x] = ((v - 0.28f) / 0.64f * 255f).toInt().coerceIn(0, 255)
            }
        }
        return out
    }

    private fun blur(a: FloatArray, w: Int, h: Int): FloatArray = FloatArray(a.size) { i ->
        val x = i % w
        val y = i / w
        var s = 0f
        var n = 0
        for (dy in -1..1) for (dx in -1..1) if (x + dx in 0 until w && y + dy in 0 until h) {
            s += a[(y + dy) * w + x + dx]
            n++
        }
        s / n
    }

    /** A szövegsorok közös dőlése; a hosszabb sor többet számít. Nulla, ha a kép egyenes (képernyőkép). */
    fun tilt(lines: List<OcrLine>): Float {
        val l = lines.filter { it.right - it.left >= 4 * it.tall }.sortedBy { it.slope }
        val all = l.sumOf { it.right - it.left }
        if (all == 0) return 0f
        var sum = 0
        return l.first { sum += it.right - it.left; sum * 2 >= all }.slope
    }
}
