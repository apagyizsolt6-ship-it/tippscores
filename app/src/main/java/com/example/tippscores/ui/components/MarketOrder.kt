package com.example.tippscores.ui.components

/** A piacok egységes sorrendje: család szerint csoportosítva, azon belül a vonal növekvő sorrendjében. */
internal object MarketOrder {

    private val lineRe = Regex("^(.*?)\\s+(\\d{1,2}),(\\d)$")

    /** A fő gólszám-piac régi címe ("Gólok száma (2,5)") a többi vonallal egy családba kerül ("Gólszám 2,5"). */
    private val legacyGoalsRe = Regex("^Gólok száma \\((\\d{1,2}),(\\d)\\)$")

    fun norm(title: String): String =
        legacyGoalsRe.matchEntire(title)?.let { "Gólszám " + it.groupValues[1] + "," + it.groupValues[2] } ?: title

    /** A cím fő része (a záró vonal nélkül) és a vonal értéke; vonal nélküli piacnál a vonal -1. */
    fun family(title: String): String = norm(title).let { t -> lineRe.matchEntire(t)?.groupValues?.get(1) ?: t }

    fun line(title: String): Double {
        val m = lineRe.matchEntire(norm(title)) ?: return -1.0
        return m.groupValues[2].toDouble() + m.groupValues[3].toDouble() / 10.0
    }

    /** Fő piacok előre: 1X2, kétesélyes, gólszám, mindkét csapat gól, páros/páratlan, majd a többi. */
    private fun rank(rawTitle: String): Int = norm(rawTitle).let { title -> when {
        title.contains("1X2") -> 0
        title.contains("Kétesélyes") -> 1
        title.startsWith("Gólszám") -> 2
        title.contains("Mindkét") -> 3
        title.startsWith("Páros") -> 4
        else -> 5
    } }

    fun <T> sort(items: List<T>, title: (T) -> String): List<T> =
        items.sortedWith(
            compareBy<T>({ rank(title(it)) }, { family(title(it)) }, { line(title(it)) })
        )

    /** Egy piac kimenetelei: a "Több" a "Kevesebb" előtt; az egyéb sorrend változatlan. */
    fun <T> sortOutcomes(items: List<T>, label: (T) -> String): List<T> =
        items.sortedBy {
            val l = label(it)
            when {
                l.startsWith("Több") || l.endsWith("Több mint") -> 0
                l.startsWith("Kevesebb") -> 1
                else -> 0
            }
        }
}

/** Csak a tesztekhez: a belső rendezés elérhetővé tétele. */
object MarketOrderTestAccess {
    fun sort(titles: List<String>): List<String> = MarketOrder.sort(titles) { it }
}
