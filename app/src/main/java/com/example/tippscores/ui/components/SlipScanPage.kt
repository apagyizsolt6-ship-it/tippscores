package com.example.tippscores.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.tippscores.R
import com.example.tippscores.ScanSlipActivity
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.ScanLearn
import com.example.tippscores.data.local.SlipImages
import com.example.tippscores.data.repository.Scan
import com.example.tippscores.data.repository.SlipPictures
import com.example.tippscores.data.repository.SlipScanner
import com.example.tippscores.domain.ReadSlip
import com.example.tippscores.domain.SlipReader
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Jelzés a főképernyőnek: új, beolvasott szelvény került a tárba, a Szelvény fület kell mutatni. */
object ScanSignal {
    var saved by mutableStateOf(0)
    /** Meddig jutott a főképernyő, illetve a lista a jelzések feldolgozásában. */
    var seenByApp = 0
    var seenByList = 0
}

internal val ScanGreen = Color(0xFF1E9A63)

private sealed class ScanStage {
    object Pick : ScanStage()
    object Camera : ScanStage()
    class Reading(val picture: Bitmap?, val slip: ReadSlip?, val note: String = "Olvasom a képet") : ScanStage()
    class Failed(val text: String) : ScanStage()
    class Review(val scan: Scan, val result: SlipScanner.Result) : ScanStage()
    class Bulk(val items: List<BulkItem>) : ScanStage()
}

/** Honnan jön a szelvény: képek, megosztott szöveg, vagy az élő kamerával már leolvasva. */
private sealed class ScanInput {
    class Pictures(val uris: List<Uri>) : ScanInput()
    class Words(val text: String) : ScanInput()
    class Ready(val scan: Scan) : ScanInput()
}

/** A beolvasás lépései: kép kiválasztása vagy kamera, felismerés, ellenőrzés. Több szelvénynél egymás után. */
@Composable
internal fun SlipScanPage(uris: List<Uri>, text: String?, start: String?, onClose: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    var input by remember(uris, text) { mutableStateOf(if (uris.isNotEmpty()) ScanInput.Pictures(uris) else if (!text.isNullOrBlank()) ScanInput.Words(text) else null) }
    var scans by remember(input) { mutableStateOf<List<Scan>?>(null) }
    var at by remember(input) { mutableStateOf(0) }
    // Sok képnél előbb egy összesítő jön, onnan menthető egyszerre, ami biztos
    var sorted by remember(input) { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    // „Nyertem-e?”: csak az eredmény érdekli, egymás után több szelvénynél is
    var check by remember(uris, text, start) { mutableStateOf(start == ScanSlipActivity.CHECK) }
    var auto by remember(uris, text, start) { mutableStateOf(start?.takeIf { it == ScanSlipActivity.CAMERA || it == ScanSlipActivity.CHECK || it == ScanSlipActivity.GALLERY }) }
    var stage by remember(uris, text, start) { mutableStateOf<ScanStage>(if (input == null) ScanStage.Pick else ScanStage.Reading(null, null)) }

    LaunchedEffect(input, at, attempt) {
        val from = input ?: return@LaunchedEffect
        if (scans == null) stage = ScanStage.Reading(null, null)
        stage = try {
            val all = scans ?: when (from) {
                is ScanInput.Pictures -> if (from.uris.size > MANY) SlipPictures.readMany(context, from.uris) { p, i ->
                    stage = ScanStage.Reading(p, null, "Olvasom a(z) ${i + 1}. képet, összesen ${from.uris.size}")
                } else SlipPictures.read(context, from.uris) { p, i ->
                    stage = ScanStage.Reading(p, null, if (from.uris.size > 1) "Olvasom a(z) ${i + 1}. képet, összesen ${from.uris.size}" else "Olvasom a képet")
                }
                is ScanInput.Words -> listOf(Scan(null, null, withContext(Dispatchers.Default) { ScanLearn.tips(context, SlipReader.read(SlipScanner.linesOf(from.text))) })).filter { it.slip.legs.isNotEmpty() }
                is ScanInput.Ready -> listOf(from.scan)
            }
            scans = all
            if (from is ScanInput.Pictures && from.uris.size > MANY && !sorted && all.isNotEmpty()) {
                stage = ScanStage.Reading(null, null, "${all.size} szelvény megvan, keresem a meccseket")
                // Minden meccset egyszerre keres, hogy egy napot vagy bajnokságot csak egyszer töltsön le
                val result = SlipScanner.match(context, all.flatMap { it.slip.legs })
                val saved = withContext(Dispatchers.IO) { com.example.tippscores.data.local.SlipStore(context).slips() }
                var from2 = 0
                stage = ScanStage.Bulk(all.map { s ->
                    val n = s.slip.legs.size
                    bulkItem(s, SlipScanner.Result(result.found.subList(from2, from2 + n), result.pool, result.failed, result.records), saved).also { from2 += n }
                })
                return@LaunchedEffect
            }
            val scan = all.getOrNull(at)?.let { SlipPictures.open(context, it) }
            if (scan == null) ScanStage.Failed(
                if (from is ScanInput.Words) "A megosztott szövegben nem találtam szelvényt. Ha csak linket kaptam, készíts képernyőképet a szelvényről, és azt oszd meg."
                else "Ezen a képen nem találtam szelvényt. A TippSegéd megosztott szelvényét, a TippmixPro szelvény oldaláról készült képet és a Tippmix papírszelvényt ismerem. Papírnál simítsd ki, és az egész szelvény legyen a képen."
            ) else {
                stage = ScanStage.Reading(scan.shown, scan.slip)
                val started = System.currentTimeMillis()
                val result = SlipScanner.match(context, scan.slip.legs)
                // Legalább egy pillanatig látszódjon, mit ismert fel a képen
                if (scan.shown != null) delay((900L - (System.currentTimeMillis() - started)).coerceAtLeast(0L))
                ScanStage.Review(scan, result)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.warn("SlipScan", e)
            ScanStage.Failed("A képet nem sikerült beolvasni. " + (if (e is OutOfMemoryError) "Túl nagy a kép." else e.message.orEmpty()))
        }
    }

    fun begin(i: ScanInput) {
        input = i
        attempt++
    }

    val tone = PageTone.now()
    Column(modifier = Modifier.fillMaxSize().background(PageTone.NIGHT).statusBarsPadding().background(tone.page).navigationBarsPadding()) {
        when (val s = stage) {
            is ScanStage.Pick -> PickView(null, auto, tone, onClose, onAuto = { auto = null }, onLive = { check = it; stage = ScanStage.Camera }) { begin(ScanInput.Pictures(it)) }
            is ScanStage.Failed -> PickView(s.text, null, tone, onClose, onAuto = {}, onLive = { check = it; stage = ScanStage.Camera }) { begin(ScanInput.Pictures(it)) }
            is ScanStage.Camera -> SlipCamera(onClose = { stage = ScanStage.Pick }, onFailed = { stage = ScanStage.Failed("Az élő kamera nem indult el ezen a telefonon. Készíts inkább fotót a szelvényről.") }) { begin(ScanInput.Ready(it)) }
            is ScanStage.Reading -> ReadingView(s.picture, s.slip, s.note, onClose)
            is ScanStage.Bulk -> BulkView(s.items, tone, onClose, onSaved) { rest ->
                sorted = true
                scans = rest
                at = 0
                attempt++
            }
            is ScanStage.Review -> {
                val count = scans?.size ?: 1
                ScanReview(s.scan, s.result, if (count > 1) "${at + 1}. szelvény, összesen $count" else null, check, tone, onClose, onRetry = { attempt++ }, onNext = { if (at + 1 < count) at++ else stage = ScanStage.Camera }) {
                    if (at + 1 < count) at++ else if (check) stage = ScanStage.Camera else onSaved()
                }
            }
        }
    }
}

@Composable
internal fun ScanHeader(title: String, note: String, onClose: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().background(PageTone.NIGHT).padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold)
            Text(note, color = PageTone.PALE, fontSize = 14.sp, lineHeight = 18.sp)
        }
        Text("Mégse", modifier = Modifier.clickable(onClick = onClose).padding(horizontal = 12.dp, vertical = 14.dp), color = PageTone.GOLD, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun ScanButton(text: String, back: Color, ink: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text, modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(back).clickable(onClick = onClick).padding(vertical = 15.dp),
        color = ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
    )
}

/** Ennél több képnél az összesítő nézet jön. */
private const val MANY = 10

/** Sok szelvény egyszerre: mi menthető rögtön, és mihez kell a felhasználó. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.BulkView(items: List<BulkItem>, tone: PageTone, onClose: () -> Unit, onSaved: () -> Unit, onRest: (List<Scan>) -> Unit) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val sure = items.count { it.sure }
    val rest = items.filter { it.questions > 0 && !it.known }
    val known = items.count { it.known }
    var done by remember(items) { mutableStateOf(sure == 0) }
    var step by remember(items) { mutableStateOf(0) }
    var problem by remember(items) { mutableStateOf<String?>(null) }
    ScanHeader("${items.size} szelvény", listOfNotNull("$sure biztos".takeIf { sure > 0 }, "${rest.size} kérdéses".takeIf { rest.isNotEmpty() }, "$known már megvan".takeIf { known > 0 }).joinToString(", "), onClose)
    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp)) {
        items.forEach { b ->
            val first = b.legs.firstOrNull()
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(8.dp)).background(tone.box).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(first?.let { it.home + " – " + it.away }.orEmpty().ifBlank { "Olvashatatlan meccs" }, color = tone.ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("${b.legs.size} meccs" + (b.scan.slip.stake?.let { ", tét $it Ft" } ?: ""), color = tone.soft, fontSize = 14.sp)
                }
                Text(
                    if (b.known) "Már megvan" else if (b.sure) (if (done && sure > 0) "Mentve" else "Biztos") else "${b.questions} kérdés", modifier = Modifier.padding(start = 10.dp),
                    color = if (b.sure && !tone.dark) ScanGreen else if (b.known) tone.soft else tone.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold
                )
            }
        }
        problem?.let { Text(it, modifier = Modifier.padding(top = 8.dp), color = tone.ink, fontSize = 15.sp, lineHeight = 20.sp) }
    }
    Column(modifier = Modifier.fillMaxWidth().background(tone.box).padding(14.dp)) {
        if (!done) ScanButton(if (step > 0) "Mentem: $step / $sure" else "A biztosak mentése: $sure", tone.pick, tone.onPick) {
            if (step > 0) return@ScanButton
            step = 1
            scope.launch {
                try {
                    saveBulk(context, items) { step = it }
                    ScanSignal.saved++
                    done = true
                    if (rest.isEmpty()) onSaved()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    AppLog.warn("SlipScan", e)
                    problem = "A mentés félbeszakadt. Ami már elkészült, megvan; próbáld újra, kétszer semmi nem kerül be."
                    step = 0
                }
            }
        } else if (rest.isEmpty()) ScanButton("Kész", tone.pick, tone.onPick) { onSaved() }
        if (rest.isNotEmpty() && done) ScanButton("A kérdésesek átnézése: ${rest.size}", tone.pick, tone.onPick) { onRest(rest.map { it.scan }) }
    }
}

// ================================================================ kép kiválasztása

@Composable
private fun PickView(problem: String?, auto: String?, tone: PageTone, onClose: () -> Unit, onAuto: () -> Unit, onLive: (Boolean) -> Unit, onPicked: (List<Uri>) -> Unit) {
    val context = LocalContext.current
    val photo = remember { photoTarget(context) }
    var note by remember { mutableStateOf<String?>(null) }
    var wantLive by remember { mutableStateOf(true) }
    var wantCheck by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    var learned by remember { mutableStateOf(ScanLearn.all(context)) }
    var showLearned by remember { mutableStateOf(false) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { if (it.isNotEmpty()) onPicked(it.take(50)) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) onPicked(listOf(photo)) }
    fun open(live: Boolean) {
        if (live) onLive(wantCheck) else try { camera.launch(photo) } catch (_: Exception) { note = "Ezen a telefonon nem nyitható meg a kamera." }
    }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) open(wantLive) else note = "A kamerához engedély kell. Ha nem kérdez rá többet, a telefon beállításaiban, az app engedélyeinél kapcsolhatod be."
    }
    // A kameraengedély nélkül a fotózás sem indítható, mert az app a listájában feltünteti a kamerát
    fun ask(live: Boolean, check: Boolean = false) {
        wantLive = live
        wantCheck = check
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) open(live) else allow.launch(android.Manifest.permission.CAMERA)
    }
    // Az ikon menüjéből vagy a gyorsmenüből indítva egyből a kívánt rész nyílik
    LaunchedEffect(auto) {
        if (auto == null) return@LaunchedEffect
        onAuto()
        if (auto == ScanSlipActivity.GALLERY) try { gallery.launch("image/*") } catch (_: Exception) { note = "Ezen a telefonon nem nyitható meg a galéria." }
        else ask(true, auto == ScanSlipActivity.CHECK)
    }
    ScanHeader("Szelvény beolvasása", "TippSegéd, TippmixPro vagy papírszelvény", onClose)
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (problem != null) Text(
            problem, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(8.dp)).background(tone.box).padding(14.dp), color = tone.ink, fontSize = 16.sp, lineHeight = 22.sp
        )
        ScanButton("Élő kamera", PageTone.GOLD, PageTone.NIGHT) { ask(true) }
        Spacer(Modifier.height(10.dp))
        ScanButton("Képek a galériából", tone.pick, tone.onPick) {
            try { gallery.launch("image/*") } catch (_: Exception) { note = "Ezen a telefonon nem nyitható meg a galéria." }
        }
        Spacer(Modifier.height(10.dp))
        ScanButton("Nyertem-e?", tone.box, tone.ink) { ask(true, true) }
        Spacer(Modifier.height(10.dp))
        ScanButton("Fotó készítése", tone.line, tone.ink) { ask(false) }
        if (problem != null && SlipPictures.last.isNotEmpty()) ScanButton("Pedig szelvény volt rajta: jelentem", tone.line, tone.ink, Modifier.padding(top = 10.dp)) { report = true }
        note?.let { Text(it, modifier = Modifier.padding(top = 12.dp), color = tone.ink, fontSize = 15.sp, lineHeight = 21.sp) }
        Text(
            "Hosszú szelvénynél több képet is kijelölhetsz egyszerre, összeillesztem őket. Több különböző szelvényt is, akár 50 képet: tíznél többnél előbb összesítem, és ami biztos, egyszerre menthető.",
            modifier = Modifier.padding(top = 18.dp), color = tone.soft, fontSize = 15.sp, lineHeight = 21.sp
        )
        Text(
            "Másik appból is jöhet: a szelvény képének megosztásánál válaszd a TippScores-t. A TippmixProban készíts képernyőképet, és azt oszd meg.",
            modifier = Modifier.padding(top = 8.dp), color = tone.soft, fontSize = 15.sp, lineHeight = 21.sp
        )
        Text("A szöveget a telefon ismeri fel, a kép nem megy fel sehová.", modifier = Modifier.padding(top = 8.dp), color = tone.soft, fontSize = 15.sp, lineHeight = 21.sp)
        if (learned.isNotEmpty()) ScanButton("Amit megtanultam tőled: ${learned.size}", tone.box, tone.ink, Modifier.padding(top = 18.dp)) { showLearned = true }
        if (android.os.Build.VERSION.SDK_INT >= 33) ScanButton("Gomb a telefon gyorsmenüjébe", tone.box, tone.ink, Modifier.padding(top = 10.dp)) { note = addTile(context) }
    }
    if (report) ReportPanel(SlipPictures.last, null, emptyList(), tone) { report = false }
    if (showLearned) Dialog(onDismissRequest = { showLearned = false }) {
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tone.page).padding(16.dp)) {
            Text("Amit megtanultam tőled", color = tone.ink, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Text("Ha valamelyik rossz, töröld, és legközelebb újra rákérdezek.", modifier = Modifier.padding(top = 3.dp, bottom = 8.dp), color = tone.soft, fontSize = 15.sp, lineHeight = 20.sp)
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                learned.forEach { i ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(i.means, color = tone.ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                            Text("A szelvényen: " + i.read, color = tone.soft, fontSize = 14.sp, lineHeight = 18.sp)
                        }
                        Text("Törlés", modifier = Modifier.clickable { ScanLearn.forget(context, i.key); learned = ScanLearn.all(context); if (learned.isEmpty()) showLearned = false }.padding(12.dp), color = tone.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** A rendszer saját ablaka kérdezi meg, bekerüljön-e a csempe. */
@androidx.annotation.RequiresApi(33)
private fun addTile(context: Context): String? = try {
    context.getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
        android.content.ComponentName(context, com.example.tippscores.ScanTileService::class.java), context.getString(R.string.scan_tile),
        android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_scan_tile), context.mainExecutor
    ) {}
    null
} catch (e: Exception) {
    AppLog.warn("SlipScan", e)
    "Nem sikerült. Húzd le a telefon gyorsmenüjét, válaszd a szerkesztést, és húzd be a Szelvény beolvasása csempét."
}

private fun photoTarget(context: Context): Uri {
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    return FileProvider.getUriForFile(context, context.packageName + ".fileprovider", File(dir, "szelveny_foto.jpg"))
}

// ================================================================ felismerés

@Composable
private fun ReadingView(picture: Bitmap?, slip: ReadSlip?, note: String, onClose: () -> Unit) {
    ScanHeader("Szelvény beolvasása", if (slip == null) note else "${slip.legs.size} meccs megvan, " + (if (slip.legs.any { l -> l.day?.let { SlipScanner.offsetOf(it) }?.let { it < -7 } == true }) "keresem a régi eredményeket" else "keresem a meccslistában"), onClose)
    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp), color = PageTone.GOLD, trackColor = Color(0xFF1F4A39))
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF20302A)).verticalScroll(rememberScrollState()).padding(horizontal = 40.dp, vertical = 18.dp)
    ) {
        if (picture != null) Box(modifier = Modifier.fillMaxWidth().aspectRatio(picture.width / picture.height.toFloat())) {
            val image = remember(picture) { picture.asImageBitmap() }
            Image(bitmap = image, contentDescription = "A szelvény képe", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val k = size.height / picture.height
                slip?.legs?.forEach { l ->
                    val top = l.top * k - 3.dp.toPx()
                    val tall = (l.bottom - l.top) * k + 6.dp.toPx()
                    drawRect(ScanGreen.copy(alpha = 0.28f), Offset(0f, top), Size(size.width, tall))
                    drawRect(ScanGreen, Offset(0f, top), Size(5.dp.toPx(), tall))
                }
            }
        }
    }
}

// ================================================================ a Szelvény fülre

/** A Szelvény fül gombja. */
@Composable
internal fun ScanEntry() {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(PageTone.GOLD)
            .clickable { context.startActivity(Intent(context, com.example.tippscores.ScanSlipActivity::class.java)) }.padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.width(30.dp).height(30.dp)) {
            val w = size.width
            val pen = 2.6.dp.toPx()
            val c = w * 0.24f
            listOf(0f to 0f, w to 0f, 0f to w, w to w).forEach { (x, y) ->
                drawLine(PageTone.NIGHT, Offset(x, y), Offset(if (x == 0f) c else w - c, y), pen)
                drawLine(PageTone.NIGHT, Offset(x, y), Offset(x, if (y == 0f) c else w - c), pen)
            }
            listOf(0.32f to 0.78f, 0.5f to 0.78f, 0.68f to 0.6f).forEach { (y, x) -> drawLine(PageTone.NIGHT, Offset(w * 0.22f, w * y), Offset(w * x, w * y), pen) }
        }
        Column(modifier = Modifier.padding(start = 14.dp)) {
            Text("Szelvény beolvasása", color = PageTone.NIGHT, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text("Élő kamerával vagy képről, régi is", color = PageTone.NIGHT, fontSize = 13.sp)
        }
    }
}

/** A beolvasott szelvény eredeti képe; ha nincs hozzá kép, nem látszik semmi. */
@Composable
internal fun SlipPictureButton(slipId: String) {
    val context = LocalContext.current
    val has = remember(slipId, ScanSignal.saved) { SlipImages.file(context, slipId).exists() }
    var open by remember(slipId) { mutableStateOf(false) }
    if (has) {
        val tone = PageTone.now()
        ScanButton("Eredeti kép", tone.line, tone.ink, Modifier.padding(bottom = 10.dp)) { open = true }
    }
    if (has && open) Dialog(onDismissRequest = { open = false }) {
        val picture by produceState<Bitmap?>(null, slipId) { value = withContext(Dispatchers.IO) { SlipImages.load(context, slipId) } }
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).clickable { open = false }) {
            picture?.let {
                Image(
                    bitmap = remember(it) { it.asImageBitmap() }, contentDescription = "Az eredeti szelvény képe",
                    modifier = Modifier.fillMaxWidth().aspectRatio(it.width / it.height.toFloat()), contentScale = ContentScale.FillBounds
                )
            }
        }
    }
}
