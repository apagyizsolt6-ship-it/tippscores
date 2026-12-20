package com.example.tippscores.domain

import com.example.tippscores.domain.MoreMarkets.Kind

/**
 * A TippmixPro és a Tippmix piacneveinek értelmezése: a szelvényen álló piacból és kimenetelből az app részei lesznek.
 * Több rész azt jelenti, hogy mindnek be kell jönnie.
 */
object MarketText {
    private val UNSURE = emptyList<String>()
    private val TIMES = Regex("(\\d{1,3})\\s*:\\s*(\\d{2})\\s*[-–—]\\s*(\\d{1,3})\\s*:\\s*(\\d{2})")
    private val TIME = Regex("(\\d{1,3})\\s*:\\s*(\\d{2})")
    private val HALF_END = Regex("[-–—]?\\s*([12])\\s*\\.?\\s*f[eé]lid[oőóöò0]\\s*$", RegexOption.IGNORE_CASE)
    private val NOISE = Regex("[-–—]\\s*(?:Rendes\\s+j\\S+|Szuper\\s+odds)|Korai\\s+kifizet\\S*|0\\s*:\\s*0\\s*-?\\s*s\\s+d\\S+\\s+a\\s+t\\S+\\s+visszaj\\S+|\\(?Csodacser\\S*", RegexOption.IGNORE_CASE)
    private val AND = Regex("\\s+(?:és|es|&)\\s+|\\s*\\+\\s*", RegexOption.IGNORE_CASE)
    private val OR = Regex("\\s+vagy\\s+", RegexOption.IGNORE_CASE)
    private val NUMBER = Regex("([+\\-–−]?)\\s?(\\d{1,2})(?:\\s?[.,]\\s?(\\d{1,2}))?(?!\\d)")

    /** A piac neve a fölösleges toldalékok nélkül. */
    fun plain(market: String): String = market.replace(NOISE, " ").replace(Regex("\\s+"), " ").trim().trim('-', '–', '—', ' ')

    /**
     * Null: ez nem ennek az olvasónak a dolga (az alap piacokat a [SlipReader] érti). Üres lista: a piac ismert, de a
     * kimenetel nem olvasható biztosan, ezért rá kell kérdezni.
     */
    fun parts(market: String, outcome: String, home: String, away: String): List<String>? = Reading(market, outcome.trim(), home, away).go()

    private class Reading(val source: String, val outcome: String, val home: String, val away: String) {
        val named = plain(source)
        val half = HALF_END.find(named)?.groupValues?.get(1)?.toInt()
        val body = named.replace(HALF_END, "").trim().trimEnd('-', '–', '—', ' ', '?')
        val m = SlipReader.squash(body)
        val o = SlipReader.squash(outcome)
        val yes = o == "igen" || o == "lgen" || o == "1gen" || o == "lgen1"
        val no = o == "nem"

        fun has(vararg keys: String) = keys.any { SlipReader.near(m, it, if (it.length < 8) 0 else minOf(3, it.length / 8)) }
        fun hand() = listOf(MoreMarkets.hand(listOf(named, outcome).filter { it.isNotEmpty() }.joinToString(": ")))
        fun side(s: String): String? = SlipReader.side(SlipReader.squash(s), s, home, away)
        fun club(s: String): String? = side(s)?.takeIf { it != "Döntetlen" }
        fun wrap(p: String) = if (half != null) BetMarkets.halfPart(half, p) else p
        fun one(p: String?): List<String> = if (p == null) UNSURE else listOf(p)
        fun ask(y: List<String>, n: List<String>): List<String> = if (yes) y else if (no) n else UNSURE

        /** A piac neve előtt álló csapat („Arsenal szögletszám”): null, ha nincs, üres szöveg, ha van ott valami, de nem ismerhető fel. */
        fun lead(vararg keys: String): String? {
            val w = body.split(' ')
            val at = w.indices.firstOrNull { i -> keys.any { k -> SlipReader.near(SlipReader.squash(w[i]), k, if (k.length < 6) 0 else 1) } } ?: return null
            val text = w.take(at).joinToString(" ").trim(' ', ':')
            if (text.count { it.isLetter() } < 2) return null
            return club(text) ?: ""
        }

        /** Csapatról szóló igen-nem piac: a csapat a kimenetelben is állhat, vagy a piac elején igennel és nemmel. */
        fun who(vararg keys: String): Pair<String, Boolean>? = if (yes || no) lead(*keys)?.takeIf { it.isNotEmpty() }?.let { it to yes } else club(outcome)?.let { it to true }

        fun other(t: String) = if (t == "Hazai") "Vendég" else "Hazai"
        fun scores(t: String) = if (t == "Hazai") BetMarkets.HOME_SCORES else BetMarkets.AWAY_SCORES
        fun blank(t: String) = if (t == "Hazai") BetMarkets.HOME_NO_SCORE else BetMarkets.AWAY_NO_SCORE
        fun toNil(t: String, won: Boolean = true) = if (t == "Hazai") (if (won) BetMarkets.HOME_WTN else BetMarkets.HOME_NOT_WTN) else if (won) BetMarkets.AWAY_WTN else BetMarkets.AWAY_NOT_WTN
        fun h(n: Int, p: String) = BetMarkets.halfPart(n, p)
        fun line(market: String, out: String) = SlipReader.overUnder(market, out)?.takeIf { it.endsWith(",5") }
        fun nobody() = o.startsWith("nincs") || o.startsWith("egyiksem") || o.startsWith("nemleszgol") || o == "senki"

        fun go(): List<String>? {
            if (has("hosszabbitas")) return hand()
            if (has("adottidoszakasz", "adottidopont")) return window()
            return player() ?: whichTeam() ?: whole() ?: both() ?: either() ?: joined() ?: handicap() ?: counted() ?: goals()
        }

        // ---------------------------------------------------------- percek

        fun window(): List<String> {
            if (has("szoglet", "buntetolap")) return hand()
            val t = TIMES.find(body) ?: TIMES.find(outcome)
            val at = if (t == null) TIME.find(body) ?: TIME.find(outcome) else null
            val (from, to) = when {
                t != null -> t.groupValues[1].toInt() + 1 to t.groupValues[3].toInt() + (if (t.groupValues[4].toInt() > 0) 1 else 0)
                at != null && has("elott") -> 1 to at.groupValues[1].toInt()
                at != null && has("utan") -> at.groupValues[1].toInt() + 1 to 90
                else -> return hand()
            }
            if (from > to || to > 90) return hand()
            val out = outcome.replace(TIMES, " ").replace(TIME, " ").trim(' ', ':', '?', '(', ')')
            val key = SlipReader.squash(out)
            val on = if (key == "igen" || key == "lgen") true else if (key == "nem") false else null
            val before = body.split(Regex("\\s+az?\\s+adott", RegexOption.IGNORE_CASE)).first()
            val inner = when {
                has("mindketcsapat") -> on?.let { if (it) "Igen" else "Nem" }
                has("ketesely") -> SlipReader.double(key, out, home, away)
                has("eredmenye") -> side(out)
                has("golszam") -> line(before, out)?.let { l -> lead("golszam").let { if (it == null) l else if (it.isEmpty()) null else "$it gól: $l" } }
                has("leszgol") -> on?.let { if (it) "Több mint 0,5" else "Kevesebb mint 0,5" }
                has("szerezgolt") -> lead("szerez")?.takeIf { it.isNotEmpty() }?.let { c -> on?.let { if (it) scores(c) else blank(c) } }
                else -> return hand()
            }
            return one(inner?.let { "$from-$to. perc: $it" })
        }

        // ---------------------------------------------------------- játékosok

        fun named(lead: String): List<String> = if (outcome.count { it.isLetter() } < 3 || yes || no) UNSURE else listOf(lead + ": " + outcome.trim(' ', ':', '?').replace(" + ", " "))

        fun player(): List<String>? {
            // Összevont piac: a részeit a [joined] külön olvassa be
            if (body.contains('+')) return null
            if (has("fejesgolt") || has("16oson", "tizenhatoson") || has("fejesgol")) return hand()
            if (has("szerezgoltvagygolpasszt")) return named("Gól vagy gólpassz")
            if (has("golpasszt")) return named("Gólpassz")
            if (has("kiszerzi")) {
                val c = lead("ki")
                if (nobody()) return if (has("utolsogol")) listOf("Utolsó gól: nincs") else listOf("1. gól: nincs")
                if (c == "") return UNSURE
                return named(if (has("utolsogol")) (if (c != null) "$c utolsó gólszerző" else "Utolsó gólszerző") else if (c != null) "$c első gólszerző" else "Első gólszerző")
            }
            Regex("^([23])vagytobbgolt").find(m)?.let { return named("Gólszerző (${it.groupValues[1]}+)") }
            if (m.length <= 13 && SlipReader.near(m, "szerezgolt", 1) || has("golszerzo") && !has("golszerzesi")) return named(wrap("Gólszerző"))
            if (has("buntetolapotkap") && !has("mindketcsapat")) return named("Lapot kap")
            // „Amad Diallo: Több, mint 0,5”: ilyen játékosonkénti adat nincs, csak csapatra
            if (m.contains("lesekszama") || has("elkovetettszabalytalansag", "golszerzesikiserletekszama", "passzok", "szerelesek", "vedesek")) {
                val c = club(body.split(Regex("\\s+(?:elk\\S+|lesek|kaput|kapura)\\s", RegexOption.IGNORE_CASE)).first())
                if (c == null || has("kapuratarto", "passzok", "szerelesek", "vedesek")) return hand()
                val ou = line(body, outcome) ?: return UNSURE
                return listOf(MoreMarkets.count(if (m.contains("lesekszama")) Kind.OFFSIDE else if (has("kaputeltalalo")) Kind.ON_TARGET else Kind.FOUL, c, half) + ": " + ou)
            }
            return null
        }

        // ---------------------------------------------------------- melyik csapat, melyik félidő

        fun whichTeam(): List<String>? {
            if (has("melyikfelidoben")) {
                val corner = has("szoglet")
                val out = outcome.split(AND)
                val last = out.last()
                val n = Regex("([12])\\s*\\.?\\s*f", RegexOption.IGNORE_CASE).find(last)?.groupValues?.get(1)
                val end = if (n != null) "$n. félidő" else if (SlipReader.squash(last).let { SlipReader.near(it, "dontetlen", 1) || it.startsWith("egyenlo") || it.startsWith("ugyanannyi") }) "egyenlő" else return UNSURE
                if (has("mindketcsapat")) {
                    val b = SlipReader.squash(out.first())
                    return if (out.size != 2 || (b != "igen" && b != "nem")) UNSURE else listOf(if (b == "igen") "Igen" else "Nem", "Több gól: $end")
                }
                val c = lead("melyik")
                if (c == "") return UNSURE
                return if (corner) (if (c == null) listOf("Több szöglet: $end") else hand()) else listOf((if (c == null) "Több gól" else "Több ${c.lowercase()} gól") + ": $end")
            }
            if (has("kierelelos", "eleloszor") && has("gol")) {
                val n = Regex("(\\d)\\s*g[oó]l", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1) ?: return UNSURE
                return one((if (nobody()) "egyik sem" else club(outcome))?.let { "Elsőként $n gól: $it" })
            }
            if (!has("melyikcsapat")) return null
            if (has("szogletet") && !has("tobbszogletet")) return hand()
            if (has("tobbszogletet", "kaputeltalalo")) {
                val k = if (has("kaputeltalalo")) Kind.ON_TARGET else Kind.CORNER
                return one(side(outcome)?.let { wrap("Több ${k.team}: " + if (it == "Döntetlen") "egyenlő" else it) })
            }
            if (has("elsobuntetolap")) return one(club(outcome)?.let { "Első lap: $it" })
            if (!has("szerzi")) return hand()
            if (has("utolsogol")) return one((if (nobody()) "nincs" else club(outcome))?.let { "Utolsó gól: $it" })
            val n = Regex("(\\d)\\s*\\.\\s*g[oó]l", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1) ?: if (has("elsogol")) "1" else return UNSURE
            if (body.contains('+')) {
                val out = outcome.split(AND)
                val a = side(out.first())
                val b = out.getOrNull(1)?.substringAfter(':')?.let { club(it) }
                return if (out.size != 2 || a == null || b == null) UNSURE else listOf(wrap(a), wrap("$n. gól: $b"))
            }
            return one((if (nobody()) "nincs" else club(outcome))?.let { wrap("$n. gól: $it") })
        }

        // ---------------------------------------------------------- a meccs egésze, félidők

        fun whole(): List<String>? {
            if (has("megnyerimindketfelid")) {
                val out = outcome.split(AND)
                val goal = if (out.size == 2) line(body, out[1]) ?: return UNSURE else null
                val (c, on) = (if (goal != null) club(out[0])?.let { it to true } else who("megnyeri")) ?: return UNSURE
                val list = listOf(h(1, c), h(2, c))
                if (has("0ranyer", "oranyer")) return if (on) list + toNil(c) else listOf(MoreMarkets.any(*(nots(list) + toNil(c, false)).toTypedArray()))
                return if (on) list + listOfNotNull(goal) else listOf(MoreMarkets.any(*nots(list).toTypedArray()))
            }
            if (has("legalabbegyfelid")) return who("nyer")?.let { (c, on) -> if (on) listOf(MoreMarkets.any(h(1, c), h(2, c))) else nots(listOf(h(1, c), h(2, c))) } ?: UNSURE
            if (has("0ranyeri", "oranyeri") || m == "0ranyer") return who("0ra", "0", "ora")?.let { (c, on) -> listOf(wrap(toNil(c, on))) } ?: UNSURE
            if (has("nemkapgolt", "kapottgolnelkul")) return who("nem", "kapott")?.let { (c, on) -> listOf(wrap(if (on) blank(other(c)) else scores(other(c)))) } ?: UNSURE
            if (has("hatranybolnyer")) return who("hatranybol")?.let { (c, on) -> listOf("Fordít: $c" + if (on) "" else " nem") } ?: UNSURE
            if (has("egymastkoveto")) return if (m.contains("2egymast")) who("szerez")?.let { (c, on) -> listOf("Két gól zsinórban: $c" + if (on) "" else " nem") } ?: UNSURE else hand()
            if (has("mindketfelidobenleszgol")) return ask(listOf(h(1, "Több mint 0,5"), h(2, "Több mint 0,5")), listOf(MoreMarkets.any(h(1, "Kevesebb mint 0,5"), h(2, "Kevesebb mint 0,5"))))
            if (has("mindketfelidobenszerez")) return who("mindket")?.let { (c, on) -> if (on) listOf(h(1, scores(c)), h(2, scores(c))) else listOf(MoreMarkets.any(h(1, blank(c)), h(2, blank(c)))) } ?: UNSURE
            val out11 = m.contains("11es") || m.contains("tizenegyes")
            if (has("leszkiallitas") && out11) return ask(listOf("Kiállítás: lesz", "Tizenegyes: lesz"), listOf(MoreMarkets.any("Kiállítás: nem lesz", "Tizenegyes: nem lesz")))
            if (has("leszkiallitas")) return ask(listOf("Kiállítás: lesz"), listOf("Kiállítás: nem lesz"))
            if (m.contains("lesz") && out11) return ask(listOf("Tizenegyes: lesz"), listOf("Tizenegyes: nem lesz"))
            if (has("leszongol")) return ask(listOf("Öngól: lesz"), listOf("Öngól: nem lesz"))
            if (has("megszerzesenekmodja")) return one(listOf("Lövés", "Fejes", "Büntető", "Öngól", "Szabadrúgás", "Nem lesz gól").firstOrNull { SlipReader.near(o, SlipReader.squash(it), 1) }?.let { "1. gól módja: $it" })
            if (Regex("^\\d\\.?\\s*g[oó]l\\b.*perc", RegexOption.IGNORE_CASE).containsMatchIn(body) || has("mikorszerzi")) return hand()
            if (has("hanycsapatszerez")) return when (o.take(1)) {
                "0" -> listOf(wrap(BetMarkets.exactPart(0)))
                "1" -> listOf(wrap("Nem"), wrap("Több mint 0,5"))
                "2" -> listOf(wrap("Igen"))
                else -> UNSURE
            }
            if (has("felsoroltak")) {
                val all = Regex("(\\d{1,2})\\s*[-:–]\\s*(\\d{1,2})").findAll(outcome).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }.toList()
                val c = side(outcome.replace(Regex("[\\d:,–-]+"), " ").trim())
                if (all.isEmpty() || c == null || all.any { (x, y) -> x < y }) return UNSURE
                val list = all.map { (x, y) -> if (c == "Vendég") BetMarkets.scorePart(y, x) else BetMarkets.scorePart(x, y) }
                return listOf(if (list.size == 1) list[0] else MoreMarkets.any(*list.toTypedArray()))
            }
            if (has("nyerteskulonbseg", "gyozelemkulonbseg", "nyeresikulonbseg")) {
                if (SlipReader.near(o, "dontetlenkiveve", 2)) return listOf("Döntetlen", "Több mint 0,5")
                if (o.startsWith("00") || nobody()) return listOf(BetMarkets.scorePart(0, 0))
                val n = Regex("(\\d)\\s*(\\+|vagy t\\S+)?", RegexOption.IGNORE_CASE).find(outcome) ?: return UNSURE
                val c = club(outcome.replace(n.value, " ").replace(Regex("g[oó]l\\S*|nyer\\S*", RegexOption.IGNORE_CASE), " ").trim(' ', '(', ')', ':', '-')) ?: return UNSURE
                return listOf(BetMarkets.marginPart(c, n.groupValues[1].toInt(), n.groupValues[2].isNotEmpty()))
            }
            return null
        }

        /** „1. félidő: Hazai” ellentéte: „1. félidő: Vendég vagy döntetlen”. */
        fun nots(list: List<String>) = list.map { if (it.endsWith("Hazai")) it.removeSuffix("Hazai") + BetMarkets.DC_AWAY else it.removeSuffix("Vendég") + BetMarkets.DC_HOME }

        // ---------------------------------------------------------- mindkét csapat

        fun both(): List<String>? {
            if (!has("mindketcsapat")) return null
            if (has("legalabb2", "legalabbketto")) return if (!has("szerez")) hand() else
                ask(listOf("Hazai gól: Több mint 1,5", "Vendég gól: Több mint 1,5"), listOf(MoreMarkets.any("Hazai gól: Kevesebb mint 1,5", "Vendég gól: Kevesebb mint 1,5")))
            val card = if (has("piroslap")) Kind.RED else if (has("buntetolapot")) Kind.CARD else null
            if (card != null) {
                val both = listOf("Hazai", "Vendég").map { MoreMarkets.count(card, it, half) }
                return ask(both.map { "$it: Több mint 0,5" }, listOf(MoreMarkets.any(*both.map { "$it: Kevesebb mint 0,5" }.toTypedArray())))
            }
            if (Regex("1\\D{0,2}f\\S+\\s*/\\s*2\\D{0,2}f", RegexOption.IGNORE_CASE).containsMatchIn(body)) {
                if (yes) return listOf(h(1, "Igen"), h(2, "Igen"))
                val p = outcome.split("/").map { SlipReader.squash(it) }
                return if (p.size == 2 && p.all { it == "igen" || it == "nem" }) p.mapIndexed { i, s -> h(i + 1, if (s == "igen") "Igen" else "Nem") } else UNSURE
            }
            if (Regex("vagy\\s+t[oö]bb", RegexOption.IGNORE_CASE).containsMatchIn(body)) {
                val l = SlipReader.lineOf(body)?.takeIf { it.endsWith(",5") } ?: return UNSURE
                return ask(listOf(wrap(MoreMarkets.any("Igen", "Több mint $l"))), listOf(wrap("Nem"), wrap("Kevesebb mint $l")))
            }
            return null
        }

        /** „Játékrész eredménye vagy …”, „Félidő eredménye vagy végeredmény”. */
        fun either(): List<String>? {
            if (has("felidoeredmenyevagyvegeredmeny")) return one(side(outcome)?.let { MoreMarkets.any(h(1, it), it) })
            if (!has("jatekreszeredmenyevagy")) return null
            val p = outcome.split(OR)
            if (p.size != 2) return UNSURE
            val a = side(p[0]) ?: return UNSURE
            val k = SlipReader.squash(p[1])
            val b = (if (k == "igen") "Igen" else if (k == "nem") "Nem" else line(body, p[1])) ?: return UNSURE
            return listOf(wrap(MoreMarkets.any(a, b)))
        }

        /** „Kétesély + Gólszám 1,5 - 1. félidő”: a félidő mindkét felére vonatkozik. */
        fun joined(): List<String>? {
            val a = body.split(Regex("\\s*\\+\\s*")).filter { it.isNotBlank() }
            if (a.size < 2) return null
            // „1. félidő 1X2 + Gólszám”: itt nem egyértelmű, melyik részre vonatkozik a félidő
            if (half == null && has("felido")) return UNSURE
            val b = outcome.split(AND)
            if (a.size != b.size) return UNSURE
            val end = if (half != null) " - $half. félidő" else ""
            val all = a.zip(b).map { (x, y) -> SlipReader.tips(x + end, y, home, away) }.flatten()
            return if (all.any { it.part == null }) UNSURE else all.map { it.part!! }
        }

        // ---------------------------------------------------------- hendikep

        fun handicap(): List<String>? {
            if (!has("hendikep", "handicap")) return null
            val corner = has("szoglet")
            if (!corner && has("buntetolap", "lapszam")) return hand()
            val text = outcome.replace('−', '-').replace('–', '-')
            // Papíron: „Hendikep 0:1”
            val goal = Regex("(\\d)\\s*:\\s*(\\d)").find(body) ?: Regex("(\\d)\\s*:\\s*(\\d)").find(text)
            val asian = has("azsiai")
            val k = if (corner) Kind.CORNER.total + " hendikep" else "Európai hendikep"
            fun signed(v: Int) = if (v > 0) "+$v" else "$v"
            if (goal != null && !asian) {
                val n = goal.groupValues[1].toInt() - goal.groupValues[2].toInt()
                return one(side(text.replace(goal.value, " ").trim(' ', '(', ')', '-', ':'))?.let { wrap("$k ${signed(n)}: $it") })
            }
            val nums = NUMBER.findAll(text).toList()
            val num = nums.lastOrNull { it.groupValues[1].isNotEmpty() } ?: nums.lastOrNull { it.groupValues[2] == "0" } ?: return UNSURE
            val minus = num.groupValues[1] == "-"
            val whole = num.groupValues[2].toInt()
            val frac = num.groupValues[3]
            val rest = text.removeRange(num.range).replace(Regex("[()]"), " ").trim(' ', '-', ':')
            if (asian || frac.isNotEmpty()) {
                val c = club(rest) ?: return UNSURE
                val sign = if (minus) "-" else if (whole == 0 && frac.trimEnd('0').isEmpty()) "" else "+"
                val v = sign + whole + (if (frac.trimEnd('0').isEmpty()) "" else "," + frac.trimEnd('0'))
                if (corner) return if (frac.trimEnd('0') == "5") listOf(wrap("$k: $c $v")) else hand()
                return listOf(wrap("$c $v"))
            }
            val n = if (minus) -whole else whole
            if (SlipReader.near(SlipReader.squash(rest), "dontetlen", 1)) {
                val c = club(rest.replace(Regex("^\\s*D\\S+\\s*[-–—]?\\s*", RegexOption.IGNORE_CASE), "")) ?: return UNSURE
                return listOf(wrap("$k ${signed(if (c == "Hazai") n else -n)}: Döntetlen"))
            }
            val c = club(rest) ?: return UNSURE
            return listOf(wrap("$k ${signed(if (c == "Hazai") n else -n)}: $c"))
        }

        // ---------------------------------------------------------- darabszámok

        fun counted(): List<String>? {
            val (k, word) = when {
                has("piroslap") -> Kind.RED to "piros"
                has("szoglet") && has("buntetolap") -> return hand()
                has("szogletszam", "szogletekszama", "szogletek") -> Kind.CORNER to "szoglet"
                has("buntetolapszam", "buntetolapokszama", "buntetolap") || m == "lapszam" || m == "lapokszama" -> Kind.CARD to if (has("buntetolap")) "buntetolap" else "lap"
                has("szabalytalansagokszama", "szabalytalansag") -> Kind.FOUL to "szabalytalansag"
                SlipReader.near(m, "lesszam", 1) -> Kind.OFFSIDE to "lesszam"
                has("bedobasokszama", "bedobas") -> Kind.THROW to "bedobas"
                has("kirugasokszama", "kirugas") -> Kind.GOAL_KICK to "kirugas"
                has("kaputeltalalo") -> Kind.ON_TARGET to "kaput"
                else -> return null
            }
            val team = lead(word)
            if (team == "") return UNSURE
            val name = MoreMarkets.count(k, team, half)
            parity()?.let { return listOf("$name: " + if (it) "páros" else "páratlan") }
            SlipReader.overUnder(body, outcome)?.let { return if (it.endsWith(",5")) listOf("$name: $it") else hand() }
            return amount()?.let { (from, to) -> listOf("$name száma: $from" + if (to == null) "+" else if (to == from) "" else "-$to") } ?: UNSURE
        }

        fun parity(): Boolean? = if (SlipReader.near(o, "paratlan", 1)) false else if (o == "paros" || o == "par0s") true else null

        /** „8”, „6-8”, „15+”, „15 vagy több”: az alsó és a felső határ (null: nincs felső). */
        fun amount(): Pair<Int, Int?>? {
            val t = outcome.substringAfter(':').trim().replace(Regex("\\s*g[oó]l\\S*$", RegexOption.IGNORE_CASE), "")
            Regex("^(\\d{1,2})$").find(t)?.let { return it.groupValues[1].toInt().let { n -> n to n } }
            Regex("^(\\d{1,2})\\s*[-–—]\\s*(\\d{1,2})$").find(t)?.let { r -> return (r.groupValues[1].toInt() to r.groupValues[2].toInt()).takeIf { it.first < it.second } }
            return Regex("^(\\d{1,2})\\s*(?:\\+|vagy\\s+t\\S+)$", RegexOption.IGNORE_CASE).find(t)?.let { it.groupValues[1].toInt() to null }
        }

        fun goals(): List<String>? {
            if (!has("golszam", "golokszama", "osszesgol")) {
                if (half != null && has("visszajar", "visszafizet")) return one(club(outcome)?.let { wrap("$it 0") })
                return null
            }
            val team = lead("golszam", "golok", "osszes")
            if (team == "") return UNSURE
            parity()?.let { even ->
                return listOf(wrap(if (team == null) (if (even) BetMarkets.EVEN else BetMarkets.ODD) else if (team == "Hazai") (if (even) BetMarkets.HOME_EVEN else BetMarkets.HOME_ODD) else if (even) BetMarkets.AWAY_EVEN else BetMarkets.AWAY_ODD))
            }
            SlipReader.overUnder(body, outcome)?.let { ou ->
                val l = ou.replace(Regex(",0+$"), "").replace(Regex("(,\\d)0$"), "$1")
                if (team != null) return if (l.endsWith(",5")) listOf(wrap("$team gól: $l")) else hand()
                return listOf(wrap(l))
            }
            val (from, to) = amount() ?: return UNSURE
            if (from > 9 || (to ?: 0) > 9) return UNSURE
            if (to == null) return if (from == 0) UNSURE else listOf(wrap((if (team != null) "$team gól: " else "") + "Több mint ${from - 1},5"))
            if (team != null && from == to) return listOf(wrap(BetMarkets.teamExactPart(team, from, false)))
            if (team == null && from < to) return listOf(wrap(BetMarkets.rangePart(from, to)))
            if (team == null && from < 4) return listOf(wrap(BetMarkets.exactPart(from)))
            val lead = if (team != null) "$team gól: " else ""
            return listOfNotNull(if (from > 0) wrap(lead + "Több mint ${from - 1},5") else null, wrap(lead + "Kevesebb mint $to,5"))
        }
    }
}
