package com.example.tippscores.domain

import com.example.tippscores.data.model.Match
import java.util.Locale
import kotlin.math.floor

/** A tippajánló piaccsoportjai. A [key] a tipp azonosítójának előtagja. */
enum class AdvisorGroup(val label: String, val key: String) {
    RESULT("1X2", "1X2"),
    DOUBLE("Kétesély", "DC"),
    GOALS("Gólok 2,5", "OU25"),
    BTTS("Mindkét csapat gól", "BTTS"),
    CORNERS("Szöglet", "COR"),
    CARDS("Lap", "CRD");

    companion object {
        fun fromKey(key: String): AdvisorGroup? = values().firstOrNull { key.startsWith(it.key + ":") }
    }
}

enum class QualityTier(val label: String) {
    GOOD("jó adat"),
    MEDIUM("közepes adat"),
    WEAK("kevés adat");

    companion object {
        fun of(quality: Int): QualityTier = when {
            quality >= 65 -> GOOD
            quality >= 45 -> MEDIUM
            else -> WEAK
        }
    }
}

/** Egy esély-alapú tipp: a szorzótól függetlenül azt mondja, mi a legvalószínűbb, és mennyire megalapozott. */
data class AdvisorPick(
    val matchId: String,
    val leagueId: String?,
    val leagueLabel: String,
    val home: String,
    val away: String,
    val status: String,
    val top5: Boolean,
    /** Azonosító: „1X2:H”, „DC:1X”, „OU25:O”, „BTTS:Y”, „COR:O:9.5”, „CRD:U:4.5”. */
    val key: String,
    val group: AdvisorGroup,
    val label: String,
    val prob: Double,
    /** Adatminőség 0–100. */
    val quality: Int,
    val reasons: List<String>,
    /** Ha a tipp szelvényre tehető (a szelvény ezt a piacot ki tudja értékelni), a piac és a kimenetel neve. */
    val slipMarket: String? = null,
    val slipOutcome: String? = null,
    /** A vonalak részletei szöglet- és lappiacnál. */
    val detail: String? = null
) {
    val tier: QualityTier get() = QualityTier.of(quality)

    /** Rangsor-pontszám: az esély, az adatminőséggel súlyozva. */
    val score: Double get() = prob * (0.55 + quality / 222.0)

    val fullKey: String get() = "$matchId|$key"
}

object TipAdvisor {

    const val MIN_PROB = 0.50
    const val MIN_COUNT_PROB = 0.55

    private fun pct(p: Double): String = String.format(Locale.US, "%.0f%%", p * 100)

    private fun line1(v: Double): String = String.format(Locale.US, "%.1f", v).replace('.', ',')

    /** Gól-alapú piacok adatminőségi pontszáma. */
    fun goalQuality(p: ModelPrediction, playedAvg: Double): Int {
        var q = 0
        if (p.usedStandings) q += 30
        q += (playedAvg * 2.5).coerceIn(0.0, 25.0).toInt()
        if (p.usedHistory) q += 20
        if (p.usedForm) q += 10
        if (p.usedVenueForm) q += 5
        if (p.usedHeadToHead) q += 5
        return q.coerceIn(0, 100)
    }

    /** Szöglet- és lappiac adatminősége a két csapat mintanagyságából. */
    fun countQuality(sample: Int): Int = (25 + sample * 5 + if (sample >= 15) 10 else 0).coerceIn(0, 100)

    /** A középső három vonal a várható érték körül (x,5-ösek). */
    fun lines(mean: Double): List<Double> {
        val base = floor(mean) + 0.5
        return listOf(base - 1.0, base, base + 1.0).filter { it > 0.0 }
    }

    /** Egy meccs összes értelmezhető tippje (csoportonként a legjobb oldallal). */
    fun picksFor(
        match: Match,
        p: ModelPrediction,
        playedAvg: Double,
        stats: TeamStatIndex?
    ): List<AdvisorPick> {
        val out = ArrayList<AdvisorPick>()
        val quality = goalQuality(p, playedAvg)
        val label = "${match.leagueCountry} • ${match.leagueName}"
        val top5 = match.presetOrder >= 0

        val goalReasons = ArrayList<String>().apply {
            add(String.format(Locale.US, "Várható gólok: %.1f – %.1f", p.expectedHomeGoals, p.expectedAwayGoals))
            add(if (p.usedStandings) "A tabella alapján" else "Tabella nélkül")
            if (p.usedHistory) add("Az előző szezonok adataival (liga-átlag, hazai előny, csapaterősség)")
            add("Forma és hiányzók részben vagy egyáltalán nincsenek figyelembe véve")
        }

        fun add(
            key: String, group: AdvisorGroup, text: String, prob: Double, q: Int,
            reasons: List<String>, market: String? = null, outcome: String? = null, detail: String? = null
        ) {
            out += AdvisorPick(
                matchId = match.id, leagueId = match.leagueId, leagueLabel = label,
                home = match.homeTeam, away = match.awayTeam, status = match.status, top5 = top5,
                key = key, group = group, label = text, prob = prob, quality = q, reasons = reasons,
                slipMarket = market, slipOutcome = outcome, detail = detail
            )
        }

        // --- 1X2 ---
        val result = listOf(
            Triple("1X2:H", "${match.homeTeam} nyer", p.homeWin),
            Triple("1X2:D", "Döntetlen", p.draw),
            Triple("1X2:A", "${match.awayTeam} nyer", p.awayWin)
        ).maxByOrNull { it.third }!!
        add(
            result.first, AdvisorGroup.RESULT, result.second, result.third, quality,
            listOf("Esélyek: hazai ${pct(p.homeWin)} • döntetlen ${pct(p.draw)} • vendég ${pct(p.awayWin)}") + goalReasons,
            "Mérkőzés kimenetele (1X2)",
            when (result.first) { "1X2:H" -> "Hazai"; "1X2:D" -> "Döntetlen"; else -> "Vendég" }
        )

        // --- Kétesély ---
        val dc = listOf(
            Triple("DC:1X", "${match.homeTeam} vagy döntetlen (1X)", p.homeWin + p.draw),
            Triple("DC:X2", "${match.awayTeam} vagy döntetlen (X2)", p.awayWin + p.draw),
            Triple("DC:12", "Nem lesz döntetlen (12)", p.homeWin + p.awayWin)
        ).maxByOrNull { it.third }!!
        add(dc.first, AdvisorGroup.DOUBLE, dc.second, dc.third, quality, goalReasons)

        // --- Gólok 2,5 ---
        if (p.over25 >= 0.5) {
            add(
                "OU25:O", AdvisorGroup.GOALS, "Több mint 2,5 gól", p.over25, quality,
                listOf("Esély: ${pct(p.over25)}") + goalReasons, "Gólok (2,5)", "Több mint 2,5"
            )
        } else {
            add(
                "OU25:U", AdvisorGroup.GOALS, "Kevesebb mint 2,5 gól", 1.0 - p.over25, quality,
                listOf("Esély: ${pct(1.0 - p.over25)}") + goalReasons, "Gólok (2,5)", "Kevesebb mint 2,5"
            )
        }

        // --- Mindkét csapat szerez gólt ---
        if (p.bothTeamsScore >= 0.5) {
            add(
                "BTTS:Y", AdvisorGroup.BTTS, "Mindkét csapat szerez gólt", p.bothTeamsScore, quality,
                listOf("Esély: ${pct(p.bothTeamsScore)}") + goalReasons, "Mindkét csapat szerez gólt", "Igen"
            )
        } else {
            add(
                "BTTS:N", AdvisorGroup.BTTS, "Nem szerez mindkét csapat gólt", 1.0 - p.bothTeamsScore, quality,
                listOf("Esély: ${pct(1.0 - p.bothTeamsScore)}") + goalReasons, "Mindkét csapat szerez gólt", "Nem"
            )
        }

        // --- Szöglet és lap ---
        stats?.corners(match.homeTeam, match.awayTeam, match.homeTeamId, match.awayTeamId)?.let { e ->
            countPick(match, e, "COR", AdvisorGroup.CORNERS, "szöglet", CountModel.CORNER_DISPERSION, top5, label)?.let { out += it }
        }
        stats?.cards(match.homeTeam, match.awayTeam, match.homeTeamId, match.awayTeamId)?.let { e ->
            countPick(match, e, "CRD", AdvisorGroup.CARDS, "lap", CountModel.CARD_DISPERSION, top5, label)?.let { out += it }
        }

        return out
    }

    private fun countPick(
        match: Match,
        e: CountExpectation,
        prefix: String,
        group: AdvisorGroup,
        noun: String,
        dispersion: Double,
        top5: Boolean,
        leagueLabel: String
    ): AdvisorPick? {
        val lines = lines(e.total)
        if (lines.isEmpty()) return null
        data class Side(val over: Boolean, val line: Double, val prob: Double)

        val sides = ArrayList<Side>()
        val overProbs = lines.map { CountModel.over(e.total, it, dispersion) }
        lines.forEachIndexed { i, line ->
            sides += Side(true, line, overProbs[i])
            sides += Side(false, line, 1.0 - overProbs[i])
        }
        val best = sides.maxByOrNull { it.prob } ?: return null
        if (best.prob < MIN_COUNT_PROB) return null

        val q = countQuality(e.sample)
        val detail = String.format(Locale.US, "Várható: %.1f %s (hazai %.1f – vendég %.1f). ", e.total, noun, e.home, e.away) +
            "Több mint: " + lines.indices.joinToString(" • ") { line1(lines[it]) + ": " + pct(overProbs[it]) }
        val text = (if (best.over) "Több mint " else "Kevesebb mint ") + line1(best.line) + " " + noun
        return AdvisorPick(
            matchId = match.id, leagueId = match.leagueId, leagueLabel = leagueLabel,
            home = match.homeTeam, away = match.awayTeam, status = match.status, top5 = top5,
            key = "$prefix:${if (best.over) "O" else "U"}:${best.line}",
            group = group, label = text, prob = best.prob, quality = q,
            reasons = listOf(
                "A két csapat korábbi meccsein mért ${noun}átlagából, a bajnokság átlagához húzva (${e.sample} meccs mintájából)",
                "Eloszlás: túlszórt (a szögletek és lapok szórása nagyobb a gólokénál)"
            ),
            detail = detail
        )
    }

    /** A nap legjobb tippjei: meccsenként a legjobb, jó adatminőségű és kellően esélyes tipp. */
    fun top(picks: List<AdvisorPick>, limit: Int = 5, minProb: Double = 0.62, minQuality: Int = 55): List<AdvisorPick> =
        picks.filter { it.prob >= minProb && it.quality >= minQuality }
            .groupBy { it.matchId }
            .mapNotNull { (_, list) -> list.maxByOrNull { it.score } }
            .sortedByDescending { it.score }
            .take(limit)
}
