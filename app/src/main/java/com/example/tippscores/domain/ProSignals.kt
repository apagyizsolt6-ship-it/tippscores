package com.example.tippscores.domain

import com.example.tippscores.data.local.OddsPoint
import com.example.tippscores.data.model.StandingRow
import java.util.Locale
import kotlin.math.abs

/** Egy csapat utolsó meccseinek (max. 5) formája a tabella „form” betűsorából. */
data class FormRead(
    /** Időrendben, a legfrissebb a végén: W / D / L. */
    val letters: String,
    val ppgRecent: Double,
    val ppgSeason: Double
) {
    /** Pozitív: a mostani forma a szezonátlag fölött van. */
    val delta: Double get() = ppgRecent - ppgSeason

    /** Magyar betűkkel, pl. „Gy-Gy-D-V-Gy”. */
    val hu: String
        get() = letters.map {
            when (it) {
                'W' -> "Gy"
                'D' -> "D"
                else -> "V"
            }
        }.joinToString("-")

    val trendWord: String
        get() = when {
            delta >= 0.6 -> "kiemelkedően jó formában"
            delta >= 0.25 -> "javuló formában"
            delta <= -0.6 -> "gyenge formában"
            delta <= -0.25 -> "romló formában"
            else -> "a szezonátlagának megfelelő formában"
        }
}

/**
 * Pro jelek: forma (a tabelából, extra lekérés nélkül), hiányzók és oddsmozgás.
 * Tiszta függvények; a gólmodell bemenetét és a napi ajánlat rangsorát finomítják.
 */
object ProSignals {

    /** A forma-szöveg és a hiányzók sorainak előtagja (a felület ezekből szűri ki az ismétlést). */
    const val TAG_FORM = "Forma:"
    const val TAG_ABSENCE = "Hiányzók:"
    const val TAG_ODDS = "Odds:"

    private fun f1(v: Double) = String.format(Locale.US, "%.1f", v).replace('.', ',')
    private fun pct0(v: Double) = String.format(Locale.US, "%.0f%%", abs(v) * 100)

    /** A tabellasor betűsorából forma; null, ha kevesebb mint 3 értelmezhető meccs van, vagy nincs szezonátlag. */
    fun formRead(row: StandingRow?): FormRead? {
        if (row == null || row.played < 3) return null
        val letters = row.form.orEmpty().uppercase().filter { it == 'W' || it == 'D' || it == 'L' }.takeLast(5)
        if (letters.length < 3) return null
        val pts = letters.sumOf { if (it == 'W') 3 else if (it == 'D') 1 else 0 }
        return FormRead(
            letters = letters,
            ppgRecent = pts.toDouble() / letters.length,
            ppgSeason = row.points.toDouble() / row.played
        )
    }

    /**
     * A két csapat várható góljainak szorzója a formából: a saját forma legfeljebb ±7%-ot,
     * az ellenfél formája legfeljebb ∓3%-ot módosít (a forma a csapat erejének is jele).
     * Visszatér: (hazai szorzó, vendég szorzó). Adat nélkül 1,0.
     */
    fun formFactors(home: FormRead?, away: FormRead?): Pair<Double, Double> {
        fun own(f: FormRead?) = if (f == null) 0.0 else (f.delta * 0.045).coerceIn(-0.07, 0.07)
        fun opp(f: FormRead?) = if (f == null) 0.0 else (f.delta * 0.02).coerceIn(-0.03, 0.03)
        val h = (1.0 + own(home)) * (1.0 - opp(away))
        val a = (1.0 + own(away)) * (1.0 - opp(home))
        return h to a
    }

    /** Egy sor a kártyára a formáról; null, ha nincs adat. */
    fun formLine(homeName: String, home: FormRead?, awayName: String, away: FormRead?): String? {
        if (home == null && away == null) return null
        val parts = ArrayList<String>()
        if (home != null) parts += "$homeName ${home.hu} (${f1(home.ppgRecent)} pont/meccs, ${home.trendWord})"
        if (away != null) parts += "$awayName ${away.hu} (${f1(away.ppgRecent)} pont/meccs, ${away.trendWord})"
        return "$TAG_FORM " + parts.joinToString("; ")
    }

    /** A hiányzók sora a kártyára; null, ha nincs ismert hiányzó. */
    fun absenceLine(homeName: String, homeLoad: Double, homeText: String, awayName: String, awayLoad: Double, awayText: String): String? {
        val parts = ArrayList<String>()
        if (homeText.isNotBlank()) parts += "$homeName: $homeText"
        if (awayText.isNotBlank()) parts += "$awayName: $awayText"
        if (parts.isEmpty()) return null
        val heavy = homeLoad >= 3.0 || awayLoad >= 3.0
        return "$TAG_ABSENCE " + parts.joinToString("; ") +
            if (heavy) " – több kulcshiányzó, a modell gyengébbnek számolja a csapatot" else " – a modell beszámolta"
    }

    /**
     * Az odds mozgása a legkorábbi mérés óta a megadott kimenetelre: (utolsó / első) − 1.
     * Negatív: a szorzó esett (a piac a kimenetel mellé áll), pozitív: emelkedett.
     * null, ha nincs legalább két mérés vagy a kimenetel nem szerepel bennük.
     */
    fun oddsTrend(points: List<OddsPoint>, market: String?, outcome: String?): Double? {
        if (market == null || outcome == null || points.size < 2) return null
        val key = "$market|$outcome"
        val seen = points.mapNotNull { it.odds[key] }
        if (seen.size < 2) return null
        val first = seen.first()
        val last = seen.last()
        if (first <= 1.0 || last <= 1.0) return null
        return last / first - 1.0
    }

    /** A rangsor-szorzó az oddsmozgásból: a piac melletti esés legfeljebb +6%, az ellenünk emelkedés legfeljebb −6%. */
    fun trendScoreFactor(trend: Double?): Double =
        if (trend == null) 1.0 else 1.0 + (-trend * 0.8).coerceIn(-0.06, 0.06)

    fun trendLine(trend: Double?): String? {
        if (trend == null || abs(trend) < 0.03) return null
        return if (trend < 0) "$TAG_ODDS a szorzó ${pct0(trend)}-kal esett a mérések óta: a piac is e mellé áll"
        else "$TAG_ODDS a szorzó ${pct0(trend)}-kal emelkedett a mérések óta: a piac ellenünk mozog"
    }
}
