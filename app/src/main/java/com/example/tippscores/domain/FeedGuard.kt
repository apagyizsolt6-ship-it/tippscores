package com.example.tippscores.domain

/** A StatPal hírfolyam ismert hibáinak kezelése (tiszta logika, Android nélkül tesztelhető). */
object MatchIds {

    data class Row(val id: String, val home: String, val away: String)

    // közös azonosító → (csapatpár → a hozzá tartozó, egyedi azonosító)
    private val known = HashMap<String, HashMap<String, String>>()

    private fun pair(home: String, away: String) = home.trim() + "|" + away.trim()

    /**
     * Megjegyzi, ha két különböző meccs ugyanazt az azonosítót kapta. Az eredeti azonosító azé marad, akié eddig volt
     * ([current]), a többi egyedit kap; a kiosztás később sem változik, akkor sem, ha a sorrend más, vagy az egyik
     * meccs közben véget ér. Visszaadja az újonnan talált ütközéseket.
     */
    @Synchronized
    fun learn(rows: List<Row>, current: (String) -> Row? = { null }): List<String> {
        val news = ArrayList<String>()
        rows.groupBy { it.id }.forEach { (id, group) ->
            val pairs = group.map { pair(it.home, it.away) }.distinct()
            val map = known[id]
            if (pairs.size > 1 || map != null) {
                val ids = map ?: HashMap<String, String>().also { known[id] = it }
                if (ids.isEmpty()) {
                    val owner = current(id)?.let { pair(it.home, it.away) }?.takeIf { it in pairs } ?: pairs.min()
                    ids[owner] = id
                }
                if (pairs.size > 1) {
                    val fresh = pairs.filter { it !in ids }
                    fresh.forEach { ids[it] = id + "~" + Integer.toHexString(it.hashCode()) }
                    if (fresh.isNotEmpty()) news += pairs.joinToString(" és ") { it.replace("|", " – ") }
                }
            }
        }
        return news
    }

    @Synchronized
    fun idFor(id: String, home: String, away: String): String = known[id]?.get(pair(home, away)) ?: id

    /** Igaz, ha ezt az azonosítót a hírfolyam több meccsnek is kiadta. */
    @Synchronized
    fun isShared(id: String): Boolean = known.containsKey(feedId(id))

    /** Az azonosító, ahogy a StatPal ismeri (a saját megkülönböztető végződés nélkül). */
    fun feedId(id: String): String = id.substringBefore("~")

    @Synchronized
    internal fun reset() = known.clear()
}

object ScoreGuard {

    /** Ennyi ideig tekintjük adathibának, ha egyszerre több gól tűnik el. */
    const val GLITCH_HOLD_MS = 10 * 60_000L

    /** A mentett állás ("2-1"); az ismeretlen (-1) oldal null. */
    fun parse(saved: String?): Pair<Int?, Int?> {
        val m = saved?.let { Regex("^(-?\\d+)-(-?\\d+)$").find(it) }
        fun side(i: Int) = m?.groupValues?.get(i)?.toIntOrNull()?.takeIf { it >= 0 }
        return side(1) to side(2)
    }

    /** Egyszerre egynél több gól eltűnése nem visszavont gól, hanem hibás adat (pl. 1–5 után 0–0). */
    fun isGlitch(prevHome: Int?, prevAway: Int?, home: Int?, away: Int?): Boolean =
        prevHome != null && prevAway != null && home != null && away != null && prevHome + prevAway - home - away > 1
}
