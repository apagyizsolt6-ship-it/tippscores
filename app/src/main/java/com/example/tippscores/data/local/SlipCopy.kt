package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File

/** Az utolsó jó másolat a leadott szelvényekről egy külön fájlban, arra az esetre, ha a tárolt lista megsérülne. */
internal object SlipCopy {
    private const val EVERY_MS = 10 * 60_000L
    @Volatile private var last = 0L

    private fun file(context: Context) = File(context.applicationContext.filesDir, "slips-last-good.json")

    fun exists(context: Context): Boolean = file(context).length() > 2

    fun clear(context: Context) {
        file(context).delete()
        last = 0L
    }

    /** Módosítás előtt félreteszi a mostani listát, legfeljebb tízpercenként. Átnevezéssel ír, így félbeszakadva sem sérül. */
    fun keep(context: Context, raw: String?) {
        val now = System.currentTimeMillis()
        if (raw == null || raw.length <= 2 || (now - last < EVERY_MS && exists(context))) return
        try {
            val f = file(context)
            val part = File(f.path + ".part")
            part.writeText(raw, Charsets.UTF_8)
            if (part.renameTo(f)) last = now
        } catch (e: Exception) {
            AppLog.warn("SlipCopy", e)
        }
    }

    /** A sérült listából egyenként kiolvasható szelvények, kiegészítve a másolatból azokkal, amelyek hiányoznak. */
    fun rescue(context: Context, damaged: String?): List<Slip> {
        try {
            if (damaged != null) File(context.applicationContext.filesDir, "slips-damaged.json").writeText(damaged, Charsets.UTF_8)
        } catch (e: Exception) {
            AppLog.warn("SlipCopy", e)
        }
        val now = each(damaged)
        val old = each(try { if (exists(context)) file(context).readText(Charsets.UTF_8) else null } catch (e: Exception) { null })
        return merge(now, old)
    }

    fun merge(now: List<Slip>, old: List<Slip>): List<Slip> {
        val ids = now.map { it.id }.toSet()
        return (now + old.filter { it.id !in ids }).sortedByDescending { it.createdAt }
    }

    private val gson = Gson()

    @Suppress("SENSELESS_COMPARISON")
    fun each(json: String?): List<Slip> = try {
        if (json == null) emptyList() else JsonParser().parse(json).asJsonArray.mapNotNull { e ->
            try {
                gson.fromJson(e, Slip::class.java)?.takeIf { it.id != null && it.legs != null }?.let { normalizeSlip(it) }
            } catch (_: Exception) {
                null
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}
