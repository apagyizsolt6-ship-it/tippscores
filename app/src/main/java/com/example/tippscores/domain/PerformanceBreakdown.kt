package com.example.tippscores.domain

import com.example.tippscores.data.local.LoggedValueTip
import java.util.Calendar

/** Egy szelet (pl. "2,0–3,0 szorzó") lezárt tippjeinek eredménye, 1 egységes téttel. */
data class BreakdownBucket(
    val label: String,
    val count: Int,
    val wins: Int,
    val profit: Double
) {
    val hitPercent: Double get() = if (count == 0) 0.0 else wins * 100.0 / count
    val roiPercent: Double get() = if (count == 0) 0.0 else profit / count * 100.0
}

data class BreakdownSection(val title: String, val buckets: List<BreakdownBucket>)

/**
 * Hol nyersz és hol veszítesz: a lezárt értékes tippek eredménye szorzó-sáv, megbízhatóság,
 * várható hozam, piac, bajnokság, napszak és a hét napja szerint. Tiszta logika.
 */
object PerformanceBreakdown {

    private const val MIN_LEAGUE = 5
    private val DAYS = listOf("Hétfő", "Kedd", "Szerda", "Csütörtök", "Péntek", "Szombat", "Vasárnap")

    fun build(tips: List<LoggedValueTip>): List<BreakdownSection> {
        val settled = tips.filter { it.won != null }
        if (settled.isEmpty()) return emptyList()

        fun bucket(label: String, items: List<LoggedValueTip>) = BreakdownBucket(
            label = label,
            count = items.size,
            wins = items.count { it.won == true },
            profit = items.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 }
        )

        fun section(
            title: String,
            labels: List<String>,
            key: (LoggedValueTip) -> String,
            minCount: Int = 1
        ): BreakdownSection {
            val groups = settled.groupBy(key)
            val buckets = labels.mapNotNull { label ->
                groups[label]?.takeIf { it.size >= minCount }?.let { bucket(label, it) }
            }
            return BreakdownSection(title, buckets)
        }

        val oddsLabels = listOf("Alatt 1,50", "1,50–1,99", "2,00–2,99", "3,00 felett")
        val confLabels = listOf("Alatt 60", "60–74", "75 felett")
        val edgeLabels = listOf("Alatt 5%", "5–9%", "10% felett")
        val hourLabels = listOf("Éjszaka (0–6)", "Reggel (6–12)", "Délután (12–18)", "Este (18–24)")

        val sections = mutableListOf<BreakdownSection>()
        sections += section("Szorzó szerint", oddsLabels, { tip ->
            when {
                tip.odd < 1.5 -> oddsLabels[0]
                tip.odd < 2.0 -> oddsLabels[1]
                tip.odd < 3.0 -> oddsLabels[2]
                else -> oddsLabels[3]
            }
        })
        sections += section("Megbízhatóság szerint", confLabels, { tip ->
            when {
                tip.conf < 60 -> confLabels[0]
                tip.conf < 75 -> confLabels[1]
                else -> confLabels[2]
            }
        })
        sections += section("Várható hozam szerint", edgeLabels, { tip ->
            when {
                tip.edge < 0.05 -> edgeLabels[0]
                tip.edge < 0.10 -> edgeLabels[1]
                else -> edgeLabels[2]
            }
        })

        val marketGroups = settled.map { it.marketGroup }.distinct()
        sections += section("Piac szerint", marketGroups, { it.marketGroup })

        val leagues = settled.filter { it.league.isNotBlank() }.groupBy { it.league }
            .filter { it.value.size >= MIN_LEAGUE }
            .map { (name, items) -> bucket(name, items) }
            .sortedByDescending { it.roiPercent }
        sections += BreakdownSection("Bajnokság szerint (legalább $MIN_LEAGUE tipp)", leagues)

        sections += section("Mikor kerestél tippet (napszak)", hourLabels, { tip ->
            val hour = calendarOf(tip.createdAt).get(Calendar.HOUR_OF_DAY)
            when {
                hour < 6 -> hourLabels[0]
                hour < 12 -> hourLabels[1]
                hour < 18 -> hourLabels[2]
                else -> hourLabels[3]
            }
        })
        sections += section("A hét napja szerint", DAYS, { tip ->
            // Calendar: vasárnap = 1 ... szombat = 7 → hétfő = 0
            DAYS[(calendarOf(tip.createdAt).get(Calendar.DAY_OF_WEEK) + 5) % 7]
        })

        return sections.filter { it.buckets.isNotEmpty() }
    }

    private fun calendarOf(at: Long): Calendar = Calendar.getInstance().apply { timeInMillis = at }
}
