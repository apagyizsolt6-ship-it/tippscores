package com.example.tippscores.domain

import com.example.tippscores.data.local.SlipLeg

/** Gyors szelvény-sablonok: szabály alapján összeállítva a mai értékes tippekből, így mindig frissek. */
enum class SlipPreset(val emoji: String, val title: String, val legCount: Int, val blurb: String) {
    SAFE("🛡", "Biztonságos 3-as", 3, "A legmagasabb esélyű értékes tippek"),
    BALANCED("⚖️", "Közepes 4-es", 4, "A legjobb várható érték a megbízhatósággal súlyozva"),
    BOMB("💣", "Bomba 5-ös", 5, "A legnagyobb várható értékű, magasabb szorzójú tippek")
}

data class PresetPreview(
    val preset: SlipPreset,
    val tips: List<ValueTip>
) {
    val combinedOdd: Double get() = tips.fold(1.0) { acc, t -> acc * t.odd }
    val chance: Double get() = tips.fold(1.0) { acc, t -> acc * t.blendedProb }
    val legs: List<SlipLeg> get() = tips.map { it.toSlipLeg() }
}

object SlipPresets {

    /** Legalább ennyi tipp kell, hogy a sablon értelmes szelvény legyen. */
    private const val MIN_LEGS = 2

    /**
     * Az adott sablon tippjei: meccsenként legfeljebb egy (a legjobb), pozitív várható értékkel,
     * a sablon szabálya szerint rendezve. Ha kevesebb jó tipp van, annyit ad, ahány van (legalább 2, különben üres).
     */
    fun build(preset: SlipPreset, tips: List<ValueTip>): List<ValueTip> {
        val usable = tips.filter { it.edge > 0.0 && it.confidence >= ValueTip.MEDIUM_MIN }
        val sorted = when (preset) {
            SlipPreset.SAFE -> usable.sortedByDescending { it.blendedProb }
            SlipPreset.BALANCED -> usable.sortedByDescending { it.rank }
            SlipPreset.BOMB -> {
                val high = usable.filter { it.odd >= 1.8 }
                (if (high.size >= preset.legCount) high else usable).sortedByDescending { it.edge }
            }
        }
        val onePerMatch = LinkedHashMap<String, ValueTip>()
        sorted.forEach { onePerMatch.putIfAbsent(it.matchId, it) }
        val picked = onePerMatch.values.take(preset.legCount)
        return if (picked.size >= MIN_LEGS) picked else emptyList()
    }

    fun previews(tips: List<ValueTip>): List<PresetPreview> =
        SlipPreset.values().map { PresetPreview(it, build(it, tips)) }
}
