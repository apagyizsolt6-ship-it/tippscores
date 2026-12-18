package com.example.tippscores.domain

import com.example.tippscores.data.model.HeadToHeadMatch
import java.text.Normalizer

/**
 * Egymás elleni meccsek a mai hazai és vendég szemszögéből. Az adatforrás ugyanazt a csapatot többféleképpen írja
 * („Bayern Munich”, „FC Bayern München”), ezért a két nevet együtt, a jobban illő párosítás szerint azonosítja:
 * elég, ha az egyik csapat felismerhető.
 */
object Meetings {

    /** [home]/[away]: a mai hazai, illetve vendég góljai azon a meccsen. */
    class Meeting(val date: String, val home: Int, val away: Int) {
        /** Az évszám utolsó két jegye, vagy üres. */
        val year: String get() = YEAR.find(date)?.value?.takeLast(2).orEmpty()
    }

    /** Az év négy számjeggyel; 0, ha nincs a dátumban. */
    fun yearOf(m: Meeting): Int = YEAR.find(m.date)?.value?.toIntOrNull() ?: 0

    private val YEAR = Regex("\\d{4}")
    private val MARKS = Regex("\\p{M}+")
    private val SPLIT = Regex("[^\\p{L}\\d]+")
    private val STOP = setOf("fc", "sc", "ac", "afc", "cf", "fk", "sk", "sv", "club", "the", "de")

    private fun words(s: String): List<String> =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").split(SPLIT).filter { it.isNotEmpty() }.let { all ->
            all.filter { it !in STOP }.ifEmpty { all }
        }

    /** Mennyire ugyanaz a két név: 0 = semmi közös, 100 = azonos. Teljes szó többet ér, mint a közös szókezdet. */
    fun likeness(a: String, b: String): Int {
        val x = words(a)
        val y = words(b)
        if (x.isEmpty() || y.isEmpty()) return 0
        if (x == y) return 100
        val exact = x.count { it in y }
        if (exact >= minOf(x.size, y.size)) return 50 + exact
        return exact * 3 + x.count { p -> p !in y && y.any { q -> minOf(p.length, q.length) >= 4 && (p.startsWith(q) || q.startsWith(p)) } } * 2
    }

    /** Igaz, ha a [name] inkább a [home] csapat; null, ha nem dönthető el. */
    fun isHome(name: String, home: String, away: String): Boolean? {
        val h = likeness(name, home)
        val a = likeness(name, away)
        return if (h == a) null else h > a
    }

    /** Igaz, ha a mai hazai azon a meccsen is hazai volt; null, ha egyik név sem felismerhető. */
    fun sameSides(m: HeadToHeadMatch, home: String, away: String): Boolean? {
        val straight = likeness(m.homeTeam, home) + likeness(m.awayTeam, away)
        val swapped = likeness(m.homeTeam, away) + likeness(m.awayTeam, home)
        return if (straight == swapped) null else straight > swapped
    }

    /** A lejátszott, azonosítható meccsek, az eredeti sorrendben. */
    fun of(list: List<HeadToHeadMatch>, home: String, away: String): List<Meeting> = list.mapNotNull { m ->
        val a = m.homeScore.trim().toIntOrNull()
        val b = m.awayScore.trim().toIntOrNull()
        val same = sameSides(m, home, away)
        if (a == null || b == null || same == null) null else if (same) Meeting(m.date, a, b) else Meeting(m.date, b, a)
    }
}
