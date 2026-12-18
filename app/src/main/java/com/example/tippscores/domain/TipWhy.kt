package com.example.tippscores.domain

/** A tippkártya egymondatos indoklása a modell megjegyzéseiből. */
object TipWhy {
    /** Ezek minden tippnél igazak vagy csak a számítás módjáról szólnak, ezért nem indokolnak. */
    private val DULL = listOf("iroda szorzója alapján", "kiugró szorzót", "pontosítva", "gyorsbecslés", "Az előző szezonok", "Forma és hiányzók nincsenek")

    private fun clean(s: String) = s.trim().trimStart('✓', '⚠', '•', ' ').trimEnd('.')

    /** Legfeljebb két érv, és ha van, a legfontosabb figyelmeztetés. */
    fun line(reasons: List<String>): String {
        val useful = reasons.filter { r -> r.isNotBlank() && DULL.none { it in r } }
        val good = useful.filter { !it.trim().startsWith("⚠") }.take(2).map { clean(it) }
        val bad = useful.firstOrNull { it.trim().startsWith("⚠") }?.let { clean(it) }
        val text = good.joinToString(". ") { it.replaceFirstChar { c -> c.uppercase() } }
        return listOfNotNull(text.ifEmpty { null }, bad?.let { "Figyelj: " + it.replaceFirstChar { c -> c.lowercase() } }).joinToString(". ").let { if (it.isEmpty()) it else "$it." }
    }

    /** Mennyivel több az esély, mint amennyi a szorzóhoz kell. */
    fun gap(chance: Double, odd: Double?): String {
        if (odd == null || odd <= 1.0) return ""
        val need = Math.round(100.0 / odd).toInt()
        val have = Math.round(chance * 100).toInt()
        return when {
            have - need >= 1 -> "$need% kell az árhoz, ez ${have - need} ponttal több"
            need - have >= 1 -> "$need% kellene az árhoz, ez ${need - have} ponttal kevesebb"
            else -> "Pont ennyi kell az árhoz"
        }
    }
}
