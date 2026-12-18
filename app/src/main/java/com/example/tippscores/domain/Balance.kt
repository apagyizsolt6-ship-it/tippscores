package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import java.util.Calendar

/** Az Egyenleg oldal számai: a hónap napról napra, és hogy miben megy jól a tippelés. */
object Balance {

    /** [total]: a hónap egyenlege az adott nap végén. */
    class Day(val day: Int, val total: Double)

    /** [per100]: 100 Ft tétre jutó haszon, minden tippet külön fogadásnak véve. */
    class Slice(val label: String, val count: Int, val won: Int, val per100: Double)

    enum class By(val label: String) { MARKET("Piacok"), LEAGUE("Ligák"), ODDS("Szorzósáv"), DAY("Napok") }

    private val DAYS = listOf("Hétfő", "Kedd", "Szerda", "Csütörtök", "Péntek", "Szombat", "Vasárnap")
    private val BANDS = listOf("1,50 alatt", "1,50–1,99", "2,00–2,99", "3,00 fölött")

    fun days(slips: List<Slip>, year: Int, month: Int, lastDay: Int): List<Day> {
        val by = ProfitCalendar.month(slips, year, month)
        var sum = 0.0
        return (1..lastDay).map { d ->
            sum += by[d]?.profit ?: 0.0
            Day(d, sum)
        }
    }

    fun inMonth(slips: List<Slip>, year: Int, month: Int): List<Slip> {
        val cal = Calendar.getInstance()
        return slips.filter {
            cal.timeInMillis = it.createdAt
            cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) == month
        }
    }

    /** A lezárt, érvényes lábak száma. */
    fun legCount(slips: List<Slip>): Int = slips.sumOf { s -> s.legs.count { counts(it) } }

    private fun counts(l: SlipLeg) = l.won != null && !l.voided && l.odd > 1.0

    fun kind(l: SlipLeg): String {
        val m = l.market
        val o = l.outcome
        return when {
            m == BetMarkets.BUILDER -> "Több tipp egyben"
            BetMarkets.isCountMarket(m) -> if (BetMarkets.isCardMarket(m)) "Lapok" else "Szögletek"
            m.contains("félidő") || m.startsWith("Félidő") || BetMarkets.isHalfPart(o) -> "Félidő"
            m == BetMarkets.ASIAN || m.contains("endikep") -> "Hendikep"
            m.startsWith("Pontos") || o.startsWith("Pontos eredmény") -> "Végeredmény"
            m.startsWith("Mindkét") -> "Mindkettő lő gólt"
            m == BetMarkets.DOUBLE_CHANCE -> "Kétesélyes"
            m.contains("1X2") -> "Ki nyer"
            m.startsWith("Gólok száma") || BetMarkets.isLineMarket(m) -> "Gólszám"
            else -> "Egyéb"
        }
    }

    /** A legjobbtól a leggyengébbig; a napok és a szorzósávok a saját sorrendjükben. */
    fun slices(slips: List<Slip>, by: By): List<Slice> {
        class Acc(var n: Int = 0, var won: Int = 0, var sum: Double = 0.0)
        val acc = LinkedHashMap<String, Acc>()
        val cal = Calendar.getInstance()
        slips.forEach { s ->
            s.legs.filter { counts(it) }.forEach { l ->
                val key = when (by) {
                    By.MARKET -> kind(l)
                    By.LEAGUE -> l.leagueName.ifBlank { "Ismeretlen liga" }
                    By.ODDS -> BANDS[if (l.odd < 1.5) 0 else if (l.odd < 2.0) 1 else if (l.odd < 3.0) 2 else 3]
                    By.DAY -> {
                        cal.timeInMillis = s.createdAt
                        DAYS[(cal.get(Calendar.DAY_OF_WEEK) + 5) % 7]
                    }
                }
                val a = acc.getOrPut(key) { Acc() }
                a.n++
                if (l.won == true) a.won++
                a.sum += if (l.won == true) l.odd - 1.0 else -1.0
            }
        }
        val all = acc.map { (k, a) -> Slice(k, a.n, a.won, a.sum / a.n * 100.0) }
        return when (by) {
            By.ODDS -> all.sortedBy { BANDS.indexOf(it.label) }
            By.DAY -> all.sortedBy { DAYS.indexOf(it.label) }
            By.LEAGUE -> all.sortedByDescending { it.count }.take(8).sortedByDescending { it.per100 }
            else -> all.sortedByDescending { it.per100 }
        }
    }

    /** Egy mondat a legjobb és a leggyengébb piacról; null, ha még kevés a tipp ([MIN] kell mindegyikhez). */
    fun verdict(markets: List<Slice>): String? {
        val sure = markets.filter { it.count >= MIN }
        val best = sure.maxByOrNull { it.per100 }?.takeIf { it.per100 >= 3.0 }
        val worst = sure.minByOrNull { it.per100 }?.takeIf { it.per100 <= -3.0 }
        return when {
            best != null && worst != null -> "Eddig a „${best.label}” megy a legjobban, a „${worst.label}” viszi a legtöbbet."
            best != null -> "Eddig a „${best.label}” megy a legjobban."
            worst != null -> "Eddig a „${worst.label}” viszi a legtöbbet."
            else -> null
        }
    }

    const val MIN = 5
}
