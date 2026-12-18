package com.example.tippscores.ui.components

import com.example.tippscores.data.repository.TippmixBook
import com.example.tippscores.domain.BetMarkets
import java.util.Locale

/** Egy sor a Tippmix-jegyen. [market]/[outcome] null: csak megjeleníthető, a szelvényre nem tehető. */
internal class TmTicketRow(
    val label: String,
    val market: String?,
    val outcome: String?,
    val tippmix: Double?,
    val pro: Double?
)

/** Egy Tippmix-jegy: cím, kategória (a szűrőhöz), címke és a sorok két iroda szorzóival. */
internal class TmTicket(
    val title: String,
    val category: String,
    val tag: String,
    val rows: List<TmTicketRow>
) {
    /** Egyedi kulcs a nyitott/zárt állapothoz. */
    val key: String get() = category + "|" + title
}

internal const val TM_CAT_RESULT = "Végkimenetel"
internal const val TM_CAT_GOALS = "Gólok"
internal const val TM_CAT_COMBO = "Kombinált"
internal const val TM_CAT_HCP = "Hendikep"
internal const val TM_CAT_HALF = "Félidő"
internal const val TM_CAT_OTHER = "Egyéb"

internal const val TM_TAG_AUTO = "automatikus kiértékelés"
internal const val TM_TAG_VIEW = "csak megtekintés"

private const val MAX_OTHER_TICKETS = 60
private const val MAX_ROWS = 80

/** "2.5" -> "2,5"; csak a .5-ös vonalat fogadjuk el, másra null. */
internal fun tmHalfLine(key: String): String? {
    val d = key.replace(',', '.').toDoubleOrNull() ?: return null
    if (Math.abs(d - Math.floor(d) - 0.5) > 1e-9 || d < 0.0) return null
    return String.format(Locale.US, "%.1f", d).replace('.', ',')
}

/** Negyedes pontosságú vonal ("2.25", "-0.5", "0") magyar, előjeles szövege; null, ha nem negyedes vonal. */
internal fun tmSigned(l: Double, plus: Boolean = true): String? {
    if (l.isNaN() || Math.abs(l * 4 - Math.round(l * 4)) > 1e-9) return null
    val abs = Math.abs(l)
    val body = String.format(Locale.US, "%.2f", abs).trimEnd('0').trimEnd('.').replace('.', ',')
    return when {
        Math.abs(l) < 1e-9 -> "0"
        l < 0 -> "-$body"
        else -> (if (plus) "+" else "") + body
    }
}

private fun lineD(key: String?): Double? = key?.replace(',', '.')?.toDoubleOrNull()

private fun sortedLines(a: Set<String>, b: Set<String>): List<String> =
    (a + b).filter { lineD(it) != null }.sortedBy { lineD(it)!! }

// ---------------------------------------------------------------- a szolgáltató piacainak felismerése

private enum class TmK { RESULT, SPREAD, EURO, TOTALS, BTTS, RES_TOT, RES_BTTS, BTTS_TOT, DC, DNB, ODDEVEN, CORRECT, HTFT, RANGE, TEAMTOT, CORNERS, CARDS }

private class TmKind(val k: TmK, val half: Boolean, val team: String? = null, val second: Boolean = false)

private fun kindOf(rawName: String): TmKind? {
    var n = rawName.lowercase(Locale.ROOT).replace(" and ", " & ").replace(Regex("\\s+"), " ").trim()
    var half = false
    var second = false
    if (n.endsWith(" ht") || n.endsWith(" 1h")) {
        half = true
        n = n.removeSuffix(" ht").removeSuffix(" 1h").trim()
    } else if (n.endsWith(" 2h")) {
        half = true
        second = true
        n = n.removeSuffix(" 2h").trim()
    }
    val team = when {
        n.contains("home") -> "Hazai"
        n.contains("away") -> "Vendég"
        else -> null
    }
    val k = when {
        n == "ml" || n == "moneyline" || n == "1x2" || n == "match result" -> TmK.RESULT
        n == "spread" || n == "asian handicap" -> TmK.SPREAD
        n == "european handicap" -> TmK.EURO
        n == "totals" || n == "total" || n == "over/under" -> TmK.TOTALS
        n == "both teams to score" || n == "btts" -> TmK.BTTS
        n == "result & totals" -> TmK.RES_TOT
        n == "result & both teams to score" || n == "result & btts" -> TmK.RES_BTTS
        n == "both teams to score & totals" || n == "btts & totals" -> TmK.BTTS_TOT
        n == "double chance" -> TmK.DC
        n == "draw no bet" || n == "dnb" -> TmK.DNB
        n == "odd/even" || n == "odd even" -> TmK.ODDEVEN
        n == "correct score" -> TmK.CORRECT
        Regex("(total )?goals? (range|bands?)|multi ?goals?|number of goals").matches(n) -> TmK.RANGE
        n.startsWith("half time/full time") || n == "ht/ft" || n == "halftime/fulltime" -> TmK.HTFT
        n.contains("corner") && n.contains("total") && !n.contains("team") && !half -> TmK.CORNERS
        (n.contains("booking") || n.contains("card")) && n.contains("total") && !n.contains("team") && !half -> TmK.CARDS
        n.contains("team total") || Regex("^(home|away) (team )?total.*").matches(n) || Regex("^total (home|away).*").matches(n) -> TmK.TEAMTOT
        else -> return null
    }
    return TmKind(k, half, if (k == TmK.TEAMTOT) team else null, second)
}

private fun huTitle(kind: TmKind, line: String? = null): String {
    val base = when (kind.k) {
        TmK.RESULT -> "1X2"
        TmK.SPREAD -> "Ázsiai hendikep"
        TmK.EURO -> "Európai hendikep"
        TmK.TOTALS -> "Gólszám"
        TmK.BTTS -> "Mindkét csapat szerez gólt"
        TmK.RES_TOT -> "Eredmény + gólszám"
        TmK.RES_BTTS -> "Eredmény + mindkét csapat szerez gólt"
        TmK.BTTS_TOT -> "Mindkét csapat szerez gólt + gólszám"
        TmK.DC -> "Kétesélyes"
        TmK.DNB -> "Döntetlennél pénzvisszaadás"
        TmK.ODDEVEN -> "Páros / páratlan gólszám"
        TmK.CORRECT -> "Pontos eredmény"
        TmK.HTFT -> "Félidő / végeredmény"
        TmK.RANGE -> "Gólszám sávokban"
        TmK.TEAMTOT -> when (kind.team) {
            "Hazai" -> "Hazai csapat gólszáma"
            "Vendég" -> "Vendég csapat gólszáma"
            else -> "Csapat gólszáma"
        }
        TmK.CORNERS -> "Szögletek száma"
        TmK.CARDS -> "Büntetőlapok"
    }
    return (if (kind.second) "2. félidő · " else if (kind.half) "1. félidő · " else "") + base + (line?.let { " $it" } ?: "")
}

private fun categoryOf(kind: TmKind?): String = when {
    kind == null -> TM_CAT_OTHER
    kind.half -> TM_CAT_HALF
    kind.k == TmK.SPREAD || kind.k == TmK.EURO -> TM_CAT_HCP
    kind.k == TmK.RES_TOT || kind.k == TmK.RES_BTTS || kind.k == TmK.BTTS_TOT -> TM_CAT_COMBO
    kind.k == TmK.RESULT || kind.k == TmK.DC || kind.k == TmK.DNB || kind.k == TmK.HTFT -> TM_CAT_RESULT
    kind.k == TmK.CORNERS || kind.k == TmK.CARDS -> TM_CAT_OTHER
    else -> TM_CAT_GOALS
}

internal class TmMapped(val market: String, val outcome: String, val label: String)

private fun huSimple(p: String): String = when (p) {
    "home" -> "Hazai"
    "draw" -> "Döntetlen"
    "away" -> "Vendég"
    "yes" -> "Igen"
    "no" -> "Nem"
    "over" -> "Több"
    "under" -> "Kevesebb"
    "odd" -> "Páratlan"
    "even" -> "Páros"
    else -> p
}

/** Általános (ismeretlen piac) címkefordítás: "home/under" -> "Hazai / kevesebb". */
private fun huFallback(key: String): String {
    val parts = key.split("/", "_")
    return parts.mapIndexed { i, p -> huSimple(p).let { if (i > 0) it.lowercase(Locale.ROOT) else it } }.joinToString(" / ")
}

private fun partKey(key: String): List<String> = key.split("/", "_").filter { it.isNotEmpty() }

private fun rank(p: String): Int = when (p) {
    "home", "over", "yes", "odd" -> 0
    "draw", "under", "no", "even" -> 1
    "away" -> 2
    else -> 9
}

/** Egy sor leképezése az app kiértékelhető piacaira; null, ha nem tudjuk biztosan kiértékelni. */
private fun mapRow(kind: TmKind, line: String?, key: String): TmMapped? {
    fun pre(p: String) = if (kind.second) "2. félidő: $p" else if (kind.half) "1. félidő: $p" else p
    val parts = partKey(key)
    val l = lineD(line)
    fun single(outcome: String, label: String) = TmMapped(BetMarkets.PART_SINGLE, pre(outcome), label)
    fun res(p: String): String? = when (p) {
        "home" -> "Hazai"; "draw" -> "Döntetlen"; "away" -> "Vendég"; else -> null
    }
    fun ou(p: String, ln: String): String? = when (p) {
        "over" -> "Több mint $ln"; "under" -> "Kevesebb mint $ln"; else -> null
    }
    return when (kind.k) {
        TmK.RESULT -> {
            val r = parts.singleOrNull()?.let { res(it) } ?: return null
            if (kind.half) single(r, r) else TmMapped("Mérkőzés kimenetele (1X2)", r, r)
        }
        TmK.BTTS -> {
            val r = parts.singleOrNull()?.let { if (it == "yes") "Igen" else if (it == "no") "Nem" else null } ?: return null
            if (kind.half) single(r, r) else TmMapped("Mindkét csapat szerez gólt", r, r)
        }
        TmK.TOTALS -> {
            if (!kind.half || l == null) return null
            val p = parts.singleOrNull() ?: return null
            val half = tmHalfLine(line!!)
            if (half != null) {
                val o = ou(p, half) ?: return null
                single(o, o.replace("Több mint", "Több, mint").replace("Kevesebb mint", "Kevesebb, mint"))
            } else {
                val s = tmSigned(l, false) ?: return null
                val o = ou(p, s) ?: return null
                TmMapped(BetMarkets.ASIAN, pre(o), o)
            }
        }
        TmK.SPREAD -> {
            if (l == null) return null
            val p = parts.singleOrNull() ?: return null
            val s = (if (p == "home") tmSigned(l) else if (p == "away") tmSigned(-l) else null) ?: return null
            val team = if (p == "home") "Hazai" else "Vendég"
            TmMapped(BetMarkets.ASIAN, pre("$team $s"), "$team $s")
        }
        TmK.DNB -> {
            val p = parts.singleOrNull() ?: return null
            val team = if (p == "home") "Hazai" else if (p == "away") "Vendég" else return null
            TmMapped(BetMarkets.ASIAN, pre("$team 0"), "$team (döntetlennél visszajár)")
        }
        TmK.EURO -> {
            if (l == null || Math.abs(l - Math.round(l)) > 1e-9) return null
            val p = parts.singleOrNull()?.let { res(it) } ?: return null
            val s = tmSigned(l) ?: return null
            single("Európai hendikep $s: $p", "Hendikep $s · $p")
        }
        TmK.RES_TOT -> {
            val ln = line?.let { tmHalfLine(it) } ?: return null
            if (parts.size != 2) return null
            val r = res(parts[0]) ?: return null
            val o = ou(parts[1], ln) ?: return null
            TmMapped(BetMarkets.BUILDER, pre(r) + " + " + pre(o), r + " és " + (if (parts[1] == "over") "több" else "kevesebb") + ", mint $ln")
        }
        TmK.RES_BTTS -> {
            if (parts.size != 2) return null
            val r = res(parts[0]) ?: return null
            val y = if (parts[1] == "yes") "Igen" else if (parts[1] == "no") "Nem" else return null
            TmMapped(BetMarkets.BUILDER, pre(r) + " + " + pre(y), "$r és " + y.lowercase(Locale.ROOT))
        }
        TmK.BTTS_TOT -> {
            val ln = line?.let { tmHalfLine(it) } ?: return null
            if (parts.size != 2) return null
            val y = if (parts[0] == "yes") "Igen" else if (parts[0] == "no") "Nem" else return null
            val o = ou(parts[1], ln) ?: return null
            TmMapped(BetMarkets.BUILDER, pre(y) + " + " + pre(o), y + " és " + (if (parts[1] == "over") "több" else "kevesebb") + ", mint $ln")
        }
        TmK.DC -> {
            val k2 = key.replace(Regex("[^a-z0-9]"), "")
            val dc = when (k2) {
                "homedraw", "drawhome", "1x", "x1" -> BetMarkets.DC_HOME
                "drawaway", "awaydraw", "x2", "2x" -> BetMarkets.DC_AWAY
                "homeaway", "awayhome", "12", "21" -> BetMarkets.DC_NO_DRAW
                else -> return null
            }
            if (kind.half) single(dc, dc) else TmMapped(BetMarkets.DOUBLE_CHANCE, dc, dc)
        }
        TmK.ODDEVEN -> {
            val p = parts.singleOrNull() ?: return null
            val o = if (p == "odd") BetMarkets.ODD else if (p == "even") BetMarkets.EVEN else return null
            single(o, o)
        }
        TmK.CORRECT -> {
            val m = Regex("^(\\d{1,2})\\D(\\d{1,2})$").matchEntire(key) ?: return null
            single(BetMarkets.scorePart(m.groupValues[1].toInt(), m.groupValues[2].toInt()), m.groupValues[1] + ":" + m.groupValues[2])
        }
        TmK.RANGE -> {
            val m = Regex("^(\\d)(?:\\s*-\\s*(\\d)|\\s*\\+)(?: goals?)?$").matchEntire(key.trim()) ?: return null
            single(BetMarkets.rangePart(m.groupValues[1].toInt(), m.groupValues[2].toIntOrNull()), key.trim().substringBefore(" ") + " gól")
        }
        TmK.HTFT -> {
            if (parts.size != 2) return null
            val a = res(parts[0]) ?: return null
            val b = res(parts[1]) ?: return null
            single(BetMarkets.htftPart(a, b), "$a / $b")
        }
        TmK.TEAMTOT -> {
            val ln = line?.let { tmHalfLine(it) } ?: return null
            val ouKey = parts.lastOrNull() ?: return null
            val team = kind.team ?: (if (parts.size == 2) res(parts[0])?.takeIf { it != "Döntetlen" } else null) ?: return null
            val o = ou(ouKey, ln) ?: return null
            single("$team gól: $o", "$team: " + o.replace("Több mint", "több, mint").replace("Kevesebb mint", "kevesebb, mint"))
        }
        TmK.CORNERS, TmK.CARDS -> {
            val ln = line?.let { tmHalfLine(it) } ?: return null
            val p = parts.singleOrNull() ?: return null
            val o = ou(p, ln) ?: return null
            single((if (kind.k == TmK.CORNERS) "Szöglet" else "Lap") + ": " + o, o.replace("Több mint", "Több, mint").replace("Kevesebb mint", "Kevesebb, mint"))
        }
    }
}

private class TmEntry(val line: String?, val key: String, val tm: Double?, val pro: Double?)

private fun entriesOf(name: String, tm: TippmixBook?, pro: TippmixBook?): List<TmEntry> {
    val cells = LinkedHashMap<Pair<String?, String>, Array<Double?>>()
    listOf(tm, pro).forEachIndexed { bi, book ->
        book?.other?.get(name)?.forEach { row ->
            row.outs.forEach { (lab, odd) ->
                val arr = cells.getOrPut(row.line to lab) { arrayOfNulls(2) }
                if (arr[bi] == null) arr[bi] = odd
            }
        }
    }
    return cells.map { (k, arr) -> TmEntry(k.first, k.second, arr[0], arr[1]) }
}

private fun sortEntries(list: List<TmEntry>): List<TmEntry> =
    list.sortedWith(
        compareBy<TmEntry>({ lineD(it.line) ?: -1e9 }, { partKey(it.key).getOrNull(0)?.let(::rank) ?: 9 }, { partKey(it.key).getOrNull(1)?.let(::rank) ?: 9 }, { it.key })
    )

/**
 * A két iroda szorzóiból a Tippmix-szerű jegyek, magyar nevekkel. Ami a szelvényen automatikusan kiértékelhető,
 * az szelvényre tehető; az ismeretlen szolgáltatói piacok csak megjelennek.
 */
internal fun buildTippmixTickets(tm: TippmixBook?, pro: TippmixBook?): List<TmTicket> {
    val out = ArrayList<TmTicket>()
    fun v(b: TippmixBook?, market: String, outcome: String): Double? = b?.valueFor(market, outcome)

    val m1x2 = "Mérkőzés kimenetele (1X2)"
    if (tm?.x12 != null || pro?.x12 != null) {
        out += TmTicket(
            "1X2", TM_CAT_RESULT, TM_TAG_AUTO,
            listOf("Hazai", "Döntetlen", "Vendég").map { TmTicketRow(it, m1x2, it, v(tm, m1x2, it), v(pro, m1x2, it)) }
        )
    }
    if (tm?.dnb != null || pro?.dnb != null) {
        out += TmTicket(
            "Döntetlennél pénzvisszaadás", TM_CAT_RESULT, TM_TAG_AUTO,
            listOf("Hazai" to "Hazai", "Vendég" to "Vendég").mapIndexed { i, (n, team) ->
                TmTicketRow("$n (döntetlennél visszajár)", BetMarkets.ASIAN, "$team 0", tm?.dnb?.getOrNull(i), pro?.dnb?.getOrNull(i))
            }
        )
    }
    val mBtts = "Mindkét csapat szerez gólt"
    if (tm?.btts != null || pro?.btts != null) {
        out += TmTicket(
            "Mindkét csapat szerez gólt", TM_CAT_GOALS, TM_TAG_AUTO,
            listOf("Igen", "Nem").map { TmTicketRow(it, mBtts, it, v(tm, mBtts, it), v(pro, mBtts, it)) }
        )
    }
    val totalLines = sortedLines(tm?.totals?.keys.orEmpty(), pro?.totals?.keys.orEmpty())
    for (line in totalLines) {
        val lb = tmHalfLine(line) ?: continue
        val market = if (lb == "2,5") "Gólok száma (2,5)" else BetMarkets.LINE_PREFIX + lb
        out += TmTicket(
            "Gólszám $lb", TM_CAT_GOALS, TM_TAG_AUTO,
            listOf("Több mint $lb" to "Több, mint $lb", "Kevesebb mint $lb" to "Kevesebb, mint $lb").map { (oc, label) ->
                TmTicketRow(label, market, oc, v(tm, market, oc), v(pro, market, oc))
            }
        )
    }
    // Ázsiai (egész és negyed vonalas) gólszám egy jegyen
    val asianRows = ArrayList<TmTicketRow>()
    for (line in totalLines) {
        if (tmHalfLine(line) != null) continue
        val d = lineD(line) ?: continue
        val s = tmSigned(d, false) ?: continue
        asianRows += TmTicketRow("Több, mint $s", BetMarkets.ASIAN, "Több mint $s", tm?.totals?.get(line)?.getOrNull(0), pro?.totals?.get(line)?.getOrNull(0))
        asianRows += TmTicketRow("Kevesebb, mint $s", BetMarkets.ASIAN, "Kevesebb mint $s", tm?.totals?.get(line)?.getOrNull(1), pro?.totals?.get(line)?.getOrNull(1))
    }
    if (asianRows.isNotEmpty()) out += TmTicket("Ázsiai gólszám (egész és negyed vonal)", TM_CAT_GOALS, TM_TAG_AUTO, asianRows)

    for (line in sortedLines(tm?.combos?.keys.orEmpty(), pro?.combos?.keys.orEmpty())) {
        val lb = tmHalfLine(line) ?: continue
        val rows = listOf(
            "Igen és több, mint $lb" to "Igen + Több mint $lb",
            "Igen és kevesebb, mint $lb" to "Igen + Kevesebb mint $lb",
            "Nem és több, mint $lb" to "Nem + Több mint $lb",
            "Nem és kevesebb, mint $lb" to "Nem + Kevesebb mint $lb"
        ).map { (label, oc) -> TmTicketRow(label, BetMarkets.BUILDER, oc, v(tm, BetMarkets.BUILDER, oc), v(pro, BetMarkets.BUILDER, oc)) }
        if (rows.any { it.tippmix != null || it.pro != null }) {
            out += TmTicket("Mindkét csapat szerez gólt + gólszám $lb", TM_CAT_COMBO, TM_TAG_AUTO, rows)
        }
    }

    // A szolgáltató további piacai
    val names = LinkedHashSet<String>()
    tm?.other?.keys?.let { names.addAll(it) }
    pro?.other?.keys?.let { names.addAll(it) }
    for (name in names.take(MAX_OTHER_TICKETS)) {
        val kind = kindOf(name)
        if (kind != null && kind.k == TmK.BTTS_TOT && !kind.half) continue   // a G/G + gólszám fent már megvan
        val entries = sortEntries(entriesOf(name, tm, pro))
        if (entries.isEmpty()) continue
        if (kind == null) {
            out += TmTicket(
                name, TM_CAT_OTHER, TM_TAG_VIEW,
                entries.take(MAX_ROWS).map { e ->
                    val lb = e.line?.let { l -> lineD(l)?.let { tmSigned(it, false) } ?: l }
                    TmTicketRow((lb?.let { "$it · " } ?: "") + huFallback(e.key), null, null, e.tm, e.pro)
                }
            )
            continue
        }
        val perLine = kind.k == TmK.RES_TOT || kind.k == TmK.BTTS_TOT
        val groups: List<Pair<String?, List<TmEntry>>> =
            if (perLine) entries.groupBy { it.line }.entries.sortedBy { lineD(it.key) ?: -1e9 }.map { it.key to it.value }
            else listOf(null to entries)
        for ((ln, list) in groups) {
            val rows = list.take(MAX_ROWS).map { e ->
                val m = mapRow(kind, e.line, e.key)
                if (m != null) {
                    TmTicketRow(m.label, m.market, m.outcome, e.tm, e.pro)
                } else {
                    val lb = e.line?.let { l -> lineD(l)?.let { tmSigned(it, false) } ?: l }
                    TmTicketRow((lb?.let { "$it · " } ?: "") + huFallback(e.key), null, null, e.tm, e.pro)
                }
            }
            val lineText = ln?.let { tmHalfLine(it) ?: lineD(it)?.let { d -> tmSigned(d, false) } }
            val allMapped = rows.all { it.market != null }
            out += TmTicket(huTitle(kind, lineText), categoryOf(kind), if (allMapped) TM_TAG_AUTO else TM_TAG_VIEW, rows)
        }
    }
    return out
}
