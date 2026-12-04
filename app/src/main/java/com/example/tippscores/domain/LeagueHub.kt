package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedPrediction
import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.model.StandingRow

/** Egy csapat erőssége a szezon-adatból (1,0 = a liga átlaga). */
data class TeamStrength(val name: String, val attack: Double, val defense: Double, val games: Int)

/** A saját eredményeid egy bajnokságban. */
data class LeagueMine(
    val predictions: Int,
    val hitPercent: Double?,
    val beatsChance: Boolean?,
    val tips: Int,
    val tipWins: Int,
    /** Nyereség 1 egységes tétekkel az értékes tippeken. */
    val tipProfit: Double,
    val legs: Int,
    val legWins: Int,
    val legProfit: Double
) {
    val tipRoi: Double? get() = if (tips >= LeagueHub.MIN_SAMPLES) tipProfit / tips * 100.0 else null
    val legRoi: Double? get() = if (legs >= LeagueHub.MIN_SAMPLES) legProfit / legs * 100.0 else null
    val hasAnything: Boolean get() = predictions > 0 || tips > 0 || legs > 0
}

object LeagueHub {

    /** Ennyi lezárt tétel alatt nem mutatunk hozamot (félrevezető lenne). */
    const val MIN_SAMPLES = 8

    private fun sameLeague(a: String, b: String): Boolean =
        a.isNotBlank() && b.isNotBlank() && HistoryNames.normalize(a) == HistoryNames.normalize(b)

    /** A bajnokság „profilja” szavakban, a szezon-adat arányaiból. */
    fun profileTags(h: LeagueHistory?): List<String> {
        if (h == null || !h.isUsable) return emptyList()
        val tags = ArrayList<String>()
        val total = h.avgGoalsPerTeam * 2.0
        if (total >= 2.95) tags += "⚽ Gólgazdag" else if (total <= 2.45) tags += "🔒 Kevés gólos"
        val home = IndexedHistory(h).homeAdvantage
        if (home >= 1.15) tags += "🏟️ Hazai-barát" else if (home <= 1.05) tags += "⚖️ Kiegyenlített pályák"
        if (h.drawRate >= 0.28) tags += "🤝 Sok döntetlen" else if (h.drawRate <= 0.20) tags += "🔥 Kevés döntetlen"
        if (h.bttsRate >= 0.55) tags += "🥅 Gyakori kölcsönös gól" else if (h.bttsRate <= 0.45) tags += "🧱 Ritka kölcsönös gól"
        return tags
    }

    /** Piac-javaslatok a profilból (tényleges arányokkal). */
    fun marketHints(h: LeagueHistory?): List<String> {
        if (h == null || !h.isUsable) return emptyList()
        val out = ArrayList<String>()
        fun pct(x: Double) = Math.round(x * 100).toInt()
        if (h.over25Rate >= 0.55) out += "A 2,5 feletti gólszám gyakori: ${pct(h.over25Rate)}% (az előző szezonokban)."
        else if (h.over25Rate <= 0.42) out += "A 2,5 alatti gólszám a jellemző: a meccsek ${pct(1 - h.over25Rate)}%-a."
        if (h.bttsRate >= 0.55) out += "Mindkét csapat szerez gólt a meccsek ${pct(h.bttsRate)}%-ában."
        if (h.drawRate >= 0.28) out += "A döntetlen itt gyakoribb az átlagnál: ${pct(h.drawRate)}%."
        out += "Hazai győzelem: ${pct(h.homeWinRate)}%, döntetlen: ${pct(h.drawRate)}%."
        return out
    }

    /** Az idei szezon gólátlaga csapatonként és meccsenként a tabellából (null, ha kevés a meccs). */
    fun currentGoalsPerTeam(rows: List<StandingRow>?): Double? {
        val r = rows?.filter { it.played > 0 }.orEmpty()
        val played = r.sumOf { it.played }
        if (r.size < 4 || played < 20) return null
        return r.sumOf { it.goalsFor }.toDouble() / played
    }

    /**
     * (legjobb támadók, legjobb védők): a tabellán szereplő csapatokra szűrve (ha van tabella),
     * mert az előző szezonok kiesett csapatai nem érdekesek.
     */
    fun strengths(h: LeagueHistory?, standings: List<StandingRow>?, limit: Int = 5): Pair<List<TeamStrength>, List<TeamStrength>> {
        if (h == null || !h.isUsable) return emptyList<TeamStrength>() to emptyList()
        val idx = IndexedHistory(h)
        val current = standings.orEmpty()
        val list = h.teams.mapNotNull { t ->
            if (current.isNotEmpty() && current.none { HistoryNames.same(it.team, t.name) }) return@mapNotNull null
            val s = idx.strength(t.name, t.id.ifBlank { null }) ?: return@mapNotNull null
            TeamStrength(t.name, s.first, s.second, Math.round(t.games).toInt())
        }
        return list.sortedByDescending { it.attack }.take(limit) to list.sortedBy { it.defense }.take(limit)
    }

    /** A saját jóslataid, értékes tippjeid és szelvény-lábaid egy bajnokságban (név szerint). */
    fun mine(
        leagueName: String,
        predictions: List<LoggedPrediction>,
        tips: List<LoggedValueTip>,
        slips: List<Slip>
    ): LeagueMine {
        val preds = predictions.filter { it.isSettled && sameLeague(it.league, leagueName) }
        val hits = preds.count { it.outcomeHit == true }
        val brier = if (preds.isEmpty()) null else preds.map { p ->
            val actual = p.actualOutcome ?: 1
            val oh = if (actual == 0) 1.0 else 0.0
            val od = if (actual == 1) 1.0 else 0.0
            val oa = if (actual == 2) 1.0 else 0.0
            (p.pHome - oh) * (p.pHome - oh) + (p.pDraw - od) * (p.pDraw - od) + (p.pAway - oa) * (p.pAway - oa)
        }.average()

        val t = tips.filter { it.isSettled && sameLeague(it.league, leagueName) && it.won != null }
        val tw = t.count { it.won == true }
        val tp = t.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 }

        val legs = slips.flatMap { it.legs }.filter {
            it.won != null && !it.voided && sameLeague(it.leagueName, leagueName)
        }
        val lw = legs.count { it.won == true }
        val lp = legs.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 }

        return LeagueMine(
            predictions = preds.size,
            hitPercent = if (preds.size >= 5) hits * 100.0 / preds.size else null,
            beatsChance = if (preds.size >= 5 && brier != null) brier < LeagueAccuracy.CHANCE_BRIER else null,
            tips = t.size,
            tipWins = tw,
            tipProfit = tp,
            legs = legs.size,
            legWins = lw,
            legProfit = lp
        )
    }
}
