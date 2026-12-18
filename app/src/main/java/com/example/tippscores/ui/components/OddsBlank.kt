package com.example.tippscores.ui.components

import com.example.tippscores.domain.BetMarkets

/**
 * A Szorzók oldal üres piacai: ha egy meccsre egyik iroda sem ad szorzót, ugyanazok a piacok látszanak „+” jellel, és a szorzó kézzel
 * beírható. Csak olyan piac kerül ide, amelyet a szelvény magától ki tud értékelni.
 */
internal object OddsBlank {
    private const val X12 = "Mérkőzés kimenetele (1X2)"
    private const val BOTH = "Mindkét csapat szerez gólt"
    private val SIDES = listOf("Hazai", "Döntetlen", "Vendég")

    val result = SIDES.map { BoardCell(X12, it, it) }
    val both = listOf("Igen", "Nem").map { BoardCell(BOTH, it, it) }
    val double = listOf(BetMarkets.DC_HOME to "1X", BetMarkets.DC_NO_DRAW to "12", BetMarkets.DC_AWAY to "X2")
        .map { (o, short) -> BoardCell(BetMarkets.DOUBLE_CHANCE, o, short) }

    val goals: List<BoardPair> = BoardSection("", listOf("0,5", "1,5", "2,5", "3,5", "4,5", "5,5").flatMap { line ->
        val market = if (line == "2,5") "Gólok száma (2,5)" else BetMarkets.LINE_PREFIX + line
        listOf("Több", "Kevesebb").map { BoardCell(market, "$it mint $line", it) }
    }).pairs

    /** 0–1, 2–3, 4–5, 6 vagy több gól. */
    val ranges = BetMarkets.RANGES.map { BoardCell(BetMarkets.PART_SINGLE, it, it.removePrefix("Gólszám: ").removeSuffix(" gól").replace('-', '–')) }

    private fun part(outcome: String, label: String = outcome) = BoardCell(BetMarkets.PART_SINGLE, outcome, label)
    private fun asian(outcome: String, label: String = outcome) = BoardCell(BetMarkets.ASIAN, outcome, label)
    private fun combo(a: String, b: String, label: String) = BoardCell(BetMarkets.BUILDER, a + BetMarkets.PART_SEP + b, label)

    private fun lines(before: String, vararg line: String): List<BoardCell> =
        line.flatMap { l -> listOf("Több", "Kevesebb").map { part("$before$it mint $l", "$it, mint $l") } }

    val half: List<BoardSection> = listOf(1, 2).flatMap { n ->
        listOf(
            BoardSection("$n. félidő, 1X2", SIDES.map { part(BetMarkets.halfPart(n, it), it) }),
            BoardSection("$n. félidő, gólok száma", lines("$n. félidő: ", "0,5", "1,5", "2,5")),
            BoardSection("$n. félidő, mindkét csapat szerez gólt", listOf("Igen", "Nem").map { part(BetMarkets.halfPart(n, it), it) })
        )
    } + BoardSection("Félidő / végeredmény", SIDES.flatMap { a -> SIDES.map { b -> part(BetMarkets.htftPart(a, b), "$a / $b") } })

    val handicap: List<BoardSection> = listOf(
        BoardSection("Ázsiai hendikep", listOf("1,5", "1", "0,5").flatMap { listOf(asian("Hazai -$it"), asian("Vendég +$it")) } +
            listOf("0,5", "1", "1,5").flatMap { listOf(asian("Hazai +$it"), asian("Vendég -$it")) }),
        BoardSection("Európai hendikep", listOf("-1", "+1").flatMap { h -> SIDES.map { part("Európai hendikep $h: $it", "$h, $it") } })
    )

    val counts: List<BoardSection> = listOf(
        BoardSection("Szögletek száma", lines(BetMarkets.CORNER + ": ", "7,5", "8,5", "9,5", "10,5", "11,5")),
        BoardSection("Büntetőlapok", lines(BetMarkets.CARD + ": ", "2,5", "3,5", "4,5", "5,5"))
    )

    val more: List<BoardSection> = listOf(
        BoardSection("Döntetlennél pénzvisszaadás", listOf(asian("Hazai 0", "Hazai"), asian("Vendég 0", "Vendég"))),
        BoardSection("Eredmény + mindkét csapat szerez gólt", SIDES.flatMap { r -> listOf(combo(r, "Igen", "$r és igen"), combo(r, "Nem", "$r és nem")) }),
        BoardSection("Eredmény + gólszám 2,5", SIDES.flatMap { r ->
            listOf(combo(r, "Több mint 2,5", "$r és több, mint 2,5"), combo(r, "Kevesebb mint 2,5", "$r és kevesebb, mint 2,5"))
        }),
        BoardSection("Mindkét csapat szerez gólt + gólszám 2,5", listOf("Igen", "Nem").flatMap { g ->
            listOf(combo(g, "Több mint 2,5", "$g és több, mint 2,5"), combo(g, "Kevesebb mint 2,5", "$g és kevesebb, mint 2,5"))
        }),
        BoardSection("Hazai csapat gólszáma", lines("Hazai gól: ", "0,5", "1,5", "2,5")),
        BoardSection("Vendég csapat gólszáma", lines("Vendég gól: ", "0,5", "1,5", "2,5")),
        BoardSection("Páros / páratlan gólszám", listOf(part(BetMarkets.EVEN, "Páros"), part(BetMarkets.ODD, "Páratlan"))),
        BoardSection("Nyerési különbség", listOf(part(BetMarkets.HOME_BY_2), part(BetMarkets.AWAY_BY_2))),
        BoardSection("Pontos gólszám", (0..4).map { part(BetMarkets.exactPart(it), if (it == 4) "4 vagy több" else "$it gól") })
    )
}
