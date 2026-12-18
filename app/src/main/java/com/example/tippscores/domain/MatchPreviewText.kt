package com.example.tippscores.domain

import com.example.tippscores.data.model.HeadToHeadMatch
import com.example.tippscores.data.model.StandingRow
import java.util.Locale
import kotlin.math.abs

/** A szöveges meccs-előnézet egy bekezdése. */
data class PreviewParagraph(val icon: String, val title: String, val text: String)

/**
 * Szöveges meccs-előnézet a modell becsléséből, a tabellából, a formából és az egymás elleni meccsekből.
 * Sablonos (nem külső szolgáltatás), a számokat a már meglévő becslésből veszi. Tiszta logika.
 */
object MatchPreviewText {

    private fun pct(v: Double) = String.format(Locale.US, "%.0f%%", v * 100)
    private fun f1(v: Double) = String.format(Locale.US, "%.1f", v).replace('.', ',')

    private fun sameName(a: String, b: String): Boolean {
        val x = a.trim().lowercase()
        val y = b.trim().lowercase()
        return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))
    }

    fun findRow(rows: List<StandingRow>?, name: String, id: String?): StandingRow? =
        rows?.firstOrNull { !id.isNullOrBlank() && it.teamId == id }
            ?: rows?.firstOrNull { sameName(it.team, name) }

    private fun ordinal(n: Int) = "$n."

    fun build(
        homeRaw: String,
        awayRaw: String,
        prediction: ModelPrediction,
        homeRow: StandingRow?,
        awayRow: StandingRow?,
        headToHead: List<HeadToHeadMatch>,
        /** A szövegben megjelenő (pl. átírt) csapatnevek; alapból a nyers nevek. */
        home: String = homeRaw,
        away: String = awayRaw
    ): List<PreviewParagraph> {
        val out = mutableListOf<PreviewParagraph>()

        // 1) Esélyek
        val ph = prediction.homeWin
        val pd = prediction.draw
        val pa = prediction.awayWin
        val top = maxOf(ph, pd, pa)
        val lead = top - listOf(ph, pd, pa).sortedDescending()[1]
        val head = when {
            top < 0.42 || lead < 0.06 -> "Kiegyenlített mérkőzésre számít a modell."
            ph == top -> "$home a favorit" + if (lead >= 0.25) ", nagy különbséggel." else "."
            pa == top -> "$away a favorit" + if (lead >= 0.25) ", nagy különbséggel." else "."
            else -> "A döntetlen a legvalószínűbb kimenetel."
        }
        out += PreviewParagraph(
            "🎯", "Esélyek",
            "$head $home ${pct(ph)}, döntetlen ${pct(pd)}, $away ${pct(pa)}."
        )

        // 2) Gólok
        val total = prediction.expectedHomeGoals + prediction.expectedAwayGoals
        val goalsText = buildString {
            append("Várható gólok: ${f1(prediction.expectedHomeGoals)}–${f1(prediction.expectedAwayGoals)} (összesen ${f1(total)}). ")
            append(
                when {
                    prediction.over25 >= 0.6 -> "Gólgazdag meccs várható: 2,5 gól fölött ${pct(prediction.over25)}. "
                    prediction.over25 <= 0.4 -> "Inkább kevés gólos meccs: 2,5 gól alatt ${pct(1 - prediction.over25)}. "
                    else -> "A 2,5 gólos határ körül dől el (fölötte ${pct(prediction.over25)}). "
                }
            )
            append("Mindkét csapat gólja ${pct(prediction.bothTeamsScore)}.")
            prediction.topScores.firstOrNull()?.let {
                append(" Legvalószínűbb eredmény: ${it.homeGoals}–${it.awayGoals} (${pct(it.probability)}).")
            }
        }
        out += PreviewParagraph("⚽", "Gólok", goalsText)

        // 3) Tabella és forma
        if (homeRow != null || awayRow != null) {
            fun line(name: String, r: StandingRow?): String? {
                r ?: return null
                val form = ProSignals.formRead(r)?.let { fr ->
                    val letters = fr.letters.map { if (it == 'W') "✅" else if (it == 'D') "➖" else "❌" }.joinToString("")
                    ", utolsó ${fr.letters.length}: $letters"
                }.orEmpty()
                return "$name a ${ordinal(r.position)} (${r.points} pont, ${r.played} meccs, gólkülönbség " +
                    (if (r.goalDifference > 0) "+" else "") + "${r.goalDifference})$form"
            }
            val parts = listOfNotNull(line(home, homeRow), line(away, awayRow))
            val read = ProSignals.formLine(
                home, ProSignals.formRead(homeRow), away, ProSignals.formRead(awayRow)
            )
            out += PreviewParagraph(
                "📊", "Tabella és forma",
                parts.joinToString(". ") + "." + (read?.let { " $it" } ?: "")
            )
        }

        // 4) Egymás ellen
        val h2h = headToHead.take(5)
        val played = h2h.mapNotNull { m ->
            val hs = m.homeScore.trim().toIntOrNull() ?: return@mapNotNull null
            val aws = m.awayScore.trim().toIntOrNull() ?: return@mapNotNull null
            val homeIsFirst = Meetings.sameSides(m, homeRaw, awayRaw) ?: return@mapNotNull null
            val ours = if (homeIsFirst) hs else aws
            val theirs = if (homeIsFirst) aws else hs
            Triple(ours, theirs, hs + aws)
        }
        if (played.size >= 2) {
            val w = played.count { it.first > it.second }
            val l = played.count { it.first < it.second }
            val d = played.size - w - l
            val goals = played.sumOf { it.third }.toDouble() / played.size
            out += PreviewParagraph(
                "🤝", "Egymás ellen",
                "Az utolsó ${played.size} egymás elleni meccsből $home $w-szer nyert, $away $l-szer, $d döntetlen. " +
                    "Átlagosan ${f1(goals)} gól esett."
            )
        }

        // 5) Hiányzók és pihenő
        val notes = mutableListOf<String>()
        if (abs(prediction.absenceGoalsHome) >= 0.05) {
            notes += "$home hiányzói miatt ${f1(abs(prediction.absenceGoalsHome))} góllal " +
                (if (prediction.absenceGoalsHome < 0) "kevesebbet" else "többet") + " vár a modell"
        }
        if (abs(prediction.absenceGoalsAway) >= 0.05) {
            notes += "$away hiányzói miatt ${f1(abs(prediction.absenceGoalsAway))} góllal " +
                (if (prediction.absenceGoalsAway < 0) "kevesebbet" else "többet") + " vár a modell"
        }
        val rh = prediction.restHome
        val ra = prediction.restAway
        if (rh != null && ra != null && abs(rh - ra) >= 2) {
            val fresher = if (rh > ra) home else away
            notes += "$fresher ${abs(rh - ra)} nappal többet pihent"
        }
        if (notes.isNotEmpty()) {
            out += PreviewParagraph("🩹", "Hiányzók és pihenő", notes.joinToString(". ") + ".")
        }

        // 6) Adatminőség
        val sources = prediction.dataScore
        out += PreviewParagraph(
            "🔎", "Mennyire megbízható?",
            when {
                sources >= 3 -> "A becslés több adatforrásra épül ($sources/4), ezért az átlagosnál megbízhatóbb."
                sources == 2 -> "A becslés két adatforrásra épül (2/4): iránymutató, de óvatosan kezeld."
                else -> "Kevés adat áll rendelkezésre ($sources/4), ezért a becslés bizonytalan."
            } + " Statisztikai becslés, nem biztos kimenet."
        )
        return out
    }
}
