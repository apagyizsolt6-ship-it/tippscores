package com.example.tippscores.ui.components

import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.repository.TippmixOdds
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.CorrectScore

/** Melyik iroda szorzói látszanak az egész Szorzók oldalon. */
internal enum class Book(val label: String) { PRO("TippmixPRO"), TIPPMIX("Tippmix"), BEST("Legjobb"), STATPAL("StatPal") }

/** Egy koppintható szorzó. [market]/[outcome] a szelvény nyelvén; null: az app nem tudja kiértékelni. */
internal class BoardCell(
    val market: String?, val outcome: String?, val label: String,
    val pro: Double? = null, val tippmix: Double? = null,
    /** Csak akkor számít, ha egyik Tippmix sem adja. */
    val other: Double? = null,
    /** A modell esélye, ahol nincs irodai szorzó. */
    val model: Double? = null
) {
    val key = "$market|$outcome"

    /** A fogadáskészítőben használt rész; null, ha ez a piac oda nem tehető. */
    val part: String? = partOf(market, outcome)

    /** A választott iroda szorzója; ha ő nem adja, a másiké (lásd [borrowed]). */
    fun odd(book: Book): Double? = when {
        pro == null && tippmix == null -> other
        book == Book.PRO -> pro ?: tippmix
        book == Book.TIPPMIX -> tippmix ?: pro
        else -> maxOf(pro ?: 0.0, tippmix ?: 0.0)
    }

    /** Melyik másik irodától van a szorzó; null, ha a választott adja. */
    fun borrowed(book: Book): Book? = when {
        book == Book.PRO && pro == null && tippmix != null -> Book.TIPPMIX
        book == Book.TIPPMIX && tippmix == null && pro != null -> Book.PRO
        else -> null
    }

    private fun partOf(market: String?, outcome: String?): String? {
        if (market == null || outcome == null || market == BetMarkets.ASIAN || market == BetMarkets.BUILDER) return null
        val p = if (BetMarkets.isCountMarket(market)) BetMarkets.countMarketPart(market, outcome) else outcome
        return p.takeIf { !BetMarkets.isHalfPart(it) && (BetMarkets.isCountPart(it) || BetMarkets.partWins(it, 0, 0) != null) }
    }
}

/** Egy vonal két oldala: több és kevesebb. */
internal class BoardPair(val line: String, val over: BoardCell?, val under: BoardCell?)

internal class BoardSection(val title: String, val cells: List<BoardCell>) {
    /** Ha minden kimenetel „Több/Kevesebb mint …”, soronként egy vonal; különben üres. */
    val pairs: List<BoardPair> = pairsOf(cells)

    private fun pairsOf(cells: List<BoardCell>): List<BoardPair> {
        val found = cells.map { c -> c to SIDE.matchEntire(c.outcome.orEmpty()) }
        if (found.isEmpty() || found.any { it.second == null }) return emptyList()
        val groups = LinkedHashMap<Pair<String, String>, Array<BoardCell?>>()
        found.forEach { (c, m) ->
            val side = groups.getOrPut(m!!.groupValues[1] to m.groupValues[3]) { arrayOfNulls(2) }
            side[if (m.groupValues[2] == "Több") 0 else 1] = c
        }
        // Két külön csapat vonala nem keverhető egy táblába
        if (groups.keys.map { it.first }.distinct().size > 1) return emptyList()
        return groups.entries.sortedBy { it.key.second.replace(',', '.').toDoubleOrNull() ?: 0.0 }
            .map { BoardPair(it.key.second, it.value[0], it.value[1]) }
    }

    private companion object {
        val SIDE = Regex("^(.*?)(Több|Kevesebb) mint (\\d{1,2}(?:,\\d+)?)$")
    }
}

/** A Szorzók oldal összes adata egy meccshez, fülekre rendezve. */
internal class OddsBoard(
    val books: List<Book>,
    val result: List<BoardCell>, val goals: List<BoardPair>, val both: List<BoardCell>, val double: List<BoardCell>,
    val half: List<BoardSection>, val handicap: List<BoardSection>, val counts: List<BoardSection>, val more: List<BoardSection>,
    private val scores: List<CorrectScore.Source>,
    /** Egyik iroda sem ad szorzót; a piacok kézi beírásra várnak. */
    val empty: Boolean,
    /** Gólszám sávokban: 0–1, 2–3, 4–5, 6+. */
    val ranges: List<BoardCell>
) {

    fun scoreSource(book: Book): CorrectScore.Source? = when (book) {
        Book.PRO -> scores.firstOrNull { it.name == "TippmixPRO" }
        Book.TIPPMIX -> scores.firstOrNull { it.name == "Tippmix" }
        else -> null
    } ?: scores.firstOrNull()

    fun score(book: Book, score: Pair<Int, Int>): BoardCell = BoardCell(
        BetMarkets.PART_SINGLE, BetMarkets.scorePart(score.first, score.second), "${score.first}-${score.second}",
        other = scoreSource(book)?.odds?.get(score)
    )

    /** Kész összetett piac, amely pontosan ezekből a részekből áll (pl. „Eredmény + mindkét csapat szerez gólt”). */
    fun ready(parts: List<String>, book: Book): BoardCell? = if (parts.size < BetMarkets.MIN_PARTS) null else all().firstOrNull { c ->
        c.market == BetMarkets.BUILDER && c.odd(book) != null && BetMarkets.parts(c.outcome.orEmpty()).toSet() == parts.toSet()
    }

    fun all(): List<BoardCell> = result + goals.flatMap { listOfNotNull(it.over, it.under) } + ranges + both + double +
        (half + handicap + counts + more).flatMap { it.cells }

    companion object {
        private const val X12 = "Mérkőzés kimenetele (1X2)"
        private const val BOTH = "Mindkét csapat szerez gólt"
        private val DC = mapOf(BetMarkets.DC_HOME to "1X", BetMarkets.DC_NO_DRAW to "12", BetMarkets.DC_AWAY to "X2")

        /** [odds]: a StatPal szorzói; csak akkor kellenek, ha a Tippmix semmit sem ad (a pontos végeredménynél piaconként). */
        fun of(tm: TippmixOdds?, odds: OddsInfo?): OddsBoard {
            val own = tm?.takeIf { it.hasAny }
            val sections = if (own != null) {
                buildTippmixTickets(own.tippmix, own.pro).map { t ->
                    Piece(t.title, t.category, t.rows.map { BoardCell(it.market, it.outcome, it.label, it.pro, it.tippmix) })
                }
            } else {
                (odds?.markets.orEmpty() + odds?.extraMarkets.orEmpty()).map { m ->
                    Piece(m.title, marketSection(m.title), m.outcomes.map { o ->
                        BoardCell(if (m.partMarket) BetMarkets.PART_SINGLE else m.title, o.label, o.label.substringAfter(": ", o.label), other = o.best)
                    })
                }
            }
            val result = ArrayList<BoardCell>()
            val both = ArrayList<BoardCell>()
            val double = ArrayList<BoardCell>()
            val goals = ArrayList<BoardCell>()
            val half = ArrayList<BoardSection>()
            val handicap = ArrayList<BoardSection>()
            val counts = ArrayList<BoardSection>()
            val more = ArrayList<BoardSection>()
            sections.forEach { s ->
                val market = s.cells.firstOrNull()?.market.orEmpty()
                fun section() = BoardSection(s.title, s.cells)
                when {
                    s.cells.isEmpty() -> {}
                    s.category == TM_CAT_HALF -> half += section()
                    market == X12 && result.isEmpty() -> result += s.cells
                    market == BOTH && both.isEmpty() -> both += s.cells
                    market == BetMarkets.DOUBLE_CHANCE && double.isEmpty() ->
                        double += DC.mapNotNull { (o, short) -> s.cells.firstOrNull { it.outcome == o }?.let { BoardCell(it.market, o, short, it.pro, it.tippmix, it.other) } }
                    market.startsWith("Gólok száma") || market.startsWith(BetMarkets.LINE_PREFIX) -> goals += s.cells
                    s.title == BetMarkets.CORRECT_MARKET || s.title == "Pontos eredmény" -> {}
                    s.category == TM_CAT_HCP || market == BetMarkets.ASIAN -> handicap += section()
                    marketSection(s.title).let { it == "Szögletek" || it == "Büntetőlapok" } -> counts += section()
                    else -> more += section()
                }
            }
            val books = when {
                own == null -> if (result.isEmpty() && goals.isEmpty()) emptyList() else listOf(Book.STATPAL)
                own.pro?.isEmpty == false && own.tippmix?.isEmpty == false -> listOf(Book.PRO, Book.TIPPMIX, Book.BEST)
                own.pro?.isEmpty == false -> listOf(Book.PRO)
                else -> listOf(Book.TIPPMIX)
            }
            val lines = BoardSection("", goals).pairs
            // Szorzó nélküli meccs: minden piac „+” jellel. Ha csak egy fő piac hiányzik, azt az egyet pótoljuk.
            // A hiányzó alapvonalak (0,5–5,5) is beírhatók
            val filled = (lines + OddsBlank.goals.filter { b -> lines.none { it.line == b.line } }).sortedBy { it.line.replace(',', '.').toDoubleOrNull() ?: 0.0 }
            val priced = more.flatMap { it.cells }.filter { it.outcome in BetMarkets.RANGES }.associateBy { it.outcome }
            val ranges = OddsBlank.ranges.map { c -> priced[c.outcome]?.let { BoardCell(c.market, c.outcome, c.label, it.pro, it.tippmix, it.other) } ?: c }
            // A négy sáv külön helyen látszik, ezért a „Több” fülről kimarad
            val rest = more.map { s -> BoardSection(s.title, s.cells.filter { it.outcome !in BetMarkets.RANGES }) }.filter { it.cells.isNotEmpty() }
            val none = result.isEmpty() && lines.isEmpty() && both.isEmpty()
            return OddsBoard(
                books, result.ifEmpty { OddsBlank.result }, filled, both.ifEmpty { OddsBlank.both },
                double.ifEmpty { OddsBlank.double },
                if (none) half.ifEmpty { OddsBlank.half } else half, if (none) handicap.ifEmpty { OddsBlank.handicap } else handicap,
                if (none) counts.ifEmpty { OddsBlank.counts } else counts, if (none) rest.ifEmpty { OddsBlank.more } else rest,
                correctScoreSources(odds, tm), none, ranges
            )
        }

        private class Piece(val title: String, val category: String, val cells: List<BoardCell>)

        /** A piac esélyei árrés nélkül; null, ha valamelyik szorzó hiányzik. */
        fun chances(odds: List<Double?>): List<Double>? {
            if (odds.isEmpty() || odds.any { it == null || it <= 1.0 }) return null
            val inverse = odds.map { 1.0 / it!! }
            val sum = inverse.sum()
            return inverse.map { it / sum }
        }

        /** Egy vonal két oldalának esélye; csak ha mindkét szorzó ugyanattól az irodától van. */
        fun chances(p: BoardPair, book: Book): List<Double>? =
            if (p.over == null || p.under == null || p.over.borrowed(book) != p.under.borrowed(book)) null
            else chances(listOf(p.over.odd(book), p.under.odd(book)))

        /** Melyik gólvonal a legkiegyenlítettebb. */
        fun tightest(goals: List<BoardPair>, book: Book): String? = goals.mapNotNull { p ->
            chances(p, book)?.let { p.line to kotlin.math.abs(it[0] - 0.5) }
        }.minByOrNull { it.second }?.first

        /**
         * A szöglet- és lapsorok: a modell vonalai és esélyei, és ahol az iroda ad szorzót, ott a szorzója is. Az iroda olyan
         * sorai, amelyek a modellben nincsenek, elöl maradnak.
         */
        fun withModel(own: List<BoardSection>, model: List<BetMarkets.ModelMarket>): List<BoardSection> {
            val known = own.flatMap { it.cells }.associateBy { it.part }
            val used = HashSet<String>()
            val merged = model.map { mm ->
                BoardSection(mm.title.substringBefore(" (modell"), mm.options.map { o ->
                    val k = known[o.part]
                    if (k != null) used += o.part
                    BoardCell(BetMarkets.PART_SINGLE, o.part, o.part, k?.pro, k?.tippmix, k?.other, o.probability)
                })
            }
            val left = own.map { s -> BoardSection(s.title, s.cells.filter { it.part == null || it.part !in used }) }.filter { it.cells.isNotEmpty() }
            return left + merged
        }
    }
}
