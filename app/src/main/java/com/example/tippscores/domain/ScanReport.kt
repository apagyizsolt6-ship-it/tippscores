package com.example.tippscores.domain

/**
 * Jelentés egy rosszul olvasott szelvényről: a felismert sorok a helyükkel, és amit az app értett belőlük. A sorok alakja
 * ugyanaz, mint a tesztek mintafájljaié. A hosszú számok (sorszám, azonosító) és a pénzösszegek nem kerülnek bele.
 */
object ScanReport {
    private val LONG = Regex("\\d(?:[ .\\-]?\\d){6,}")
    private val MONEY = Regex("\\d[\\d .,]*(?=\\s*[-–—_,.]*\\s*(?:Ft|HUF)\\b)", RegexOption.IGNORE_CASE)
    private val PRIVATE = listOf("szelvenyszama", "sorszam", "azonosito", "jatekoskartya", "tetosszesen", "alaptet", "jatekara", "nyeremeny", "fogadok")
    private val DATE = Regex("20\\d{2}[.\\-/ ]{1,2}\\d{2}[.\\-/ ]{1,2}\\d{2}[.]?(?:\\s+\\d{1,2}[:.]\\d{2})?")

    /** Az érzékeny számjegyek helyére 0 kerül, hogy a szöveg alakja megmaradjon. */
    fun clean(line: String): String {
        val zero = { s: String -> s.map { if (it.isDigit()) '0' else it }.joinToString("") }
        if (PRIVATE.any { SlipReader.near(SlipReader.squash(line), it, 1) }) return zero(line)
        val dates = DATE.findAll(line).map { it.range }.toList()
        var out = MONEY.replace(line) { zero(it.value) }
        out = LONG.replace(out) { m -> if (dates.any { it.first <= m.range.first && m.range.last <= it.last }) m.value else zero(m.value) }
        return out
    }

    fun build(version: String, wrong: String, lines: List<OcrLine>, slip: ReadSlip?, fixed: List<String>): String = buildString {
        appendLine("TippScores beolvasási jelentés")
        appendLine("Verzió: $version")
        appendLine("Mi nem stimmel: $wrong")
        appendLine()
        appendLine("Amit az app értett")
        if (slip == null || slip.legs.isEmpty()) appendLine("Nem talált szelvényt.")
        slip?.legs?.forEach { l ->
            appendLine("${l.home} – ${l.away}, szorzó: ${l.odd ?: "nincs"}, nap: ${l.day ?: "nincs"}, perc: ${l.minute ?: "nincs"}")
            l.tips.forEach { appendLine("  ${clean(it.raw)} => ${it.part ?: "nem értette"}") }
        }
        slip?.let { appendLine("Eredő szorzó: ${it.odd ?: "nincs"}, fogadások: ${it.bets}, TippmixPro: ${if (it.pro) "igen" else "nem"}, tétel a fejlécben: ${it.count ?: "nem látszik"}") }
        if (fixed.isNotEmpty()) {
            appendLine()
            appendLine("A javítás után")
            fixed.forEach { appendLine(it) }
        }
        appendLine()
        appendLine("Felismert sorok (bal,fent,jobb,lent,dőlés ezrelékben|szöveg)")
        // Sorszám egy magában álló sorban is lehet, a felirata alatt vagy mellett
        lines.forEach { appendLine("${it.left},${it.top},${it.right},${it.bottom},${(it.slope * 1000).toInt()}|${clean(it.text)}") }
    }
}
