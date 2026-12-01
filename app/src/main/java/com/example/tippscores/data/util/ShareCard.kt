package com.example.tippscores.data.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A megosztókártya egy sora. */
data class CardRow(
    val label: String,
    val value: String = "",
    /** A szöveg színe (ARGB), null = alap. */
    val accent: Int? = null,
    /** Kisebb, halvány második sor a címke alatt. */
    val sub: String? = null,
    /** Kiemelt (félkövér, nagyobb) sor. */
    val strong: Boolean = false
)

/**
 * Megosztható kártya képként: a tartalmat Canvasra rajzolja (nem a képernyőt fotózza),
 * PNG-be menti, és megnyitja a Android megosztó ablakát.
 */
object ShareCard {

    private const val WIDTH = 1080
    private const val PAD = 56f

    fun share(
        context: Context,
        title: String,
        subtitle: String,
        rows: List<CardRow>,
        footer: String = "Tippscores"
    ) {
        val bitmap = render(title, subtitle, rows, footer)

        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        // Régi képek takarítása
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 6 * 3600_000L) it.delete() }

        val file = File(dir, "tippscores-${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        bitmap.recycle()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "$title – $subtitle")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(send, "Megosztás").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun render(title: String, subtitle: String, rows: List<CardRow>, footer: String): Bitmap {
        val titlePaint = paint(58f, Color.WHITE, bold = true)
        val subtitlePaint = paint(34f, Color.parseColor("#9AA7BE"))
        val labelPaint = paint(40f, Color.parseColor("#E7ECF5"))
        val labelStrongPaint = paint(46f, Color.WHITE, bold = true)
        val valuePaint = paint(40f, Color.WHITE, bold = true).apply { textAlign = Paint.Align.RIGHT }
        val subPaint = paint(30f, Color.parseColor("#6B7793"))
        val footerPaint = paint(30f, Color.parseColor("#6B7793"))

        val headerHeight = 250f
        val rowHeights = rows.map { row ->
            (if (row.strong) 84f else 74f) + (if (row.sub != null) 38f else 0f)
        }
        val bodyHeight = rowHeights.sum() + 40f
        val footerHeight = 110f
        val height = (headerHeight + bodyHeight + footerHeight).toInt()

        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Háttér
        canvas.drawColor(Color.parseColor("#0B1220"))

        // Fejléc
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), headerHeight,
                Color.parseColor("#2563EB"), Color.parseColor("#7C3AED"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), headerHeight, headerPaint)

        canvas.drawText(ellipsize(title, titlePaint, WIDTH - 2 * PAD), PAD, 120f, titlePaint)
        canvas.drawText(ellipsize(subtitle, subtitlePaint.apply { color = Color.parseColor("#DDE6FF") }, WIDTH - 2 * PAD), PAD, 190f, subtitlePaint)

        // Kártya
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#141C2E") }
        canvas.drawRoundRect(
            RectF(28f, headerHeight - 30f, WIDTH - 28f, headerHeight + bodyHeight),
            36f, 36f, cardPaint
        )

        var y = headerHeight + 20f
        val linePaint = Paint().apply { color = Color.parseColor("#232D45"); strokeWidth = 2f }

        rows.forEachIndexed { index, row ->
            val h = rowHeights[index]
            val baseline = y + (if (row.strong) 56f else 50f)

            val lPaint = if (row.strong) labelStrongPaint else labelPaint
            val vPaint = valuePaint.apply { color = row.accent ?: Color.WHITE }

            val valueWidth = if (row.value.isEmpty()) 0f else vPaint.measureText(row.value) + 24f
            canvas.drawText(
                ellipsize(row.label, lPaint, WIDTH - 2 * PAD - valueWidth),
                PAD, baseline, lPaint
            )
            if (row.value.isNotEmpty()) {
                canvas.drawText(row.value, WIDTH - PAD, baseline, vPaint)
            }
            if (row.sub != null) {
                canvas.drawText(ellipsize(row.sub, subPaint, WIDTH - 2 * PAD), PAD, baseline + 38f, subPaint)
            }

            if (index < rows.lastIndex) {
                canvas.drawLine(PAD, y + h - 4f, WIDTH - PAD, y + h - 4f, linePaint)
            }
            y += h
        }

        // Lábléc
        val date = SimpleDateFormat("yyyy.MM.dd.", Locale.getDefault()).format(Date())
        canvas.drawText("$footer • $date", PAD, height - 44f, footerPaint)

        return bitmap
    }

    private fun paint(size: Float, color: Int, bold: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
        }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f) return ""
        if (paint.measureText(text) <= maxWidth) return text
        val count = paint.breakText(text, true, maxWidth - paint.measureText("…"), null)
        return text.take(count).trimEnd() + "…"
    }
}
