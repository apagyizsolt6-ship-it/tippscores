package com.example.tippscores.domain

import com.example.tippscores.data.local.CalibrationEntry
import java.util.Locale

/** Egy piac / szorzósáv tanult modell-súlya és a mögötte álló (becsült független) minta. */
data class TrustEstimate(
    /** 0..0,9: mennyire higgyünk a modellnek a piaccal szemben (0 = semennyire, 1 = teljesen). */
    val weight: Double,
    val samples: Int
)

/** A tanult súlyok táblázata: piac-csoport × szorzósáv. */
class TrustWeights(private val table: Map<String, TrustEstimate>) {

    fun lookup(group: String, marketProb: Double): TrustEstimate? =
        table["$group|${band(marketProb)}"]

    val isEmpty: Boolean get() = table.isEmpty()

    /** Emberi összefoglaló a Riportra. */
    fun summaryLines(): List<String> {
        val lines = mutableListOf<String>()
        for (group in GROUPS) {
            for (band in BANDS) {
                val est = table["$group|$band"] ?: continue
                lines += groupLabel(group) + " • " + bandLabel(band) + ": a modell súlya " +
                    String.format(Locale.US, "%.0f", est.weight * 100) + "% (" + est.samples + " minta)"
            }
        }
        return lines
    }

    companion object {
        val EMPTY = TrustWeights(emptyMap())

        val GROUPS = listOf("1X2", "Gólok", "BTTS")
        val BANDS = listOf("S", "M", "L")

        /** S = kedvenc (≥45%), M = közepes (25–45%), L = esélytelen (<25%). */
        fun band(marketProb: Double): String = when {
            marketProb >= 0.45 -> "S"
            marketProb >= 0.25 -> "M"
            else -> "L"
        }

        fun bandLabel(band: String): String = when (band) {
            "S" -> "kedvenc (45%+)"
            "M" -> "közepes (25–45%)"
            else -> "esélytelen (<25%)"
        }

        fun groupLabel(group: String): String = when (group) {
            "1X2" -> "1X2"
            "Gólok" -> "Gólok (2,5)"
            else -> "Mindkét csapat"
        }
    }
}

/**
 * A lezárt meccsek alapján megtanulja, mennyire érdemes hinni a modellnek a piaccal szemben.
 *
 * Minden (modell-esély p, piaci esély q, kimenetel y) mintára a legjobb lineáris keverék
 * q + w·(p − q) súlya a legkisebb négyzetes hibával: w = Σ(p − q)(y − q) / Σ(p − q)².
 * Ha a modell semmit sem tud a piacnál, w ≈ 0; ha tényleg többet tud, w nagyobb.
 */
object TrustLearner {

    private const val MIN_SAMPLES = 20

    private class Acc {
        var num = 0.0
        var den = 0.0
        var n = 0
    }

    fun learn(entries: List<CalibrationEntry>): TrustWeights {
        val acc = HashMap<String, Acc>()

        fun add(group: String, p: Double, q: Double, y: Double) {
            if (p < 0.0 || q <= 0.0 || q >= 1.0) return
            val a = acc.getOrPut(group + "|" + TrustWeights.band(q)) { Acc() }
            a.num += (p - q) * (y - q)
            a.den += (p - q) * (p - q)
            a.n++
        }

        for (e in entries) {
            val h = e.finalHome ?: continue
            val a = e.finalAway ?: continue

            add("1X2", e.pH, e.qH, if (h > a) 1.0 else 0.0)
            add("1X2", e.pD, e.qD, if (h == a) 1.0 else 0.0)
            add("1X2", e.pA, e.qA, if (a > h) 1.0 else 0.0)

            if (e.pOver >= 0.0 && e.qOver > 0.0) {
                val y = if (h + a >= 3) 1.0 else 0.0
                add("Gólok", e.pOver, e.qOver, y)
                add("Gólok", 1.0 - e.pOver, 1.0 - e.qOver, 1.0 - y)
            }
            if (e.pBtts >= 0.0 && e.qBtts > 0.0) {
                val y = if (h > 0 && a > 0) 1.0 else 0.0
                add("BTTS", e.pBtts, e.qBtts, y)
                add("BTTS", 1.0 - e.pBtts, 1.0 - e.qBtts, 1.0 - y)
            }
        }

        val table = HashMap<String, TrustEstimate>()
        for ((key, a) in acc) {
            // A minták egymással összefüggnek (egy meccs több kimenetele): felezzük a darabszámot.
            val effective = a.n / 2
            if (effective >= MIN_SAMPLES && a.den > 1e-9) {
                table[key] = TrustEstimate((a.num / a.den).coerceIn(0.0, 0.9), effective)
            }
        }
        return TrustWeights(table)
    }
}
