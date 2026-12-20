package com.example.tippscores.domain

import java.util.concurrent.ConcurrentHashMap

/** Egy gól az eseménynaplóból. [own]: öngól; a [home] mindig az a csapat, amelyiknek a gólt írták. */
data class GoalFact(val home: Boolean, val minute: Int, val extra: Int = 0, val player: String? = null, val assist: String? = null, val own: Boolean = false, val penalty: Boolean = false)

data class CardFact(val home: Boolean, val minute: Int, val red: Boolean, val player: String? = null)

/**
 * A végeredményen túli adatok egy lejátszott meccsről. Minden mező hiányozhat: a régebben mentett rekordokban nincs,
 * és az adatforrás sem mindenhol adja. [counts]: „Szabálytalanság” -> „17-12” (hazai-vendég).
 */
data class MatchFacts(val goals: List<GoalFact>? = null, val cards: List<CardFact>? = null, val counts: Map<String, String>? = null, val missedPenalties: Int? = null)

/**
 * A TippmixPro további piacai. Egy rész szövege itt is maga a szabály (mint a [BetMarkets]-ben), a kiértékelés ebből megy:
 * - „Egyik: A / B”: elég, ha az egyik bejön
 * - „1-15. perc: …”: csak az adott percek góljai számítanak
 * - „Szabálytalanság: Több mint 21,5”, „Hazai szöglet száma: 6-8”, „Szöglet: páros”, „Több szöglet: Hazai”
 * - „Szöglet hendikep -3: Hazai”, „Szöglet hendikep: Hazai -4,5”
 * - „1. gól: Hazai”, „Utolsó gól: …”, „Elsőként 2 gól: …”, „Első lap: …”, „Fordít: …”, „Két gól zsinórban: …”
 * - „Gólszerző: Kai Havertz”, „Gólpassz: …”, „Lapot kap: …”
 * - „Kézi tipp: …”: felismert piac, amihez nincs adat; a felhasználó zárja le
 * Ahol az adat hiányzik vagy nem egyértelmű, az eredmény null, és a láb nyitva marad.
 */
object MoreMarkets {
    const val HAND = "Kézi tipp: "
    const val ANY = "Egyik: "
    private const val OR = " / "

    /** Fajta: a neve a meccs egészére és egy csapatra. */
    enum class Kind(val total: String, val team: String) {
        CORNER("Szöglet", "szöglet"), CARD("Lap", "büntetőlap"), FOUL("Szabálytalanság", "szabálytalanság"), OFFSIDE("Les", "les"), RED("Piros lap", "piros lap"),
        ON_TARGET("Kaput eltaláló lövés", "kaput eltaláló lövés"), THROW("Bedobás", "bedobás"), GOAL_KICK("Kirúgás", "kirúgás")
    }

    fun hand(raw: String): String = HAND + raw.replace('\n', ' ').replace(Regex("\\s*\\+\\s*"), " és ").replace(';', ',').replace('=', ' ').replace(Regex("\\s+"), " ").trim().take(140)
    fun any(vararg parts: String): String = ANY + parts.joinToString(OR)
    fun count(kind: Kind, team: String?, half: Int?): String = (if (half != null) "$half. félidő: " else "") + (if (team != null) "$team ${kind.team}" else kind.total)

    /** Igaz, ha ezt a részt adat híján mindig a felhasználónak kell lezárnia. */
    fun byHand(part: String): Boolean = part.startsWith(HAND) || rule(part)?.hand == true

    fun mine(part: String): Boolean = rule(part) != null
    fun needsRecord(part: String): Boolean = rule(part)?.record == true
    /** Igaz, ha a rész állása meccs közben is követhető a letöltött számokból. */
    fun live(part: String): Boolean = rule(part)?.let { it.record && !it.hand } == true

    /** Egy darabszám vonala: „2. félidő: Hazai les: Több mint 1,5”. */
    class CountLine(val kind: Kind, val team: String?, val half: Int?, val over: Boolean, val line: Double)

    fun line(part: String): CountLine? = COUNT.matchEntire(part)?.destructured?.let { (half, team, k, dir, n) -> CountLine(kind(k), team.ifEmpty { null }, half.half(), dir == "Több", n.toInt() + 0.5) }

    /** A darabszám jelenlegi értéke; null, ha nincs hozzá adat. */
    fun now(part: String, rec: MatchStatRecord?): Int? = line(part)?.let { value(it.kind, it.team.orEmpty(), it.half, rec) }

    fun kindOf(part: String): String? = rule(part)?.name
    fun wins(part: String, h: Int, a: Int, rec: MatchStatRecord?): Boolean? = rule(part)?.wins?.invoke(h, a, rec)

    fun describe(part: String, home: String, away: String): String? {
        val r = rule(part) ?: return null
        if (part.startsWith(HAND)) return part.removePrefix(HAND)
        if (part.startsWith(ANY)) return part.removePrefix(ANY).split(OR).joinToString(" vagy ") { BetMarkets.describePart(it, home, away) }
        WINDOW.matchEntire(part)?.let { return it.groupValues[1] + "-" + it.groupValues[2] + ". perc: " + BetMarkets.describePart(it.groupValues[3], home, away) }
        if (r.player) return part
        return part.replace(Regex("(?<!\\p{L})Hazai(?!\\p{L})"), Regex.escapeReplacement(home)).replace(Regex("(?<!\\p{L})Vendég(?!\\p{L})"), Regex.escapeReplacement(away))
    }

    // ================================================================ szabályok

    private class Rule(val name: String, val record: Boolean = true, val hand: Boolean = false, val player: Boolean = false, val wins: (Int, Int, MatchStatRecord?) -> Boolean?)

    private val NONE = Rule("") { _, _, _ -> null }
    private val cache = ConcurrentHashMap<String, Rule>()

    private fun rule(part: String): Rule? {
        cache[part]?.let { return it.takeIf { r -> r !== NONE } }
        if (cache.size > 800) cache.clear()
        val r = build(part)
        cache[part] = r ?: NONE
        return r
    }

    private val HALF = "(?:([12])\\. félidő: )?"
    private val NAMES = Kind.values().flatMap { listOf(it.total, it.team) }.distinct().sortedByDescending { it.length }.joinToString("|")
    private val WINDOW = Regex("^(\\d{1,2})-(\\d{1,2})\\. perc: (.+)$")
    private val COUNT = Regex("^$HALF(?:(Hazai|Vendég) )?($NAMES): (Több|Kevesebb) mint (\\d{1,3}),5$")
    private val EXACT = Regex("^$HALF(?:(Hazai|Vendég) )?($NAMES) száma: (\\d{1,3})(?:-(\\d{1,3})|(\\+))?$")
    private val PARITY = Regex("^$HALF(?:(Hazai|Vendég) )?($NAMES): (páros|páratlan)$")
    private val MORE = Regex("^${HALF}Több ($NAMES): (Hazai|Vendég|egyenlő)$")
    private val MORE_HALF = Regex("^Több (gól|hazai gól|vendég gól|$NAMES): (?:([12])\\. félidő|egyenlő)$")
    private val HCP = Regex("^$HALF($NAMES) hendikep ([+-]?\\d{1,2}): (Hazai|Döntetlen|Vendég)$")
    private val HCP_HALF = Regex("^$HALF($NAMES) hendikep: (Hazai|Vendég) ([+-]?\\d{1,2}),5$")
    private val NTH = Regex("^$HALF(\\d)\\. gól: (Hazai|Vendég|nincs)$")
    private val LAST = Regex("^Utolsó gól: (Hazai|Vendég|nincs)$")
    private val RACE = Regex("^Elsőként (\\d) gól: (Hazai|Vendég|egyik sem)$")
    private val TURN = Regex("^Fordít: (Hazai|Vendég)( nem)?$")
    private val ROW = Regex("^Két gól zsinórban: (Hazai|Vendég)( nem)?$")
    private val EVENT = Regex("^(Öngól|Tizenegyes|Kiállítás): (lesz|nem lesz)$")
    private val FIRST_CARD = Regex("^Első lap: (Hazai|Vendég)$")
    private val HOW = Regex("^1\\. gól módja: (Lövés|Fejes|Büntető|Öngól|Szabadrúgás|Nem lesz gól)$")
    private val SCORER = Regex("^${HALF}Gólszerző(?: \\((\\d)\\+\\))?: (.+)$")
    private val ENDS = Regex("^(?:(Hazai|Vendég) )?(Első|első|Utolsó|utolsó) gólszerző: (.+)$")
    private val HELP = Regex("^(Gólpassz|Gól vagy gólpassz|Lapot kap): (.+)$")

    private fun kind(s: String): Kind = Kind.values().first { it.total == s || it.team == s }
    private fun String.half(): Int? = toIntOrNull()

    private fun build(p: String): Rule? {
        if (p.startsWith(HAND)) return Rule("Kézi tipp", hand = true) { _, _, _ -> null }
        if (p.startsWith(ANY)) {
            val list = p.removePrefix(ANY).split(OR)
            return Rule("Vagy-vagy", record = list.any { BetMarkets.isHalfPart(it) || BetMarkets.isCountPart(it) || needsRecord(it) }, hand = list.any { byHand(it) }) { h, a, r ->
                val all = list.map { BetMarkets.partWins(it, h, a, r) }
                if (all.any { it == true }) true else if (all.any { it == null }) null else false
            }
        }
        WINDOW.matchEntire(p)?.destructured?.let { (from, to, inner) ->
            if (BetMarkets.partWins(inner, 0, 0) == null) return null
            return Rule("Gól az adott percekben") { h, a, r ->
                timeline(r, h, a)?.filter { it.minute in from.toInt()..to.toInt() }?.let { g -> BetMarkets.partWins(inner, g.count { it.home }, g.count { !it.home }) }
            }
        }
        COUNT.matchEntire(p)?.destructured?.let { (half, team, k, dir, line) ->
            // A meccs egészének szöglete és lapja a BetMarkets régi szabálya
            if (half.isEmpty() && (kind(k) == Kind.CORNER || kind(k) == Kind.CARD)) return null
            return counted(k) { _, _, r -> value(kind(k), team, half.half(), r)?.let { if (dir == "Több") it > line.toInt() else it <= line.toInt() } }
        }
        EXACT.matchEntire(p)?.destructured?.let { (half, team, k, from, to, plus) ->
            return counted(k) { _, _, r -> value(kind(k), team, half.half(), r)?.let { v -> v >= from.toInt() && (plus.isNotEmpty() || v <= (to.toIntOrNull() ?: from.toInt())) } }
        }
        PARITY.matchEntire(p)?.destructured?.let { (half, team, k, what) -> return counted(k) { _, _, r -> value(kind(k), team, half.half(), r)?.let { (it % 2 == 0) == (what == "páros") } } }
        MORE.matchEntire(p)?.destructured?.let { (half, k, who) -> return counted(k) { _, _, r -> pair(kind(k), half.half(), r)?.let { (x, y) -> (if (x > y) "Hazai" else if (x < y) "Vendég" else "egyenlő") == who } } }
        MORE_HALF.matchEntire(p)?.destructured?.let { (what, half) ->
            fun verdict(x: Int, y: Int) = if (half.isEmpty()) x == y else if (half == "1") x > y else y > x
            if (!what.endsWith("gól")) return counted(what) { _, _, r ->
                val x = value(kind(what), "", 1, r)
                val y = value(kind(what), "", 2, r)
                if (x == null || y == null) null else verdict(x, y)
            }
            return Rule("Melyik félidőben több") { h, a, r ->
                val x = r?.htHome
                val y = r?.htAway
                if (x == null || y == null || h < x || a < y) null else when (what) {
                    "gól" -> verdict(x + y, h + a - x - y)
                    "hazai gól" -> verdict(x, h - x)
                    else -> verdict(y, a - y)
                }
            }
        }
        HCP.matchEntire(p)?.destructured?.let { (half, k, n, who) ->
            return counted(k) { _, _, r -> pair(kind(k), half.half(), r)?.let { (x, y) -> (x + n.toInt()).let { if (it > y) "Hazai" else if (it < y) "Vendég" else "Döntetlen" } == who } }
        }
        HCP_HALF.matchEntire(p)?.destructured?.let { (half, k, who, n) ->
            val line = (n + ".5").toDouble()
            return counted(k) { _, _, r -> pair(kind(k), half.half(), r)?.let { (x, y) -> (if (who == "Hazai") x - y else y - x) + line > 0 } }
        }
        NTH.matchEntire(p)?.destructured?.let { (half, n, who) ->
            return Rule("Gólok sorrendje") { h, a, r ->
                timeline(r, h, a)?.filter { half.isEmpty() || (it.minute <= 45) == (half == "1") }?.let { g -> sideAt(g, n.toInt() - 1)?.let { it == who } }
            }
        }
        LAST.matchEntire(p)?.destructured?.let { (who) -> return Rule("Gólok sorrendje") { h, a, r -> timeline(r, h, a)?.let { g -> sideAt(g, maxOf(0, g.size - 1))?.let { it == who } } } }
        RACE.matchEntire(p)?.destructured?.let { (n, who) ->
            return Rule("Gólok sorrendje") { h, a, r ->
                if (h < n.toInt() && a < n.toInt()) who == "egyik sem"
                else if (h < n.toInt() || a < n.toInt()) who == (if (h > a) "Hazai" else "Vendég")
                else steps(r, h, a)?.firstOrNull { (x, y) -> x >= n.toInt() || y >= n.toInt() }?.let { (x, _) -> who == if (x >= n.toInt()) "Hazai" else "Vendég" }
            }.let { raw -> Rule(raw.name) { h, a, r -> if (r == null) null else raw.wins(h, a, r) } }
        }
        TURN.matchEntire(p)?.destructured?.let { (who, no) ->
            return Rule("Fordítás") { h, a, r ->
                if (r == null) return@Rule null
                val home = who == "Hazai"
                // Aki nem nyert vagy nem kapott gólt, az hátrányból sem nyerhetett
                val yes = if (if (home) h <= a || a == 0 else a <= h || h == 0) false else steps(r, h, a)?.any { (x, y) -> if (home) y > x else x > y }
                yes?.let { it == no.isEmpty() }
            }
        }
        ROW.matchEntire(p)?.destructured?.let { (who, no) ->
            return Rule("Gólok sorrendje") { h, a, r -> timeline(r, h, a)?.takeIf { clear(it) }?.let { g -> g.zipWithNext().any { (x, y) -> x.home == y.home && x.home == (who == "Hazai") } == no.isEmpty() } }
        }
        EVENT.matchEntire(p)?.destructured?.let { (what, yes) ->
            return Rule(what) { h, a, r ->
                val there = when (what) {
                    "Öngól" -> timeline(r, h, a)?.any { it.own }
                    "Tizenegyes" -> timeline(r, h, a)?.let { g -> if (g.any { it.penalty } || (r?.facts?.missedPenalties ?: 0) > 0) true else if (r?.facts?.missedPenalties == null) null else false }
                    else -> pair(Kind.RED, null, r)?.let { it.first + it.second > 0 }
                }
                there?.let { it == (yes == "lesz") }
            }
        }
        FIRST_CARD.matchEntire(p)?.destructured?.let { (who) ->
            return Rule("Első lap") { _, _, r ->
                val c = r?.facts?.cards?.takeIf { it.isNotEmpty() } ?: return@Rule null
                val first = c.filter { it.minute == c.minOf { x -> x.minute } }
                first.first().home.takeIf { v -> first.all { it.home == v } }?.let { it == (who == "Hazai") }
            }
        }
        HOW.matchEntire(p)?.destructured?.let { (how) ->
            return Rule("1. gól módja") { h, a, r ->
                val g = timeline(r, h, a) ?: return@Rule null
                val first = g.firstOrNull() ?: return@Rule how == "Nem lesz gól"
                if (g.count { it.minute == first.minute && it.extra == first.extra } > 1) return@Rule null
                when {
                    how == "Nem lesz gól" -> false
                    first.penalty -> how == "Büntető"
                    first.own -> how == "Öngól"
                    how == "Büntető" || how == "Öngól" -> false
                    else -> null
                }
            }
        }
        SCORER.matchEntire(p)?.destructured?.let { (half, n, name) ->
            return Rule("Gólszerző", player = true) { h, a, r ->
                val g = timeline(r, h, a)?.filter { !it.own && same(it.player, name) } ?: return@Rule null
                val got = g.count { half.isEmpty() || (it.minute <= 45) == (half == "1") }
                // Aki nincs a gólszerzők közt, az lehet, hogy nem is játszott, és akkor a tét visszajár: ezt a felhasználó tudja
                if (got >= (n.toIntOrNull() ?: 1)) true else if (g.isNotEmpty()) false else null
            }
        }
        ENDS.matchEntire(p)?.destructured?.let { (team, end, name) ->
            return Rule("Gólszerző", player = true) { h, a, r ->
                val g = timeline(r, h, a)?.filter { !it.own && (team.isEmpty() || it.home == (team == "Hazai")) } ?: return@Rule null
                val at = (if (end.lowercase() == "első") g.firstOrNull() else g.lastOrNull()) ?: return@Rule null
                if (g.count { it.minute == at.minute && it.extra == at.extra } > 1) null else if (same(at.player, name)) true else if (g.any { same(it.player, name) }) false else null
            }
        }
        HELP.matchEntire(p)?.destructured?.let { (what, name) ->
            return Rule(if (what == "Lapot kap") "Játékos lapja" else "Gólpassz", player = true) { h, a, r ->
                val yes = if (what == "Lapot kap") r?.facts?.cards?.any { same(it.player, name) }
                else timeline(r, h, a)?.any { same(it.assist, name) || (what != "Gólpassz" && !it.own && same(it.player, name)) }
                if (yes == true) true else null
            }
        }
        return null
    }

    private fun counted(k: String, wins: (Int, Int, MatchStatRecord?) -> Boolean?): Rule = kind(k).let { Rule(it.total, hand = it == Kind.THROW || it == Kind.GOAL_KICK, wins = wins) }

    // ================================================================ adatok

    /** Hazai és vendég darabszám; félidőre csak ott, ahol az adat megengedi. */
    private fun pair(kind: Kind, half: Int?, rec: MatchStatRecord?): Pair<Int, Int>? {
        val r = rec ?: return null
        fun both(x: Int?, y: Int?) = if (x != null && y != null) x to y else null
        val full = when (kind) {
            Kind.CORNER -> both(r.homeCorners, r.awayCorners)
            Kind.CARD -> both(r.homeCards, r.awayCards)
            Kind.RED -> both(r.homeRed, r.awayRed)
            else -> stored(r, kind.total)
        } ?: return null
        if (half == null) return full
        val first = when (kind) {
            Kind.CARD, Kind.RED -> r.facts?.cards?.let { c ->
                fun points(f: CardFact): Int = if (kind == Kind.RED) (if (f.red) 1 else 0) else if (f.red) 2 else 1
                fun sum(home: Boolean, all: Boolean): Int = c.filter { it.home == home && (all || it.minute <= 45) }.map { points(it) }.sum()
                if (sum(true, true) to sum(false, true) == full) sum(true, false) to sum(false, false) else null
            }
            else -> stored(r, kind.total + "1")
        } ?: return null
        val rest = full.first - first.first to full.second - first.second
        return if (rest.first < 0 || rest.second < 0) null else if (half == 1) first else rest
    }

    private fun stored(r: MatchStatRecord, key: String): Pair<Int, Int>? = r.facts?.counts?.get(key)?.split("-")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
    private fun value(kind: Kind, team: String, half: Int?, rec: MatchStatRecord?): Int? = pair(kind, half, rec)?.let { (x, y) -> if (team == "Hazai") x else if (team == "Vendég") y else x + y }

    /**
     * A rendes játékidő góljai időrendben. Csak akkor adja vissza, ha pontosan a végeredményt adják ki; az öngólt egyes
     * helyeken a vétkes csapathoz írják, ezt megfordítva is kipróbálja.
     */
    fun timeline(rec: MatchStatRecord?, h: Int, a: Int): List<GoalFact>? {
        val g = rec?.facts?.goals?.filter { it.minute <= 90 } ?: return null
        fun fits(l: List<GoalFact>) = l.count { it.home } == h && l.count { !it.home } == a
        val good = if (fits(g)) g else g.map { if (it.own) it.copy(home = !it.home) else it }.takeIf { fits(it) } ?: return null
        return good.sortedWith(compareBy({ it.minute }, { it.extra }))
    }

    /** Igaz, ha nincs két különböző csapattól származó gól ugyanabban a percben (akkor a sorrend nem biztos). */
    private fun clear(g: List<GoalFact>): Boolean = g.zipWithNext().none { (x, y) -> x.minute == y.minute && x.extra == y.extra && x.home != y.home }

    private fun sideAt(g: List<GoalFact>, i: Int): String? {
        val at = g.getOrNull(i) ?: return "nincs"
        if (g.any { it.minute == at.minute && it.extra == at.extra && it.home != at.home }) return null
        return if (at.home) "Hazai" else "Vendég"
    }

    /** Az állás minden gól után. */
    private fun steps(rec: MatchStatRecord?, h: Int, a: Int): List<Pair<Int, Int>>? {
        val g = timeline(rec, h, a)?.takeIf { clear(it) } ?: return null
        var x = 0
        var y = 0
        return g.map { if (it.home) x++ else y++; x to y }
    }

    /** Ugyanaz a játékos: a vezetéknév egyezzen, és ha mindkettőnél ott a keresztnév, annak legalább a kezdőbetűje. */
    fun same(a: String?, b: String): Boolean {
        val x = words(a ?: return false)
        val y = words(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y || x.sorted() == y.sorted()) return true
        val last = x.last() == y.last() || (minOf(x.last().length, y.last().length) >= 6 && SlipReader.near(x.last(), y.last(), 1) && SlipReader.near(y.last(), x.last(), 1))
        if (last) return x.size == 1 || y.size == 1 || x.first().first() == y.first().first()
        // „Amad Diallo” és „Amad”, „Gabriel Magalhaes” és „Gabriel”
        val (s, l) = if (x.size <= y.size) x to y else y to x
        return s.size < l.size && s.all { it.length >= 4 && it in l }
    }

    private fun words(s: String): List<String> = s.split(Regex("[\\s.\\-']+")).map { SlipReader.squash(it) }.filter { it.isNotEmpty() }
}
