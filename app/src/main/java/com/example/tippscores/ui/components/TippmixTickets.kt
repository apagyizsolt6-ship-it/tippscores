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
)

internal const val TM_CAT_RESULT = "Végkimenetel"
internal const val TM_CAT_GOALS = "Gólok"
internal const val TM_CAT_COMBO = "Kombinált"
internal const val TM_CAT_OTHER = "Egyéb"

private const val MAX_OTHER_TICKETS = 30
private const val MAX_OTHER_ROWS = 24

/** "2.5" -> "2,5"; csak a .5-ös vonalat fogadjuk el (az app ezeket tudja kiértékelni), másra null. */
internal fun tmHalfLine(key: String): String? {
    val d = key.replace(',', '.').toDoubleOrNull() ?: return null
    if (Math.abs(d - Math.floor(d) - 0.5) > 1e-9 || d < 0.0) return null
    return String.format(Locale.US, "%.1f", d).replace('.', ',')
}

private fun sortedLines(a: Set<String>, b: Set<String>): List<String> =
    (a + b).filter { tmHalfLine(it) != null }.sortedBy { it.replace(',', '.').toDouble() }

/**
 * A két iroda szorzóiból a Tippmix-szerű jegyek. A fő piacok (1X2, G/G, gólvonalak, G/G + gólszám) a szelvényre
 * tehetők, a szolgáltató egyéb piacai (eredeti névvel) csak megjelennek.
 */
internal fun buildTippmixTickets(tm: TippmixBook?, pro: TippmixBook?): List<TmTicket> {
    val out = ArrayList<TmTicket>()
    fun v(b: TippmixBook?, market: String, outcome: String): Double? = b?.valueFor(market, outcome)

    val m1x2 = "Mérkőzés kimenetele (1X2)"
    if (tm?.x12 != null || pro?.x12 != null) {
        out += TmTicket(
            "1X2 – a mérkőzés kimenetele", TM_CAT_RESULT, "fő piac",
            listOf("Hazai", "Döntetlen", "Vendég").map { TmTicketRow(it, m1x2, it, v(tm, m1x2, it), v(pro, m1x2, it)) }
        )
    }
    if (tm?.dnb != null || pro?.dnb != null) {
        out += TmTicket(
            "Döntetlennél pénzvisszaadás", TM_CAT_RESULT, "csak megtekintés",
            listOf("Hazai", "Vendég").mapIndexed { i, n ->
                TmTicketRow(n, null, null, tm?.dnb?.getOrNull(i), pro?.dnb?.getOrNull(i))
            }
        )
    }
    val mBtts = "Mindkét csapat szerez gólt"
    if (tm?.btts != null || pro?.btts != null) {
        out += TmTicket(
            "Mindkét csapat szerez gólt", TM_CAT_GOALS, "fő piac",
            listOf("Igen", "Nem").map { TmTicketRow(it, mBtts, it, v(tm, mBtts, it), v(pro, mBtts, it)) }
        )
    }
    for (line in sortedLines(tm?.totals?.keys.orEmpty(), pro?.totals?.keys.orEmpty())) {
        val lb = tmHalfLine(line) ?: continue
        val market = if (lb == "2,5") "Gólok száma (2,5)" else BetMarkets.LINE_PREFIX + lb
        out += TmTicket(
            "Gólszám $lb", TM_CAT_GOALS, "gólvonal",
            listOf("Több mint $lb" to "Több, mint $lb", "Kevesebb mint $lb" to "Kevesebb, mint $lb").map { (oc, label) ->
                TmTicketRow(label, market, oc, v(tm, market, oc), v(pro, market, oc))
            }
        )
    }
    for (line in sortedLines(tm?.combos?.keys.orEmpty(), pro?.combos?.keys.orEmpty())) {
        val lb = tmHalfLine(line) ?: continue
        val rows = listOf(
            "Igen és több, mint $lb" to "Igen + Több mint $lb",
            "Igen és kevesebb, mint $lb" to "Igen + Kevesebb mint $lb",
            "Nem és több, mint $lb" to "Nem + Több mint $lb",
            "Nem és kevesebb, mint $lb" to "Nem + Kevesebb mint $lb"
        ).map { (label, oc) -> TmTicketRow(label, BetMarkets.BUILDER, oc, v(tm, BetMarkets.BUILDER, oc), v(pro, BetMarkets.BUILDER, oc)) }
        if (rows.any { it.tippmix != null || it.pro != null }) {
            out += TmTicket("Mindkét csapat szerez gólt + Gólszám $lb", TM_CAT_COMBO, "kombinált", rows)
        }
    }
    // A szolgáltató egyéb piacai: eredeti névvel, csak megtekintésre
    val names = LinkedHashSet<String>()
    tm?.other?.keys?.let { names.addAll(it) }
    pro?.other?.keys?.let { names.addAll(it) }
    for (name in names.take(MAX_OTHER_TICKETS)) {
        val cells = LinkedHashMap<String, Array<Double?>>()
        listOf(tm, pro).forEachIndexed { bi, book ->
            book?.other?.get(name)?.forEach { row ->
                row.outs.forEach { (lab, odd) ->
                    val label = (row.line?.let { tmHalfLine(it) ?: it }?.let { "$it · " } ?: "") + lab
                    val arr = cells.getOrPut(label) { arrayOfNulls(2) }
                    if (arr[bi] == null) arr[bi] = odd
                }
            }
        }
        if (cells.isEmpty()) continue
        out += TmTicket(
            name, TM_CAT_OTHER, "csak megtekintés",
            cells.entries.take(MAX_OTHER_ROWS).map { (label, arr) -> TmTicketRow(label, null, null, arr[0], arr[1]) }
        )
    }
    return out
}
