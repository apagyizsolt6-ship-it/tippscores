package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.domain.SignalCheck
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** A „jó úton” jelzések naplója az önellenőrzéshez (kulcs → -1 függő, 0 nem jött be, 1 bejött). */
object SignalStore {
    private const val PREFS = "tippscores_signal_check"
    private const val KEY = "log"
    private const val MAX = 400

    private var cache: Map<String, Int>? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun log(context: Context): Map<String, Int> {
        cache?.let { return it }
        val read: Map<String, Int> = try {
            val type = object : TypeToken<LinkedHashMap<String, Int>>() {}.type
            Gson().fromJson<LinkedHashMap<String, Int>>(prefs(context).getString(KEY, null) ?: "{}", type) ?: LinkedHashMap()
        } catch (_: Exception) {
            LinkedHashMap()
        }
        cache = read
        return read
    }

    /** Új jelzések felvétele és a lezárt szelvények eredményének beírása; háttérszálról hívd. */
    @Synchronized
    fun update(context: Context, signals: List<String>, slips: List<Slip>): Map<String, Int> {
        val old = log(context)
        val next = LinkedHashMap(SignalCheck.settle(old, slips))
        signals.forEach { if (it !in next) next[it] = SignalCheck.PENDING }
        while (next.size > MAX) next.remove(next.keys.first())
        if (next != old) {
            cache = next
            prefs(context).edit().putString(KEY, Gson().toJson(next)).apply()
        }
        return next
    }
}
