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
            m == BetMarkets.PART_SINGLE && MoreMarkets.mine(o) && MoreMarkets.line(o) != null -> single(o)
            m == BetMarkets.PART_SINGLE && !o.startsWith("Pontos eredmény") && !BetMarkets.isHalfPart(o) && !BetMarkets.isCountPart(o) -> single(o)
            m == BetMarkets.PART_SINGLE && BetMarkets.isCountPart(o) -> if (BetMarkets.kindOf(o).contains(BetMarkets.CARD)) "Lapok" else "Szögletek"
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

    /** Az önálló részpiacok a kimenetelük alapján. */
    private fun single(o: String): String = when {
        MoreMarkets.mine(o) -> when (MoreMarkets.line(o)?.kind?.total ?: MoreMarkets.kindOf(o)) {
            MoreMarkets.Kind.OFFSIDE.total -> "Lesek"
            MoreMarkets.Kind.FOUL.total -> "Szabálytalanság"
            MoreMarkets.Kind.ON_TARGET.total -> "Kapura lövések"
            MoreMarkets.Kind.CORNER.total -> "Szögletek"
            MoreMarkets.Kind.CARD.total, MoreMarkets.Kind.RED.total -> "Lapok"
            else -> "Egyéb"
        }
        o == "Hazai" || o == "Vendég" || o == "Döntetlen" -> "Ki nyer"
        o == "Igen" || o == "Nem" -> "Mindkettő lő gólt"
        o == BetMarkets.DC_HOME || o == BetMarkets.DC_AWAY || o == BetMarkets.DC_NO_DRAW -> "Kétesélyes"
        o.startsWith("Több mint") || o.startsWith("Kevesebb mint") || o.startsWith("Pontos gólszám") || o.startsWith("Gólszám: ") || o == BetMarkets.EVEN || o == BetMarkets.ODD -> "Gólszám"
        o.contains("nyer") -> "Gólkülönbség"
        o.startsWith("Hazai") || o.startsWith("Vendég") -> "Egy csapat góljai"
        else -> "Egyéb"
    }

    /** Egy piac vonalanként: „21,5 felett”, „8,5 alatt”. [label]: a [slices] egyik piaca. A legtöbbet játszott vonal van elöl. */
    fun lines(slips: List<Slip>, label: String): List<Slice> =
        slips.flatMap { it.legs }.filter { counts(it) && kind(it) == label }.groupBy { lineOf(it) }.map { (k, l) ->
            Slice(k, l.size, l.count { it.won == true }, l.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 } / l.size * 100.0)
        }.sortedWith(compareByDescending<Slice> { it.count }.thenBy { it.label })

    private val LINE = Regex("(Több|Kevesebb) mint (\\d+(?:,\\d+)?)")
    private fun lineOf(l: SlipLeg): String {
        val m = LINE.findAll(l.outcome).toList().singleOrNull()?.destructured ?: return if (l.market == BetMarkets.BUILDER) "${BetMarkets.parts(l.outcome).size} részes" else l.outcome.take(40)
        val half = if (l.outcome.startsWith("1. félidő")) "1. félidő, " else if (l.outcome.startsWith("2. félidő")) "2. félidő, " else ""
        val team = if (l.outcome.contains("Hazai ")) "hazai, " else if (l.outcome.contains("Vendég ")) "vendég, " else ""
        return (half + team + m.component2() + (if (m.component1() == "Több") " felett" else " alatt")).replaceFirstChar { it.uppercase() }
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
        // Az összes hozott, illetve elvitt pénz számít, nem a tippenkénti arány: 59 gyenge tipp többe kerül, mint 9
        val sure = markets.filter { it.count >= MIN && it.label != "Egyéb" }
        val best = sure.maxByOrNull { it.per100 * it.count }?.takeIf { it.per100 >= 3.0 }
        val worst = sure.minByOrNull { it.per100 * it.count }?.takeIf { it.per100 <= -3.0 }
        return when {
            best != null && worst != null -> "A legtöbb pénzt a „${best.label}” hozza, és a „${worst.label}” viszi el."
            best != null -> "A legtöbb pénzt a „${best.label}” hozza."
            worst != null -> "A legtöbb pénzt a „${worst.label}” viszi el."
            else -> null
        }
    }

    class Lucky(val wins: Int, val without: Double)

    /** Hány legnagyobb nyereményen áll a plusz: ha legfeljebb öt nélkül mínusz lenne, megmondja, mennyi. Különben null. */
    fun lucky(slips: List<Slip>): Lucky? {
        val p = slips.mapNotNull { it.profit }
        val total = p.sum()
        if (total <= 0.0 || p.size < 10) return null
        var rest = total
        p.filter { it > 0 }.sortedDescending().take(5).forEachIndexed { i, v ->
            rest -= v
            if (rest < 0.0) return Lucky(i + 1, rest)
        }
        return null
    }

    const val MIN = 5
}
