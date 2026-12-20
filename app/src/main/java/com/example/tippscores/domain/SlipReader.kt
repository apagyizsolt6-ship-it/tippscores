package com.example.tippscores.domain

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.roundToInt

/** Egy felismert szövegsor a képen. */
class OcrLine(
    val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int,
    /** A sor dőlése (ennyit süllyed egy képpontnyi jobbra haladva) és valódi magassága; a ferdén fotózott papírhoz kell. */
    val slope: Float = 0f, val tall: Int = bottom - top
)

/** Egy tipp a szelvényről: ahogy a képen áll, és az app saját kimenetele ([part]), vagy null, ha nem biztos. */
data class ReadTip(val raw: String, val part: String?)

/** Egy meccs a szelvényről. [day]: „2026-12-19” vagy null, [minute]: a kezdés perce a napon belül, [top]/[bottom]: a helye a képen. */
data class ReadLeg(
    val home: String, val away: String, val day: String?, val minute: Int?, val odd: Double?, val tips: List<ReadTip>, val top: Int, val bottom: Int,
    /** A csapatnevek más lehetséges kettéosztása, ha a kötőjelből nem egyértelmű („Al-Hilal-Al-Nassr”). */
    val splits: List<Pair<String, String>> = emptyList()
)

/**
 * [odd]: a szelvényre írt eredő szorzó, [sizes]: a kombinációk méretei, [bets]: a fogadások száma, [sent]: a feladás napja és perce,
 * [count]: ennyi tételt ír a szelvény fejléce („SZELVÉNY 4”), ha látszik.
 */
data class ReadSlip(
    val legs: List<ReadLeg>, val stake: Int?, val odd: Double?, val sizes: List<Int>, val bets: Int, val pro: Boolean, val sent: Pair<String, Int>? = null, val count: Int? = null
) {
    /** Ennyi meccs biztosan kimaradt a leolvasásból. */
    val missing: Int get() = ((count ?: 0) - legs.sumOf { maxOf(1, it.tips.size) }).coerceAtLeast(0)
}

/**
 * A TippSegéd papírszerű szelvényének és a TippmixPro szelvényének értelmezése a felismert szövegből.
 * A szövegfelismerő téveszthet betűt, ezért a kulcsszavakat hasonlóság szerint keresi; amit nem ért biztosan, azt üresen hagyja.
 */
object SlipReader {

    private class Row(val cells: List<OcrLine>) {
        val text = cells.joinToString(" ") { it.text.trim() }.replace(Regex("\\s+"), " ").trim()
        val key = squash(text)
        val top = cells.minOf { it.top }
        val bottom = cells.maxOf { it.bottom }
    }

    // ================================================================ szöveg

    private val MARKS = Regex("\\p{M}+")

    /** Ékezet, szóköz és írásjel nélkül, kisbetűvel. */
    fun squash(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").filter { it.isLetterOrDigit() }

    /** Igaz, ha a [pattern] kis betűhibával megtalálható a [text]-ben (mindkettő [squash] alakban). */
    fun near(text: String, pattern: String, errors: Int = pattern.length / 4): Boolean {
        if (text.contains(pattern)) return true
        if (errors == 0 || text.length < pattern.length - errors) return false
        var prev = IntArray(pattern.length + 1) { it }
        for (c in text) {
            val cur = IntArray(pattern.length + 1)
            for (j in 1..pattern.length) cur[j] = minOf(prev[j - 1] + (if (pattern[j - 1] == c) 0 else 1), prev[j] + 1, cur[j - 1] + 1)
            if (cur[pattern.length] <= errors) return true
            prev = cur
        }
        return false
    }

    /**
     * Egy vonalban lévő szövegek összefűzése. Ferde vagy görbe papírnál a jobb szélen álló szorzó feljebb vagy lejjebb csúszik,
     * ezért a sorok dőlését is figyelembe veszi; egy rövid szöveg dőlése pontatlan, ezt a környékbeli hosszabbak pontosítják.
     */
    private fun rows(lines: List<OcrLine>): List<Row> {
        val all = lines.filter { it.text.isNotBlank() }
        if (all.isEmpty()) return emptyList()
        class P(val l: OcrLine) {
            val x = (l.left + l.right) / 2f
            val y = (l.top + l.bottom) / 2f
            val tall = l.tall.coerceAtLeast(12)
            var slope = 0f
        }
        val ps = all.map { P(it) }
        if (all.any { it.slope != 0f }) ps.forEach { p ->
            var sum = 0f
            var weight = 0f
            ps.forEach { o ->
                val far = abs(o.y - p.y) / (p.tall * 4f)
                val w = (o.l.right - o.l.left) * (1f - far)
                if (w > 0) {
                    sum += o.l.slope * w
                    weight += w
                }
            }
            if (weight > 0) p.slope = sum / weight
        }
        fun gap(a: P, b: P) = abs(b.y - a.y - (a.slope + b.slope) / 2 * (b.x - a.x))
        val start = all.minOf { it.left }
        fun level(p: P) = p.y - p.slope * (p.x - start)
        val out = ArrayList<MutableList<P>>()
        ps.sortedBy { level(it) }.forEach { p ->
            val row = out.map { r -> r to r.minOf { gap(it, p) } }.filter { (r, g) ->
                r.any { g * 2 <= minOf(it.tall, p.tall) && gap(it, p) == g } && r.all { it.l.right <= p.l.left + 6 || p.l.right <= it.l.left + 6 }
            }.minByOrNull { it.second }?.first
            if (row != null) row += p else out += arrayListOf(p)
        }
        return out.sortedBy { r -> r.minOf { level(it) } }.map { r -> Row(r.map { it.l }.sortedBy { it.left }) }
    }

    private val ODD_END = Regex("^(.*?)\\s*(?<![\\d.,])(\\d{1,4}\\s?[.,]\\s?\\d{2})(?:\\s+\\D{1,3})?$")
    private fun number(s: String): Double? = s.replace(" ", "").replace(',', '.').toDoubleOrNull()

    private val AMOUNT = Regex("(\\d{1,3}(?:[ .\\u00A0]\\d{3})+|\\d+)(?:,\\s?(?:\\d{1,2}|[-–—_]+)?)?\\s*(?:Ft|F|HUF)?\\s*$", RegexOption.IGNORE_CASE)
    private fun amount(s: String): Int? = AMOUNT.find(s)?.groupValues?.get(1)?.filter { it.isDigit() }?.toIntOrNull()?.takeIf { it > 0 }

    private val PAIR = Regex("^(.+?)\\s+[-–—−]\\s*(.+)$")
    private fun pair(s: String): Pair<String, String>? {
        val m = PAIR.matchEntire(s.trim()) ?: return null
        val a = m.groupValues[1].trim()
        val b = m.groupValues[2].trim()
        return if (a.count { it.isLetter() } >= 2 && b.count { it.isLetter() } >= 2) a to b else null
    }

    /** A papírszelvényen a kötőjel körül nincs szóköz („AZ Alkmaar-Twente”). Több kötőjelnél minden kettéosztás szóba jöhet. */
    private fun tight(s: String): List<Pair<String, String>> {
        val at = s.indices.filter { i -> s[i] in "-–—−" && i > 1 && i < s.length - 2 }
        val all = at.map { s.substring(0, it).trim() to s.substring(it + 1).trim() }.filter { (a, b) -> a.count { it.isLetter() } >= 2 && b.count { it.isLetter() } >= 2 }
        val mid = (all.size - 1) / 2
        return all.sortedBy { abs(all.indexOf(it) - mid) }
    }

    private val MARKET_WORDS = listOf(
        "rendesjatekido", "szogletszam", "buntetolap", "golszam", "szerezgolt", "keteselyes", "vegeredmeny", "hendikep", "1x2", "felido", "szabalytalansag", "kiserlet", "visszajar", "melyikcsapat",
        "bedobasok", "kirugasok", "pontoseredmeny", "golpassz", "szerzi", "idoszakasz"
    )

    private fun isMarket(key: String): Boolean = key.endsWith("1felido") || key.endsWith("2felido") || MARKET_WORDS.any { near(key, it) }

    /** [part]: hosszú szelvény egyik darabja; ilyenkor a hiányzó szorzó csak az összeillesztés után számolható ki. */
    fun read(lines: List<OcrLine>, part: Boolean = false): ReadSlip = parse(lines).let { if (part) it else SlipRepair.fill(it) }

    private fun parse(lines: List<OcrLine>): ReadSlip {
        val r = rows(lines)
        val pro = r.any { near(it.key, "oddsosszesen") || near(it.key, "tetosszesen") || near(it.key, "rendesjatekido") }
        val one = if (pro) readPro(r) else readPaper(r)
        if (one.legs.isNotEmpty()) return one
        return (if (pro) readPaper(r) else readPro(r)).takeIf { it.legs.isNotEmpty() } ?: one
    }

    // ================================================================ TippSegéd (papírszelvény)

    private val TIME_END = Regex("(\\d{1,2})[:.](\\d{2})$")
    private val DATE = Regex("(20\\d{2})\\D{0,2}(\\d{2})\\D{0,2}(\\d{2})(?!\\d)")
    private val CODE = Regex("^(\\d{3,6})\\s+(.+)$")

    private fun readPaper(r: List<Row>): ReadSlip {
        class Head(val at: Int, val home: String, val away: String, val odd: Double?, val day: String?, val minute: Int, val splits: List<Pair<String, String>>)

        val heads = ArrayList<Head>()
        for (i in 1 until r.size) {
            val m = ODD_END.matchEntire(r[i].text)
            val name = m?.groupValues?.get(1) ?: r[i].text
            val wide = pair(name)
            val splits = if (wide != null) listOf(wide) else tight(name)
            val p = splits.firstOrNull() ?: continue
            if (isMarket(r[i].key)) continue
            val before = r[i - 1].text
            val t = TIME_END.find(before) ?: continue
            val min = t.groupValues[1].toInt() * 60 + t.groupValues[2].toInt()
            if (min >= 24 * 60) continue
            val d = DATE.find(before)?.groupValues?.let { "${it[1]}-${it[2]}-${it[3]}" }
            heads += Head(i, p.first, p.second, m?.groupValues?.get(2)?.let(::number), d, min, splits.drop(1))
        }
        val end = r.indexOfFirst { near(it.key, "alaptet", 1) || near(it.key, "fogadasszam") }.let { e -> if (e > (heads.lastOrNull()?.at ?: -1)) e else r.size }
        // Ha egy dátum olvashatatlan, a szomszéd meccsé jó közelítés (a lista időrendben van)
        val days = heads.mapNotNull { it.day }
        val legs = heads.mapIndexed { n, h ->
            val stop = minOf(heads.getOrNull(n + 1)?.let { it.at - 1 } ?: end, end)
            val (tips, odd) = paperTips(r.subList(h.at + 1, maxOf(h.at + 1, stop)), h.home, h.away, h.odd == null)
            ReadLeg(h.home, h.away, h.day ?: heads.getOrNull(n + 1)?.day ?: days.lastOrNull(), h.minute, h.odd ?: odd, tips, r[h.at - 1].top, r[maxOf(h.at, stop - 1)].bottom, h.splits)
        }
        val foot = r.drop(minOf(end, r.size))
        val combos = foot.mapNotNull { Regex("^(\\d{1,2})\\s+(\\d{1,4})\\s+\\d[\\d .,–—-]*\\s*Ft.*$", RegexOption.IGNORE_CASE).matchEntire(it.text)?.groupValues }
            .map { it[1].toInt() to it[2].toInt() }.filter { (size, n) -> legs.size >= size && size > 0 && SystemBets.comb(legs.size, size) == n }
        return ReadSlip(
            legs, foot.firstOrNull { near(it.key, "jatekara", 1) && TIME_END.find(it.text) == null }?.let { amount(it.text) } ?: foot.firstOrNull { near(it.key, "alaptet", 2) }?.let { amount(it.text) },
            foot.firstOrNull { near(it.key, "eredoodds", 2) }?.let { ODD_END.matchEntire(it.text)?.groupValues?.get(2)?.let(::number) },
            combos.map { it.first }, combos.sumOf { it.second }.coerceAtLeast(1), false,
            foot.firstOrNull { near(it.key, "jatekbakuldve", 3) }?.text?.let { t ->
                val d = DATE.find(t)?.groupValues ?: return@let null
                val c = TIME_END.find(t)?.groupValues ?: return@let null
                "${d[1]}-${d[2]}-${d[3]}" to (c[1].toInt() * 60 + c[2].toInt())
            }
        )
    }

    /**
     * Egy meccs tippjei: ötjegyű kóddal a piac, háromjegyűvel a kimenetel; a hosszú piacnév kód nélkül, új sorban folytatódik.
     * Az igazi papírszelvényen a szorzó a kimenetel sorának végén áll, ezt [wantOdd] esetén leválasztja.
     */
    private fun paperTips(rows: List<Row>, home: String, away: String, wantOdd: Boolean): Pair<List<ReadTip>, Double?> {
        class Item(var market: String, var outcome: String?)

        val items = ArrayList<Item>()
        var odd: Double? = null
        var code: String? = null
        val coded = rows.any { CODE.matches(it.text) }
        rows.forEach { row ->
            var text = row.text
            if (wantOdd) {
                val m = ODD_END.matchEntire(text)
                val rest = m?.groupValues?.get(1)?.trim().orEmpty()
                val v = m?.groupValues?.get(2)?.let(::number)
                // „Több, mint 2,25”: itt a szám a tipp része, nem szorzó
                val own = row.cells.size == 1 && rest.endsWith("mint", true)
                if (v != null && v >= 1.01 && !own) {
                    odd = v
                    text = rest
                }
            }
            if (Regex("^\\d{3,6}$").matches(text)) {
                code = text
                return@forEach
            }
            val c = CODE.matchEntire(text)
            val mark = c?.groupValues?.get(1) ?: code
            code = null
            text = c?.groupValues?.get(2) ?: text
            if (text.none { it.isLetterOrDigit() }) return@forEach
            val last = items.lastOrNull()
            when {
                mark != null && mark.length >= 4 -> items += Item(text, null)
                mark != null -> if (last != null && last.outcome == null) last.outcome = text else items += Item("", text)
                last == null -> items += Item(text, null)
                last.outcome == null && (!coded || tips(last.market, text, home, away).none { it.part == null }) -> last.outcome = text
                last.outcome == null -> last.market += " $text"
                coded -> last.outcome += " $text"
                else -> items += Item(text, null)
            }
        }
        return items.flatMap { i -> i.outcome?.let { tips(i.market, it, home, away) } ?: listOf(ReadTip(i.market, null)) } to odd
    }

    // ================================================================ TippmixPro

    private fun readPro(rows: List<Row>): ReadSlip {
        // „A szelvényen szereplő egyes kimenetelek között kötéstiltás van.”
        val r = rows.filterNot { near(it.key, "kozottkotestiltas", 3) }.map(::oddFixed)
        val end = r.indexOfFirst { near(it.key, "tetosszesen") || near(it.key, "oddsosszesen") || near(it.key, "maxnyeremeny") }.let { if (it < 0) r.size else it }
        val starts = (0 until end).filter { i -> bareHead(r[i]) || ODD_END.matchEntire(r[i].text)?.let { m -> m.groupValues[1].any { it.isLetterOrDigit() } && (number(m.groupValues[2]) ?: 0.0) >= 1.01 && !ownNumber(r[i], m.groupValues[1]) && !(isMarket(r[i].key) && !near(r[i].key, "fogadaskeszito")) } == true }
            .let { known -> (known + lostHeads(r, known, end)).sorted() }
        val legs = starts.mapIndexedNotNull { n, i ->
            val stop = starts.getOrNull(n + 1) ?: end
            val body = (i + 1 until stop).map { r[it] }
            if (bareHead(r[i])) return@mapIndexedNotNull builder(r[i], body, null)
            val m = ODD_END.matchEntire(r[i].text)?.takeIf { !ownNumber(r[i], it.groupValues[1]) }
            if (m != null && near(r[i].key, "fogadaskeszito")) return@mapIndexedNotNull builder(r[i], body, number(m.groupValues[2]))
            val (at, names) = namesIn(body) ?: return@mapIndexedNotNull null
            val p = names.first()
            val market = body.take(at).joinToString(" ") { clean(it.text) }
            val outcome = clean(m?.groupValues?.get(1) ?: r[i].text)
            val tips = tips(market, outcome, p.first, p.second)
            ReadLeg(p.first, p.second, null, null, m?.groupValues?.get(2)?.let(::number), tips, r[i].top, body[minOf(at, body.size - 1)].bottom, names.drop(1))
        }
        val foot = r.drop(end)
        val all = foot.joinToString(" ") { it.text }
        val odd = foot.firstOrNull { near(it.key, "oddsosszesen") }?.let { ODD_END.matchEntire(it.text)?.groupValues?.get(2)?.let(::number) }
        val button = foot.firstOrNull { it.key.contains("fogadok") }?.let { amount(it.text) }
        val typed = foot.takeWhile { !near(it.key, "oddsosszesen") }.firstNotNullOfOrNull { amount(it.text.replace(Regex("\\(.*?\\)"), "").trim()) }?.takeIf { it >= 10 }
        val bets = Regex("\\((\\d{1,4})\\s*Fog", RegexOption.IGNORE_CASE).find(all)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        val count = r.take(starts.firstOrNull() ?: 0).firstNotNullOfOrNull { COUNT.find(it.key)?.groupValues?.get(1)?.toIntOrNull() }?.takeIf { it in 1..40 }
        return ReadSlip(legs, button ?: typed, odd, emptyList(), bets.coerceAtLeast(1), true, null, count)
    }

    private val COUNT = Regex("szelveny(\\d{1,2})(?!\\d)")
    private val GLUED = Regex("^(\\d{1,3})\\s?[.,]\\s?([\\dOo]{2})\\D{0,3}$")
    private val BARE = Regex("^([1-9]\\d{0,2})(\\d{2})(?:\\s?[^\\d\\s]{1,2})?$")
    private val GLUED_END = Regex("^(.*\\S)\\s+(\\d{1,3})[.,]([\\dOo]{2})[^\\d\\s]{0,2}$")
    private val OVER_UNDER = Regex("^\\W*(?:tobb|kevesebb)\\W{0,3}mint\\W{0,3}\\d", RegexOption.IGNORE_CASE)

    /** A pipával egybeolvasott vagy tizedesvessző nélküli szorzó kijavítása a sor végén: „1,50V”, „1,5O”, „150”. */
    private fun oddFixed(row: Row): Row {
        if (ODD_END.matches(row.text)) return row
        val last = row.cells.last()
        val rest = row.cells.dropLast(1)
        val m = if (rest.any { c -> c.text.any { it.isLetterOrDigit() } }) last.text.trim().let { GLUED.matchEntire(it) ?: BARE.matchEntire(it) } else null
        fun cell(t: String) = OcrLine(t, last.left, last.top, last.right, last.bottom, last.slope, last.tall)
        if (m != null) return Row(rest + cell(m.groupValues[1] + "," + m.groupValues[2].replace('O', '0').replace('o', '0')))
        val g = GLUED_END.matchEntire(last.text.trim()) ?: return row
        return Row(rest + cell(g.groupValues[1] + " " + g.groupValues[2] + "," + g.groupValues[3].replace('O', '0').replace('o', '0')))
    }

    /** „Több, mint 2,25”: ha a szorzó nem látszik, itt a szám a tipp része. */
    private fun ownNumber(row: Row, before: String): Boolean = row.cells.size == 1 && before.trim().endsWith("mint", true)

    /** Azok a tippek, amelyeknek a szorzóját a szövegfelismerő nem látta: kimenetel, alatta piac, és az előző meccs már véget ért. */
    private fun lostHeads(r: List<Row>, known: List<Int>, end: Int): List<Int> {
        val out = ArrayList<Int>()
        for (j in 1 until end) {
            val i = j - 1
            if (!isMarket(r[j].key) || isMarket(r[i].key) || i in known || pair(clean(r[i].text)) != null || r[i].key.length < 2) continue
            val from = (known.filter { it < i } + out).maxOrNull()
            // A fogadáskészítő tippjeinek nincs külön szorzója
            if (from != null && near(r[from].key, "fogadaskeszito")) continue
            val line = OVER_UNDER.containsMatchIn(Normalizer.normalize(r[i].text, Normalizer.Form.NFD).replace(MARKS, ""))
            val after = (j + 1 until end).firstOrNull { !isMarket(r[it].key) }?.let { pair(clean(r[it].text)) != null } == true
            val closed = from != null && (from + 1 until i).any { pair(clean(r[it].text)) != null && !isMarket(r[it].key) }
            val market = from != null && (from + 1 until i).any { isMarket(r[it].key) }
            if (if (from == null) line || after else closed && (line || after) || market && line) out += i
        }
        return out
    }

    /**
     * A meccs neve a piac alatt: hányadik sor, és a lehetséges kettéosztásai. Ha a kötőjel elveszett vagy összeolvadt, a többi
     * lehetőséget a meccslista dönti el; ha a név egyáltalán nem látszik, üres, és a felhasználó választ meccset.
     */
    private fun namesIn(body: List<Row>): Pair<Int, List<Pair<String, String>>>? {
        val at = body.indexOfLast { pair(clean(it.text)) != null && !isMarket(it.key) }
        if (at >= 0) return at to listOf(pair(clean(body[at].text))!!)
        val market = body.indexOfLast { near(it.key, "rendesjatekido") }.takeIf { it >= 0 } ?: body.indexOfFirst { isMarket(it.key) }
        if (market < 0) return null
        val k = market + 1
        val text = body.getOrNull(k)?.let { clean(it.text) }.orEmpty()
        if (text.count { it.isLetter() } < 5) return k to listOf("" to "")
        val cuts = Regex("\\s+[^\\p{L}\\d\\s(]{1,2}\\s*|\\s*[-–—−~=•·_:]{1,2}\\s+|[-–—−~=•·_:]").findAll(text).map { it.range }.toList().ifEmpty { Regex("\\s+").findAll(text).map { it.range }.toList() }
        val all = cuts.map { text.substring(0, it.first).trim() to text.substring(it.last + 1).trim() }.filter { (a, b) -> a.count { it.isLetter() } >= 2 && b.count { it.isLetter() } >= 2 }
        // A közepéhez legközelebbi vágás a legvalószínűbb
        return k to all.sortedBy { (a, b) -> abs(a.length - b.length) }.ifEmpty { listOf("" to "") }
    }

    /** Fogadáskészítő fejléce szorzó nélkül: kötéstiltásnál az iroda nem ír ki szorzót. */
    private fun bareHead(row: Row): Boolean = row.key.length <= 20 && near(row.key, "fogadaskeszito") && ODD_END.matchEntire(row.text) == null

    /** A sor elejére és végére olvasott gombok (×, ✓) levágása. */
    private fun clean(s: String): String = s.trim().replace(Regex("^(?:[xX×✕✖*•|]\\s+)(?=.{2})"), "").replace(Regex("\\s+[✓√vV☑|]$"), "").trim()

    /** Pipa, pont vagy × a tipp két szélén; külön cellaként vagy a szöveghez tapadva is jöhet. */
    private fun bare(row: Row): String {
        val cells = row.cells.map { it.text.trim() }.filter { c -> c.count { it.isLetterOrDigit() } > 2 || (row.cells.size == 1 && c.isNotEmpty()) }
        return cells.joinToString(" ").replace(Regex("^(?:[^\\p{L}\\d]+|[A-Za-z\\d]{1,2}\\s+(?=\\p{L}{3}))+"), "").replace(Regex("\\s+(?:[^\\p{L}\\d\\s]+|[xXvV])$"), "").trim()
    }

    /** TippmixPro fogadáskészítő: a fejléc alatt a meccs, aztán tippenként két sor, elöl a kimenetel, alatta a piac. */
    private fun builder(head: Row, body: List<Row>, odd: Double?): ReadLeg? {
        val at = body.indexOfFirst { pair(clean(it.text)) != null && !isMarket(it.key) }
        if (at < 0) return null
        val (home, away) = pair(clean(body[at].text))!!
        val found = ArrayList<Pair<String, String>>()
        val outcome = ArrayList<String>()
        var bottom = body[at].bottom
        body.drop(at + 1).forEach { row ->
            val text = bare(row)
            if (text.none { it.isLetterOrDigit() } || near(row.key, "koraikifizetes")) return@forEach
            when {
                !isMarket(row.key) -> outcome += text
                // Két sorba tört piacnév folytatása
                outcome.isEmpty() && found.isNotEmpty() -> found[found.size - 1] = found.last().let { it.first to it.second + " " + text }
                else -> {
                    found += outcome.joinToString(" ") to text
                    outcome.clear()
                }
            }
            bottom = row.bottom
        }
        val tips = found.flatMap { (o, m) -> tips(m, o, home, away) } + (if (outcome.isEmpty()) emptyList() else listOf(ReadTip(outcome.joinToString(" "), null)))
        return ReadLeg(home, away, null, null, odd, tips, head.top, bottom)
    }

    // ================================================================ tippek

    private val LINE = Regex("(\\d{1,2})\\s?[.,]\\s?(\\d{1,2})(?!\\d)")
    internal fun lineOf(s: String): String? = LINE.findAll(s).lastOrNull()?.let { it.groupValues[1] + "," + it.groupValues[2] }

    /** Egy piac és kimenetel az app saját nyelvén. Amit nem tud biztosan, annál a [ReadTip.part] null. */
    fun tip(market: String, outcome: String, home: String, away: String): ReadTip {
        val raw = listOf(market.trim(), outcome.trim()).filter { it.isNotEmpty() }.joinToString(": ")
        val clean = MarketText.plain(market)
        return ReadTip(raw, part(clean, outcome, home, away))
    }

    private val JOIN = Regex("\\s*\\+\\s*|\\s+(?:és|es|&)\\s+", RegexOption.IGNORE_CASE)

    /** Mint a [tip], de az összevont piacot („1X2 + Gólszám 1,5”: „Hazai és több”) külön tippekre bontja. */
    fun tips(market: String, outcome: String, home: String, away: String): List<ReadTip> {
        val one = tip(market, outcome, home, away)
        // A bővebb piacokat a MarketText érti; az alap olvasó ezekből téves egyszerű tippet is kiolvasna
        MarketText.parts(market, outcome, home, away)?.let { p -> return if (p.isEmpty()) listOf(ReadTip(one.raw, null)) else p.map { ReadTip(one.raw, it) } }
        if (one.part != null) return listOf(one)
        val m = market.split(JOIN).filter { it.isNotBlank() }
        val o = outcome.split(Regex("\\s*\\+\\s*|\\s+(?:és|es|&)\\s+|\\s*/\\s*", RegexOption.IGNORE_CASE)).filter { it.isNotBlank() }
        // Félidős összevont piacnál nem egyértelmű, melyik részre vonatkozik a félidő
        if (m.size < 2 || m.size != o.size || near(squash(market), "felido", 1)) return listOf(one)
        val parts = m.zip(o).map { (a, b) -> tip(a, b, home, away) }
        return if (parts.any { it.part == null }) listOf(one) else parts
    }

    private fun part(market: String, outcome: String, home: String, away: String): String? {
        // Összevont piac: egyetlen tippként az egyik fele elveszne, a [tips] bontja szét
        if (JOIN.split(market.trim()).count { it.isNotBlank() } > 1) return null
        val m = squash(market)
        val o = squash(outcome)
        // Hosszabbítással együtt értendő piac: az app a rendes játékidőt értékeli
        if (near(m, "hosszabbitas")) return null
        val half = Regex("(?:^|\\D)([12])\\s*\\.?\\s*f[eé]lid", RegexOption.IGNORE_CASE).find(market)?.groupValues?.get(1)?.toInt()
            ?: if (near(m, "elsofelido", 1)) 1 else if (near(m, "masodikfelido", 2)) 2 else null
        if (near(m, "felidovegeredmeny")) {
            val p = outcome.split("/", "-").map { side(squash(it), it, home, away) }
            return if (p.size == 2 && p.none { it == null }) BetMarkets.htftPart(p[0]!!, p[1]!!) else null
        }
        if (half == null && near(m, "felido", 1)) return null
        fun wrap(p: String?) = if (p != null && half != null) BetMarkets.halfPart(half, p) else p
        val team = teamIn(market, m, home, away)

        val corner = near(m, "szoglet")
        val card = near(m, "buntetolap", 3) || near(m, "lapszam", 1) || near(m, "lapokszama", 1)
        if (corner || card) {
            if (half != null || near(m, "hendikep") || (corner && card)) return null
            val ou = overUnder(market, outcome)?.takeIf { it.endsWith(",5") } ?: return null
            return if (team != null) "$team ${if (corner) "szöglet" else "büntetőlap"}: $ou" else BetMarkets.countMarketPart(if (corner) BetMarkets.CORNER_MARKET else BetMarkets.CARD_MARKET, ou)
        }
        val btts = near(m, "mindketcsapat") || near(m, "mindketto", 1)
        val goals = near(m, "golszam", 1) || near(m, "golokszama") || near(m, "osszesgol")
        if (btts) {
            if (goals || near(m, "mindketfelido")) return null
            return wrap(if (o == "igen" || o == "lgen" || o == "1gen") "Igen" else if (o == "nem") "Nem" else null)
        }
        if (near(m, "keteselyes") || near(m, "ketesely", 1)) return wrap(double(o, outcome, home, away))
        if (near(m, "visszajar") || near(m, "visszafizet")) return if (half != null) null else when (side(o, outcome, home, away)) {
            "Hazai" -> "Hazai 0"
            "Vendég" -> "Vendég 0"
            else -> null
        }
        if (near(m, "hendikep") || near(m, "handicap")) return null
        if (near(m, "pontos") && !goals) return Regex("^\\D*(\\d{1,2})\\s*[-:–]\\s*(\\d{1,2})\\D*$").matchEntire(outcome.trim())?.let { wrap(BetMarkets.scorePart(it.groupValues[1].toInt(), it.groupValues[2].toInt())) }
        if (near(m, "paros") || near(m, "paratlan")) return if (team != null) null else wrap(if (near(o, "paratlan", 1)) BetMarkets.ODD else if (near(o, "paros", 1)) BetMarkets.EVEN else null)
        if (goals) {
            overUnder(market, outcome)?.let { ou ->
                if (!ou.endsWith(",5")) return null
                return if (team != null) (if (half != null) null else "$team gól: $ou") else wrap(ou)
            }
            if (team == null && half == null) Regex("^(\\d)\\s*[-–]\\s*(\\d)(?:\\s*g\\S*)?$").matchEntire(outcome.trim())?.let { return BetMarkets.rangePart(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            return null
        }
        if (m.contains("1x2") || m.contains("ix2") || m.contains("lx2") || near(m, "vegkimenetel") || near(m, "vegeredmeny") || near(m, "merkozesgyoztese")) return wrap(side(o, outcome, home, away))
        return null
    }

    /** „Több mint 2,5”. Ha a piac nevében más vonal áll, mint a kimenetelben, az egyik félreolvasás: null. */
    internal fun overUnder(market: String, outcome: String): String? {
        val o = squash(outcome)
        val under = near(o, "kevesebb") || o.startsWith("alatt") || o.startsWith("under")
        val over = near(o, "tobb", 1) || o.startsWith("felett") || o.startsWith("over")
        if (under == over) return null
        // Egész vonal („Több, mint 2”); két számjegynél inkább a vessző veszett el
        val a = lineOf(outcome) ?: Regex("mint\\s+(\\d)\\s*$", RegexOption.IGNORE_CASE).find(outcome)?.groupValues?.get(1)
        val b = lineOf(market)
        if (a != null && b != null && a != b) return null
        val l = a ?: b ?: return null
        return (if (over) "Több mint " else "Kevesebb mint ") + l
    }

    internal fun side(o: String, text: String, home: String, away: String): String? {
        when (o) {
            "1", "h", "hazai" -> return "Hazai"
            "x", "d", "dontetlen" -> return "Döntetlen"
            "2", "v", "vendeg" -> return "Vendég"
        }
        if (near(o, "dontetlen", 1) && o.length < 12) return "Döntetlen"
        val h = likeness(text, home)
        val a = likeness(text, away)
        return if (h >= 0.6 && h > a + 0.15) "Hazai" else if (a >= 0.6 && a > h + 0.15) "Vendég" else null
    }

    internal fun double(o: String, text: String, home: String, away: String): String? {
        when (o) {
            "1x", "x1", "hx" -> return BetMarkets.DC_HOME
            "x2", "2x", "xv" -> return BetMarkets.DC_AWAY
            "12", "21", "hv" -> return BetMarkets.DC_NO_DRAW
        }
        val p = text.split(Regex("\\s+vagy\\s+|\\s*/\\s*", RegexOption.IGNORE_CASE)).map { side(squash(it), it, home, away) }
        if (p.size != 2 || p.any { it == null } || p[0] == p[1]) return null
        return if ("Döntetlen" !in p) BetMarkets.DC_NO_DRAW else if ("Hazai" in p) BetMarkets.DC_HOME else BetMarkets.DC_AWAY
    }

    private fun teamIn(market: String, m: String, home: String, away: String): String? {
        if (near(m, "hazaicsapat", 1) || m.startsWith("hazai")) return "Hazai"
        if (near(m, "vendegcsapat", 1) || m.startsWith("vendeg")) return "Vendég"
        val h = squash(home).let { it.length >= 3 && m.contains(it) }
        val a = squash(away).let { it.length >= 3 && m.contains(it) }
        return if (h == a) null else if (h) "Hazai" else "Vendég"
    }

    /** Hendikep vagy egész, illetve negyedes gólvonal: itt a tét egésze vagy fele vissza is járhat. */
    private val ASIAN_PART = Regex("^(?:[12]\\. félidő: )?(?:(?:Hazai|Vendég) [+-]?\\d+(?:,\\d+)?|(?:Több|Kevesebb) mint \\d+(?:,(?!5$)\\d+)?)$")

    /** A részekből az app piaca és kimenetele: egy rész önálló tipp, több rész fogadáskészítő. */
    fun marketOf(parts: List<String>): Pair<String, String> {
        val p = parts.singleOrNull() ?: return BetMarkets.BUILDER to parts.joinToString(BetMarkets.PART_SEP)
        val ou = Regex("^(?:Több|Kevesebb) mint (\\d{1,2},5)$").matchEntire(p)
        return when {
            p == "Hazai" || p == "Döntetlen" || p == "Vendég" -> "Mérkőzés kimenetele (1X2)" to p
            p == "Igen" || p == "Nem" -> "Mindkét csapat szerez gólt" to p
            p == BetMarkets.DC_HOME || p == BetMarkets.DC_AWAY || p == BetMarkets.DC_NO_DRAW -> BetMarkets.DOUBLE_CHANCE to p
            ou != null -> (if (ou.groupValues[1] == "2,5") "Gólok (2,5)" else BetMarkets.LINE_PREFIX + ou.groupValues[1]) to p
            p.startsWith(BetMarkets.CORNER + ": ") -> BetMarkets.CORNER_MARKET to p.substringAfter(": ")
            p.startsWith(BetMarkets.CARD + ": ") -> BetMarkets.CARD_MARKET to p.substringAfter(": ")
            ASIAN_PART.matches(p) -> BetMarkets.ASIAN to p
            p.startsWith("Pontos eredmény: ") -> BetMarkets.CORRECT_MARKET to p.substringAfter(": ")
            else -> BetMarkets.PART_SINGLE to p
        }
    }

    // ================================================================ csapatnevek

    private val SHORT = mapOf(
        "ftc" to "ferencvaros", "dvsc" to "debrecen", "zte" to "zalaegerszeg", "dvtk" to "diosgyor", "eto" to "gyor", "pafc" to "puskas akademia", "kte" to "kecskemet",
        "ute" to "ujpest", "bvb" to "borussia dortmund", "psg" to "paris saint germain", "qpr" to "queens park rangers", "wba" to "west bromwich albion"
    )
    private val SKIP = setOf("fc", "sc", "ac", "afc", "cf", "fk", "sk", "sv", "cd", "ud", "sd", "if", "bk", "nk", "club", "de", "the", "utd", "united")
    private val TAIL = setOf("ii", "iii", "b", "u17", "u18", "u19", "u20", "u21", "u23", "w", "women", "res", "reserves", "n", "noi")

    private fun words(s: String): List<String> {
        val all = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.flatMap { (SHORT[it] ?: it).split(" ") }
        return all.filterIndexed { i, w -> w !in SKIP && !(i > 0 && i == all.size - 1 && w in TAIL) }.ifEmpty { all }
    }

    private fun tail(s: String): String = s.trim().split(Regex("[\\s(]+")).let { p -> if (p.size < 2) "" else p.last().lowercase().trim('.', ')') }.takeIf { it in TAIL }.orEmpty()

    private fun word(a: String, b: String): Double = when {
        a == b -> 1.0
        a.length == 1 || b.length == 1 -> if (a[0] == b[0]) 0.7 else 0.0
        minOf(a.length, b.length) >= 3 && (a.startsWith(b) || b.startsWith(a)) -> 0.85
        minOf(a.length, b.length) >= 5 && (a.endsWith(b) || b.endsWith(a)) -> 0.85
        minOf(a.length, b.length) >= 5 && near(a, b, 1) && near(b, a, 1) -> 0.85
        minOf(a.length, b.length) >= 8 && near(a, b, 2) && near(b, a, 2) -> 0.75
        a.length >= 5 && b.length >= 5 && a.take(4) == b.take(4) -> 0.5
        else -> 0.0
    }

    /** Mennyire ugyanaz a két csapatnév, 0..1. A rövidítést („R. Santander”) és egy-két betűhibát is elviseli. */
    fun likeness(a: String, b: String): Double {
        val x = words(a)
        val y = words(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x.joinToString("") == y.joinToString("")) return if (tail(a) == tail(b)) 1.0 else 0.6
        val (s, l) = if (x.size <= y.size) x to y else y to x
        val got = s.sumOf { w -> minOf(w.length, 8) * (l.maxOfOrNull { word(w, it) } ?: 0.0) } / s.sumOf { minOf(it.length, 8) }
        return (got - 0.04 * (l.size - s.size) - (if (tail(a) == tail(b)) 0.0 else 0.35)).coerceIn(0.0, 1.0)
    }

    /** Egy lehetséges meccs a listából. [names]: a csapatnevek különböző alakjai, [minute]: a kezdés perce a napon belül. */
    class Candidate<T>(val item: T, val home: List<String>, val away: List<String>, val minute: Int?)

    /** [sure]: kérdés nélkül elfogadható. */
    class Found<T>(val item: T?, val sure: Boolean, val others: List<T>)

    fun <T> find(leg: ReadLeg, list: List<Candidate<T>>): Found<T> {
        class S(val c: Candidate<T>, val h: Double, val a: Double, val same: Boolean?, val total: Double)

        val scored = list.map { c ->
            val (h, a) = (listOf(leg.home to leg.away) + leg.splits).map { (x, y) -> c.home.maxOf { likeness(x, it) } to c.away.maxOf { likeness(y, it) } }.maxByOrNull { it.first + it.second }!!
            val same = if (leg.minute == null || c.minute == null) null else abs(leg.minute - c.minute) <= 15
            S(c, h, a, same, (h + a) / 2 + (if (same == true) 0.08 else if (same == false) -0.12 else 0.0))
        }.sortedByDescending { it.total }
        val best = scored.firstOrNull()?.takeIf { it.total >= 0.4 } ?: return Found(null, false, emptyList())
        val next = scored.getOrNull(1)?.total ?: 0.0
        val sure = best.h >= 0.6 && best.a >= 0.6 && best.same != false && best.total - next >= 0.1
        return Found(best.c.item, sure, scored.drop(1).take(4).filter { it.total >= 0.4 }.map { it.c.item })
    }

    // ================================================================ ellenőrzés

    /** Igaz, ha a meccsek szorzóinak szorzata kiadja a szelvényre írt eredő szorzót (a kerekítés és a levágás belefér). */
    fun oddsAgree(odds: List<Double>, printed: Double): Boolean {
        val p = odds.fold(1.0) { x, y -> x * y }
        return abs(p - printed) <= maxOf(0.02, printed * 0.002)
    }

    /** Melyik teljes kombinációk adják ki a fogadások számát (pl. 3 meccs és 3 fogadás: kettes kötések). */
    fun sizesFor(legs: Int, bets: Int): List<List<Int>> {
        if (bets <= 1 || legs < 2) return emptyList()
        val one = (1..legs).filter { SystemBets.comb(legs, it) == bets }.map { listOf(it) }
        val runs = (1 until legs).flatMap { from -> (from + 1..legs).map { (from..it).toList() } }.filter { SystemBets.countBets(legs, it) == bets }
        return one + runs
    }
}
