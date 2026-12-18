package com.example.tippscores.domain

import com.example.tippscores.data.model.FormMatch
import com.example.tippscores.data.model.LeaguePlayerStat
import java.util.Locale

/** A Felvezető oldal mondatai és számai. Mindent a meccsadatokból számol, fordított szöveget nem használ. */
object MatchIntro {

    /** [sure]: biztosan kiesik; hamis: kérdéses. */
    class Absent(val full: String, val name: String, val sure: Boolean, val goals: Int = 0)

    /** Egy összehasonlító sor; [a] és [b]: a sáv hossza 0..1. */
    class Compare(val label: String, val home: String, val away: String, val a: Float, val b: Float)

    private val ABSENT = Regex("^(.*) \\((.*)\\)(?: – (.*))?$")
    private val BACK = Regex("\\b(returns?|returned|returning|is back|back in|back from|available again|recovered|fit again)\\b", RegexOption.IGNORE_CASE)
    private val DENIED = Regex("\\b(not|without|until|no|unlikely|misses|ruled out|won't|cannot)\\b", RegexOption.IGNORE_CASE)

    /** „J. Kimmich” → „Kimmich”, „V. van Dijk” → „van Dijk”. */
    fun shortName(full: String): String {
        val parts = full.trim().split(" ").filter { it.isNotEmpty() }
        return if (parts.size < 2) full.trim() else parts.drop(1).joinToString(" ")
    }

    private fun samePlayer(a: String, b: String): Boolean =
        shortName(a).equals(shortName(b), true) && a.trim().take(1).equals(b.trim().take(1), true)

    /** Igaz, ha a hírek szerint a játékos visszatérhet. Az eredeti (angol) szöveget nézi. */
    fun newsSaysBack(full: String, news: List<String>): Boolean {
        val name = shortName(full)
        if (name.length < 4) return false
        val who = Regex("(?<!\\p{L})" + Regex.escape(name) + "(?!\\p{L})", RegexOption.IGNORE_CASE)
        return news.any { text ->
            text.split(Regex("(?<=[.!?;])\\s+|,\\s+")).any { who.containsMatchIn(it) && BACK.containsMatchIn(it) && !DENIED.containsMatchIn(it) }
        }
    }

    /** A bajnokság játékosai közül egy csapaté: azonosító, ennek híján a legjobban (és egyértelműen) illő név szerint. */
    fun squad(players: List<LeaguePlayerStat>, team: String, teamId: String?): List<LeaguePlayerStat> {
        if (!teamId.isNullOrBlank()) players.filter { it.teamId == teamId }.let { if (it.isNotEmpty()) return it }
        val names = players.map { it.teamName }.distinct().map { it to Meetings.likeness(it, team) }.filter { it.second >= 3 }
        val top = names.maxOfOrNull { it.second } ?: return emptyList()
        val name = names.filter { it.second == top }.singleOrNull()?.first ?: return emptyList()
        return players.filter { it.teamName == name }
    }

    /** A hiányzók csapatonként: elöl a biztosan kiesők, azon belül a legtöbb gólt szerzők. */
    fun absents(
        lines: List<String>, home: String, away: String, news: List<String> = emptyList(),
        homePlayers: List<LeaguePlayerStat> = emptyList(), awayPlayers: List<LeaguePlayerStat> = emptyList()
    ): Pair<List<Absent>, List<Absent>> {
        val h = ArrayList<Absent>()
        val a = ArrayList<Absent>()
        lines.forEach { line ->
            val m = ABSENT.matchEntire(line.trim()) ?: return@forEach
            val full = m.groupValues[1].trim()
            val why = m.groupValues[3]
            val atHome = Meetings.isHome(m.groupValues[2], home, away) ?: return@forEach
            val sure = why.isNotBlank() && !why.contains("kérdéses") && !newsSaysBack(full, news)
            val goals = (if (atHome) homePlayers else awayPlayers).firstOrNull { samePlayer(it.name, full) }?.goals ?: 0
            (if (atHome) h else a).add(Absent(full, shortName(full), sure, goals))
        }
        val order = compareBy<Absent>({ if (it.sure) 0 else 1 }, { -it.goals })
        return h.distinctBy { it.full }.sortedWith(order) to a.distinctBy { it.full }.sortedWith(order)
    }

    /** „a Bayern”, „az Arsenal”, „az 1. FC Köln”. */
    fun the(name: String): String =
        (if (name.firstOrNull()?.lowercaseChar() in VOWELS || name.startsWith("1.") || name.startsWith("5")) "az " else "a ") + name

    private val VOWELS = "aáeéiíoóöőuúüű".toSet()

    /** 8 → „8-szor”. */
    fun times(n: Int): String = "$n-" + when (n % 10) {
        1, 2, 4, 7, 9 -> "szer"
        5 -> "ször"
        0 -> if (n == 10 || n == 40 || n == 50 || n == 70 || n == 90) "szer" else "szor"
        else -> "szor"
    }

    /** Az azonos eredmények száma a legfrissebb meccstől visszafelé. [form]: legfrissebb elöl. */
    fun run(form: List<FormMatch>): Pair<Char, Int>? =
        form.firstOrNull()?.let { f -> f.result to form.takeWhile { it.result == f.result }.size }

    /** Legfeljebb három mondat arról, mire érdemes figyelni. Üres, ha nincs elég adat. */
    fun sentences(
        home: String, away: String, meetings: List<Meetings.Meeting>, homeForm: List<FormMatch>, awayForm: List<FormMatch>,
        homeOut: List<Absent>, awayOut: List<Absent>, homePlayers: List<LeaguePlayerStat>, awayPlayers: List<LeaguePlayerStat>,
        /** Az idei év; az ennél öt évvel régebbi egymás elleni meccsekből már nem von le következtetést. 0: nem szűr. */
        thisYear: Int = 0
    ): List<String> {
        val out = ArrayList<String>()
        val fresh = meetings.filter { thisYear == 0 || Meetings.yearOf(it).let { y -> y == 0 || thisYear - y <= 5 } }
        if (fresh.size >= 3) {
            val n = fresh.size
            val w = fresh.count { it.home > it.away }
            val l = fresh.count { it.home < it.away }
            val d = n - w - l
            val start = "Az utolsó $n egymás elleni meccsből "
            out += start + when {
                w * 10 >= n * 6 -> "${times(w)} ${the(home)} nyert."
                l * 10 >= n * 6 -> "${times(l)} ${the(away)} nyert."
                d * 2 >= n -> "$d döntetlen lett."
                else -> "${times(w)} ${the(home)}, ${times(l)} ${the(away)} nyert."
            }
        }
        val hr = run(homeForm)
        val ar = run(awayForm)
        if (hr != null && ar != null && hr.first == ar.first && hr.first != 'D' && hr.second >= 2 && ar.second >= 2) {
            val (kind, verb) = if (hr.first == 'L') "vereségekkel" to "vesztett el" else "győzelmekkel" to "nyert meg"
            out += "Mindkét csapat $kind érkezik: ${the(home)} ${hr.second}, ${the(away)} ${ar.second} meccset $verb zsinórban."
        } else {
            val best = listOfNotNull(hr?.let { home to it }, ar?.let { away to it }).filter { it.second.first != 'D' && it.second.second >= 3 }
                .maxByOrNull { it.second.second }
            if (best != null) {
                out += the(best.first).replaceFirstChar { it.uppercase() } + " az utolsó ${best.second.second} meccsét " +
                    (if (best.second.first == 'W') "megnyerte." else "elvesztette.")
            }
        }
        fun striker(team: List<LeaguePlayerStat>, gone: List<Absent>): LeaguePlayerStat? {
            val top = team.maxByOrNull { it.goals }?.takeIf { it.goals >= 4 } ?: return null
            return top.takeIf { t -> gone.any { it.sure && samePlayer(it.full, t.name) } }
        }
        val hs = striker(homePlayers, homeOut)
        val aw = striker(awayPlayers, awayOut)
        if (hs != null) out += "Nem játszhat a hazaiak legjobb góllövője, ${shortName(hs.name)} (${hs.goals} gól)."
        if (aw != null) out += "Nem játszhat a vendégek legjobb góllövője, ${shortName(aw.name)} (${aw.goals} gól)."
        val all = homeForm + awayForm
        if (all.size >= 8) {
            val over = all.count { it.goalsFor + it.goalsAgainst >= 3 }
            if (over * 10 >= all.size * 7) out += "Sok gól várható: a két csapat utolsó ${all.size} meccséből $over meccsen volt legalább 3 gól."
            else if (over * 10 <= all.size * 3) out += "Kevés gól várható: a két csapat utolsó ${all.size} meccséből csak $over meccsen volt legalább 3 gól."
        }
        return out.take(3)
    }

    private fun one(v: Double) = String.format(Locale.US, "%.1f", v).replace('.', ',')

    /** [rows]: (hazai hely, vendég hely, csapatok száma) a tabellán, ha ismert. */
    fun compare(home: List<FormMatch>, away: List<FormMatch>, rows: Triple<Int, Int, Int>? = null): List<Compare> {
        val out = ArrayList<Compare>()
        if (rows != null && rows.third > 1) {
            fun len(p: Int) = ((rows.third - p + 1) / rows.third.toFloat()).coerceIn(0.03f, 1f)
            out += Compare("Hely a tabellán", "${rows.first}.", "${rows.second}.", len(rows.first), len(rows.second))
        }
        if (home.isEmpty() || away.isEmpty()) return out
        fun avg(label: String, f: (FormMatch) -> Int) {
            val a = home.sumOf(f).toDouble() / home.size
            val b = away.sumOf(f).toDouble() / away.size
            val top = maxOf(3.0, a, b)
            out += Compare(label, one(a), one(b), (a / top).toFloat(), (b / top).toFloat())
        }
        fun share(label: String, f: (FormMatch) -> Boolean) {
            val a = home.count(f)
            val b = away.count(f)
            out += Compare(label, "$a/${home.size}", "$b/${away.size}", a / home.size.toFloat(), b / away.size.toFloat())
        }
        avg("Lőtt gól meccsenként") { it.goalsFor }
        avg("Kapott gól meccsenként") { it.goalsAgainst }
        share("Legalább 3 gól volt") { it.goalsFor + it.goalsAgainst >= 3 }
        share("Mindkét csapat lőtt gólt") { it.goalsFor > 0 && it.goalsAgainst > 0 }
        return out
    }
}
