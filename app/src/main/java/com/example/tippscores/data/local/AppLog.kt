package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Egy elnyelt (nem összeomlást okozó) hiba: hol, milyen típusú, hányszor és mikor történt utoljára. */
data class SilentError(
    val tag: String,
    val type: String,
    val message: String,
    val count: Int,
    val lastAt: Long
) {
    fun describe(): String {
        val time = SimpleDateFormat("MM.dd. HH:mm:ss", Locale.getDefault()).format(Date(lastAt))
        return "$time  $tag — $type" + (if (message.isNotBlank()) ": $message" else "") + "  ×$count"
    }
}

/**
 * A csendben elnyelt hibák naplója. Az ismétlődő hibákat (azonos hely + típus + üzenet) összevonja és megszámolja,
 * így egy ciklusban ismétlődő hiba sem tölti meg a naplót; a mentés ritkított, a hívás sosem dob kivételt.
 */
object AppLog {
    private const val PREFS = "tippscores_silent_errors"
    private const val KEY = "errors"
    private const val MAX = 60
    private const val SAVE_EVERY_MS = 8_000L

    private val gson = Gson()
    private var appContext: Context? = null
    private var entries = LinkedHashMap<String, SilentError>()
    private var loaded = false
    private var lastSaveAt = 0L

    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    @Synchronized
    fun warn(tag: String, error: Throwable) {
        try {
            ensureLoaded()
            val type = error.javaClass.simpleName.ifBlank { "Exception" }
            // A 404 itt szinte mindig „ehhez a meccshez/bajnoksághoz nincs adat”: nem hiba, így jelöljük
            val benign404 = error is retrofit2.HttpException && error.code() == 404
            val message = if (benign404) "HTTP 404 – nincs adat ehhez a meccshez (ártalmatlan)"
            else (error.message ?: "").take(160)
            val key = "$tag|$type|$message"
            val old = entries.remove(key)
            entries[key] = SilentError(tag, type, message, (old?.count ?: 0) + 1, System.currentTimeMillis())
            while (entries.size > MAX) entries.remove(entries.keys.first())
            saveThrottled()
        } catch (_: Throwable) {
            // A naplózás hibája nem okozhat újabb hibát.
        }
    }

    @Synchronized
    fun all(): List<SilentError> {
        ensureLoaded()
        return entries.values.toList().asReversed()
    }

    @Synchronized
    fun clear() {
        entries.clear()
        loaded = true
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.remove(KEY)?.apply()
    }

    fun asText(): String = all().joinToString("\n") { it.describe() }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        try {
            val json = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getString(KEY, null)
            if (!json.isNullOrBlank()) {
                val list: List<SilentError> = gson.fromJson(json, object : TypeToken<List<SilentError>>() {}.type)
                list.forEach { entries["${it.tag}|${it.type}|${it.message}"] = it }
            }
        } catch (_: Throwable) {
        }
    }

    private fun saveThrottled() {
        val now = System.currentTimeMillis()
        if (now - lastSaveAt < SAVE_EVERY_MS) return
        lastSaveAt = now
        try {
            appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ?.edit()?.putString(KEY, gson.toJson(entries.values.toList()))?.apply()
        } catch (_: Throwable) {
        }
    }
}
