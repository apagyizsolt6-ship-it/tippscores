package com.example.tippscores.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.ScanLearn
import com.example.tippscores.domain.OcrLine
import com.example.tippscores.domain.PixelFix
import com.example.tippscores.domain.ReadSlip
import com.example.tippscores.domain.SlipReader
import com.example.tippscores.domain.SlipRepair
import kotlin.math.abs
import kotlin.math.atan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Egy beolvasott szelvény. [shown]: amiről az adatok leolvashatók (a helyek ezen értendők), [original]: a felhasználó képe. */
class Scan(val shown: Bitmap?, val original: Bitmap?, val slip: ReadSlip, val pages: Int = 1)

/** A képek előkészítése: rossz fotó kijavítása, hosszú szelvény darabjainak összeillesztése. */
object SlipPictures {

    /** A képekből a szelvények; több kép lehet egy hosszú szelvény vagy több külön szelvény is. Üres lista: nincs rajtuk szelvény. */
    suspend fun read(context: Context, uris: List<Uri>, onPicture: (Bitmap, Int) -> Unit): List<Scan> = withContext(Dispatchers.Default) {
        val pages = uris.mapIndexed { i, u ->
            val picture = SlipScanner.load(context, u)
            onPicture(picture, i)
            one(picture, uris.size > 1)
        }.filter { it.slip.legs.isNotEmpty() || it.slip.odd != null }
        val all = if (pages.size <= 1) pages else SlipRepair.groups(pages.map { it.slip }).map { g -> if (g.size == 1) pages[g[0]].let { Scan(it.shown, it.original, SlipRepair.fill(it.slip)) } else stitch(g.map { pages[it] }) }
        all.filter { it.slip.legs.isNotEmpty() }.map { Scan(it.shown, it.original, ScanLearn.tips(context, it.slip), it.pages) }
    }

    private suspend fun one(picture: Bitmap, part: Boolean): Scan {
        val lines = SlipScanner.lines(picture)
        var best = Scan(picture, picture, SlipReader.read(lines, part))
        if (best.slip.legs.isNotEmpty() && (SlipRepair.perfect(best.slip) || (part && PixelFix.tilt(lines) == 0f))) return best
        suspend fun attempt(make: () -> Bitmap?) {
            try {
                val p = make() ?: return
                val s = SlipReader.read(SlipScanner.lines(p), part)
                if (s.legs.isEmpty()) return
                val old = best
                best = if (old.slip.legs.isEmpty()) Scan(p, picture, s) else Scan(if (SlipRepair.score(s) > SlipRepair.score(old.slip)) p else old.shown, picture, SlipRepair.better(old.slip, s))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Kevés memóriánál vagy hibánál marad az, amit az eredeti képről olvasott
                AppLog.warn("SlipPictures", e)
            }
        }
        // Elfordított fotó: a felismerő ilyenkor szinte semmit nem lát
        if (best.slip.legs.isEmpty()) for (turn in listOf(90f, 270f, 180f)) {
            attempt { Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { postRotate(turn) }, true) }
            if (best.slip.legs.isNotEmpty()) break
        }
        if (!SlipRepair.perfect(best.slip)) {
            val from = best.shown ?: picture
            val text = if (from === picture) lines else SlipScanner.lines(from)
            attempt { clean(from, text) }
        }
        return best
    }

    /** A szelvény kivágása, kiegyenesítése és az árnyék eltüntetése; null, ha a kép sötét hátterű képernyőkép. */
    private fun clean(picture: Bitmap, lines: List<OcrLine>): Bitmap? {
        if (lines.isEmpty()) return null
        val pad = (picture.width * 0.04f).toInt()
        val left = (lines.minOf { it.left } - pad).coerceIn(0, picture.width - 1)
        val top = (lines.minOf { it.top } - pad).coerceIn(0, picture.height - 1)
        val right = (lines.maxOf { it.right } + pad).coerceIn(left + 1, picture.width)
        val bottom = (lines.maxOf { it.bottom } + pad).coerceIn(top + 1, picture.height)
        val angle = -Math.toDegrees(atan(PixelFix.tilt(lines).toDouble())).toFloat()
        val room = Math.sqrt(9_000_000.0 / ((right - left).toDouble() * (bottom - top))).toFloat()
        val zoom = minOf(1600f / (right - left), 2f, room).let { if (it in 1f..1.15f) 1f else it }
        val turn = Matrix().apply {
            postScale(zoom, zoom)
            if (abs(angle) > 0.5f) postRotate(angle)
        }
        val p = Bitmap.createBitmap(picture, left, top, right - left, bottom - top, turn, true)
        val w = p.width
        val h = p.height
        val px = IntArray(w * h)
        p.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            // A forgatás sarkai átlátszók: ott a papír folytatódjon
            px[i] = if (c ushr 24 < 128) 200 else ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8
        }
        val hist = IntArray(256)
        px.forEach { hist[it]++ }
        var half = px.size / 2
        val middle = hist.indices.first { half -= hist[it]; half <= 0 }
        if (middle < 80) return null
        val flat = PixelFix.flatten(px, w, h)
        for (i in flat.indices) flat[i] = (0xFF shl 24) or (flat[i] * 0x010101)
        return Bitmap.createBitmap(flat, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun stitch(list: List<Scan>): Scan {
        val width = list.maxOf { it.shown!!.width }.coerceAtMost(1080)
        fun tall(b: Bitmap) = (b.height.toLong() * width / b.width).toInt()
        val tops = list.runningFold(0) { y, s -> y + tall(s.shown!!) }
        val out = Bitmap.createBitmap(width, tops.last(), Bitmap.Config.RGB_565)
        val c = Canvas(out).apply { drawColor(Color.WHITE) }
        list.forEachIndexed { i, s -> c.drawBitmap(s.shown!!, null, Rect(0, tops[i], width, tops[i + 1]), Paint(Paint.FILTER_BITMAP_FLAG)) }
        val slips = list.map { s ->
            val k = width / s.shown!!.width.toFloat()
            s.slip.copy(legs = s.slip.legs.map { it.copy(top = (it.top * k).toInt(), bottom = (it.bottom * k).toInt()) })
        }
        return Scan(out, out, SlipRepair.join(slips, tops), list.size)
    }
}
