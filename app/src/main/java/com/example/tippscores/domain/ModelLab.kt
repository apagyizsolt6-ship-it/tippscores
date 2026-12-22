package com.example.tippscores.domain

/**
 * Modell-labor: a lezárt meccseken a motor és a piac esélyeinek hibája (Brier-pontszám: kisebb = jobb), piaconként és
 * bajnokságonként, plusz a kalibráció (ha 60%-ot mondott, tényleg 60%-ban jött-e be).
 *
 * Ahol a motor nem veri a piacot, ott a [trust] 0, és a tippmotor onnan nem ad érték-tippet.
 */
object ModelLab {

    const val MIN_SAMPLE = 30

    /** Egy lezárt jóslat: a motor és a piac esélye, és hogy bejött-e. */
    class Row(val group: String, val league: String, val model: Double, val market: Double, val hit: Boolean)

    class Score(val name: String, val model: Double, val market: Double, val n: Int) {
        /** Igaz, ha elég a minta, és a motor hibája kisebb. */
        val beats: Boolean get() = n >= MIN_SAMPLE && model < market
        val enough: Boolean get() = n >= MIN_SAMPLE
    }

    class Bucket(val from: Int, val to: Int, val said: Double, val came: Double, val n: Int)

    private fun brier(p: Double, hit: Boolean) = (p - if (hit) 1.0 else 0.0).let { it * it }

    private fun score(name: String, rows: List<Row>) = Score(name, rows.map { brier(it.model, it.hit) }.average(), rows.map { brier(it.market, it.hit) }.average(), rows.size)

    fun byGroup(rows: List<Row>): List<Score> = rows.groupBy { it.group }.map { (g, l) -> score(g, l) }.sortedByDescending { it.n }

    fun byLeague(rows: List<Row>, group: String? = null): List<Score> =
        rows.filter { group == null || it.group == group }.groupBy { it.league }.map { (g, l) -> score(g, l) }.sortedByDescending { it.n }

    /** Tízszázalékos sávok: mit mondott a motor átlagosan, és milyen arányban jött be. */
    fun calibration(rows: List<Row>): List<Bucket> = rows.groupBy { (it.model * 10).toInt().coerceIn(0, 9) }.toSortedMap().map { (b, l) ->
        Bucket(b * 10, b * 10 + 10, l.map { it.model }.average(), l.count { it.hit }.toDouble() / l.size, l.size)
    }

    /**
     * Mennyire higgyen a motor a saját véleményének egy piacon (0 = csak a piac, 1 = teljesen a motor). Kevés mintánál 0,5,
     * ahol a piac a jobb, ott 0, ahol a motor, ott a különbséggel nő.
     */
    fun trust(scores: List<Score>, group: String): Double {
        val s = scores.firstOrNull { it.name == group } ?: return 0.5
        if (!s.enough) return 0.5
        if (!s.beats) return 0.0
        return (0.5 + (s.market - s.model) / s.market * 10).coerceIn(0.5, 1.0)
    }

    /** A kalibrációs eltérés átlaga (0,03 = átlag 3 százalékpont): ha nagy, a motor óvatosabb. */
    fun drift(buckets: List<Bucket>): Double {
        val n = buckets.sumOf { it.n }
        if (n == 0) return 0.0
        return buckets.sumOf { kotlin.math.abs(it.said - it.came) * it.n } / n
    }
}
