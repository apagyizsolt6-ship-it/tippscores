package com.example.tippscores.domain

import com.example.tippscores.data.model.MatchStatistic

/** A Meccs oldal statisztikái: mit mutasson, és mi változott az utolsó tíz percben (amíg az app nyitva van). */
object StatTrail {
    class Row(val label: String, val home: String, val away: String, val a: Float, val b: Float)

    private class Shot(val minute: Int, val shots: Pair<Float, Float>)

    private val trail = LinkedHashMap<String, ArrayList<Shot>>()
    private val NUMBER = Regex("-?\\d+(?:[.,]\\d+)?")

    private fun number(raw: String): Float? = NUMBER.find(raw)?.value?.replace(',', '.')?.toFloatOrNull()

    private val WANTED: List<(String) -> Boolean> = listOf(
        { it.contains("birtoklás") || it.contains("possession") },
        { isShots(it) },
        { it.contains("kaput") || it.contains("on target") },
        { it.contains("szöglet") || it.contains("corner") },
        { (it.contains("veszélyes") || it.contains("dangerous")) && it.contains("támad") || it.contains("dangerous attack") },
        { it.contains("szabálytalanság") || it.contains("foul") },
        { it.contains("sárga") || it.contains("yellow") }
    )

    private fun isShots(l: String) = (l.startsWith("lövés") || l == "shots" || l.contains("összes lövés") || l.contains("total shots")) && !l.contains("kaput")

    /** A hat legfontosabb mutató; a sáv hossza a két csapat együtteséből számolt arány. */
    fun rows(stats: List<MatchStatistic>): List<Row> = WANTED.mapNotNull { want -> stats.firstOrNull { want(it.label.lowercase()) } }.distinct().mapNotNull { s ->
        val a = number(s.home)
        val b = number(s.away)
        if (a == null || b == null) null else {
            val sum = (a + b).takeIf { it > 0f } ?: 1f
            Row(s.label, s.home, s.away, a / sum, b / sum)
        }
    }.take(6)

    /** Feljegyzi a lövések számát, és visszaadja, mennyi jött az utolsó ~10 percben; null, ha még nem tudható. */
    @Synchronized
    fun recentShots(id: String, minute: Int, stats: List<MatchStatistic>): Pair<Int, Int>? {
        val s = stats.firstOrNull { isShots(it.label.lowercase()) } ?: return null
        val now = (number(s.home) ?: return null) to (number(s.away) ?: return null)
        val list = trail.getOrPut(id) { ArrayList() }
        if (list.isEmpty() || minute > list.last().minute) list.add(Shot(minute, now))
        while (trail.size > 30) trail.remove(trail.keys.first())
        val old = list.lastOrNull { minute - it.minute in 9..14 } ?: return null
        val a = (now.first - old.shots.first).toInt()
        val b = (now.second - old.shots.second).toInt()
        return if (a < 0 || b < 0) null else a to b
    }
}
