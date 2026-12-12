package com.example.tippscores.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Saját háttérkép az üveghatáshoz. A képet kicsinyítve (legfeljebb ~1280 px) a telefon saját tárhelyére mentjük,
 * így nem függ a galéria fájljától; a háttér rajzolásakor [bitmap] olvasható (Compose-állapot).
 */
object GlassImage {
    private const val FILE = "glass_bg.jpg"
    private const val MAX_SIDE = 1280

    var bitmap by mutableStateOf<ImageBitmap?>(null)
        private set

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    fun exists(context: Context): Boolean = file(context).exists()

    /** Háttérszálon betölti a mentett képet (ha van). */
    fun loadAsync(context: Context) {
        val f = file(context)
        if (!f.exists()) return
        Thread {
            try {
                BitmapFactory.decodeFile(f.absolutePath)?.let { bitmap = it.asImageBitmap() }
            } catch (_: Throwable) {
            }
        }.start()
    }

    /** A választott kép elmentése (háttérszálon hívandó): kicsinyít, a forgatást kijavítja. Sikeres-e. */
    fun save(context: Context, uri: Uri): Boolean {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return false
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return false
            val orientation = try {
                android.media.ExifInterface(ByteArrayInputStream(bytes))
                    .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)
            } catch (_: Throwable) {
                android.media.ExifInterface.ORIENTATION_NORMAL
            }
            val degrees = when (orientation) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees != 0f) {
                val m = Matrix().apply { postRotate(degrees) }
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            file(context).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 86, it) }
            bitmap = bmp.asImageBitmap()
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun clear(context: Context) {
        file(context).delete()
        bitmap = null
    }
}
