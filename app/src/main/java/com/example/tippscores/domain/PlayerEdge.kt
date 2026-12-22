package com.example.tippscores.domain

/**
 * „Hol vagy erős”: a saját lezárt tippjeid hozama piaconként és szorzósávonként. Egyes tippként számol (egységnyi tét
 * minden lábra), így a kötések sem torzítják: azt méri, mennyire jók a tippjeid az adott piacon.
 */
object PlayerEdge {

    class Leg(val group: String, val odd: Double, val won: Boolean)

    class Line(val name: String, val n: Int, val roi: Double) {
        /** Legalább 15 tipp, és a hozam érdemben pozitív. */
        val strong: Boolean get() = n >= 15 && roi >= 0.05
        val weak: Boolean get() = n >= 15 && roi <= -0.10
    }

    /** A piac csoportja a tipp szövegéből (a lábak piac + kimenetel párjából). */
    fun group(market: String, outcome: String): String {
        val o = outcome.lowercase()
        return when {
            market == BetMarkets.BUILDER -> "Fogadáskészítő"
            market == BetMarkets.CORNER_MARKET || o.startsWith("szöglet") -> "Szöglet"
            BetMarkets.isCardMarket(market) || o.startsWith("lap") -> "Lap"
            o.startsWith("szabálytalanság") -> "Szabálytalanság"
            o.startsWith("les") -> "Les"
            market == BetMarkets.CORRECT_MARKET || o.startsWith("pontos") -> "Pontos eredmény"
            BetMarkets.isLineMarket(market) -> "Gólszám"
            o == "igen" || o == "nem" -> "Mindkét csapat lő"
            o == "hazai" || o == "döntetlen" || o == "vendég" -> "Végeredmény"
            else -> "Egyéb"
        }
    }

    fun band(odd: Double): String = when {
        odd < 1.4 -> "1,40 alatt"
        odd < 1.8 -> "1,40–1,80"
        odd < 2.5 -> "1,80–2,50"
        else -> "2,50 felett"
    }

    private fun line(name: String, l: List<Leg>) = Line(name, l.size, l.sumOf { if (it.won) it.odd - 1 else -1.0 } / l.size)

    fun byGroup(legs: List<Leg>): List<Line> = legs.groupBy { it.group }.map { (g, l) -> line(g, l) }.sortedByDescending { it.roi }
    fun byBand(legs: List<Leg>): List<Line> = legs.groupBy { band(it.odd) }.map { (g, l) -> line(g, l) }
        .sortedBy { listOf("1,40 alatt", "1,40–1,80", "1,80–2,50", "2,50 felett").indexOf(it.name) }

    /** A rangsor szorzója egy piacra: erős piacon előrébb, gyengén hátrébb kerül a tipp. */
    fun boost(lines: List<Line>, group: String): Double {
        val l = lines.firstOrNull { it.name == group } ?: return 1.0
        return when { l.strong -> 1.25; l.weak -> 0.75; else -> 1.0 }
    }
}
