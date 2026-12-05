package com.example.tippscores.data.local

import java.util.concurrent.ConcurrentHashMap

/**
 * A SharedPreferences-ben tárolt JSON feldolgozott eredményének memóriabeli gyorsítótára.
 * A nagy listákat (szelvények, naplók) a UI minden újrarajzoláskor és frissítéskor újra beolvasná;
 * így a feldolgozás csak akkor fut le, ha a tárolt szöveg tényleg megváltozott.
 * Csak megváltoztathatatlan (csak olvasott) eredményhez használd.
 */
object JsonMemo {

    private class Entry(val raw: String, val value: Any?)

    private val cache = ConcurrentHashMap<String, Entry>()

    @Suppress("UNCHECKED_CAST")
    fun <T> get(key: String, raw: String, parse: () -> T): T {
        val hit = cache[key]
        // A SharedPreferences ugyanazt a String példányt adja vissza, amíg az érték nem változik
        if (hit != null && (hit.raw === raw || hit.raw == raw)) return hit.value as T
        val value = parse()
        cache[key] = Entry(raw, value)
        return value
    }

    /** Memóriaszűkében eldobja a gyorsítótárat: a következő olvasáskor újra feldolgozódik. */
    fun clear() {
        cache.clear()
    }

    /** Diagnosztika: kulcsonként a gyorsítótárazott nyers szöveg hossza (karakter). */
    fun sizes(): List<Pair<String, Int>> =
        cache.entries.map { it.key to it.value.raw.length }.sortedByDescending { it.second }
}
