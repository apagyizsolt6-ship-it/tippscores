package com.example.tippscores.domain

/** Az élő nézet akkukímélőjének és rezgésének szabályai. */
object LiveComfort {
    enum class Saver { OFF, AUTO, ON }

    /** Automatikus módban ennél kevesebb töltöttségnél takarékoskodik (%). */
    const val LOW = 25

    /** Szünet, rezgés, szünet, rezgés… ezredmásodpercben. */
    val GOAL = longArrayOf(0, 180, 90, 180, 90, 520)
    val CANCELLED = longArrayOf(0, 90, 120, 90)

    /** [level]: töltöttség százalékban; 0 vagy kevesebb, ha a telefon nem árulja el. */
    fun saving(mode: Saver, powerSave: Boolean, level: Int, charging: Boolean): Boolean = when (mode) {
        Saver.OFF -> false
        Saver.ON -> true
        Saver.AUTO -> powerSave || (!charging && level in 1 until LOW)
    }

    fun pollMs(saving: Boolean): Long = if (saving) 10_000L else 5_000L

    /** Két képkocka közti legrövidebb idő (ns). Takarékosan álló játéknál (szünet, vége) elég másodpercenként 10 kép. */
    fun frameGap(normal: Long, saving: Boolean, still: Boolean): Long = when {
        !saving -> normal
        still -> maxOf(normal, 95_000_000L)
        else -> maxOf(normal, 30_000_000L)
    }

    /** Ugyanarra a kulcsra csak egyszer igaz. */
    class Once(private val keep: Int = 60) {
        private val seen = LinkedHashSet<String>()

        @Synchronized
        fun first(key: String): Boolean {
            val fresh = seen.add(key)
            while (seen.size > keep) seen.remove(seen.first())
            return fresh
        }
    }
}
