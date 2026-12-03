package com.example.tippscores.domain

import com.example.tippscores.data.model.LiveOdds
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** Egy élő piaci kimenetel a modell szerinti esélyével és a szorzóból számolt értékével. */
data class LiveValueLine(
    val label: String,
    val modelProb: Double,
    val odd: Double
) {
    /** Várható hozam 1 egységre. */
    val edge: Double get() = modelProb * odd - 1.0
}

data class LiveValue(
    val minute: Int,
    val homeGoals: Int,
    val awayGoals: Int,
    val lines: List<LiveValueLine>,
    /** Hány piacot sikerült felismerni (0 = nem tudtuk megfeleltetni a szorzók neveit). */
    val recognizedMarkets: Int
)

/**
 * Élő értékkereső: a meccs előtti várható gólokból és az eltelt időből újraszámolja az esélyeket
 * (a hátralévő gólok Poisson-eloszlásúak), és összeveti az élő szorzókkal. Piros lapot, játékhelyzetet
 * és az ütemváltozást nem ismeri, ezért csak tájékoztató.
 */
object LiveModel {

    private const val MAX_GOALS = 12

    /** "67'" / "45+2" / "67" → perc; null, ha nincs szám. */
    fun parseMinute(text: String?): Int? {
        val t = text?.trim().orEmpty()
        val m = Regex("(\\d{1,3})(?:\\s*\\+\\s*(\\d{1,2}))?").find(t) ?: return null
        val base = m.groupValues[1].toIntOrNull() ?: return null
        val extra = m.groupValues[2].toIntOrNull() ?: 0
        return base + extra
    }

    /** "1-0" / "1:0" → (1, 0); null, ha nem értelmezhető. */
    fun parseScore(text: String?): Pair<Int, Int>? {
        val m = Regex("(\\d{1,2})\\s*[-:]\\s*(\\d{1,2})").find(text.orEmpty()) ?: return null
        val h = m.groupValues[1].toIntOrNull() ?: return null
        val a = m.groupValues[2].toIntOrNull() ?: return null
        return h to a
    }

    /** A hátralévő idő arányában csökkentett várható gólok. */
    fun remainingLambda(full: Double, minute: Int): Double {
        val left = max(0, 90 - min(minute, 90)).toDouble() / 90.0
        return full * max(left, 0.02)
    }

    private fun poisson(lambda: Double): DoubleArray {
        val out = DoubleArray(MAX_GOALS + 1)
        var p = exp(-lambda)
        out[0] = p
        for (k in 1..MAX_GOALS) {
            p = p * lambda / k
            out[k] = p
        }
        return out
    }

    /** A végeredmény 1X2 esélyei: (hazai, döntetlen, vendég). */
    fun outcomeProbabilities(
        homeGoals: Int, awayGoals: Int, lambdaHome: Double, lambdaAway: Double
    ): Triple<Double, Double, Double> {
        val ph = poisson(lambdaHome)
        val pa = poisson(lambdaAway)
        var home = 0.0
        var draw = 0.0
        var away = 0.0
        for (i in 0..MAX_GOALS) {
            for (j in 0..MAX_GOALS) {
                val p = ph[i] * pa[j]
                val diff = homeGoals + i - (awayGoals + j)
                when {
                    diff > 0 -> home += p
                    diff == 0 -> draw += p
                    else -> away += p
                }
            }
        }
        val sum = home + draw + away
        return if (sum > 0) Triple(home / sum, draw / sum, away / sum) else Triple(0.0, 1.0, 0.0)
    }

    /** P(összes gól > line), pl. line = 2,5 → legalább 3 gól. */
    fun overProbability(
        homeGoals: Int, awayGoals: Int, lambdaHome: Double, lambdaAway: Double, line: Double
    ): Double {
        val need = kotlin.math.floor(line).toInt() + 1
        val current = homeGoals + awayGoals
        if (current >= need) return 1.0
        val remaining = poisson(lambdaHome + lambdaAway)
        var p = 0.0
        for (k in 0..MAX_GOALS) if (current + k >= need) p += remaining[k]
        return p.coerceIn(0.0, 1.0)
    }

    fun evaluate(prediction: ModelPrediction, odds: LiveOdds): LiveValue? {
        val minute = parseMinute(odds.minute) ?: return null
        val (hg, ag) = parseScore(odds.score) ?: return null

        val lh = remainingLambda(prediction.expectedHomeGoals, minute)
        val la = remainingLambda(prediction.expectedAwayGoals, minute)
        val (pHome, pDraw, pAway) = outcomeProbabilities(hg, ag, lh, la)

        val lines = mutableListOf<LiveValueLine>()
        var recognized = 0

        for (market in odds.markets) {
            if (market.suspended) continue
            val name = market.name.lowercase()
            val firstHalf = name.contains("half") || name.contains("1st") || name.contains("2nd") ||
                name.contains("team") || name.contains("asian") || name.contains("corner") ||
                name.contains("card")

            val isResult = !firstHalf && listOf(
                "fulltime result", "full time result", "match result", "match winner", "1x2", "3way", "3-way"
            ).any { name.contains(it) }

            if (isResult && market.lines.size == 3) {
                recognized++
                val probs = listOf(pHome, pDraw, pAway)
                val names = listOf("Hazai", "Döntetlen", "Vendég")
                market.lines.forEachIndexed { index, line ->
                    val odd = line.odd ?: return@forEachIndexed
                    if (line.suspended || odd <= 1.0) return@forEachIndexed
                    // A szorzók sorrendje: hazai, döntetlen, vendég (a StatPal így adja)
                    val slot = when (line.name.trim().lowercase()) {
                        "1", "home" -> 0
                        "x", "draw" -> 1
                        "2", "away" -> 2
                        else -> index
                    }
                    lines += LiveValueLine("1X2: " + names[slot], probs[slot], odd)
                }
                continue
            }

            val isTotals = !firstHalf && (name.contains("over/under") || name.contains("total goals") ||
                name.contains("goals over") || name == "total" || name.contains("over under"))
            if (isTotals) {
                var any = false
                for (line in market.lines) {
                    val odd = line.odd ?: continue
                    if (line.suspended || odd <= 1.0) continue
                    val value = line.handicap?.replace(',', '.')?.trim()?.toDoubleOrNull()
                        ?: Regex("(\\d+(?:[.,]\\d+)?)").find(line.name)?.value
                            ?.replace(',', '.')?.toDoubleOrNull()
                        ?: continue
                    // Csak a .5-es vonalak egyértelműek (a kerek vonalnál visszatérítés lehet)
                    if (value % 1.0 != 0.5) continue
                    val label = line.name.lowercase()
                    val over = overProbability(hg, ag, lh, la, value)
                    when {
                        label.contains("over") -> {
                            lines += LiveValueLine("Gólok: több mint " + fmt(value), over, odd)
                            any = true
                        }
                        label.contains("under") -> {
                            lines += LiveValueLine("Gólok: kevesebb mint " + fmt(value), 1.0 - over, odd)
                            any = true
                        }
                    }
                }
                if (any) recognized++
            }
        }

        return LiveValue(minute, hg, ag, lines.sortedByDescending { it.edge }, recognized)
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.1f", v).replace('.', ',')
}
