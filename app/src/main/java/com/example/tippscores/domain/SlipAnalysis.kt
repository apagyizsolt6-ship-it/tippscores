package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import java.util.Calendar
import java.util.Locale

/** Egy szelet (pl. „2–4 szorzó”) lezárt szelvényeinek / lábainak eredménye. */
data class AnalysisBucket(
    val label: String,
    val count: Int,
    val wins: Int,
    val staked: Double,
    val returned: Double
) {
    val profit: Double get() = returned - staked
    val roiPercent: Double get() = if (staked > 0) profit / staked * 100.0 else 0.0
    val hitPercent: Double get() = if (count > 0) wins * 100.0 / count else 0.0
}

data class AnalysisSection(
    val title: String,
    /** Igaz: a szelet lábakból áll (1 egységes téttel), hamis: valódi szelvényekből (Ft). */
    val perLeg: Boolean,
    val buckets: List<AnalysisBucket>
)

data class SlipAnalysis(
    val total: AnalysisBucket,
    val sections: List<AnalysisSection>,
    val bookmakers: List<String>
)

/**
 * Fogadási napló: a lezárt szelvények szűrhető elemzése (időszak, iroda), hogy látszódjon, hol nyersz
 * és hol veszítesz: szorzó, lábszám, piac, a hét napja, napszak és hónap szerint. Tiszta logika.
 */
object SlipAnalyzer {

    const val NO_BOOKMAKER = "Nincs megadva"
    private val DAYS = listOf("Hétfő", "Kedd", "Szerda", "Csütörtök", "Péntek", "Szombat", "Vasárnap")

    fun build(
        slips: List<Slip>,
        periodDays: Int?,
        bookmaker: String?,
        now: Long = System.currentTimeMillis()
    ): SlipAnalysis {
        val allSettled = slips.filter { it.status != SlipStatus.OPEN }
        val bookmakers = allSettled.map { it.bookmaker ?: NO_BOOKMAKER }.distinct().sorted()

        val settled = allSettled.filter { slip ->
            (periodDays == null || slip.createdAt >= now - periodDays * 86_400_000L) &&
                (bookmaker == null || (slip.bookmaker ?: NO_BOOKMAKER) == bookmaker)
        }

        fun bucket(label: String, items: List<Slip>) = AnalysisBucket(
            label = label,
            count = items.size,
            wins = items.count { (it.profit ?: 0.0) > 0.0 },
            staked = items.sumOf { it.stake.toDouble() },
            returned = items.sumOf { it.payout }
        )

        val total = bucket("Összesen", settled)
        if (settled.isEmpty()) return SlipAnalysis(total, emptyList(), bookmakers)

        fun section(title: String, labels: List<String>, key: (Slip) -> String?): AnalysisSection {
            val groups = settled.groupBy { key(it) }
            return AnalysisSection(
                title, false,
                labels.mapNotNull { l -> groups[l]?.let { bucket(l, it) } }
            )
        }

        val oddsLabels = listOf("Alatt 2,00", "2,00–3,99", "4,00–7,99", "8,00–14,99", "15,00 felett")
        val legLabels = listOf("1 tipp", "2 tipp", "3 tipp", "4 tipp", "5+ tipp")
        val hourLabels = listOf("Éjszaka (0–6)", "Reggel (6–12)", "Délután (12–18)", "Este (18–24)")

        val sections = mutableListOf<AnalysisSection>()
        sections += section("Szelvény-szorzó szerint", oddsLabels) { s ->
            val o = s.combinedOdd
            when {
                o < 2.0 -> oddsLabels[0]
                o < 4.0 -> oddsLabels[1]
                o < 8.0 -> oddsLabels[2]
                o < 15.0 -> oddsLabels[3]
                else -> oddsLabels[4]
            }
        }
        sections += section("Lábszám szerint", legLabels) { s ->
            when (val n = s.legs.size) {
                in 1..4 -> legLabels[n - 1]
                else -> legLabels[4]
            }
        }
        sections += section("A hét napja szerint (feladáskor)", DAYS) { s ->
            val c = Calendar.getInstance().apply { timeInMillis = s.createdAt }
            DAYS[(c.get(Calendar.DAY_OF_WEEK) + 5) % 7]
        }
        sections += section("Napszak szerint (feladáskor)", hourLabels) { s ->
            val h = Calendar.getInstance().apply { timeInMillis = s.createdAt }.get(Calendar.HOUR_OF_DAY)
            hourLabels[h / 6]
        }

        // Hónapok (időrendben, legfeljebb az utolsó 6)
        val monthKeys = settled.map { monthKey(it.createdAt) }.distinct().sorted().takeLast(6)
        sections += section("Hónap szerint", monthKeys) { monthKey(it.createdAt) }

        // Lábak szerint (1 egységes téttel): piac és szorzó
        val legs = settled.flatMap { it.legs }.filter { it.won != null && !it.voided }
        if (legs.isNotEmpty()) {
            fun legBucket(label: String, items: List<com.example.tippscores.data.local.SlipLeg>) = AnalysisBucket(
                label = label,
                count = items.size,
                wins = items.count { it.won == true },
                staked = items.size.toDouble(),
                returned = items.filter { it.won == true }.sumOf { it.odd }
            )

            val markets = legs.groupBy { marketName(it.market) }
            sections += AnalysisSection(
                "Tipp-piac szerint (1 egységes téttel)", true,
                listOf("1X2", "Gólok 2,5", "Mindkét csapat gól", "Egyéb").mapNotNull { l ->
                    markets[l]?.let { legBucket(l, it) }
                }
            )
            val legOdds = listOf("Alatt 1,50", "1,50–1,99", "2,00–2,99", "3,00 felett")
            val byOdds = legs.groupBy { leg ->
                when {
                    leg.odd < 1.5 -> legOdds[0]
                    leg.odd < 2.0 -> legOdds[1]
                    leg.odd < 3.0 -> legOdds[2]
                    else -> legOdds[3]
                }
            }
            sections += AnalysisSection(
                "Tipp-szorzó szerint (1 egységes téttel)", true,
                legOdds.mapNotNull { l -> byOdds[l]?.let { legBucket(l, it) } }
            )
        }
        return SlipAnalysis(total, sections.filter { it.buckets.isNotEmpty() }, bookmakers)
    }

    internal fun marketName(market: String): String = when {
        market.contains("1X2") -> "1X2"
        market.contains("Gólok") -> "Gólok 2,5"
        market.contains("Mindkét") -> "Mindkét csapat gól"
        else -> "Egyéb"
    }

    private fun monthKey(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return String.format(Locale.US, "%04d.%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
    }
}
