package com.example.tippscores.domain

import kotlin.math.exp
import kotlin.math.floor

/**
 * A fő piacokon (1X2, 2,5 gól, mindkét csapat gól) túli piacok és a fogadáskészítő.
 *
 * - Kétesélyes: "Hazai vagy döntetlen", "Vendég vagy döntetlen", "Hazai vagy vendég".
 * - Gólszám: "Gólszám 1,5" stb. "Több mint X,5" / "Kevesebb mint X,5" kimenetelekkel.
 * - Fogadáskészítő: több kimenetel EGY meccsről, egyetlen szelvény-lábként. A kimenetel szövege a részeket
 *   " + " jellel összefűzve tartalmazza (pl. "Hazai + Több mint 1,5"), így a kiértékelés a szövegből megy.
 *   Részek: 1X2, kétesélyes, BTTS, gólszám, csapatgól, páros/páratlan, nyerési különbség, szöglet- és lapszám.
 *
 * A neveket szándékosan nem tartalmazzák az "1X2", "Gólok" és "Mindkét" szavakat, hogy a régi, ezekre
 * építő funkciók ne értelmezzék félre az új piacokat.
 */
object BetMarkets {
    const val DOUBLE_CHANCE = "Kétesélyes"
    const val LINE_PREFIX = "Gólszám "

    /** Az első változatban "Gólvonal" volt a neve; a már mentett szelvények miatt még felismerjük. */
    const val LEGACY_LINE_PREFIX = "Gólvonal "
    const val BUILDER = "Fogadáskészítő"
    const val PART_SEP = " + "

    const val DC_HOME = "Hazai vagy döntetlen"
    const val DC_AWAY = "Vendég vagy döntetlen"
    const val DC_NO_DRAW = "Hazai vagy vendég"
    const val EVEN = "Páros gólszám"
    const val ODD = "Páratlan gólszám"
    const val HOME_BY_2 = "Hazai 2+ góllal nyer"
    const val AWAY_BY_2 = "Vendég 2+ góllal nyer"

    const val CORNER = "Szöglet"
    const val CARD = "Lap"

    /** Tippmix-szabály: egy fogadáskészítős fogadás 2–10 kimenetelt tartalmazhat. */
    const val MIN_PARTS = 2
    const val MAX_PARTS = 10

    /** Tippmix-szabály: egy szelvényen legfeljebb 4 fogadáskészítős meccs lehet. */
    const val MAX_BUILDER_LEGS = 4

    /** Önálló szöglet- és lapszám-piac (szorzót a felhasználó ad meg). */
    const val CORNER_MARKET = "Szögletek száma"
    const val CARD_MARKET = "Büntetőlapok"

    /** Önálló pontos végeredmény-piac (kimenetel: "2:1"; a szorzót a felhasználó adja meg). */
    const val CORRECT_MARKET = "Pontos végeredmény"

    /** Egyetlen szolgáltatói piac-kimenetel egyes tippként (a kimenetel egy részkód, pl. "Hazai szerez gólt"). */
    const val PART_SINGLE = "Egyedi piac"

    /**
     * Ázsiai (egész és negyed vonalas) hendikep és gólszám, valamint a döntetlennél pénzvisszaadás:
     * a kimenetel "Hazai -0,25", "Vendég +1", "Több mint 2,25" (félidőre "1. félidő: " előtaggal).
     * Visszajáró (push) vagy fél nyeremény / fél vesztés is lehet, ezért a kiértékelés [asianHalves]-szel megy.
     */
    const val ASIAN = "Ázsiai piac"

    const val HOME_SCORES = "Hazai szerez gólt"
    const val HOME_NO_SCORE = "Hazai nem szerez gólt"
    const val AWAY_SCORES = "Vendég szerez gólt"
    const val AWAY_NO_SCORE = "Vendég nem szerez gólt"
    const val HOME_WTN = "Hazai nyer kapott gól nélkül"
    const val AWAY_WTN = "Vendég nyer kapott gól nélkül"
    const val HOME_NOT_WTN = "Hazai nem nyer kapott gól nélkül"
    const val AWAY_NOT_WTN = "Vendég nem nyer kapott gól nélkül"
    const val HOME_EVEN = "Hazai páros gól"
    const val HOME_ODD = "Hazai páratlan gól"
    const val AWAY_EVEN = "Vendég páros gól"
    const val AWAY_ODD = "Vendég páratlan gól"

    fun teamExactPart(team: String, n: Int, plus: Boolean): String = "$team gólszám: $n" + if (plus) "+" else ""
    fun marginPart(team: String, n: Int, plus: Boolean): String = "$team pontosan $n" + (if (plus) "+" else "") + " góllal nyer"

    /** Az első változatban "Lapok száma" volt a neve; a már mentett szelvények miatt még felismerjük. */
    const val LEGACY_CARD_MARKET = "Lapok száma"

    private val LINE_RE = Regex("^(Több|Kevesebb) mint (\\d{1,2}),5$")
    private val TEAM_RE = Regex("^(Hazai|Vendég) gól: (Több|Kevesebb) mint (\\d),5$")
    private val COUNT_RE = Regex("^(Szöglet|Lap): (Több|Kevesebb) mint (\\d{1,2}),5$")
    private val TEAMCOUNT_RE = Regex("^(Hazai|Vendég) (szöglet|büntetőlap): (Több|Kevesebb) mint (\\d{1,2}),5$")
    private val HALF_RE = Regex("^([12])\\. félidő: (.+)$")
    private val HTFT_RE = Regex("^Félidő/végeredmény: (Hazai|Döntetlen|Vendég)/(Hazai|Döntetlen|Vendég)$")
    private val SCORE_RE = Regex("^Pontos eredmény: (\\d{1,2}):(\\d{1,2})$")
    private val TEAMEXACT_RE = Regex("^(Hazai|Vendég) gólszám: (\\d)(\\+?)$")
    private val MARGIN_RE = Regex("^(Hazai|Vendég) pontosan (\\d)(\\+?) góllal nyer$")
    private val EXACT_RE = Regex("^Pontos gólszám: (\\d)(\\+?)$")
    private val RANGE_RE = Regex("^Gólszám: (\\d)(?:-(\\d)|\\+) gól$")
    private val EURO_RE = Regex("^Európai hendikep ([+-]?\\d+): (Hazai|Döntetlen|Vendég)$")
    private val AHCP_RE = Regex("^(Hazai|Vendég) ([+-]?\\d+(?:,\\d+)?)$")
    private val ATOT_RE = Regex("^(Több|Kevesebb) mint (\\d{1,2}(?:,\\d+)?)$")

    fun isLineMarket(market: String): Boolean =
        market.startsWith(LINE_PREFIX) || market.startsWith(LEGACY_LINE_PREFIX)

    fun isCardMarket(market: String): Boolean = market == CARD_MARKET || market == LEGACY_CARD_MARKET

    fun isCountMarket(market: String): Boolean = market == CORNER_MARKET || isCardMarket(market)

    fun isExtra(market: String): Boolean =
        market == DOUBLE_CHANCE || isLineMarket(market) || market == BUILDER || isCountMarket(market) || market == CORRECT_MARKET || market == PART_SINGLE || market == ASIAN

    fun exactPart(goals: Int): String = "Pontos gólszám: " + if (goals >= 4) "4+" else goals.toString()

    /** Gólszám sávban: „Gólszám: 2-3 gól”; [to] nélkül „Gólszám: 6+ gól”. */
    fun rangePart(from: Int, to: Int?): String = "Gólszám: $from" + (if (to == null) "+" else "-$to") + " gól"

    /** A Tippmix négy gólsávja. */
    val RANGES: List<String> = listOf(rangePart(0, 1), rangePart(2, 3), rangePart(4, 5), rangePart(6, null))

    fun halfPart(half: Int, inner: String): String = "$half. félidő: $inner"
    fun htftPart(ht: String, ft: String): String = "Félidő/végeredmény: $ht/$ft"

    /** Félidős rész: csak egyes tippként (a félidei állás kézi vagy szolgáltatói adat). */
    fun isHalfPart(part: String): Boolean = HALF_RE.matches(part) || HTFT_RE.matches(part)

    fun scorePart(h: Int, a: Int): String = "Pontos eredmény: $h:$a"

    /** Az önálló szöglet-/lappiac kimenetele ("Több mint 9,5") a részként használt alakra. */
    fun countMarketPart(market: String, outcome: String): String =
        (if (market == CORNER_MARKET) CORNER else CARD) + ": " + outcome

    /** Rövid kategória-név egy részhez (statisztikához). */
    fun kindOf(part: String): String = MoreMarkets.kindOf(part) ?: when {
        part == "Hazai" || part == "Döntetlen" || part == "Vendég" -> "1X2"
        part == DC_HOME || part == DC_AWAY || part == DC_NO_DRAW -> "Kétesélyes"
        part == "Igen" || part == "Nem" -> "Mindkét csapat gól"
        part == EVEN || part == ODD -> "Páros/páratlan"
        part == HOME_BY_2 || part == AWAY_BY_2 -> "Nyerési különbség"
        EURO_RE.matches(part) -> "Európai hendikep"
        EXACT_RE.matches(part) -> "Pontos gólszám"
        RANGE_RE.matches(part) -> "Gólszám"
        SCORE_RE.matches(part) -> "Pontos eredmény"
        HALF_RE.matches(part) -> "Félidő"
        HTFT_RE.matches(part) -> "Félidő/végeredmény"
        part == HOME_SCORES || part == HOME_NO_SCORE || part == AWAY_SCORES || part == AWAY_NO_SCORE -> "Gólszerzés"
        part == HOME_WTN || part == AWAY_WTN || part == HOME_NOT_WTN || part == AWAY_NOT_WTN -> "Kapott gól nélküli győzelem"
        part == HOME_EVEN || part == HOME_ODD || part == AWAY_EVEN || part == AWAY_ODD -> "Csapat páros/páratlan"
        TEAMEXACT_RE.matches(part) -> "Csapat gólszáma"
        MARGIN_RE.matches(part) -> "Nyerési különbség"
        TEAM_RE.matches(part) -> "Csapatgól"
        LINE_RE.matches(part) -> "Gólszám"
        TEAMCOUNT_RE.matches(part) -> if (part.contains("szöglet")) "Csapat szöglet" else "Csapat büntetőlap"
        part.startsWith("$CORNER:") -> "Szöglet"
        part.startsWith("$CARD:") -> "Lap"
        else -> "Egyéb"
    }

    fun countPart(kind: String, over: Boolean, line: Double): String =
        kind + ": " + (if (over) "Több mint " else "Kevesebb mint ") +
            String.format(java.util.Locale.US, "%.1f", line).replace('.', ',')

    /** Szöglet-/lapszám rész: [unit] 'T' = a meccs összesen, 'H' = hazai csapat, 'A' = vendég csapat. */
    private class CountPartInfo(val kind: String, val unit: Char, val over: Boolean, val line: Double)

    private fun parseCountPart(part: String): CountPartInfo? {
        COUNT_RE.matchEntire(part)?.let { m ->
            return CountPartInfo(m.groupValues[1], 'T', m.groupValues[2] == "Több", m.groupValues[3].toInt() + 0.5)
        }
        TEAMCOUNT_RE.matchEntire(part)?.let { m ->
            val kind = if (m.groupValues[2] == "szöglet") CORNER else CARD
            val unit = if (m.groupValues[1] == "Hazai") 'H' else 'A'
            return CountPartInfo(kind, unit, m.groupValues[3] == "Több", m.groupValues[4].toInt() + 0.5)
        }
        return null
    }

    fun isCountPart(part: String): Boolean = parseCountPart(part) != null

    /** A szöglet-/lapszám rész jelenlegi értéke az élő rekordból; null, ha nem ilyen rész vagy nincs adat. */
    fun countValue(part: String, rec: com.example.tippscores.domain.MatchStatRecord?): Int? {
        val c = parseCountPart(part) ?: return MoreMarkets.now(part, rec)
        if (rec == null) return null
        return if (c.kind == CORNER) {
            when (c.unit) { 'T' -> rec.corners; 'H' -> rec.homeCorners; else -> rec.awayCorners }
        } else {
            when (c.unit) { 'T' -> rec.cards; 'H' -> rec.homeCards; else -> rec.awayCards }
        }
    }

    /** Igaz, ha a „kevesebb mint” rész vonalát az élő szám már átlépte (a számláló nem csökkenhet): elbukott. */
    private fun impossibleCount(part: String, rec: com.example.tippscores.domain.MatchStatRecord?): Boolean {
        val (over, line) = countOverLine(part) ?: return false
        if (over) return false
        val v = countValue(part, rec) ?: return false
        return v > line
    }

    /** A szöglet-/lapszám rész fajtája (CORNER / CARD) és egysége ('T', 'H', 'A'); null, ha nem ilyen rész. */
    fun countKindUnit(part: String): Pair<String, Char>? = parseCountPart(part)?.let { it.kind to it.unit }

    fun teamCountPart(team: String, kind: String, over: Boolean, line: Double): String =
        team + " " + (if (kind == CORNER) "szöglet" else "büntetőlap") + ": " +
            (if (over) "Több mint " else "Kevesebb mint ") +
            String.format(java.util.Locale.US, "%.1f", line).replace('.', ',')

    /** Igaz, ha a láb kiértékeléséhez szöglet- vagy lapadat is kell. */
    fun needsStats(market: String, outcome: String): Boolean =
        isCountMarket(market) || ((market == BUILDER || market == PART_SINGLE) && parts(outcome).any { isCountPart(it) || MoreMarkets.live(it) }) ||
            (market == PART_SINGLE && parts(outcome).any { isHalfPart(it) })

    /**
     * Igaz, ha a lezáráshoz a meccsrekord is kell: szöglet-/lapszám vagy félidei állás (félidős rész bármely
     * piacon, az ázsiai félidős kimenetelen is). Csak a lezárás használja, az élő számlálók nem.
     */
    fun needsRecord(market: String, outcome: String): Boolean =
        needsStats(market, outcome) ||
            ((market == BUILDER || market == PART_SINGLE || market == ASIAN) && parts(outcome).any { isHalfPart(it) || MoreMarkets.needsRecord(it) })

    /** Igaz, ha a lábban van olyan rész, amihez sehonnan nem jön adat: ezt a felhasználó zárja le. */
    fun byHand(market: String, outcome: String): Boolean = (market == BUILDER || market == PART_SINGLE) && parts(outcome).any { MoreMarkets.byHand(it) }

    /**
     * Egy önálló kimenetel (a fogadáskészítő egy része) kiértékelése; null, ha ismeretlen, vagy ha a
     * szöglet-/lapszámhoz nincs adat ([rec]).
     */
    fun partWins(part: String, h: Int, a: Int, rec: com.example.tippscores.domain.MatchStatRecord? = null): Boolean? {
        if (MoreMarkets.mine(part)) return MoreMarkets.wins(part, h, a, rec)
        HALF_RE.matchEntire(part)?.let { m ->
            val hh = rec?.htHome ?: return null
            val ha = rec.htAway ?: return null
            val first = m.groupValues[1] == "1"
            val x = if (first) hh else h - hh
            val y = if (first) ha else a - ha
            if (x < 0 || y < 0) return null
            return partWins(m.groupValues[2], x, y, null)
        }
        HTFT_RE.matchEntire(part)?.let { m ->
            val hh = rec?.htHome ?: return null
            val ha = rec.htAway ?: return null
            fun sym(x: Int, y: Int) = if (x > y) "Hazai" else if (x == y) "Döntetlen" else "Vendég"
            return sym(hh, ha) == m.groupValues[1] && sym(h, a) == m.groupValues[2]
        }
        EURO_RE.matchEntire(part)?.let { m ->
            val adj = h + m.groupValues[1].toInt()
            return when (m.groupValues[2]) {
                "Hazai" -> adj > a
                "Döntetlen" -> adj == a
                else -> adj < a
            }
        }
        when (part) {
            "Hazai" -> return h > a
            "Döntetlen" -> return h == a
            "Vendég" -> return h < a
            DC_HOME -> return h >= a
            DC_AWAY -> return a >= h
            DC_NO_DRAW -> return h != a
            "Igen" -> return h > 0 && a > 0
            "Nem" -> return !(h > 0 && a > 0)
            EVEN -> return (h + a) % 2 == 0
            ODD -> return (h + a) % 2 == 1
            HOME_BY_2 -> return h - a >= 2
            AWAY_BY_2 -> return a - h >= 2
            HOME_SCORES -> return h > 0
            HOME_NO_SCORE -> return h == 0
            AWAY_SCORES -> return a > 0
            AWAY_NO_SCORE -> return a == 0
            HOME_WTN -> return h > a && a == 0
            AWAY_WTN -> return a > h && h == 0
            HOME_NOT_WTN -> return !(h > a && a == 0)
            AWAY_NOT_WTN -> return !(a > h && h == 0)
            HOME_EVEN -> return h % 2 == 0
            HOME_ODD -> return h % 2 == 1
            AWAY_EVEN -> return a % 2 == 0
            AWAY_ODD -> return a % 2 == 1
        }
        TEAMEXACT_RE.matchEntire(part)?.let { m ->
            val n = m.groupValues[2].toInt()
            val g = if (m.groupValues[1] == "Hazai") h else a
            return if (m.groupValues[3] == "+") g >= n else g == n
        }
        MARGIN_RE.matchEntire(part)?.let { m ->
            val n = m.groupValues[2].toInt()
            val diff = if (m.groupValues[1] == "Hazai") h - a else a - h
            return if (m.groupValues[3] == "+") diff >= n else diff == n
        }
        LINE_RE.matchEntire(part)?.let { m ->
            val line = m.groupValues[2].toInt()
            val total = h + a
            return if (m.groupValues[1] == "Több") total > line else total <= line
        }
        TEAM_RE.matchEntire(part)?.let { m ->
            val line = m.groupValues[3].toInt()
            val goals = if (m.groupValues[1] == "Hazai") h else a
            return if (m.groupValues[2] == "Több") goals > line else goals <= line
        }
        SCORE_RE.matchEntire(part)?.let { m ->
            return h == m.groupValues[1].toInt() && a == m.groupValues[2].toInt()
        }
        RANGE_RE.matchEntire(part)?.let { m ->
            val to = m.groupValues[2].toIntOrNull()
            return h + a >= m.groupValues[1].toInt() && (to == null || h + a <= to)
        }
        EXACT_RE.matchEntire(part)?.let { m ->
            val n = m.groupValues[1].toInt()
            return if (m.groupValues[2] == "+") h + a >= n else h + a == n
        }
        parseCountPart(part)?.let { c ->
            val value: Int? = if (c.kind == CORNER) {
                when (c.unit) {
                    'T' -> rec?.corners
                    'H' -> rec?.homeCorners
                    else -> rec?.awayCorners
                }
            } else {
                when (c.unit) {
                    'T' -> rec?.cards
                    'H' -> rec?.homeCards
                    else -> rec?.awayCards
                }
            }
            if (value == null) return null
            return if (c.over) value > c.line else value < c.line
        }
        return null
    }

    /**
     * Az új piacok kiértékelése (a SlipStore.evaluate hívja); null, ha nem új piac, ismeretlen kimenetel,
     * vagy még hiányzik egy szöglet-/lapadat. Ha egy rész már biztosan elbukott, a fogadáskészítő az adatok
     * hiányában is elbukott.
     */
    fun evaluate(
        market: String,
        outcome: String,
        h: Int,
        a: Int,
        rec: com.example.tippscores.domain.MatchStatRecord? = null
    ): Boolean? {
        if (market == BUILDER) {
            var unknown = false
            for (part in outcome.split(PART_SEP)) {
                // Hendikep vagy egész vonal részként: csak a tiszta nyerés és vesztés dönthető el, a visszajáró tét nem
                val r = partWins(part, h, a, rec) ?: asianHalves(part, h, a, rec)?.let { l -> if (l.all { it > 0 }) true else if (l.all { it < 0 }) false else null }
                if (r == null) unknown = true else if (!r) return false
            }
            return if (unknown) null else true
        }
        if (market == ASIAN) {
            // Élő / közelítő állás: nyerő (van nyerő fél és nincs vesztő), vesztő, vagy null (push: visszajár)
            val hv = asianHalves(outcome, h, a, rec) ?: return null
            return when {
                hv.any { it > 0 } && hv.none { it < 0 } -> true
                hv.any { it < 0 } && hv.none { it > 0 } -> false
                else -> null
            }
        }
        if (market == DOUBLE_CHANCE || isLineMarket(market)) return partWins(outcome, h, a)
        if (isCountMarket(market)) return partWins(countMarketPart(market, outcome), h, a, rec)
        if (market == CORRECT_MARKET) return partWins("Pontos eredmény: $outcome", h, a)
        if (market == PART_SINGLE) return partWins(outcome, h, a, rec)
        return null
    }

    /** Az ázsiai vonal felosztása: a negyedes vonal (±0,25, ±0,75…) két szomszédos vonalra esik szét. */
    private fun splitLine(line: Double): List<Double> {
        val q = Math.round(line * 4).toInt()
        return if (q % 2 != 0) listOf((q - 1) / 4.0, (q + 1) / 4.0) else listOf(q / 4.0)
    }

    private fun signOf(d: Double): Int = if (d > 1e-9) 1 else if (d < -1e-9) -1 else 0

    /**
     * Az ázsiai kimenetel részeinek eredménye: 1 = nyer, 0 = visszajár (push), -1 = veszít. Egy elem egész vagy
     * fél-egész vonalnál, két elem negyed vonalnál (a tét fele-fele). Félidős kimenetelhez [rec] félidei állása kell.
     * Null, ha a kimenetel nem ismert vagy hiányzik az adat.
     */
    fun asianHalves(outcome: String, h: Int, a: Int, rec: com.example.tippscores.domain.MatchStatRecord? = null): List<Int>? {
        var o = outcome
        var gh = h
        var ga = a
        HALF_RE.matchEntire(o)?.let { m ->
            val hh = rec?.htHome ?: return null
            val ha = rec.htAway ?: return null
            val first = m.groupValues[1] == "1"
            gh = if (first) hh else h - hh
            ga = if (first) ha else a - ha
            if (gh < 0 || ga < 0) return null
            o = m.groupValues[2]
        }
        AHCP_RE.matchEntire(o)?.let { m ->
            val line = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
            val diff = if (m.groupValues[1] == "Hazai") gh - ga else ga - gh
            return splitLine(line).map { signOf(diff + it) }
        }
        ATOT_RE.matchEntire(o)?.let { m ->
            val line = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
            val total = gh + ga
            val over = m.groupValues[1] == "Több"
            return splitLine(line).map { signOf(if (over) total - it else it - total) }
        }
        return null
    }

    fun parts(outcome: String): List<String> = outcome.split(PART_SEP)

    private fun isGoalPart(part: String): Boolean = partWins(part, 0, 0) != null

    /** Olvasható szöveg a szelvényre (csapatnevekkel). */
    fun describe(outcome: String, home: String, away: String): String =
        parts(outcome).joinToString(", ") { p -> describePart(p, home, away) }

    fun describePart(p: String, home: String, away: String): String {
        MoreMarkets.describe(p, home, away)?.let { return it }
        TEAM_RE.matchEntire(p)?.let { m ->
            val team = if (m.groupValues[1] == "Hazai") home else away
            val dir = if (m.groupValues[2] == "Több") "több mint" else "legfeljebb"
            return "$team gólja: $dir ${m.groupValues[3]},5"
        }
        TEAMCOUNT_RE.matchEntire(p)?.let { m ->
            val team = if (m.groupValues[1] == "Hazai") home else away
            val what = if (m.groupValues[2] == "szöglet") "szögletei" else "büntetőpontjai"
            val dir = if (m.groupValues[3] == "Több") "több mint" else "kevesebb mint"
            return "$team $what: $dir ${m.groupValues[4]},5"
        }
        return when (p) {
            "Hazai" -> "$home nyer"
            "Vendég" -> "$away nyer"
            DC_HOME -> "$home vagy döntetlen"
            DC_AWAY -> "$away vagy döntetlen"
            DC_NO_DRAW -> "$home vagy $away nyer"
            HOME_BY_2 -> "$home 2+ góllal nyer"
            AWAY_BY_2 -> "$away 2+ góllal nyer"
            "Igen" -> "Mindkét csapat szerez gólt"
            "Nem" -> "Nem szerez mindkét csapat gólt"
            else -> when {
                HALF_RE.matches(p) -> HALF_RE.matchEntire(p)!!.let { m ->
                    m.groupValues[1] + ". félidő: " + describePart(m.groupValues[2], home, away)
                }
                p.startsWith("Hazai ") && !p.startsWith("Hazai vagy") -> home + p.removePrefix("Hazai")
                p.startsWith("Vendég ") && !p.startsWith("Vendég vagy") -> away + p.removePrefix("Vendég")
                else -> p
            }
        }
    }

    // ------------------------------------------------------------------
    // Élő állás
    // ------------------------------------------------------------------

    /** Igaz, ha a gólalapú rész az adott állásból már semmilyen folytatással nem teljesülhet. */
    private fun impossible(part: String, h: Int, a: Int): Boolean {
        if (!isGoalPart(part)) return false
        for (i in 0..12) for (j in 0..12) {
            if (partWins(part, h + i, a + j) == true) return false
        }
        return true
    }

    /** Azok a részek, amelyek az adott állásból már nem teljesülhetnek (olvasható szöveggel). */
    fun impossibleParts(outcome: String, h: Int, a: Int, home: String, away: String): List<String> =
        parts(outcome).filter { impossible(it, h, a) }.map { describePart(it, home, away) }

    fun anyImpossible(outcome: String, h: Int, a: Int, rec: com.example.tippscores.domain.MatchStatRecord? = null): Boolean =
        parts(outcome).any { impossible(it, h, a) || impossibleCount(it, rec) }

    /**
     * „Mi kell még": soronként ✓ (most teljesül / biztosan teljesült), … (még teljesülhet), ✗ (már nem teljesülhet),
     * ? (nincs élő adat). Szöglet-/lapszámnál zárójelben a jelenlegi szám, ha van élő adat ([rec]).
     */
    fun needText(
        outcome: String,
        h: Int,
        a: Int,
        home: String,
        away: String,
        rec: com.example.tippscores.domain.MatchStatRecord? = null
    ): String =
        parts(outcome).joinToString(" · ") { p ->
            val info = countOverLine(p)
            val cv = if (info != null) countValue(p, rec) else null
            val sym = when {
                info != null -> when {
                    cv == null -> "?"
                    impossibleCount(p, rec) -> "✗"
                    info.first && partWins(p, h, a, rec) == true -> "✓"
                    else -> "…"
                }
                !isGoalPart(p) -> if (partWins(p, h, a, rec) == null) "?" else "…"
                impossible(p, h, a) -> "✗"
                partWins(p, h, a) == true -> "✓"
                else -> "…"
            }
            sym + " " + describePart(p, home, away) + (if (cv != null) " (jelenleg $cv)" else "")
        }

    /**
     * Egy bővebb darabszám (les, szabálytalanság, kaput eltaláló lövés, félidős szöglet és lap) átlaga és szórása a becsléshez;
     * a nagy bajnokságok kerekített meccsátlagai. Null, amihez nincs jó átlag.
     */
    fun countOf(part: String): LivePitch.Count? {
        val c = MoreMarkets.line(part) ?: return null
        val (mean, spread) = when (c.kind) {
            MoreMarkets.Kind.FOUL -> 22.0 to 1.2
            MoreMarkets.Kind.OFFSIDE -> 3.6 to 1.25
            MoreMarkets.Kind.ON_TARGET -> 8.6 to 1.2
            MoreMarkets.Kind.CORNER -> (Counts.DEFAULT.corners ?: return null).total to CountModel.CORNER_DISPERSION
            MoreMarkets.Kind.CARD -> (Counts.DEFAULT.cards ?: return null).total to CountModel.CARD_DISPERSION
            else -> return null
        }
        return LivePitch.Count(mean / (if (c.team != null) 2 else 1) / (if (c.half != null) 2 else 1), spread, true)
    }

    /** A szöglet-/lapszám rész iránya és vonala: (több mint?, vonal); null, ha nem ilyen rész. */
    fun countOverLine(part: String): Pair<Boolean, Double>? = parseCountPart(part)?.let { it.over to it.line } ?: MoreMarkets.line(part)?.let { it.over to it.line }

    /**
     * Élő esély a szöglet-/lapszám részekre: az eddigi szám ([rec]) + a hátralévő idő várható darabszáma.
     * A várható végső szám az általános átlag és az eddigi tempó keveréke (a meccs haladtával a tempó súlya nő).
     * Null, ha valamelyik részhez nincs élő adat.
     */
    private fun liveCountsProbability(
        parts: List<String>,
        rec: com.example.tippscores.domain.MatchStatRecord,
        minute: Int
    ): Double? {
        val prior = Counts.DEFAULT
        val min = minute.coerceIn(0, 90)
        val remFrac = maxOf(90 - min, 2) / 90.0
        val w = minOf(min, 60) / 90.0
        var p = 1.0
        // Les, szabálytalanság, kaput eltaláló lövés, és bármi félidőre
        val more = parts.filter { parseCountPart(it) == null }.groupBy { it.substringBeforeLast(": ") }
        for ((_, list) in more) {
            val c = MoreMarkets.line(list.first()) ?: return null
            val v = countValue(list.first(), rec) ?: return null
            val e = countOf(list.first()) ?: return null
            // A félidőre szóló tippnél csak a saját félidejének ideje számít
            val long = if (c.half == null) 90.0 else 45.0
            val gone = (if (c.half == 2) min - 45 else min).toDouble().coerceIn(0.0, long)
            val over = c.half == 1 && min > 45
            val share = minOf(gone / long, 0.67)
            val full = (1 - share) * e.prior + share * (if (gone >= 10) v * long / gone else e.prior)
            val mean = if (over) 0.0 else (full * maxOf(long - gone, 2.0) / long).coerceAtLeast(0.05)
            fun above(line: Double): Double = if (line < v) 1.0 else CountModel.over(mean, line - v, e.dispersion)
            val lines = list.map { MoreMarkets.line(it) ?: return null }
            val top = lines.filter { !it.over }.minOfOrNull { it.line }?.let(::above) ?: 0.0
            val low = lines.filter { it.over }.maxOfOrNull { it.line }?.let(::above) ?: 1.0
            p *= (low - top).coerceIn(0.0, 1.0)
        }
        val groups = parts.mapNotNull { part -> parseCountPart(part)?.let { it to part } }.groupBy { it.first.kind to it.first.unit }
        for ((key, list) in groups) {
            val v = countValue(list.first().second, rec) ?: return null
            val e = (if (key.first == CORNER) prior.corners else prior.cards) ?: return null
            val priorMean = when (key.second) { 'T' -> e.total; 'H' -> e.home; else -> e.away }
            val pace = if (min >= 10) v * 90.0 / min else priorMean
            val full = (1 - w) * priorMean + w * pace
            val rm = (full * remFrac).coerceAtLeast(0.05)
            val disp = if (key.first == CORNER) CountModel.CORNER_DISPERSION else CountModel.CARD_DISPERSION
            fun overT(line: Double): Double {
                val t = line - v
                return if (t < 0) 1.0 else CountModel.over(rm, t, disp)
            }
            var lower: Double? = null
            var upper: Double? = null
            for ((c, _) in list) {
                if (c.over) { if (lower == null || c.line > lower) lower = c.line }
                else { if (upper == null || c.line < upper) upper = c.line }
            }
            val lo = lower
            val up = upper
            p *= when {
                lo != null && up != null -> if (up <= lo) 0.0 else (overT(lo) - overT(up)).coerceIn(0.0, 1.0)
                lo != null -> overT(lo)
                up != null -> (1.0 - overT(up)).coerceIn(0.0, 1.0)
                else -> 1.0
            }
        }
        return p
    }

    /**
     * A fogadáskészítő élő esélye a hátralévő várható gólokból. Szöglet-/lapszám résznél az élő számlálóból
     * ([rec], [minute]) is számol; ha az hiányzik, vagy más típusú rész (félidős stb.) van benne, null.
     */
    fun liveProbability(
        outcome: String,
        h: Int,
        a: Int,
        remH: Double,
        remA: Double,
        rec: com.example.tippscores.domain.MatchStatRecord? = null,
        minute: Int? = null
    ): Double? {
        val parts = parts(outcome)
        val goalParts = parts.filter { isGoalPart(it) }
        val countParts = parts.filter { isCountPart(it) || MoreMarkets.line(it) != null }
        if (goalParts.size + countParts.size != parts.size) return null

        var pc = 1.0
        if (countParts.isNotEmpty()) {
            if (rec == null || minute == null) return null
            pc = liveCountsProbability(countParts, rec, minute) ?: return null
        }
        var pg = 1.0
        if (goalParts.isNotEmpty()) {
            val g = scoreGrid(remH, remA)
            var sum = 0.0
            for (i in 0 until N) for (j in 0 until N) {
                if (goalParts.all { partWins(it, h + i, a + j) == true }) sum += g[i][j]
            }
            pg = sum
        }
        return (pg * pc).coerceIn(0.0, 1.0)
    }

    // ------------------------------------------------------------------
    // Poisson-modell a közös esélyhez
    // ------------------------------------------------------------------

    private const val N = 12

    private fun poisson(lambda: Double): DoubleArray {
        val out = DoubleArray(N)
        var p = exp(-lambda)
        out[0] = p
        for (k in 1 until N) {
            p *= lambda / k
            out[k] = p
        }
        return out
    }

    /** A (h, a) végeredmények valószínűségei a két csapat várható góljából (a farok eldobva, normalizálva). */
    fun scoreGrid(lh: Double, la: Double): Array<DoubleArray> {
        val ph = poisson(lh.coerceIn(0.05, 6.0))
        val pa = poisson(la.coerceIn(0.05, 6.0))
        var sum = 0.0
        val g = Array(N) { i -> DoubleArray(N) { j -> (ph[i] * pa[j]).also { sum += it } } }
        if (sum > 0) for (i in 0 until N) for (j in 0 until N) g[i][j] /= sum
        return g
    }

    /** A szöglet- és lapszám várható értéke (null: nincs elég letöltött adat a bajnokságról). */
    class Counts(
        val corners: CountExpectation?,
        val cards: CountExpectation?,
        /** Igaz, ha nincs letöltött statisztika, és általános átlagokkal számolunk. */
        val fallback: Boolean = false
    ) {
        companion object {
            /** Általános átlagok (szöglet ~10, büntetőpont ~4 meccsenként), ha nincs bajnoki statisztika. */
            val DEFAULT = Counts(
                corners = CountExpectation(home = 5.4, away = 4.6, sample = 0),
                cards = CountExpectation(home = 1.9, away = 2.1, sample = 0),
                fallback = true
            )
        }
    }

    /** Egy fajta és egység (pl. a meccs összes szöglete) részeinek együttes esélye; a vonalak tartományt alkotnak. */
    private fun countProbability(infos: List<CountPartInfo>, mean: Double, dispersion: Double): Double {
        var lower: Double? = null
        var upper: Double? = null
        for (c in infos) {
            if (c.over) {
                if (lower == null || c.line > lower) lower = c.line
            } else {
                if (upper == null || c.line < upper) upper = c.line
            }
        }
        val lo = lower
        val up = upper
        return when {
            lo != null && up != null -> {
                if (up <= lo) 0.0
                else (CountModel.over(mean, lo, dispersion) - CountModel.over(mean, up, dispersion)).coerceIn(0.0, 1.0)
            }
            lo != null -> CountModel.over(mean, lo, dispersion)
            up != null -> (1.0 - CountModel.over(mean, up, dispersion)).coerceIn(0.0, 1.0)
            else -> 1.0
        }
    }

    /**
     * Annak az esélye, hogy az összes rész egyszerre teljesül. A gólalapú részek közös eloszlásból jönnek
     * (a korreláció benne van); a szöglet- és lapszám a gólokkal és egymással függetlennek tekintett közelítés.
     */
    fun jointProbability(parts: List<String>, grid: Array<DoubleArray>, counts: Counts? = null): Double {
        val goalParts = parts.filter { isGoalPart(it) }

        var p = 1.0
        if (goalParts.isNotEmpty()) {
            var s = 0.0
            for (i in 0 until N) for (j in 0 until N) {
                if (goalParts.all { partWins(it, i, j) == true }) s += grid[i][j]
            }
            p *= s
        }
        // Szöglet/lap: fajtánként és egységenként (összesen / hazai / vendég) függetlennek vett eloszlás
        val countInfos = parts.mapNotNull { parseCountPart(it) }
        if (countInfos.isNotEmpty()) {
            for ((key, list) in countInfos.groupBy { it.kind to it.unit }) {
                val e = (if (key.first == CORNER) counts?.corners else counts?.cards) ?: return 0.0
                val mean = when (key.second) {
                    'T' -> e.total
                    'H' -> e.home
                    else -> e.away
                }
                val disp = if (key.first == CORNER) CountModel.CORNER_DISPERSION else CountModel.CARD_DISPERSION
                p *= countProbability(list, mean, disp)
            }
        }
        return p.coerceIn(0.0, 1.0)
    }

    fun jointProbability(parts: List<String>, lh: Double, la: Double, counts: Counts? = null): Double =
        jointProbability(parts, scoreGrid(lh, la), counts)

    /** Van-e egyáltalán olyan kimenetel, amely mindegyik résznek megfelel (pl. Hazai + Vendég: nincs). */
    fun feasible(parts: List<String>): Boolean {
        val goalParts = parts.filter { isGoalPart(it) }
        if (goalParts.isNotEmpty()) {
            var ok = false
            for (i in 0 until N) {
                for (j in 0 until N) {
                    if (goalParts.all { partWins(it, i, j) == true }) {
                        ok = true
                        break
                    }
                }
                if (ok) break
            }
            if (!ok) return false
        }
        val countInfos = parts.mapNotNull { parseCountPart(it) }
        for ((_, list) in countInfos.groupBy { it.kind to it.unit }) {
            var lower: Double? = null
            var upper: Double? = null
            for (c in list) {
                if (c.over) {
                    if (lower == null || c.line > lower) lower = c.line
                } else {
                    if (upper == null || c.line < upper) upper = c.line
                }
            }
            val lo = lower
            val up = upper
            if (lo != null && up != null && up <= lo) return false
        }
        return true
    }

    /** Egyetlen rész esélye (pl. önálló szöglet-/lappiachoz), a szöglet-/lapszám várható értékéből. */
    fun partProbability(part: String, counts: Counts?): Double =
        jointProbability(listOf(part), scoreGrid(1.4, 1.1), counts)

    /** A modell becslése az új piacok kimeneteleire a várható gólokból; null, ha nem új piac. */
    fun modelProbability(market: String, outcome: String, lh: Double, la: Double): Double? {
        if (!isExtra(market)) return null
        val parts = parts(outcome)
        if (parts.any { !isGoalPart(it) }) return null
        return jointProbability(parts, lh, la)
    }

    // ------------------------------------------------------------------
    // Csak a modell által árazott részek (szorzó nélkül) a fogadáskészítőhöz
    // ------------------------------------------------------------------

    class ModelOption(val part: String, val probability: Double)

    /** [splitByDirection]: a "Több" és a "Kevesebb" oldalból is választható egy-egy (tartomány képzéséhez). */
    class ModelMarket(val title: String, val options: List<ModelOption>, val splitByDirection: Boolean)

    /** A középső vonalak a várható érték körül (x,5-ösek, legalább 0,5). */
    fun countLines(mean: Double): List<Double> {
        val base = floor(mean) + 0.5
        return listOf(-2.0, -1.0, 0.0, 1.0, 2.0).map { base + it }.filter { it >= 0.5 }
    }

    fun modelMarkets(lh: Double, la: Double, counts: Counts?): List<ModelMarket> {
        val grid = scoreGrid(lh, la)
        fun opt(part: String) = ModelOption(part, jointProbability(listOf(part), grid, counts))
        val out = ArrayList<ModelMarket>()

        fun teamMarket(team: String, title: String) {
            val list = ArrayList<ModelOption>()
            for (line in listOf(0, 1, 2)) {
                list += opt("$team gól: Több mint $line,5")
                list += opt("$team gól: Kevesebb mint $line,5")
            }
            out += ModelMarket(title, list, true)
        }
        teamMarket("Hazai", "Hazai csapat gólja")
        teamMarket("Vendég", "Vendég csapat gólja")
        out += ModelMarket("Páros / páratlan gólszám", listOf(opt(EVEN), opt(ODD)), false)
        out += ModelMarket("Nyerési különbség", listOf(opt(HOME_BY_2), opt(AWAY_BY_2)), false)
        out += ModelMarket("Pontos gólszám", (0..4).map { opt(exactPart(it)) }, false)
        // Pontos végeredmény (Tippmix-szerű): a 12 legvalószínűbb eredmény a modell szerint
        val scores = ArrayList<Triple<Int, Int, Double>>()
        for (i in 0 until N) for (j in 0 until N) scores += Triple(i, j, grid[i][j])
        val top = scores.sortedByDescending { it.third }.take(12)
            .sortedWith(compareBy({ it.first }, { it.second }))
        out += ModelMarket("Pontos végeredmény (modell)", top.map { opt(scorePart(it.first, it.second)) }, false)

        counts?.corners?.let { e ->
            val list = ArrayList<ModelOption>()
            countLines(e.total).forEach { line ->
                list += opt(countPart(CORNER, true, line))
                list += opt(countPart(CORNER, false, line))
            }
            out += ModelMarket("Szögletek száma (modell, várható %.1f)".format(java.util.Locale.US, e.total).replace('.', ','), list, true)
            listOf("Hazai" to e.home, "Vendég" to e.away).forEach { (team, mean) ->
                val tl = ArrayList<ModelOption>()
                countLines(mean).forEach { line ->
                    tl += opt(teamCountPart(team, CORNER, true, line))
                    tl += opt(teamCountPart(team, CORNER, false, line))
                }
                out += ModelMarket("$team csapat szögletei (modell, várható %.1f)".format(java.util.Locale.US, mean).replace('.', ','), tl, true)
            }
        }
        counts?.cards?.let { e ->
            val list = ArrayList<ModelOption>()
            countLines(e.total).forEach { line ->
                list += opt(countPart(CARD, true, line))
                list += opt(countPart(CARD, false, line))
            }
            out += ModelMarket("Büntetőlapok (modell, várható %.1f)".format(java.util.Locale.US, e.total).replace('.', ','), list, true)
            listOf("Hazai" to e.home, "Vendég" to e.away).forEach { (team, mean) ->
                val tl = ArrayList<ModelOption>()
                countLines(mean).forEach { line ->
                    tl += opt(teamCountPart(team, CARD, true, line))
                    tl += opt(teamCountPart(team, CARD, false, line))
                }
                out += ModelMarket("$team csapat büntetőlapjai (modell, várható %.1f)".format(java.util.Locale.US, mean).replace('.', ','), tl, true)
            }
        }
        return out
    }

    // ------------------------------------------------------------------
    // Javasolt kombók
    // ------------------------------------------------------------------

    /** Egy választható rész a javaslathoz: [group] azonos csoportból nem kerülhet két rész egy kombóba. */
    class SuggestOption(val group: String, val part: String)

    class Suggestion(val parts: List<String>, val probability: Double)

    /**
     * A leginkább kiegyensúlyozott 2–3 részes kombók: a közös esély 25–55% között (becsült szorzó kb. 1,7–3,7),
     * a leglogikusabbak (legvalószínűbbek) elöl; a felesleges részt (amely a többiből következik) kihagyja.
     */
    fun suggestions(
        options: List<SuggestOption>,
        lh: Double,
        la: Double,
        counts: Counts? = null,
        limit: Int = 5,
        budgetMs: Long = 700
    ): List<Suggestion> {
        val grid = scoreGrid(lh, la)
        val found = ArrayList<Suggestion>()
        // Időkeret: sok választható rész esetén sem tarthat sokáig a javaslatok keresése
        val deadline = System.nanoTime() + budgetMs * 1_000_000L

        fun accept(parts: List<String>, p: Double) {
            if (p < 0.25 || p > 0.55) return
            // Felesleges rész: elhagyva ugyanennyi lenne az esély
            for (k in parts.indices) {
                val without = parts.filterIndexed { i, _ -> i != k }
                if (jointProbability(without, grid, counts) - p < 1e-9) return
            }
            found += Suggestion(parts, p)
        }

        for (i in options.indices) for (j in i + 1 until options.size) {
            if (System.nanoTime() > deadline) break
            if (options[i].group == options[j].group) continue
            val pair = listOf(options[i].part, options[j].part)
            if (!feasible(pair)) continue
            val pp = jointProbability(pair, grid, counts)
            // A három részes kombó esélye nem lehet nagyobb a két részesnél: gyorsítás
            if (pp < 0.25) continue
            accept(pair, pp)
            for (k in j + 1 until options.size) {
                if (options[k].group == options[i].group || options[k].group == options[j].group) continue
                val triple = pair + options[k].part
                if (!feasible(triple)) continue
                accept(triple, jointProbability(triple, grid, counts))
            }
        }
        return found.sortedByDescending { it.probability }.take(limit)
    }

    // ------------------------------------------------------------------
    // Illesztés és szorzóbecslés
    // ------------------------------------------------------------------

    /** Várható gólok illesztése a piac valószínűségeihez (ha nincs tabella a modellhez). */
    fun fitLambdas(pHome: Double, pDraw: Double, pAway: Double, pOver25: Double?): Pair<Double, Double> {
        var best = 1.45 to 1.15
        var bestErr = Double.MAX_VALUE
        var lh = 0.2
        while (lh <= 3.5) {
            var la = 0.2
            while (la <= 3.5) {
                val g = scoreGrid(lh, la)
                var h = 0.0
                var d = 0.0
                var a = 0.0
                var o = 0.0
                for (i in 0 until N) for (j in 0 until N) {
                    val v = g[i][j]
                    if (i > j) h += v else if (i == j) d += v else a += v
                    if (i + j >= 3) o += v
                }
                var e = sq(h - pHome) + sq(d - pDraw) + sq(a - pAway) + 0.002 * sq(lh + la - 2.6)
                if (pOver25 != null) e += sq(o - pOver25)
                if (e < bestErr) {
                    bestErr = e
                    best = lh to la
                }
                la += 0.1
            }
            lh += 0.1
        }
        return best
    }

    private fun sq(x: Double) = x * x

    /**
     * Becsült fogadáskészítő-szorzó a közös esélyből, kb. 8% árréssel. Csak tájékoztató: a fogadóiroda valós
     * szorzóját a felhasználó írja be.
     */
    fun estimatedOdd(probability: Double, margin: Double = 0.08): Double {
        if (probability <= 0.0) return 1.01
        val o = (1.0 - margin) / probability
        return (Math.round(o * 100.0) / 100.0).coerceIn(1.01, 1000.0)
    }
}
