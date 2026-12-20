package com.example.tippscores.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** A beolvasott szelvények eredeti képei a telefonon (szelvényenként egy). */
object SlipImages {
    private fun dir(context: Context) = File(context.applicationContext.filesDir, "slip_images").apply { mkdirs() }

    fun file(context: Context, slipId: String): File = File(dir(context), slipId.filter { it.isLetterOrDigit() || it == '-' } + ".jpg")

    fun save(context: Context, slipId: String, picture: Bitmap) {
        val w = minOf(picture.width, 1080)
        val small = if (w == picture.width) picture else Bitmap.createScaledBitmap(picture, w, (picture.height.toLong() * w / picture.width).toInt().coerceAtLeast(1), true)
        file(context, slipId).outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 82, it) }
    }

    /** Az összes mentett kép, a legújabb elöl. */
    fun all(context: Context): List<File> = dir(context).listFiles().orEmpty().filter { it.name.endsWith(".jpg") }.sortedByDescending { it.lastModified() }

    /** Egy kép visszaírása a biztonsági mentésből; csak sima fájlnevet fogad el. */
    fun put(context: Context, name: String, data: ByteArray) {
        if (Regex("[A-Za-z0-9-]+\\.jpg").matches(name)) File(dir(context), name).writeBytes(data)
    }

    fun load(context: Context, slipId: String): Bitmap? = file(context, slipId).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    /** A már nem létező szelvények képeinek törlése. Egy napot vár, hogy a törlés visszavonható maradjon. */
    fun clean(context: Context, slips: List<Slip>) {
        if (slips.isEmpty()) return
        val keep = slips.map { file(context, it.id).name }.toSet()
        val old = System.currentTimeMillis() - 24 * 3_600_000L
        dir(context).listFiles()?.filter { it.name !in keep && it.lastModified() < old }?.forEach { it.delete() }
    }
}
