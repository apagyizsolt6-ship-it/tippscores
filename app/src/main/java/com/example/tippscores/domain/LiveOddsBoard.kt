package com.example.tippscores.domain

import com.example.tippscores.data.model.LiveOdds
import com.example.tippscores.data.model.LiveOddsLine
import com.example.tippscores.data.model.LiveOddsMatch
import com.example.tippscores.data.model.LiveOddsMarket

/** Az Élő fül „Odds” nézetének számításai: a piacok felismerése és a szorzómozgás követése. */
object LiveOddsBoard {

    private val EXCLUDED = listOf("half", "1st", "2nd", "team", "asian", "corner", "card", "handicap", "minute")

    private fun clean(market: LiveOddsMarket): Boolean {
        val name = market.name.lowercase()
        return EXCLUDED.none { name.contains(it) } && !market.suspended
    }

    private fun price(line: LiveOddsLine?): Double? =
        line?.takeIf { !it.suspended }?.odd?.takeIf { it > 1.0 }

    /** (hazai, döntetlen, vendég) szorzó a mérkőzés végkimenetele piacból; null, ha nincs ilyen. */
    fun result(odds: LiveOdds): Triple<Double?, Double?, Double?>? {
        val market = odds.markets.firstOrNull { m ->
            val name = m.name.lowercase()
            clean(m) && m.lines.size == 3 &&
                listOf("fulltime result", "full time result", "match result", "match winner", "1x2", "3way", "3-way")
                    .any { name.contains(it) }
        } ?: return null

        fun slot(line: LiveOddsLine, index: Int): Int = when (line.name.trim().lowercase()) {
            "home", "1" -> 0
            "draw", "x" -> 1
            "away", "2" -> 2
            else -> index
        }

        val out = arrayOfNulls<Double>(3)
        market.lines.forEachIndexed { i, line ->
            val s = slot(line, i).coerceIn(0, 2)
            out[s] = price(line)
        }
        return Triple(out[0], out[1], out[2])
    }

    private fun number(text: String?): Double? =
        Regex("(\\d+(?:[.,]\\d+)?)").find(text.orEmpty())?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()

    /** (több mint, kevesebb mint) szorzó a megadott gólvonalra (alapból 2,5); null, ha nincs ilyen. */
    fun total(odds: LiveOdds, line: Double = 2.5): Pair<Double?, Double?>? {
        for (market in odds.markets) {
            val name = market.name.lowercase()
            if (!clean(market)) continue
            if (!(name.contains("over/under") || name.contains("total goals") || name.contains("goals over") ||
                    name.contains("goal line") || name.contains("over under"))
            ) continue

            var over: Double? = null
            var under: Double? = null
            var found = false
            for (l in market.lines) {
                val n = number(l.handicap) ?: number(l.name) ?: continue
                if (kotlin.math.abs(n - line) > 0.001) continue
                found = true
                val low = l.name.lowercase()
                if (low.contains("over")) over = price(l)
                if (low.contains("under")) under = price(l)
            }
            if (found) return over to under
        }
        return null
    }

    /** (igen, nem) szorzó a „mindkét csapat szerez gólt” piacból; null, ha nincs ilyen. */
    fun btts(odds: LiveOdds): Pair<Double?, Double?>? {
        val market = odds.markets.firstOrNull { m ->
            val name = m.name.lowercase()
            clean(m) && (name.contains("both teams to score") || name.contains("btts"))
        } ?: return null
        val yes = market.lines.firstOrNull { it.name.trim().lowercase() == "yes" }
        val no = market.lines.firstOrNull { it.name.trim().lowercase() == "no" }
        return price(yes) to price(no)
    }

    /** Az összes követett szorzó egy meccsre, kulcs: „azonosító|piac”. */
    fun snapshot(row: LiveOddsMatch): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        val id = row.mainId
        result(row.odds)?.let { (h, d, a) ->
            h?.let { out["$id|r0"] = it }; d?.let { out["$id|r1"] = it }; a?.let { out["$id|r2"] = it }
        }
        total(row.odds)?.let { (o, u) ->
            o?.let { out["$id|o"] = it }; u?.let { out["$id|u"] = it }
        }
        btts(row.odds)?.let { (y, n) ->
            y?.let { out["$id|y"] = it }; n?.let { out["$id|n"] = it }
        }
        return out
    }

    fun snapshot(rows: List<LiveOddsMatch>): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        rows.forEach { out.putAll(snapshot(it)) }
        return out
    }

    /**
     * A mozgás-jelzők frissítése: ha egy szorzó változott az előző lekérés óta, az irány (+1 emelkedett,
     * −1 esett) lesz az új jelző; ha nem változott, a korábbi jelző megmarad, hogy ne villogjon.
     */
    fun updateMoves(prev: Map<String, Double>, next: Map<String, Double>, old: Map<String, Int>): Map<String, Int> {
        val out = HashMap<String, Int>()
        for ((key, now) in next) {
            val before = prev[key]
            if (before != null && kotlin.math.abs(now - before) > 0.004) {
                out[key] = if (now > before) 1 else -1
            } else {
                old[key]?.let { out[key] = it }
            }
        }
        return out
    }

    /** True, ha a szorzó a megfigyelés kezdete óta legalább [pct] arányban elmozdult. */
    fun bigMove(base: Double?, now: Double?, pct: Double = 0.05): Boolean =
        base != null && now != null && base > 0.0 && kotlin.math.abs(now / base - 1.0) >= pct

    /** Rendezés: a nálad lévő meccsek előre, aztán az előrehaladottabb meccsek. */
    fun sort(rows: List<LiveOddsMatch>, mine: Set<String>): List<LiveOddsMatch> =
        rows.sortedWith(
            compareByDescending<LiveOddsMatch> { it.mainId in mine }
                .thenByDescending { LiveModel.parseMinute(it.odds.minute) ?: -1 }
        )
}
