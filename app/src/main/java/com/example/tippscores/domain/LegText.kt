package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipLeg

/** Egy szelvény-láb hétköznapi megfogalmazása: „Bayern München nyer”, „Több mint 2,5 gól”. */
object LegText {
    fun of(leg: SlipLeg, home: String, away: String): String {
        val m = leg.market
        val o = leg.outcome
        return when {
            m == BetMarkets.BUILDER -> o.split(BetMarkets.PART_SEP).joinToString(", ") { plain(it, home, away) }
            m.contains("1X2") && !m.contains("félidő") -> when (o) {
                "Hazai" -> "$home nyer"
                "Vendég" -> "$away nyer"
                else -> o
            }
            m.startsWith("Mindkét") -> if (o == "Igen") "Mindkét csapat szerez gólt" else "Nem szerez gólt mindkét csapat"
            m.startsWith("Gólok száma") || BetMarkets.isLineMarket(m) -> if (o.contains("gól")) o else "$o gól"
            m == BetMarkets.PART_SINGLE || m == BetMarkets.DOUBLE_CHANCE -> plain(o, home, away)
            else -> m.substringBefore(" (").ifBlank { m } + ": " + o
        }
    }

    private fun plain(part: String, home: String, away: String): String = when (part) {
        "Hazai" -> "$home nyer"
        "Vendég" -> "$away nyer"
        "Igen" -> "Mindkét csapat szerez gólt"
        "Nem" -> "Nem szerez gólt mindkét csapat"
        else -> BetMarkets.describePart(part, home, away)
    }
}
