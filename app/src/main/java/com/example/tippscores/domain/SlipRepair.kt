package com.example.tippscores.domain

import kotlin.math.abs
import kotlin.math.roundToInt

/** Egy félreolvasott szám: a [leg]. meccs szorzója helyesen [odd]; ha a [leg] -1, akkor az eredő szorzó. */
data class OddFix(val leg: Int, val from: Double, val odd: Double)

/** A leolvasott számok összevetése egymással, és a hosszú szelvény darabjainak összeillesztése. */
object SlipRepair {
    /** Amit a szövegfelismerő és a rossz nyomtatás a leggyakrabban összekever. */
    private val STRONG = listOf("38", "08", "68", "56", "35", "17", "06", "89")
    private val ALIKE = (STRONG + listOf("14", "47", "12", "27", "09", "58", "39", "49")).flatMap { listOf(it[0] to it[1], it[1] to it[0]) }.groupBy({ it.first }, { it.second })

    /** Igaz, ha a csere két nagyon hasonló számjegyet érint (3 és 8), nem csak lehetségeset (7 és 4). */
    private fun likely(f: OddFix): Boolean {
        val a = String.format(java.util.Locale.US, "%.2f", f.from)
        val b = String.format(java.util.Locale.US, "%.2f", f.odd)
        return a.length == b.length && a.indices.filter { a[it] != b[it] }.all { i -> STRONG.any { it.toSet() == setOf(a[i], b[i]) } }
    }

    private fun fits(product: Double, printed: Double) = abs(product - printed) <= 0.0101

    private fun variants(v: Double): List<Double> {
        val s = String.format(java.util.Locale.US, "%.2f", v)
        return s.indices.filter { s[it].isDigit() }.flatMap { i -> ALIKE[s[i]].orEmpty().mapNotNull { c -> s.replaceRange(i, i + 1, c.toString()).toDoubleOrNull() } }.filter { it >= 1.01 }.distinct()
    }

    /**
     * Ha a szorzók szorzata nem adja ki a szelvényre írt eredő szorzót: melyik egyetlen számjegy cseréjével jönne ki.
     * Több lehetséges magyarázatnál mindet visszaadja, a legvalószínűbbel az elején; a felhasználó dönt.
     */
    fun fixes(odds: List<Double>, printed: Double): List<OddFix> {
        if (odds.isEmpty() || SlipReader.oddsAgree(odds, printed)) return emptyList()
        val all = odds.fold(1.0) { x, y -> x * y }
        val legs = odds.flatMapIndexed { i, o -> variants(o).filter { fits(all / o * it, printed) }.map { OddFix(i, o, it) } }
        val total = variants(printed).filter { fits(all, it) }.map { OddFix(-1, printed, it) }
        return (legs + total).sortedBy { if (likely(it)) 0 else 1 }
    }

    fun apply(slip: ReadSlip, fix: OddFix): ReadSlip =
        if (fix.leg < 0) slip.copy(odd = fix.odd) else slip.copy(legs = slip.legs.mapIndexed { i, l -> if (i == fix.leg) l.copy(odd = fix.odd) else l })

    private fun agrees(s: ReadSlip): Boolean? {
        val odds = s.legs.mapNotNull { it.odd }
        return if (s.bets > 1 || s.odd == null || odds.isEmpty() || odds.size != s.legs.size) null else SlipReader.oddsAgree(odds, s.odd)
    }

    /** Ha pontosan egy meccs szorzója hiányzik, az eredő szorzóból kiszámolható. */
    fun fill(s: ReadSlip): ReadSlip {
        val l = s.legs.singleOrNull { it.odd == null } ?: return s
        if (s.bets > 1) return s
        if (s.missing > 0) return s
        val v = (s.odd ?: return s) / s.legs.fold(1.0) { x, y -> x * (y.odd ?: 1.0) }
        return if (v < 1.01) s else s.copy(legs = s.legs.map { if (it === l) l.copy(odd = (v * 100).roundToInt() / 100.0) else it })
    }

    /** Mennyire teljes a leolvasás; két kísérlet közül a nagyobb a jobb. */
    fun score(s: ReadSlip): Int = s.legs.sumOf { l ->
        val good = l.tips.count { it.part != null }
        val text: Int = 10 + (if (l.odd != null) 3 else 0) + good * 3 - (l.tips.size - good) * 2 - (if (l.tips.isEmpty()) 4 else 0)
        text
    } + (if (s.stake != null) 2 else 0) + (if (s.odd != null) 2 else 0) + (when (agrees(s)) { true -> 8; false -> -4; null -> 0 }) - s.legs.count { it.home.isBlank() } * 5

    /** Minden megvan, és a számok is egyeznek: nincs értelme még egyszer elolvasni. */
    fun perfect(s: ReadSlip): Boolean = s.legs.isNotEmpty() && s.missing == 0 && s.stake != null && s.legs.all { l -> l.home.isNotBlank() && l.odd != null && l.tips.isNotEmpty() && l.tips.all { it.part != null } } && agrees(s) != false

    /**
     * Ugyanannak a képnek két leolvasásából a jobbik, a másikból pótolva, ami hiányzik vagy amivel a szorzók kijönnek.
     * A képen elfoglalt helyek a jobbik leolvasáséi.
     */
    fun better(a: ReadSlip, b: ReadSlip): ReadSlip {
        val (x, y) = if (score(b) > score(a)) b to a else a to b
        val twin = x.legs.map { l -> pick(l, y.legs) }
        var out = x.copy(
            stake = x.stake ?: y.stake, odd = x.odd ?: y.odd, count = x.count ?: y.count,
            legs = x.legs.mapIndexed { i, l -> l.copy(odd = l.odd ?: twin[i]?.odd, tips = tips(l, twin[i])) }
        )
        // Ami az egyik leolvasásból kimaradt, a másikban meglehet; a helye a képen ilyenkor nem ismert
        val extra = y.legs.filter { l -> l.home.isNotBlank() && l.tips.isNotEmpty() && l.tips.all { it.part != null } && x.legs.none { sameLeg(it, l) } }
        if (out.missing > 0 && extra.size <= out.missing && x.legs.none { it.home.isBlank() }) out = out.copy(legs = out.legs + extra.map { it.copy(top = 0, bottom = 0) })
        if (agrees(out) == false) {
            val other = out.legs.indices.mapNotNull { i -> twin[i]?.odd?.let { o -> out.copy(legs = out.legs.mapIndexed { k, l -> if (k == i) l.copy(odd = o) else l }) } } + listOfNotNull(y.odd?.let { out.copy(odd = it) })
            other.firstOrNull { agrees(it) == true }?.let { out = it }
        }
        return out
    }

    private fun tips(a: ReadLeg, b: ReadLeg?): List<ReadTip> {
        if (b == null) return a.tips
        val bad = a.tips.count { it.part == null }
        return if (b.tips.size >= a.tips.size && b.tips.count { it.part == null } < bad || b.tips.size > a.tips.size && b.tips.all { it.part != null }) b.tips else a.tips
    }

    fun same(a: ReadLeg, b: ReadLeg): Boolean = SlipReader.likeness(a.home, b.home) >= 0.75 && SlipReader.likeness(a.away, b.away) >= 0.75

    /**
     * Ugyanaz a tétel-e. Egy meccs többször is szerepelhet a szelvényen, más tippel (fogadáskészítő és mellette külön a lesszám):
     * az két külön tétel, ezért a csapatokon kívül a tippnek vagy a szorzónak is egyeznie kell.
     */
    fun sameLeg(a: ReadLeg, b: ReadLeg): Boolean = same(a, b) && (parts(a).isEmpty() || parts(b).isEmpty() || common(a, b) > 0 || (a.odd != null && a.odd == b.odd))

    /** A [leg]-nek megfelelő tétel a másik leolvasásban; ha a meccs többször is szerepel, a leginkább egyező. */
    fun pick(leg: ReadLeg, list: List<ReadLeg>): ReadLeg? = list.filter { sameLeg(leg, it) }.maxByOrNull { common(leg, it) * 2 + (if (leg.odd != null && leg.odd == it.odd) 1 else 0) }

    /** Igaz, ha ugyanaz a tipp ugyanarra a meccsre kétszer van a listában; a más tippek ugyanarra a meccsre rendben vannak. */
    fun <T> repeated(legs: List<Pair<T, List<String>>>): Boolean = legs.indices.any { i -> (0 until i).any { k -> legs[i].first == legs[k].first && legs[i].second.any { it in legs[k].second } } }

    private fun parts(l: ReadLeg) = l.tips.mapNotNull { it.part }.toSet()
    private fun common(a: ReadLeg, b: ReadLeg) = parts(a).intersect(parts(b)).size

    /**
     * Több kép közül melyek tartoznak egy szelvényhez (a képek sorszámai). Egy szelvény: van közös meccsük, ugyanaz az eredő
     * szorzójuk, vagy az előző képen még nem látszott a szelvény alja.
     */
    fun groups(pages: List<ReadSlip>): List<List<Int>> {
        val out = ArrayList<MutableList<Int>>()
        pages.forEachIndexed { i, p ->
            val g = out.firstOrNull { l -> l.any { k -> pages[k].legs.any { x -> p.legs.any { sameLeg(x, it) } } } }
                ?: out.lastOrNull()?.takeIf { l -> l.all { pages[it].odd == null && pages[it].stake == null } || (p.odd != null && l.any { pages[it].odd == p.odd }) }
            if (g != null) g += i else out += arrayListOf(i)
        }
        return out
    }

    /** Egy szelvény darabjai egymás alatt; [tops]: hol kezdődik az egyes képek teteje az összefűzött képen. Minden meccs egyszer szerepel. */
    fun join(pages: List<ReadSlip>, tops: List<Int>): ReadSlip {
        val legs = ArrayList<ReadLeg>()
        pages.forEachIndexed { i, p ->
            p.legs.map { it.copy(top = it.top + tops[i], bottom = it.bottom + tops[i]) }.forEach { l ->
                val at = legs.indexOf(pick(l, legs))
                if (at < 0) legs += l else legs[at] = richer(legs[at], l)
            }
        }
        // A kép szélén félbevágott, név nélküli meccs a másik képen teljes
        legs.removeAll { l -> l.home.isBlank() && legs.any { it.home.isNotBlank() && it.tips.map { t -> t.part } == l.tips.map { t -> t.part } && (l.odd == null || it.odd == l.odd) } }
        val foot = pages.lastOrNull { it.stake != null && it.odd != null } ?: pages.lastOrNull { it.odd != null } ?: pages.last()
        return fill(foot.copy(legs = legs, stake = foot.stake ?: pages.firstNotNullOfOrNull { it.stake }, sent = pages.firstNotNullOfOrNull { it.sent }, pro = pages.any { it.pro }, bets = pages.maxOf { it.bets }, sizes = pages.maxByOrNull { it.sizes.size }!!.sizes, count = pages.mapNotNull { it.count }.maxOrNull()))
    }

    /** A kép szélén félbevágott meccsből a teljesebb példány. */
    private fun richer(a: ReadLeg, b: ReadLeg): ReadLeg {
        fun v(l: ReadLeg) = l.tips.count { it.part != null } * 3 - l.tips.count { it.part == null } + (if (l.odd != null) 2 else 0)
        val (x, y) = if (v(b) > v(a)) b to a else a to b
        return x.copy(odd = x.odd ?: y.odd, day = x.day ?: y.day, minute = x.minute ?: y.minute)
    }
}
