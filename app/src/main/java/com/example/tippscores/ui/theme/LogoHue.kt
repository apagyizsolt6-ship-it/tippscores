package com.example.tippscores.ui.theme

import android.graphics.BitmapFactory
import java.io.File

/** A logó domináns árnyalata (0–360 fok), a telített képpontokból; null, ha nincs értékelhető szín. */
object LogoHue {

    fun of(file: File): Float? {
        return try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            val bins = FloatArray(36)
            val hsv = FloatArray(3)
            val w = bmp.width
            val h = bmp.height
            var step = 1
            while (w * h / (step * step) > 6000) step++
            var y = 0
            while (y < h) {
                var x = 0
                while (x < w) {
                    val px = bmp.getPixel(x, y)
                    if ((px ushr 24) > 160) {
                        android.graphics.Color.colorToHSV(px, hsv)
                        if (hsv[1] > 0.35f && hsv[2] > 0.25f) {
                            bins[(hsv[0] / 10f).toInt().coerceIn(0, 35)] += hsv[1] * hsv[2]
                        }
                    }
                    x += step
                }
                y += step
            }
            bmp.recycle()
            var best = -1
            var bestV = 0f
            for (i in 0 until 36) if (bins[i] > bestV) { bestV = bins[i]; best = i }
            if (best < 0 || bestV <= 0f) null else best * 10f + 5f
        } catch (_: Throwable) {
            null
        }
    }
}
