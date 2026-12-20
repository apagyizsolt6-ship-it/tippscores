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
import androidx.core.content.FileProvider
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.SlipImages
import com.example.tippscores.data.repository.SlipScanner
import com.example.tippscores.domain.ReadSlip
import com.example.tippscores.domain.SlipReader
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    class Reading(val picture: Bitmap?, val slip: ReadSlip?) : ScanStage()
    class Failed(val text: String) : ScanStage()
    class Review(val picture: Bitmap?, val slip: ReadSlip, val result: SlipScanner.Result) : ScanStage()
}

/** A beolvasás lépései: kép kiválasztása, felismerés, ellenőrzés. */
@Composable
internal fun SlipScanPage(uri: Uri?, text: String?, onClose: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    var picked by remember(uri, text) { mutableStateOf(uri) }
    var attempt by remember { mutableStateOf(0) }
    var stage by remember(uri, text) { mutableStateOf<ScanStage>(if (uri == null && text.isNullOrBlank()) ScanStage.Pick else ScanStage.Reading(null, null)) }

    LaunchedEffect(picked, text, attempt) {
        val from = picked
        if (from == null && text.isNullOrBlank()) return@LaunchedEffect
        stage = ScanStage.Reading(null, null)
        stage = try {
            val picture = from?.let { SlipScanner.load(context, it) }
            stage = ScanStage.Reading(picture, null)
            val lines = if (picture != null) SlipScanner.lines(picture) else SlipScanner.linesOf(text.orEmpty())
            val slip = withContext(Dispatchers.Default) { SlipReader.read(lines) }
            if (slip.legs.isEmpty()) ScanStage.Failed(
                if (from == null) "A megosztott szövegben nem találtam szelvényt. Ha csak linket kaptam, készíts képernyőképet a szelvényről, és azt oszd meg."
                else "Ezen a képen nem találtam szelvényt. A TippSegéd megosztott szelvényét, a TippmixPro szelvény oldaláról készült képet és a Tippmix papírszelvényt ismerem. Papírnál simítsd ki, és az egész szelvény legyen a képen."
            ) else {
                stage = ScanStage.Reading(picture, slip)
                val started = System.currentTimeMillis()
                val result = SlipScanner.match(context, slip.legs)
                // Legalább egy pillanatig látszódjon, mit ismert fel a képen
                if (picture != null) delay((900L - (System.currentTimeMillis() - started)).coerceAtLeast(0L))
                ScanStage.Review(picture, slip, result)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.warn("SlipScan", e)
            ScanStage.Failed("A képet nem sikerült beolvasni. " + (if (e is OutOfMemoryError) "Túl nagy a kép." else e.message.orEmpty()))
        }
    }

    val tone = PageTone.now()
    Column(modifier = Modifier.fillMaxSize().background(PageTone.NIGHT).statusBarsPadding().background(tone.page).navigationBarsPadding()) {
        when (val s = stage) {
            is ScanStage.Pick -> PickView(null, tone, onClose) { picked = it; attempt++ }
            is ScanStage.Failed -> PickView(s.text, tone, onClose) { picked = it; attempt++ }
            is ScanStage.Reading -> ReadingView(s.picture, s.slip, onClose)
            is ScanStage.Review -> ScanReview(s.picture, s.slip, s.result, tone, onClose, onRetry = { attempt++ }, onSaved = onSaved)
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

// ================================================================ kép kiválasztása

@Composable
private fun PickView(problem: String?, tone: PageTone, onClose: () -> Unit, onPicked: (Uri) -> Unit) {
    val context = LocalContext.current
    val photo = remember { photoTarget(context) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) onPicked(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) onPicked(photo) }
    var note by remember { mutableStateOf<String?>(null) }
    ScanHeader("Szelvény beolvasása", "TippSegéd, TippmixPro vagy papírszelvény képéről", onClose)
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        if (problem != null) Text(
            problem, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(8.dp)).background(tone.box).padding(14.dp), color = tone.ink, fontSize = 16.sp, lineHeight = 22.sp
        )
        ScanButton("Kép a galériából", PageTone.GOLD, PageTone.NIGHT) {
            try { gallery.launch("image/*") } catch (_: Exception) { note = "Ezen a telefonon nem nyitható meg a galéria." }
        }
        Spacer(Modifier.height(10.dp))
        ScanButton("Fotó készítése", tone.pick, tone.onPick) {
            try { camera.launch(photo) } catch (_: Exception) { note = "Ezen a telefonon nem nyitható meg a kamera." }
        }
        note?.let { Text(it, modifier = Modifier.padding(top = 12.dp), color = tone.ink, fontSize = 15.sp) }
        Text(
            "Gyorsabb út: a másik appban a szelvény képének megosztásánál válaszd a TippScores-t. A TippmixProban készíts képernyőképet a szelvényről, és azt oszd meg.",
            modifier = Modifier.padding(top = 18.dp), color = tone.soft, fontSize = 15.sp, lineHeight = 21.sp
        )
        Text("A szöveget a telefon ismeri fel, a kép nem megy fel sehová.", modifier = Modifier.padding(top = 8.dp), color = tone.soft, fontSize = 15.sp, lineHeight = 21.sp)
    }
}

private fun photoTarget(context: Context): Uri {
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    return FileProvider.getUriForFile(context, context.packageName + ".fileprovider", File(dir, "szelveny_foto.jpg"))
}

// ================================================================ felismerés

@Composable
private fun ReadingView(picture: Bitmap?, slip: ReadSlip?, onClose: () -> Unit) {
    ScanHeader("Szelvény beolvasása", if (slip == null) "Olvasom a képet" else "${slip.legs.size} meccs megvan, " + (if (slip.legs.any { l -> l.day?.let { SlipScanner.offsetOf(it) }?.let { it < -7 } == true }) "keresem a régi eredményeket" else "keresem a meccslistában"), onClose)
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
            Text("Szelvény beolvasása képről", color = PageTone.NIGHT, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text("TippSegéd, TippmixPro vagy papír, régi is", color = PageTone.NIGHT, fontSize = 13.sp)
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
