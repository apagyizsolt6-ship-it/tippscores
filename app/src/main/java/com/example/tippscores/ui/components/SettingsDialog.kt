package com.example.tippscores.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.util.BackupManager
import com.example.tippscores.ui.theme.ThemeSettings

// A beállítások közös elemei: színsor, választó, mentés és export. Az oldal maga: SettingsPage.kt.

/** Színválasztó sor „Alap” (-1) lehetőséggel. */
@Composable
internal fun FrameColorRow(selectedIndex: Int, onSelect: (Int) -> Unit, count: Int = ThemeSettings.FRAME_COLORS.size) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .padding(end = 8.dp)
                .size(30.dp)
                .clickable { onSelect(-1) },
            shape = androidx.compose.foundation.shape.CircleShape,
            color = Color(0x2294A3B8),
            border = androidx.compose.foundation.BorderStroke(
                if (selectedIndex < 0) 3.dp else 1.dp,
                Color(0xFF94A3B8)
            )
        ) {
            Text(
                text = if (selectedIndex < 0) "✓" else "∅",
                color = Color(0xFF64748B),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(top = 5.dp)
            )
        }
        ThemeSettings.FRAME_COLORS.take(count).forEachIndexed { index, (_, color) ->
            val selected = index == selectedIndex
            Surface(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(30.dp)
                    .clickable { onSelect(index) },
                shape = androidx.compose.foundation.shape.CircleShape,
                color = color,
                border = if (selected) androidx.compose.foundation.BorderStroke(3.dp, Color(0xFF94A3B8)) else null
            ) {
                Text(
                    text = if (selected) "✓" else "",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
        }
    }
}

/** Egymás melletti választógombok (szegmentált kapcsoló). */
@Composable
internal fun ChoiceRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (index < options.lastIndex) 6.dp else 0.dp)
                    .clickable { onSelect(index) },
                shape = RoundedCornerShape(10.dp),
                color = if (selected) ThemeSettings.accent else Color(0x1A94A3B8)
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(vertical = 9.dp),
                    color = if (selected) Color.White else Color(0xFF64748B),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 11.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun BackupSection() {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    var pendingUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var preview by remember { mutableStateOf<BackupManager.BackupPreview?>(null) }
    var current by remember { mutableStateOf<BackupManager.BackupPreview?>(null) }
    var snapshotAt by remember { mutableStateOf(BackupManager.snapshotTime(context)) }
    val dateFmt = remember { java.text.SimpleDateFormat("yyyy.MM.dd. HH:mm", java.util.Locale.getDefault()) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            message = try {
                val n = BackupManager.export(context, uri)
                "Mentve ($n beállítás/adat). Az API-kulcs nem kerül a fájlba."
            } catch (e: Exception) {
                "A mentés nem sikerült: ${e.message}"
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            // Először csak az előnézet: semmi nem íródik át, amíg meg nem erősíted
            try {
                preview = BackupManager.preview(context, uri)
                current = BackupManager.previewCurrent(context)
                pendingUri = uri
                message = null
            } catch (e: Exception) {
                message = "A fájl nem olvasható mentésként: ${e.message}"
            }
        }
    }

    val tone = PageTone.now()
    SettingText(
        "Tippek, szelvények, napló, szűrők és beállítások egy fájlban, új telefonra is átvihető. Visszaállítás előtt megmutatom, mi van a fájlban, " +
            "és a mostani adataidról pillanatkép készül.",
        tone
    )
    SettingButton("Mentés fájlba", strong = true) { exportLauncher.launch(BackupManager.suggestedFileName()) }
    SettingButton("Visszaállítás fájlból") { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
    snapshotAt?.let { at ->
        SettingButton("Utolsó visszaállítás visszavonása") {
            message = try {
                val n = BackupManager.undoLastRestore(context)
                snapshotAt = BackupManager.snapshotTime(context)
                "Visszavonva ($n adat): a visszaállítás előtti állapot visszakerült. Indítsd újra az appot."
            } catch (e: Exception) {
                "A visszavonás nem sikerült: ${e.message}"
            }
        }
        SettingText("A pillanatkép ideje: ${dateFmt.format(java.util.Date(at))}", tone)
    }
    message?.let { Text(it, modifier = Modifier.padding(vertical = 6.dp), color = tone.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold) }


    val p = preview
    val c = current
    val uri = pendingUri
    if (p != null && c != null && uri != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { preview = null; pendingUri = null },
            title = { Text("Visszaállítás előnézete", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column {
                    Text(
                        if (p.exportedAt > 0) "A mentés ideje: " + dateFmt.format(java.util.Date(p.exportedAt)) else "A mentés ideje ismeretlen.",
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    PreviewLine("Szelvény", "${p.slips} (nyitott: ${p.openSlips})", "${c.slips} (nyitott: ${c.openSlips})")
                    PreviewLine("Tipp a naplóban", "${p.tips}", "${c.tips}")
                    PreviewLine("Értékes tipp napló", "${p.valueLogEntries}", "${c.valueLogEntries}")
                    PreviewLine("Befizetés / kivét", "${p.bankrollTx}", "${c.bankrollTx}")
                    PreviewLine("Beállítás és adat", "${p.entries}", "${c.entries}")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "A visszaállítás felülírja a mostani adatokat. Előtte automatikus pillanatkép készül, " +
                            "amelyhez a „Visszavonás” gombbal visszatérhetsz. Az API-kulcsod megmarad.",
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    message = try {
                        val n = BackupManager.import(context, uri)
                        snapshotAt = BackupManager.snapshotTime(context)
                        "Visszaállítva ($n adat). Indítsd újra az appot, hogy minden frissüljön."
                    } catch (e: Exception) {
                        "A visszaállítás nem sikerült: ${e.message}"
                    }
                    preview = null
                    pendingUri = null
                }) { Text("Visszaállítás", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { preview = null; pendingUri = null }) { Text("Mégse") }
            }
        )
    }
}

@Composable
private fun PreviewLine(label: String, fromFile: String, now: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, modifier = Modifier.weight(1.2f), fontSize = 12.sp)
        Text("fájl: $fromFile", modifier = Modifier.weight(1.4f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text("most: $now", modifier = Modifier.weight(1.4f), fontSize = 11.sp)
    }
}

@Composable
internal fun ExportSection() {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }

    fun run(block: () -> Unit) {
        message = try {
            block()
            null
        } catch (e: Exception) {
            "Az export nem sikerült: ${e.message}"
        }
    }

    val tone = PageTone.now()
    SettingText("A szelvények és a tippek táblázatként (CSV), az összefoglaló PDF-ben. A megosztás menüből mentheted vagy elküldheted.", tone)
    SettingButton("Szelvények táblázatban") { run { com.example.tippscores.data.util.ExportManager.shareSlipsCsv(context) } }
    SettingButton("Tippek táblázatban") { run { com.example.tippscores.data.util.ExportManager.shareTipsCsv(context) } }
    SettingButton("Összefoglaló PDF-ben") { run { com.example.tippscores.data.util.ExportManager.shareReportPdf(context) } }
    message?.let { Text(it, modifier = Modifier.padding(vertical = 6.dp), color = Color(0xFFDC2626), fontSize = 14.sp) }
}
