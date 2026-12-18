package com.example.tippscores.domain

/** A „Pontos végeredmény” piac: melyik eredmények látszanak, milyen csoportban, és melyik iroda szorzójával. */
object CorrectScore {
    class Group(val title: String, val rows: List<Row>)

    /** [home]: kinek a győzelme; null = döntetlen. */
    class Row(val home: Boolean?, val scores: List<Pair<Int, Int>>)

    private val CLEAN = (1..5).map { it to 0 }
    private val BOTH = listOf(2 to 1, 3 to 1, 4 to 1, 5 to 1, 3 to 2, 4 to 2, 5 to 2, 4 to 3, 5 to 3)

    private fun flip(list: List<Pair<Int, Int>>) = list.map { it.second to it.first }

    val GROUPS = listOf(
        Group("Döntetlen", listOf(Row(null, (0..3).map { it to it }))),
        Group("Győzelem kapott gól nélkül", listOf(Row(true, CLEAN), Row(false, flip(CLEAN)))),
        Group("Győzelem, mindkét csapat szerez gólt", listOf(Row(true, BOTH), Row(false, flip(BOTH))))
    )

    /** Csak ezek az eredmények látszanak. */
    val SCORES: Set<Pair<Int, Int>> = GROUPS.flatMap { g -> g.rows.flatMap { it.scores } }.toSet()

    private val KEY = Regex("^(\\d{1,2})\\s*\\D\\s*(\\d{1,2})$")
    private val PART = Regex("^Pontos eredmény: (\\d{1,2}):(\\d{1,2})$")

    /** „2-1” vagy „2:1” (hazai elöl); a listán kívüli eredményre null. */
    fun score(label: String): Pair<Int, Int>? = read(KEY, label.trim())

    /** A szelvényen használt „Pontos eredmény: 2:1” alakból. */
    fun ofPart(part: String): Pair<Int, Int>? = read(PART, part)

    private fun read(form: Regex, text: String) =
        form.matchEntire(text)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }?.takeIf { it in SCORES }

    /** A teljes meccsre szóló piac-e (a félidős nem az). */
    fun isMarket(name: String): Boolean =
        name.lowercase().replace(Regex("\\s+"), " ").trim() in setOf("correct score", "correct score ft", "exact score", "pontos végeredmény", "pontos eredmény")

    /** Egy iroda (piacnév, címke, szorzó) soraiból a megjelenő eredmények szorzói. */
    fun pick(rows: List<Triple<String, String, Double>>): Map<Pair<Int, Int>, Double> {
        val out = HashMap<Pair<Int, Int>, Double>()
        rows.forEach { (market, label, odd) -> if (isMarket(market) && odd > 1.0) score(label)?.let { if (it !in out) out[it] = odd } }
        return out
    }

    class Source(val name: String, val odds: Map<Pair<Int, Int>, Double>, val statpal: Boolean = false)

    /** A választható irodák: ha a Tippmix vagy a PRO adja a piacot, csak azok; a StatPal csak akkor, ha egyik sem. */
    fun sources(
        pro: Map<Pair<Int, Int>, Double>, tippmix: Map<Pair<Int, Int>, Double>, statpal: Map<Pair<Int, Int>, Double>
    ): List<Source> {
        val own = listOf(Source("TippmixPRO", pro), Source("Tippmix", tippmix)).filter { it.odds.isNotEmpty() }
        return own.ifEmpty { listOf(Source("StatPal", statpal, true)).filter { it.odds.isNotEmpty() } }
    }
}
