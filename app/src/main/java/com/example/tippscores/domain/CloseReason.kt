package com.example.tippscores.domain

/** Miért zárult így egy tipp: a tényleges szám és a vonal egy mondatban, a fogadáskészítőnél részenként. */
object CloseReason {
    private val GOALS = Regex("^(?:(Hazai|Vendég) gól: )?(Több|Kevesebb) mint (\\d{1,2}),5$")

    /** Null, ha a végeredményen kívül nincs mit mondani (például „Hazai nyer”), vagy hiányzik hozzá az adat. */
    fun of(market: String, outcome: String, home: String, away: String, h: Int, a: Int, rec: MatchStatRecord?): String? {
        val parts = when {
            BetMarkets.isCountMarket(market) -> listOf(BetMarkets.countMarketPart(market, outcome))
            market == BetMarkets.BUILDER || market == BetMarkets.PART_SINGLE -> BetMarkets.parts(outcome)
            market.contains("Gólok") || BetMarkets.isLineMarket(market) -> listOf(outcome)
            else -> return null
        }
        if (parts.size == 1) return number(parts[0], home, away, h, a, rec)?.let { sentence(it) }
        return parts.joinToString("\n") { p ->
            val ok = BetMarkets.partWins(p, h, a, rec)
            val n = number(p, home, away, h, a, rec)
            (if (ok == true) "✓ " else if (ok == false) "✗ " else "? ") + BetMarkets.describePart(p, home, away) + (if (n != null) " (${n.value} lett)" else "")
        }
    }

    private class Number(val value: Int, val noun: String, val over: Boolean, val line: Double)

    private fun number(p: String, home: String, away: String, h: Int, a: Int, rec: MatchStatRecord?): Number? {
        GOALS.matchEntire(p)?.destructured?.let { (team, dir, n) ->
            val v = if (team == "Hazai") h else if (team == "Vendég") a else h + a
            return Number(v, (if (team == "Hazai") "$home-" else if (team == "Vendég") "$away-" else "") + "gól", dir == "Több", n.toInt() + 0.5)
        }
        val (over, line) = BetMarkets.countOverLine(p) ?: return null
        val v = BetMarkets.countValue(p, rec) ?: return null
        val c = MoreMarkets.line(p)
        val kind = c?.kind ?: if (BetMarkets.countKindUnit(p)?.first == BetMarkets.CORNER) MoreMarkets.Kind.CORNER else MoreMarkets.Kind.CARD
        val unit = c?.team ?: when (BetMarkets.countKindUnit(p)?.second) { 'H' -> "Hazai"; 'A' -> "Vendég"; else -> null }
        val noun = if (kind == MoreMarkets.Kind.CARD) "lappont" else kind.team
        return Number(v, (if (unit == "Hazai") "$home-" else if (unit == "Vendég") "$away-" else "") + noun + (c?.half?.let { " az $it. félidőben".replace("az 2.", "a 2.") } ?: ""), over, line)
    }

    private fun sentence(n: Number): String {
        val whole = n.line.toInt()
        val line = "$whole,5"
        return when {
            n.over && n.value > n.line -> "${n.value} ${n.noun} volt, ez több mint $line"
            n.over -> "${n.value} ${n.noun} volt, legalább ${whole + 1} kellett volna"
            n.value < n.line -> "${n.value} ${n.noun} volt, ez kevesebb mint $line"
            else -> "${n.value} ${n.noun} volt, legfeljebb $whole lehetett volna"
        }
    }
}
