package com.example.tippscores.data.util

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.LoggedValueTip
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.domain.EquityReport
import com.example.tippscores.domain.RiskGuard
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exportok: szelvények és értékes tipp napló CSV-ben (Excelben megnyitható, pontosvesszős, UTF-8),
 * összefoglaló riport PDF-ben. A fájlok a cache/shared mappába kerülnek, a megosztás FileProvideren át megy.
 */
object ExportManager {

    private const val BOM = "﻿"

    // ---- Tiszta, tesztelhető szöveggyártás ----

    fun slipsCsv(slips: List<Slip>): String {
        val sb = StringBuilder(BOM)
        sb.append("Dátum;Tét (Ft);Kombinált szorzó;Állapot;Nyereség (Ft);Lábak száma;Tippek\n")
        for (slip in slips.sortedBy { it.createdAt }) {
            val status = when (slip.status) {
                SlipStatus.WON -> "Nyert"
                SlipStatus.LOST -> "Vesztett"
                SlipStatus.OPEN -> "Nyitott"
            }
            val legs = slip.legs.joinToString(" | ") { leg ->
                leg.homeTeam + " – " + leg.awayTeam + ": " + leg.label + " @" + num(leg.odd, 2) +
                    (leg.score?.let { " (" + it + ")" } ?: "")
            }
            sb.append(
                row(
                    dateTime(slip.createdAt),
                    slip.stake.toString(),
                    num(slip.combinedOdd, 2),
                    status,
                    slip.profit?.let { num(it, 0) } ?: "",
                    slip.legs.size.toString(),
                    legs
                )
            )
        }
        return sb.toString()
    }

    fun tipsCsv(tips: List<LoggedValueTip>): String {
        val sb = StringBuilder(BOM)
        sb.append(
            "Dátum;Bajnokság;Meccs;Piac;Kimenetel;Szorzó;Esély (%);Várható hozam (%);" +
                "Megbízhatóság;Eredmény;Nyert;Szorzómozgás (%)\n"
        )
        for (tip in tips.sortedBy { it.createdAt }) {
            val result = if (tip.isSettled) "${tip.finalHome}-${tip.finalAway}" else ""
            val won = when (tip.won) {
                true -> "igen"
                false -> "nem"
                null -> ""
            }
            sb.append(
                row(
                    dateTime(tip.createdAt),
                    tip.league,
                    tip.homeTeam + " – " + tip.awayTeam,
                    tip.market,
                    tip.outcome,
                    num(tip.odd, 2),
                    num(tip.prob * 100.0, 1),
                    num(tip.edge * 100.0, 1),
                    if (tip.conf > 0) tip.conf.toString() else "",
                    result,
                    won,
                    tip.clv?.let { num(it * 100.0, 1) } ?: ""
                )
            )
        }
        return sb.toString()
    }

    /** A PDF riport sorai (szöveges összefoglaló). */
    fun reportLines(
        slips: List<Slip>,
        tips: List<LoggedValueTip>,
        initialBankroll: Int,
        now: Long = System.currentTimeMillis()
    ): List<String> {
        val lines = mutableListOf<String>()
        lines += "TippScores riport"
        lines += "Készült: " + dateTime(now)
        lines += ""

        val slipEquity = EquityReport.fromSlips(slips)
        lines += "SZELVÉNYEK"
        lines += "Leadott: ${slips.size}, lezárt: ${slipEquity.count}, nyert: ${slipEquity.wins}"
        lines += "Feltett tét (lezárt): " + num(slipEquity.staked, 0) + " Ft"
        lines += "Eredmény: " + signed(slipEquity.total, 0) + " Ft (ROI " + signed(slipEquity.roiPercent, 1) + "%)"
        lines += "Legnagyobb visszaesés: " + num(slipEquity.maxDrawdown, 0) + " Ft"
        if (initialBankroll > 0) {
            lines += "Keret: " + num(BankrollStore.current(initialBankroll, slips), 0) +
                " Ft (induló keret befizetésekkel: $initialBankroll Ft)"
        }
        lines += ""

        val tipEquity = EquityReport.fromTips(tips)
        lines += "ÉRTÉKES TIPPEK"
        lines += "(az eredmény 1 egységes téttel számolva)"
        lines += "Naplózott: ${tips.size}, lezárt: ${tipEquity.count}, bejött: ${tipEquity.wins}"
        lines += "Hozam: " + signed(tipEquity.total, 2) + " egység (ROI " + signed(tipEquity.roiPercent, 1) + "%)"
        lines += ""

        val risk = RiskGuard.snapshot(slips, initialBankroll, now)
        lines += "KOCKÁZAT"
        lines += "Nyitott szelvény: ${risk.openCount} db, " + num(risk.openStake.toDouble(), 0) + " Ft"
        lines += "Utolsó 7 nap (lezárt): " + signed(risk.weekProfit, 0) + " Ft"
        lines += "Vesztes széria: ${risk.losingStreak}"
        risk.warnings.forEach { lines += "! " + it.text }
        lines += ""

        lines += "UTOLSÓ SZELVÉNYEK"
        slips.sortedByDescending { it.createdAt }.take(15).forEach { slip ->
            val status = when (slip.status) {
                SlipStatus.WON -> "nyert"
                SlipStatus.LOST -> "vesztett"
                SlipStatus.OPEN -> "nyitott"
            }
            lines += dateTime(slip.createdAt) + " • " + slip.legs.size + " tipp • @" + num(slip.combinedOdd, 2) +
                " • " + slip.stake + " Ft • " + status +
                (slip.profit?.let { " • " + signed(it, 0) + " Ft" } ?: "")
        }
        return lines
    }

    /** Az éves riport PDF sorai. */
    fun yearlyLines(report: com.example.tippscores.domain.YearlyReport, now: Long = System.currentTimeMillis()): List<String> {
        val lines = mutableListOf<String>()
        lines += "TippScores éves riport ${report.year}"
        lines += "Készült: " + dateTime(now)
        lines += ""
        lines += "ÖSSZEGZÉS"
        lines += "Lezárt szelvény: ${report.slips}, nyert: ${report.wins} (" + num(report.hitRatePercent, 0) + "%)"
        lines += "Feltett tét: " + num(report.staked, 0) + " Ft"
        lines += "Eredmény: " + signed(report.profit, 0) + " Ft (ROI " + signed(report.roiPercent, 1) + "%)"
        lines += ""
        lines += "HÓNAPOK"
        report.months.filter { it.slips > 0 }.forEach { m ->
            lines += "${m.month}. hó: ${m.slips} szelvény, tét " + num(m.staked, 0) + " Ft, eredmény " +
                signed(m.profit, 0) + " Ft (ROI " + signed(m.roiPercent, 1) + "%)"
        }
        if (report.bookmakers.isNotEmpty()) {
            lines += ""
            lines += "IRODÁK"
            report.bookmakers.forEach { b ->
                lines += b.name + ": " + b.slips + " szelvény, eredmény " + signed(b.profit, 0) +
                    " Ft (ROI " + signed(b.roiPercent, 1) + "%)"
            }
        }
        if (report.leagues.isNotEmpty()) {
            lines += ""
            lines += "BAJNOKSÁGOK"
            report.leagues.forEach { l ->
                lines += l.league + ": " + l.legs + " láb, " + signed(l.units, 1) + " egység"
            }
        }
        return lines
    }

    // ---- Fájlok és megosztás ----

    fun shareYearlyPdf(context: Context, year: Int) {
        val report = com.example.tippscores.domain.YearlyReport.build(SlipStore(context).slips(), year)
        val file = File(sharedDir(context), "tippscores-eves-riport-$year.pdf")
        writePdf(yearlyLines(report), file)
        share(context, file, "application/pdf")
    }

    fun shareSlipsCsv(context: Context) {
        val text = slipsCsv(SlipStore(context).slips())
        share(context, write(context, "tippscores-szelvenyek-${stamp()}.csv", text.toByteArray()), "text/csv")
    }

    fun shareTipsCsv(context: Context) {
        val text = tipsCsv(ValueTipLogStore(context).all())
        share(context, write(context, "tippscores-tippek-${stamp()}.csv", text.toByteArray()), "text/csv")
    }

    fun shareReportPdf(context: Context) {
        val slips = SlipStore(context).slips()
        val lines = reportLines(slips, ValueTipLogStore(context).all(), BankrollStore(context).effectiveInitial)
        val file = File(sharedDir(context), "tippscores-riport-${stamp()}.pdf")
        writePdf(lines, file)
        share(context, file, "application/pdf")
    }

    private fun writePdf(lines: List<String>, file: File) {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 40f
        val bodyPaint = Paint().apply { textSize = 10.5f; isAntiAlias = true }
        val titlePaint = Paint().apply {
            textSize = 18f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true
        }
        val headPaint = Paint().apply {
            textSize = 12f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true
        }
        val lineHeight = 15f
        val maxChars = 92

        val doc = PdfDocument()
        var pageNumber = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = margin + 10f

        fun newPage() {
            doc.finishPage(page)
            pageNumber++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page.canvas
            y = margin + 10f
        }

        for ((index, raw) in lines.withIndex()) {
            val isTitle = index == 0
            val isHead = raw.isNotEmpty() && raw == raw.uppercase(Locale.ROOT) && raw.any { it.isLetter() }
            val paint = when {
                isTitle -> titlePaint
                isHead -> headPaint
                else -> bodyPaint
            }
            // Hosszú sor törése
            val chunks = if (raw.length <= maxChars) listOf(raw) else raw.chunked(maxChars)
            for (chunk in chunks) {
                if (y > pageHeight - margin) newPage()
                canvas.drawText(chunk, margin, y, paint)
                y += if (isTitle) 26f else lineHeight
            }
        }
        doc.finishPage(page)
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    private fun sharedDir(context: Context): File {
        val dir = File(context.cacheDir, "shared")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun write(context: Context, name: String, bytes: ByteArray): File {
        val file = File(sharedDir(context), name)
        file.writeBytes(bytes)
        return file
    }

    private fun share(context: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Export megosztása / mentése")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    // ---- Segédek ----

    private fun row(vararg cells: String): String =
        cells.joinToString(";") { csvCell(it) } + "\n"

    /** Pontosvesszőt, idézőjelet vagy sortörést tartalmazó cella idézőjelbe kerül. */
    fun csvCell(value: String): String =
        if (value.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"").replace("\n", " ").replace("\r", " ") + "\""
        } else {
            value
        }

    private fun num(v: Double, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", v).replace('.', ',')

    private fun signed(v: Double, decimals: Int): String =
        (if (v >= 0) "+" else "") + num(v, decimals)

    private fun dateTime(at: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(at))

    private fun stamp(): String =
        SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
}
