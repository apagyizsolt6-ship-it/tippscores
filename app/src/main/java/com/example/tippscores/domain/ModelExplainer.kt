package com.example.tippscores.domain

import java.util.Locale
import kotlin.math.abs

/** Egy tényező hatása a hazai / döntetlen / vendég esélyre (százalékpont). */
data class ExplainFactor(
    val icon: String,
    val title: String,
    val detail: String,
    /** A hazai győzelem esélyének változása a tényező hatására (százalékpont). */
    val homeDelta: Double,
    val drawDelta: Double,
    val awayDelta: Double
) {
    /** A legnagyobb elmozdulás nagysága: ez alapján rendezzük a tényezőket. */
    val magnitude: Double get() = maxOf(abs(homeDelta), abs(drawDelta), abs(awayDelta))
}

data class ModelExplanation(
    val summary: String,
    val factors: List<ExplainFactor>,
    val notes: List<String>
)

/**
 * Megmagyarázza a modell becslését: minden felhasznált adatforrást (tabella, forma, egymás elleni,
 * hiányzók, liga-profil) egyenként kivesz, újraszámolja a jóslatot, és megmutatja, mennyit számított.
 * Tiszta, Androidtól független logika.
 */
object ModelExplainer {

    fun explain(input: PredictionInput, full: ModelPrediction): ModelExplanation {
        val factors = mutableListOf<ExplainFactor>()

        fun factor(icon: String, title: String, detail: String, without: PredictionInput) {
            val alt = MatchPredictor.predict(without)
            val f = ExplainFactor(
                icon = icon,
                title = title,
                detail = detail,
                homeDelta = (full.homeWin - alt.homeWin) * 100.0,
                drawDelta = (full.draw - alt.draw) * 100.0,
                awayDelta = (full.awayWin - alt.awayWin) * 100.0
            )
            factors += f
        }

        if (full.usedStandings) {
            factor("📊", "Tabella", "a két csapat gólátlaga és erőssége a tabellából",
                input.copy(standings = emptyList()))
        }
        if (full.usedForm || full.usedVenueForm) {
            factor("🔥", "Forma", "az utolsó meccsek (általános és pályán belüli) eredményei",
                input.copy(form = null))
        }
        if (full.usedHeadToHead) {
            factor("🤝", "Egymás elleni meccsek", "a korábbi összecsapások gólkülönbsége",
                input.copy(headToHead = emptyList()))
        }
        if (input.homeAbsence > 0.0 || input.awayAbsence > 0.0) {
            factor(
                "🩹", "Hiányzók",
                "sérültek és eltiltottak: hazai terhelés " + fmt(input.homeAbsence) +
                    ", vendég terhelés " + fmt(input.awayAbsence),
                input.copy(homeAbsence = 0.0, awayAbsence = 0.0)
            )
        }
        if ((input.homeRestDays ?: 9) <= 3 || (input.awayRestDays ?: 9) <= 3) {
            factor(
                "😴", "Pihenőnapok",
                "a sűrű menetrend kissé csökkenti a várható gólokat (hazai " +
                    (input.homeRestDays?.toString() ?: "?") + " nap, vendég " +
                    (input.awayRestDays?.toString() ?: "?") + " nap pihenő)",
                input.copy(homeRestDays = null, awayRestDays = null)
            )
        }
        if (full.usedHistory) {
            factor(
                "📚", "Szezon-adatok",
                "az előző szezon(ok) meccsei: a bajnokság gólátlaga, hazai előnye és a csapatok hosszú távú erőssége",
                input.copy(useHistory = false)
            )
        }
        input.leagueFactors?.let { lf ->
            factor("🌍", "Liga-profil", lf.describe(), input.copy(leagueFactors = null))
        }

        val sorted = factors.sortedByDescending { it.magnitude }

        val notes = mutableListOf<String>()
        val rawTotal = full.rawExpectedHome + full.rawExpectedAway
        val adjTotal = full.expectedHomeGoals + full.expectedAwayGoals
        if (abs(rawTotal - adjTotal) >= 0.05) {
            notes += "A saját hangolás (a lezárt meccseidből tanult) a várható összgólt " +
                fmt(rawTotal) + "-ról " + fmt(adjTotal) + "-ra módosította."
        }
        if (!MatchPredictor.calibration.isNeutral) {
            notes += "A modell hangolva van: hazai előny ×" + fmt(MatchPredictor.calibration.homeAdj) +
                ", gólszint ×" + fmt(MatchPredictor.calibration.goalScale) + "."
        }
        if (input.standings.isEmpty()) {
            notes += "Nincs tabella-adat ehhez a bajnoksághoz: a csapaterősség az alapértelmezett gólátlagokból jön."
        }
        if (full.dataScore < 3) {
            notes += "Kevés adat áll rendelkezésre (" + full.dataScore + "/4 forrás), ezért a becslés bizonytalanabb."
        }

        val summary = "Várható gólok: " + fmt(full.expectedHomeGoals) + " – " + fmt(full.expectedAwayGoals) +
            ". Esélyek: " + pct(full.homeWin) + " / " + pct(full.draw) + " / " + pct(full.awayWin) +
            " (adatforrás: " + full.dataScore + "/4)."

        return ModelExplanation(summary, sorted, notes)
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun pct(v: Double): String = String.format(Locale.US, "%.0f%%", v * 100.0)
}
