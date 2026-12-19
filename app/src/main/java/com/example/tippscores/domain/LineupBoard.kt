package com.example.tippscores.domain

import com.example.tippscores.data.model.LeaguePlayerStat
import com.example.tippscores.data.model.LineupPlayer
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.data.model.MatchLineup
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Az Összeállítás oldal számításai: sorok a pályán, események, párharcok, csapatrészek, hiányzók, gólszerzők. */
object LineupBoard {

    // ================================================================ felállás

    /** A kezdők soronként, elöl a kapus. [sure]: a felállás ismert, tehát a sorok és az oldalak is megbízhatók. */
    class Shape(val rows: List<List<LineupPlayer>>, val sure: Boolean) {
        val field get() = rows.drop(1)
    }

    /** 0 kapus, 1 védő, 2 középpályás, 3 támadó, 4 ismeretlen. */
    fun roleOf(position: String?): Int {
        val p = position?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            p.isEmpty() -> 4
            p == "g" || p == "gk" || p.contains("keeper") || p.contains("kapus") -> 0
            p == "d" || p.contains("defen") || p.contains("back") || p.contains("véd") -> 1
            p == "m" || p.contains("mid") || p.contains("közép") -> 2
            p == "f" || p == "a" || p.contains("forw") || p.contains("attack") || p.contains("strik") || p.contains("wing") || p.contains("támad") -> 3
            else -> 4
        }
    }

    fun roleName(position: String?): String = listOf("kapus", "védő", "középpályás", "támadó").getOrElse(roleOf(position)) { "" }

    fun shape(lineup: MatchLineup): Shape {
        val players = lineup.startingPlayers
        if (players.isEmpty()) return Shape(emptyList(), false)
        val k = players.indexOfFirst { roleOf(it.position) == 0 }.coerceAtLeast(0)
        val field = players.filterIndexed { i, _ -> i != k }
        val rows = arrayListOf(listOf(players[k]))
        val sizes = lineup.formation?.split("-", "–", ":", "/")?.mapNotNull { it.trim().toIntOrNull() }?.filter { it > 0 }.orEmpty()
        if (sizes.size > 1 && sizes.sum() == field.size) {
            var at = 0
            sizes.forEach { n ->
                rows += field.subList(at, at + n).toList()
                at += n
            }
            return Shape(rows, true)
        }
        val groups = field.groupBy { roleOf(it.position) }
        if (groups.isNotEmpty() && groups.keys.all { it in 1..3 }) (1..3).forEach { r -> groups[r]?.chunked(5)?.let { rows += it } }
        else rows += field.chunked(4)
        return Shape(rows, false)
    }

    fun lastName(full: String): String = full.trim().split(" ").lastOrNull { it.isNotBlank() } ?: full

    // ================================================================ események

    private fun norm(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    private fun same(name: String, p: LineupPlayer, all: List<LineupPlayer>): Boolean {
        val n = norm(name)
        if (n.isEmpty()) return false
        if (n == norm(p.name)) return true
        val last = norm(lastName(p.name))
        if (last.isEmpty() || norm(lastName(name)) != last) return false
        return all.count { norm(lastName(it.name)) == last } == 1 || name.trim().take(1).equals(p.name.trim().take(1), true)
    }

    private enum class Kind { GOAL, YELLOW, RED, SUB, NONE }

    private fun kindOf(e: MatchEvent): Kind {
        val t = e.type.lowercase(Locale.ROOT)
        val d = e.detail.orEmpty().lowercase(Locale.ROOT)
        return when {
            t.contains("sub") || t.contains("csere") -> Kind.SUB
            t.contains("own") || t.contains("öngól") || d.contains("own") -> Kind.NONE
            t.contains("red") || t.contains("piros") -> Kind.RED
            t.contains("sárga") || t.contains("yellow") -> Kind.YELLOW
            listOf("miss", "kihagy", "saved", "véd").any { d.contains(it) || t.contains(it) } -> Kind.NONE
            t.contains("gól") || t.contains("goal") || t.contains("penalty") || t.contains("tizenegyes") -> Kind.GOAL
            else -> Kind.NONE
        }
    }

    private fun belongs(e: MatchEvent, team: String, home: Boolean): Boolean {
        val t = norm(e.team)
        val n = norm(team)
        return when {
            t.isEmpty() -> true
            t == "home" -> home
            t == "away" -> !home
            else -> t.contains(n) || n.contains(t)
        }
    }

    enum class TagKind { GOLD, PLAIN, DARK, YELLOW, RED }

    /** Egy kis jelzés a játékos képén. */
    data class Tag(val text: String, val kind: TagKind)

    /** A csapat meccse: kire mi jutott, és ki van most a pályán. */
    class Side(val shape: Shape, val now: Shape, val tags: Map<LineupPlayer, List<Tag>>, val off: Set<LineupPlayer>, val subs: Int)

    private fun minute(e: MatchEvent): String = e.minute.trim().removeSuffix("'").let { if (it.isEmpty()) "" else "$it' " }

    fun side(lineup: MatchLineup, events: List<MatchEvent>, team: String, home: Boolean): Side {
        val shape = shape(lineup)
        val all = lineup.startingPlayers + lineup.substitutePlayers
        val mine = events.filter { kindOf(it) != Kind.NONE && belongs(it, team, home) }.sortedBy { minuteOrder(it.minute) }
        fun who(name: String?) = name?.let { n -> all.firstOrNull { same(n, it, all) } }
        val goals = LinkedHashMap<LineupPlayer, MutableList<MatchEvent>>()
        val other = LinkedHashMap<LineupPlayer, MutableList<Tag>>()
        val off = HashSet<LineupPlayer>()
        var rows = shape.rows
        var subs = 0
        mine.forEach { e ->
            val p = who(e.player)
            val q = who(e.assist)
            when (kindOf(e)) {
                Kind.GOAL -> if (p != null) goals.getOrPut(p) { ArrayList() } += e
                Kind.YELLOW -> if (p != null) other.getOrPut(p) { ArrayList() } += Tag("lap", TagKind.YELLOW)
                Kind.RED -> if (p != null) {
                    other.getOrPut(p) { ArrayList() }.add(0, Tag("piros", TagKind.RED))
                    off += p
                }
                Kind.SUB -> if (p != null && q != null && p != q) {
                    // A szolgáltató általában a lecseréltet írja előre; ha mégis a becserélt áll elöl, megfordítjuk
                    val field = rows.flatten()
                    val (out, inn) = if (p !in field && q in field) q to p else p to q
                    if (out in field && inn !in field) {
                        rows = rows.map { r -> r.map { if (it == out) inn else it } }
                        other.getOrPut(out) { ArrayList() } += Tag(minute(e) + "ki", TagKind.DARK)
                        other.getOrPut(inn) { ArrayList() } += Tag(minute(e) + "be", TagKind.PLAIN)
                        subs++
                    }
                }
                Kind.NONE -> Unit
            }
        }
        val tags = (goals.keys + other.keys).associateWith { p ->
            val g = goals[p].orEmpty()
            val goal = if (g.isEmpty()) emptyList() else listOf(Tag(if (g.size > 1) "${g.size} gól" else minute(g[0]) + "gól", TagKind.GOLD))
            (goal + other[p].orEmpty()).distinct().take(2)
        }
        return Side(shape, Shape(rows, shape.sure), tags, off, subs)
    }

    /** „45+2” → 4502, hogy a hosszabbítás a félidő végére kerüljön. */
    private fun minuteOrder(m: String): Int {
        val n = Regex("\\d+").findAll(m).map { it.value.toIntOrNull() ?: 0 }.toList()
        return (n.getOrElse(0) { 999 }) * 100 + n.getOrElse(1) { 0 }
    }

    // ================================================================ jelzések a szezonból

    fun one(v: Double): String = String.format(Locale.US, "%.1f", v).replace('.', ',')
    private fun two(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')

    fun ratingTag(s: LeaguePlayerStat?): Tag? = s?.rating?.takeIf { it > 0 }?.let { Tag(one(it), if (it >= 7.25) TagKind.GOLD else if (it >= 6.75) TagKind.PLAIN else TagKind.DARK) }

    fun goalTag(s: LeaguePlayerStat?): Tag? = s?.goals?.takeIf { it > 0 }?.let { Tag("$it gól", if (it >= 5) TagKind.GOLD else TagKind.PLAIN) }

    /** [most]: a csapat legtöbbet játszó tagjának percei. */
    fun timeTag(s: LeaguePlayerStat?, most: Int): Tag? {
        if (s == null || most < 270) return null
        val p = (s.minutes * 100.0 / most).roundToInt().coerceIn(0, 100)
        return Tag("$p%", if (p >= 85) TagKind.GOLD else if (p >= 60) TagKind.PLAIN else TagKind.DARK)
    }

    // ================================================================ párharcok

    /** Egy összevetés; a sávok hossza 0..1. */
    class Line(val label: String, val a: String, val b: String, val barA: Float, val barB: Float)

    /** [edge]: 1 a támadó, -1 a védekező van előnyben, 0 kiegyenlített. */
    class Duel(val zone: Zone, val a: LineupPlayer, val b: LineupPlayer, val lines: List<Line>, val edge: Int, val text: String)

    enum class Zone(val label: String) { LEFT("Bal szél"), BOX("Kapu előtt"), MIDDLE("Középen"), RIGHT("Jobb szél") }

    private fun per90(n: Int, s: LeaguePlayerStat) = n * 90.0 / s.minutes
    private fun share(part: Int, all: Int, min: Int) = if (all < min || part > all) null else part * 100.0 / all

    private fun line(label: String, a: Double, b: Double, show: (Double) -> String, low: Double = 0.0): Line {
        val top = maxOf(a, b, low + 0.01) - low
        return Line(label, show(a), show(b), ((a - low) / top).toFloat().coerceIn(0.04f, 1f), ((b - low) / top).toFloat().coerceIn(0.04f, 1f))
    }

    /**
     * Ki kivel kerül szembe, amikor az [attack] csapat támad. A sorok balról jobbra értendők a saját csapat szemszögéből,
     * ezért a bal szélső a másik csapat jobb oldali védőjével találkozik. Csak ismert felállásból és elég adatból számol.
     */
    fun duels(attack: Shape, defend: Shape, stat: (LineupPlayer) -> LeaguePlayerStat?): List<Duel> {
        if (!attack.sure || !defend.sure || attack.field.size < 2 || defend.field.size < 2) return emptyList()
        val known = { p: LineupPlayer -> stat(p)?.takeIf { it.minutes >= 180 } }
        val front = attack.field.last()
        val back = defend.field.first()
        val wide = attack.field.drop(1).lastOrNull { it.size >= 3 }
        fun centre(row: List<LineupPlayer>) = row.filterIndexed { i, _ -> ((i + 0.5) / row.size) in 0.26..0.74 }.ifEmpty { row }
        val striker = centre(front).maxByOrNull { (known(it)?.goals ?: -1) }
        val stopper = centre(back).maxByOrNull { known(it)?.minutes ?: -1 }
        val used = setOfNotNull(striker, wide?.first(), wide?.last())
        val maker = attack.field.drop(1).dropLast(1).flatMap { centre(it) }.filter { it !in used }.mapNotNull { p -> known(p)?.let { p to per90(it.keyPasses, it) } }.maxByOrNull { it.second }?.first
        val guard = defend.field.drop(1).dropLast(1).ifEmpty { defend.field.drop(1) }.flatMap { centre(it) }
            .mapNotNull { p -> known(p)?.let { p to per90(it.tackles + it.interceptions, it) } }.maxByOrNull { it.second }?.first
        return listOfNotNull(
            duel(Zone.LEFT, wide?.first(), back.last(), known), duel(Zone.BOX, striker, stopper, known),
            duel(Zone.MIDDLE, maker, guard, known), duel(Zone.RIGHT, wide?.last(), back.first(), known)
        )
    }

    private fun duel(zone: Zone, a: LineupPlayer?, b: LineupPlayer?, stat: (LineupPlayer) -> LeaguePlayerStat?): Duel? {
        val x = a?.let(stat) ?: return null
        val y = b?.let(stat) ?: return null
        val lines = ArrayList<Line>()
        val whole = { v: Double -> "${v.roundToInt()}" }
        val pct = { v: Double -> "${v.roundToInt()}%" }
        var edge = 0.0
        val ra = x.rating?.takeIf { it > 0 }
        val rb = y.rating?.takeIf { it > 0 }
        if (ra != null && rb != null) {
            lines += line("Értékelés", ra, rb, ::one, 5.0)
            edge += (ra - rb) / 0.4
        }
        val da = share(x.duelsWon, x.duelsTotal, 15)
        val db = share(y.duelsWon, y.duelsTotal, 15)
        if (da != null && db != null) {
            lines += line("Nyert párharc", da, db, pct)
            edge += (da - db) / 10
        }
        if (lines.isEmpty()) return null
        when (zone) {
            Zone.LEFT, Zone.RIGHT -> if (x.dribbleSuccess + y.tackles > 0) lines += line("Sikeres csel / szerelés", per90(x.dribbleSuccess, x), per90(y.tackles, y), ::one)
            Zone.BOX -> if (x.shotsOnTarget + y.interceptions > 0) lines += line("Kapura lövés / labdaszerzés", per90(x.shotsOnTarget, x), per90(y.interceptions, y), ::one)
            Zone.MIDDLE -> {
                if (x.keyPasses + y.keyPasses > 0) lines += line("Kulcspassz meccsenként", per90(x.keyPasses, x), per90(y.keyPasses, y), ::one)
                val pa = share(x.passSuccess, x.passAttempts, 40)
                val pb = share(y.passSuccess, y.passAttempts, 40)
                if (pa != null && pb != null) lines += line("Passzpontosság", pa, pb, pct)
            }
        }
        lines += line("Játszott perc", x.minutes.toDouble(), y.minutes.toDouble(), whole)
        val side = if (abs(edge) < 0.6) 0 else if (edge > 0) 1 else -1
        val na = lastName(a.name)
        val nb = lastName(b.name)
        val first = when (side) {
            0 -> "Kiegyenlített párharc: a számok alapján egyikük sincs egyértelmű előnyben."
            else -> "A számok alapján ${if (side > 0) na else nb} van előnyben."
        }
        val few = if (x.minutes * 2 < y.minutes) na to x.minutes else if (y.minutes * 2 < x.minutes) nb to y.minutes else null
        val second = when {
            few != null -> " ${few.first} viszont keveset játszott idén, csak ${few.second} percet, ezért az ő számai bizonytalanabbak."
                .let { if (side == 0 || (side > 0) != (few.first == na)) it.replace(" viszont", "") else it }
            zone == Zone.BOX && x.goals >= 5 -> " $na ${x.goals} gólnál jár a szezonban."
            else -> ""
        }
        return Duel(zone, a, b, lines, side, first + second)
    }

    // ================================================================ erőviszony

    /** A csapatrészek átlagos értékelése. A négysoros felállásnál (pl. 4-2-3-1) az elülső két sor a támadósor. */
    fun parts(home: Shape, away: Shape, stat: (LineupPlayer) -> LeaguePlayerStat?): List<Line> {
        fun split(s: Shape): List<List<LineupPlayer>>? {
            if (!s.sure || s.field.size < 2) return null
            val attack = if (s.field.size >= 4) 2 else 1
            return listOf(s.rows[0], s.field.first(), s.field.drop(1).dropLast(attack).flatten(), s.field.takeLast(attack).flatten())
        }
        val h = split(home) ?: return emptyList()
        val a = split(away) ?: return emptyList()
        fun avg(list: List<LineupPlayer>): Double? {
            val r = list.mapNotNull { p -> stat(p)?.takeIf { it.minutes >= 180 }?.rating?.takeIf { it > 0 } }
            return if (list.isEmpty() || r.size * 2 < list.size) null else r.average()
        }
        return listOf("Kapus", "Védelem", "Középpálya", "Támadósor").mapIndexedNotNull { i, n ->
            val x = avg(h[i])
            val y = avg(a[i])
            if (x == null || y == null) null else line(n, x, y, ::one, 5.0)
        }
    }

    class Missing(val home: Boolean, val name: String, val note: String, val weight: String, val percent: Int)

    fun missing(home: Boolean, out: List<MatchIntro.Absent>, squad: List<LeaguePlayerStat>, starters: List<LineupPlayer>): List<Missing> {
        val all = squad.sumOf { it.goals }
        val most = squad.maxOfOrNull { it.minutes } ?: 0
        return out.filter { o -> starters.none { same(o.full, it, starters) } }.map { o ->
            val s = squad.firstOrNull { norm(it.name) == norm(o.full) } ?: squad.filter { norm(lastName(it.name)) == norm(lastName(o.full)) && it.name.take(1).equals(o.full.take(1), true) }.singleOrNull()
            val pct = if (s == null || all < 8) 0 else (s.goals * 100.0 / all).roundToInt()
            Missing(
                home, o.name, listOf(roleName(s?.position), if (o.sure) "nem játszhat" else "kérdéses").filter { it.isNotEmpty() }.joinToString(", "),
                when {
                    pct >= 10 -> "a gólok $pct%-a"
                    s != null && most >= 270 && s.minutes * 10 >= most * 6 -> "alapember"
                    else -> ""
                },
                if (o.sure) pct else 0
            )
        }.sortedByDescending { it.percent * 10 + if (it.weight.isEmpty()) 0 else 1 }
    }

    class Scorer(val player: LineupPlayer, val home: Boolean, val per90: Double, val text: String)

    /** A pályán lévők közül a legtöbb gólt lövők 90 percre vetítve (legalább 270 perc és 2 gól után). */
    fun scorers(home: Shape, away: Shape, stat: (LineupPlayer) -> LeaguePlayerStat?): List<Scorer> =
        (home.rows.flatten().map { it to true } + away.rows.flatten().map { it to false }).mapNotNull { (p, h) ->
            val s = stat(p)?.takeIf { it.minutes >= 270 && it.goals >= 2 } ?: return@mapNotNull null
            per90(s.goals, s).let { Scorer(p, h, it, two(it)) }
        }.sortedByDescending { it.per90 }.take(6)

    /** Az Erőviszony oldal nyitó mondata(i). */
    fun summary(home: String, away: String, parts: List<Line>, gone: List<Missing>): String {
        val out = ArrayList<String>()
        val best = parts.maxByOrNull { abs(num(it.a) - num(it.b)) }
        if (best != null) {
            val d = num(best.a) - num(best.b)
            out += if (abs(d) < 0.2) "Kiegyenlített csapatok: egyik csapatrészben sincs nagy különbség."
            else "A legnagyobb különbség: ${best.label.lowercase()}, ${if (d > 0) home else away} javára (${best.a} – ${best.b})."
        }
        gone.filter { it.percent >= 20 }.maxByOrNull { it.percent }?.let { m ->
            out += "${if (m.home) home else away}: hiányzik ${m.name}, aki a csapat góljainak ${m.percent}%-át lőtte."
        }
        return out.joinToString(" ")
    }

    private fun num(s: String) = s.replace(',', '.').toDoubleOrNull() ?: 0.0

    /** Egy-két mondat a játékosról a kártyájára. */
    fun about(s: LeaguePlayerStat?, squad: List<LeaguePlayerStat>, rival: String?): String {
        val out = ArrayList<String>()
        if (s != null) {
            val all = squad.sumOf { it.goals }
            val most = squad.maxOfOrNull { it.minutes } ?: 0
            val pct = if (all < 8) 0 else (s.goals * 100.0 / all).roundToInt()
            if (pct >= 10) out += "A csapat góljainak $pct%-át ő lőtte."
            if (most >= 270) when {
                s.minutes * 10 >= most * 9 -> out += "Alapember, szinte mindig pályán van."
                s.minutes * 10 <= most * 4 -> out += "Idén keveset játszott."
            }
        }
        if (rival != null) out += "A felállás alapján $rival lesz vele szemben."
        return out.joinToString(" ")
    }
}
