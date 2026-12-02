package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Egy hibás API-hívás. A kulcs sosem kerül bele: csak a végpont útvonala. */
data class ApiError(
    val at: Long,
    val path: String,
    /** HTTP-kód; 0 = hálózati hiba (nincs válasz). */
    val code: Int,
    val message: String,
    /** Igaz, ha a mentett (offline) válasz kisegítette a hívást. */
    val servedFromCache: Boolean = false
) {
    fun describe(): String {
        val time = SimpleDateFormat("MM.dd. HH:mm:ss", Locale.getDefault()).format(Date(at))
        val what = if (code > 0) "HTTP $code" else "hálózati hiba"
        return "$time  $path — $what" +
            (if (message.isNotBlank()) " ($message)" else "") +
            (if (servedFromCache) " → mentett adat" else "")
    }
}

/** Az utolsó néhány tucat API-hiba, a diagnosztika képernyőnek. */
object ApiErrorLog {

    private const val PREFS = "tippscores_api_errors"
    private const val KEY = "errors"
    private const val MAX = 100

    private val gson = Gson()

    @Synchronized
    fun record(context: Context, error: ApiError) {
        try {
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val list = readFrom(p) + error
            val trimmed = if (list.size > MAX) list.takeLast(MAX) else list
            p.edit().putString(KEY, gson.toJson(trimmed)).apply()
        } catch (_: Exception) {
            // A naplózás hibája nem akaszthatja meg a hívást.
        }
    }

    @Synchronized
    fun all(context: Context): List<ApiError> =
        readFrom(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    /** A mai hibák száma. */
    fun todayCount(context: Context): Int {
        val start = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        return all(context).count { it.at >= start }
    }

    /** Végpontonként (útvonal első két szakasza) a hibák száma, a leggyakoribbak elöl. */
    fun byEndpoint(context: Context): List<Pair<String, Int>> =
        all(context)
            .groupBy { endpointOf(it.path) }
            .map { (k, v) -> k to v.size }
            .sortedByDescending { it.second }

    @Synchronized
    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY).apply()
    }

    private fun endpointOf(path: String): String {
        val parts = path.trim('/').split('/')
        return "/" + parts.take(3).joinToString("/")
    }

    private fun readFrom(p: android.content.SharedPreferences): List<ApiError> {
        val raw = p.getString(KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<ApiError>>() {}.type
            val list: List<ApiError>? = gson.fromJson(raw, type)
            list.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }
}
