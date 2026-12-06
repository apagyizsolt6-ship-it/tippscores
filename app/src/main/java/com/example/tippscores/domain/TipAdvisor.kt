package com.example.tippscores.domain

import com.example.tippscores.data.model.Match
import java.util.Locale
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln

/** A tippajánló piaccsoportjai. A [key] a tipp azonosítójának előtagja. */
enum class AdvisorGroup(val label: String, val key: String, val rankWeight: Double) {
    RESULT("1X2", "1X2", 1.00),
    // A kétesély majdnem mindig a legvalószínűbb, de kevés információt hordoz: a fő tippnél enyhén hátrébb sorolódik
    DOUBLE("Kétesély", "DC", 0.88),
    GOALS("Gólok 2,5", "OU25", 1.00),
    BTTS("Mindkét csapat gól", "BTTS", 0.97),
    CORNERS("Szöglet", "COR", 0.98),
    CARDS("Lap", "CRD", 0.95);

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

/** A bajnokság súlya: a rangos ligák adata és modellje megbízhatóbb, az utánpótlás-/tartalékligáké kevésbé. */
enum class LeagueTier(val label: String, val trust: Double, val rankWeight: Double) {
    TOP5("Top 5", 1.00, 1.12),
    MAJOR("Rangos", 0.97, 1.05),
    STANDARD("Átlagos", 0.92, 1.00),
    MINOR("Alsóbb / utánpótlás", 0.80, 0.82);

    companion object {
        private val minorLeague = Regex(
            """\bu-?(1[5-9]|2[0-3])\b|youth|reserve|junior|juvenil|primavera|amateur|regional|tercera|oberliga|""" +
                """landesliga|verbandsliga|kreisliga|bezirks|liga 3\b|liga 4\b|\biii liga|\biv liga|division 3|3rd division"""
        )
        private val minorTeam = Regex(
            """\bu-?(1[5-9]|2[0-3])\b|\b(ii|iii)$|\bb$|reserves?$|\bres\.?$|juniors?|youth|academy|""" +
                """\b(199\d|200\d|201\d|2025|2026)\b"""
        )
        private val majorLeague = listOf(
            "eredivisie", "primeira liga", "liga portugal", "championship", "super lig", "süper lig", "pro league",
            "premiership", "serie b", "2. bundesliga", "ligue 2", "segunda", "laliga 2", "serie a", "liga mx", "mls",
            "primera division", "primera división", "ekstraklasa", "superliga", "allsvenskan", "eliteserien", "nb i",
            "champions league", "europa league", "conference league", "super league", "bundesliga", "premier league"
        )

        fun of(match: Match): LeagueTier {
            if (match.presetOrder >= 0) return TOP5
            val league = match.leagueName.lowercase(Locale.ROOT)
            if (minorLeague.containsMatchIn(league)) return MINOR
            val h = match.homeTeam.lowercase(Locale.ROOT).trim()
            val a = match.awayTeam.lowercase(Locale.ROOT).trim()
            if (minorTeam.containsMatchIn(h) || minorTeam.containsMatchIn(a)) return MINOR
            if (majorLeague.any { league.contains(it) }) return MAJOR
            return STANDARD
        }
    }
}

/** A tipp súlya egyetlen szóban: az esély és az adatminőség együtt. */
enum class Conviction(val label: String, val stars: String) {
    STRONG("Erős", "★★★"),
    SOLID("Stabil", "★★☆"),
    LEAN("Tájékoztató", "★☆☆")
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
    /** Kalibrált esély (a nyers modell-értéknél óvatosabb, főleg gyenge adatnál és alsóbb ligákban). */
    val prob: Double,
    /** Adatminőség 0–100. */
    val quality: Int,
    val reasons: List<String>,
    /** Ha a tipp szelvényre tehető (a szelvény ezt a piacot ki tudja értékelni), a piac és a kimenetel neve. */
    val slipMarket: String? = null,
    val slipOutcome: String? = null,
    /** A vonalak részletei szöglet- és lappiacnál. */
    val detail: String? = null,
    val leagueTier: LeagueTier = LeagueTier.STANDARD,
    /** A kalibrálás előtti modell-esély. */
    val rawProb: Double = prob,
    /** A modell várható góljai (0, ha nem ismert). */
    val expHome: Double = 0.0,
    val expAway: Double = 0.0
) {
    val tier: QualityTier get() = QualityTier.of(quality)

    /** Rangsor-pontszám: az esély, az adatminőséggel súlyozva. */
    val score: Double get() = prob * (0.55 + quality / 222.0)

    /** Rangsor a meccsen belüli fő tipp és a nap listája számára: pontszám × liga- és piacsúly. */
    val rank: Double get() = score * leagueTier.rankWeight * group.rankWeight

    /** 0–100: az esély 50% fölötti része és az adatminőség együtt. */
    val confidence: Int
        get() = (((prob - 0.5) / 0.4).coerceIn(0.0, 1.0) * 60.0 + quality * 0.4).toInt().coerceIn(0, 100)

    val conviction: Conviction
        get() = when {
            confidence >= 72 && leagueTier != LeagueTier.MINOR -> Conviction.STRONG
            confidence >= 52 -> Conviction.SOLID
            else -> Conviction.LEAN
        }

    /** A modell szerinti reális szorzó: efölött már érdemes, alatta nem. */
    val fairOdds: Double get() = 1.0 / prob.coerceIn(0.01, 1.0)

    val fullKey: String get() = "$matchId|$key"
}

/** Egy meccs ajánlata: a fő tipp és a többi. */
data class MatchAdvice(
    val headline: AdvisorPick,
    val others: List<AdvisorPick>,
    val expHome: Double,
    val expAway: Double
) {
    val matchId: String get() = headline.matchId
    val all: List<AdvisorPick> get() = listOf(headline) + others
}

/** Egy összeállított többes ajánlat (egy-egy láb különböző meccsről). */
data class AdvisorCombo(val legs: List<AdvisorPick>) {
    /** Az együttes esély a lábak függetlenségét feltételezve. */
    val prob: Double get() = legs.fold(1.0) { acc, p -> acc * p.prob }
    val fairOdds: Double get() = 1.0 / prob.coerceIn(0.001, 1.0)
}

object TipAdvisor {

    const val MIN_PROB = 0.50
    const val MIN_COUNT_PROB = 0.55

    /** A kalibrált esély felső határa (a modell nem mondhat 90% fölötti biztosat). */
    private const val CAP = 0.90
    private const val CAP_DOUBLE = 0.92

    private fun pct(p: Double): String = String.format(Locale.US, "%.0f%%", p * 100)

    private fun line1(v: Double): String = String.format(Locale.US, "%.1f", v).replace('.', ',')

    /**
     * Az esély óvatosabbá tétele: a logit-skálán visszahúzzuk a 50% felé, annál erősebben, minél gyengébb
     * az adat és minél alsóbb a bajnokság, és egy felső korlát alá szorítjuk.
     */
    fun calibrate(p: Double, quality: Int, tier: LeagueTier, group: AdvisorGroup): Double {
        val c = p.coerceIn(0.005, 0.995)
        val k = (0.62 + 0.30 * quality.coerceIn(0, 100) / 100.0) * tier.trust
        val shrunk = 1.0 / (1.0 + exp(-ln(c / (1.0 - c)) * k))
        val cap = if (group == AdvisorGroup.DOUBLE) CAP_DOUBLE else CAP
        return shrunk.coerceAtMost(cap)
    }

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
        stats: TeamStatIndex?,
        /** A forma és a hiányzók sorai a kártyára (ProSignals); üres, ha nincs ilyen adat. */
        signalLines: List<String> = emptyList()
    ): List<AdvisorPick> {
        val out = ArrayList<AdvisorPick>()
        val quality = goalQuality(p, playedAvg)
        val label = "${match.leagueCountry} • ${match.leagueName}"
        val top5 = match.presetOrder >= 0
        val tier = LeagueTier.of(match)

        val goalReasons = ArrayList<String>().apply {
            add(String.format(Locale.US, "Várható gólok: %.1f – %.1f", p.expectedHomeGoals, p.expectedAwayGoals))
            add(if (p.usedStandings) "A tabella alapján" else "Tabella nélkül")
            if (p.usedHistory) add("Az előző szezonok adataival (liga-átlag, hazai előny, csapaterősség)")
            if (signalLines.isNotEmpty()) addAll(signalLines)
            else add("Forma és hiányzók nincsenek figyelembe véve (nincs rá adat)")
            if (tier == LeagueTier.MINOR) add("Alsóbb ligás vagy utánpótlás-mérkőzés: a becslés óvatosabb")
        }

        fun add(
            key: String, group: AdvisorGroup, text: String, raw: Double, q: Int,
            reasons: List<String>, market: String? = null, outcome: String? = null, detail: String? = null
        ) {
            val prob = calibrate(raw, q, tier, group)
            val why = if (raw - prob >= 0.02) reasons + "Nyers modell-esély: ${pct(raw)}, az adatminőséggel korrigált: ${pct(prob)}" else reasons
            out += AdvisorPick(
                matchId = match.id, leagueId = match.leagueId, leagueLabel = label,
                home = match.homeTeam, away = match.awayTeam, status = match.status, top5 = top5,
                key = key, group = group, label = text, prob = prob, quality = q, reasons = why,
                slipMarket = market, slipOutcome = outcome, detail = detail,
                leagueTier = tier, rawProb = raw,
                expHome = p.expectedHomeGoals, expAway = p.expectedAwayGoals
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
            countPick(match, e, "COR", AdvisorGroup.CORNERS, "szöglet", CountModel.CORNER_DISPERSION, top5, label, tier, p)?.let { out += it }
        }
        stats?.cards(match.homeTeam, match.awayTeam, match.homeTeamId, match.awayTeamId)?.let { e ->
            countPick(match, e, "CRD", AdvisorGroup.CARDS, "lap", CountModel.CARD_DISPERSION, top5, label, tier, p)?.let { out += it }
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
        leagueLabel: String,
        tier: LeagueTier,
        p: ModelPrediction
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
        val prob = calibrate(best.prob, q, tier, group)
        val detail = String.format(Locale.US, "Várható: %.1f %s (hazai %.1f – vendég %.1f). ", e.total, noun, e.home, e.away) +
            "Több mint: " + lines.indices.joinToString(" • ") { line1(lines[it]) + ": " + pct(overProbs[it]) }
        val text = (if (best.over) "Több mint " else "Kevesebb mint ") + line1(best.line) + " " + noun
        return AdvisorPick(
            matchId = match.id, leagueId = match.leagueId, leagueLabel = leagueLabel,
            home = match.homeTeam, away = match.awayTeam, status = match.status, top5 = top5,
            key = "$prefix:${if (best.over) "O" else "U"}:${best.line}",
            group = group, label = text, prob = prob, quality = q,
            reasons = listOf(
                "A két csapat korábbi meccsein mért ${noun}átlagából, a bajnokság átlagához húzva (${e.sample} meccs mintájából)",
                "Eloszlás: túlszórt (a szögletek és lapok szórása nagyobb a gólokénál)"
            ),
            detail = detail,
            leagueTier = tier, rawProb = best.prob,
            expHome = p.expectedHomeGoals, expAway = p.expectedAwayGoals
        )
    }

    /** A szűrt tippekből meccsenként ajánlat: fő tipp (a legjobb rangú) és a többi, a pontszám szerint. */
    fun advice(picks: List<AdvisorPick>): List<MatchAdvice> =
        picks.groupBy { it.matchId }.values.map { list ->
            val sorted = list.sortedByDescending { it.rank }
            val head = sorted.first()
            MatchAdvice(head, sorted.drop(1), head.expHome, head.expAway)
        }

    /** A nap legjobb tippjei: meccsenként a legjobb, jó adatminőségű és kellően esélyes tipp. */
    fun top(
        picks: List<AdvisorPick>,
        limit: Int = 5,
        minProb: Double = 0.62,
        minQuality: Int = 55,
        allowMinor: Boolean = false
    ): List<AdvisorPick> =
        picks.filter { it.prob >= minProb && it.quality >= minQuality && (allowMinor || it.leagueTier != LeagueTier.MINOR) }
            .groupBy { it.matchId }
            .mapNotNull { (_, list) -> list.maxByOrNull { it.rank } }
            .sortedByDescending { it.rank }
            .take(limit)

    /**
     * Biztonságos többes: a legerősebb, különböző meccsekről választott [size] láb (a nem alsóbb ligás,
     * jó adatú, 66% feletti tippekből). Null, ha nincs elég jelölt.
     */
    fun safeCombo(picks: List<AdvisorPick>, size: Int = 3): AdvisorCombo? {
        val legs = top(picks, limit = size, minProb = 0.66, minQuality = 60)
        return if (legs.size >= size) AdvisorCombo(legs) else null
    }
}
