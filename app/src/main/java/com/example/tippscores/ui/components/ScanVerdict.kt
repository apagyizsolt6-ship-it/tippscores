package com.example.tippscores.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.domain.OcrLine
import com.example.tippscores.domain.ReadSlip
import com.example.tippscores.domain.ScanReport
import java.io.File
import java.util.Locale

private fun forint(v: Double) = String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"

/** Nyertem-e? A szelvény eredménye az egész képernyőn. [states]: meccsenként az állás vagy a kezdés; [over]: meccsenként véget ért-e. */
@Composable
internal fun ColumnScope.ScanVerdict(slip: Slip, states: List<String>, over: List<Boolean>, saving: Boolean, onBack: () -> Unit, onNext: () -> Unit, onSave: () -> Unit) {
    val won = slip.legs.count { it.won == true }
    val lost = slip.legs.count { it.won == false }
    val stuck = slip.legs.indices.count { slip.legs[it].won == null && over[it] }
    val wait = slip.legs.indices.count { slip.legs[it].won == null && !over[it] }
    val (back, title, main) = when {
        slip.status == SlipStatus.WON -> Triple(Color(0xFF12704C), "Nyert!", forint(slip.payout))
        slip.status == SlipStatus.LOST && slip.payout > 0.5 -> Triple(Color(0xFF8E1C23), "Keveset hozott", forint(slip.payout))
        slip.status == SlipStatus.LOST -> Triple(Color(0xFF8E1C23), "Nem nyert", if (lost == 1) "Egy tipp hiányzott" else "$lost tipp nem jött be")
        wait > 0 -> Triple(Color(0xFF164A7A), "Még él", "$wait meccs hátravan")
        else -> Triple(Color(0xFF4A4F2A), "Nem tudom eldönteni", "$stuck meccshez nincs elég adat")
    }
    val note = "Tét ${forint(slip.stake.toDouble())}, " + when (slip.status) {
        SlipStatus.OPEN -> "ha minden bejön, " + forint(slip.stake * slip.combinedOdd)
        else -> "${slip.legs.size} meccsből $won jött be"
    }
    Column(modifier = Modifier.fillMaxWidth().weight(1f).background(back).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 40.dp)) {
        Text(title, color = Color.White, fontSize = if (title.length > 10) 40.sp else 58.sp, lineHeight = if (title.length > 10) 44.sp else 62.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
        Text(main, modifier = Modifier.padding(top = 14.dp), color = Color.White, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold)
        Text(note, modifier = Modifier.padding(top = 6.dp, bottom = 22.dp), color = Color.White, fontSize = 17.sp, lineHeight = 23.sp)
        slip.legs.forEachIndexed { i, l ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.3f)))
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(TeamNames.display(l.homeTeam) + " – " + TeamNames.display(l.awayTeam), modifier = Modifier.weight(1f), color = Color.White, fontSize = 16.sp, lineHeight = 20.sp)
                Text(states[i] + ", " + (if (l.voided) "visszajár" else when (l.won) { true -> "bejött"; false -> "nem jött be"; null -> if (over[i]) "nincs adat" else "vár" }), color = Color.White, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Text("Az app a letöltött eredményekből számol. A kifizetésről a fogadóiroda dönt.", modifier = Modifier.padding(top = 16.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, lineHeight = 19.sp)
    }
    Column(modifier = Modifier.fillMaxWidth().background(back).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        ScanButton("Következő szelvény", Color.White, PageTone.NIGHT, onClick = onNext)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScanButton(if (saving) "Mentem" else "Mentem ezt is", Color.Black.copy(alpha = 0.35f), Color.White, Modifier.weight(1f)) { if (!saving) onSave() }
            ScanButton("Átnézem", Color.Black.copy(alpha = 0.35f), Color.White, Modifier.weight(1f), onBack)
        }
    }
}

/** Jelentés arról, mit olvasott félre az app; a felhasználó osztja meg, akivel akarja. */
@Composable
internal fun ReportPanel(lines: List<OcrLine>, slip: ReadSlip?, fixed: List<String>, tone: PageTone, onClose: () -> Unit) {
    val context = LocalContext.current
    var wrong by remember { mutableStateOf(if (slip == null) "Semmit nem ismert fel" else "Piac") }
    var problem by remember { mutableStateOf(false) }
    Panel("Rosszul olvasta?", tone, onClose) {
        Column(modifier = Modifier.heightIn(max = 330.dp).verticalScroll(rememberScrollState())) {
            val rows = slip?.legs?.flatMap { l -> listOf((l.home + " – " + l.away) to (l.odd?.let { "szorzó " + String.format(Locale.US, "%.2f", it).replace('.', ',') } ?: "nincs szorzó")) + l.tips.map { it.raw to (it.part ?: "nem értettem") } }
                ?: lines.take(12).map { ScanReport.clean(it.text) to "" }
            rows.forEach { (a, b) ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(a, color = tone.soft, fontSize = 14.sp, lineHeight = 18.sp)
                    if (b.isNotEmpty()) Text(b, color = tone.ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (slip != null) {
            Text("Mi nem stimmel?", modifier = Modifier.padding(top = 10.dp, bottom = 8.dp), color = tone.ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf("Piac", "Szám", "Csapat").forEach { w -> Choice(w, wrong == w, tone) { wrong = w } } }
        }
        Text("A felismert szöveg és az app értelmezése kerül bele. A sorszám, a tét és a kép nem.", modifier = Modifier.padding(top = 12.dp, bottom = 12.dp), color = tone.soft, fontSize = 15.sp, lineHeight = 20.sp)
        if (problem) Text("Nem sikerült megosztani.", modifier = Modifier.padding(bottom = 8.dp), color = tone.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        ScanButton("Megosztás szövegfájlként", tone.pick, tone.onPick) { if (share(context, wrong, lines, slip, fixed)) onClose() else problem = true }
    }
}

private fun share(context: Context, wrong: String, lines: List<OcrLine>, slip: ReadSlip?, fixed: List<String>): Boolean = try {
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "ismeretlen"
    val file = File(File(context.cacheDir, "shared").apply { mkdirs() }, "tippscores_beolvasas.txt")
    file.writeText(ScanReport.build(version, wrong, lines, slip, fixed))
    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri("", uri)
    context.startActivity(Intent.createChooser(send, "Jelentés küldése"))
    true
} catch (e: Exception) {
    AppLog.warn("ScanReport", e)
    false
}
