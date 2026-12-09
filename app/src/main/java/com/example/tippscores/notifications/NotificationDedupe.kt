package com.example.tippscores.notifications

/**
 * Kettős értesítés ellen: ha ugyanaz az esemény (azonos azonosító és azonos első sor, azaz az állás)
 * a helyi ellenőrzésből ÉS a szerverről is megérkezik, csak az első jelenik meg.
 */
object NotificationDedupe {
    private const val WINDOW_MS = 60_000L
    private val seen = HashMap<Int, Pair<String, Long>>()

    @Synchronized
    fun isDuplicate(id: Int, text: String): Boolean {
        val now = System.currentTimeMillis()
        val key = text.lineSequence().firstOrNull().orEmpty().trim()
        if (seen.size > 200) {
            val it = seen.entries.iterator()
            while (it.hasNext()) if (now - it.next().value.second > WINDOW_MS) it.remove()
        }
        val prev = seen[id]
        if (prev != null && prev.first == key && now - prev.second < WINDOW_MS) return true
        seen[id] = key to now
        return false
    }
}
