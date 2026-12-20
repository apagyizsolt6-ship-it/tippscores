package com.example.tippscores.ui.components

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.ScanLearn
import com.example.tippscores.data.repository.Scan
import com.example.tippscores.data.repository.SlipScanner
import com.example.tippscores.domain.LiveScan
import com.example.tippscores.domain.ReadLeg
import com.example.tippscores.domain.SlipReader
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors

/** Amit a kamera éppen lát. [w], [h]: a képkocka mérete, ezen értendők a meccsek helyei. */
private class CameraView(val found: Int, val legs: List<ReadLeg>, val w: Int, val h: Int, val hint: String)

/** Élő beolvasás: a szelvény fölé tartott kamera magától elkapja a szelvényt, nem kell fényképezni. */
@Composable
internal fun ColumnScope.SlipCamera(onClose: () -> Unit, onFailed: () -> Unit, onDone: (Scan) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val done by rememberUpdatedState(onDone)
    val failed by rememberUpdatedState(onFailed)
    var view by remember { mutableStateOf(CameraView(0, emptyList(), 0, 0, "Nem kell gombot nyomni. Az egész szelvény legyen a képen.")) }
    var light by remember { mutableStateOf(false) }
    val job = remember { CameraJob() }
    val lens = remember { LifecycleCameraController(context) }

    fun finish() {
        val scan = job.take() ?: return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        done(Scan(scan.shown, scan.original, ScanLearn.tips(context, scan.slip), 1, scan.lines))
    }

    DisposableEffect(owner) {
        val worker = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
        try {
            lens.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            lens.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            lens.imageAnalysisTargetSize = CameraController.OutputSize(Size(1440, 1920))
            lens.setImageAnalysisAnalyzer(worker) { frame ->
                val seen = job.look(frame)
                if (seen != null) main.post {
                    view = seen
                    if (job.ready) finish()
                }
            }
            lens.bindToLifecycle(owner)
        } catch (e: Exception) {
            AppLog.warn("SlipCamera", e)
            main.post { failed() }
        }
        onDispose {
            job.close()
            lens.clearImageAnalysisAnalyzer()
            lens.unbind()
            worker.shutdown()
        }
    }

    ScanHeader("Tartsd a szelvény fölé", "Magától elkapja, ha minden sor megvan", onClose)
    Box(modifier = Modifier.fillMaxWidth().weight(1f).background(Color.Black)) {
        AndroidView(factory = { PreviewView(it).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER; controller = lens } }, modifier = Modifier.fillMaxSize())
        Canvas(modifier = Modifier.fillMaxSize()) {
            val v = view
            if (v.w == 0) return@Canvas
            val k = maxOf(size.width / v.w, size.height / v.h)
            val dy = (size.height - v.h * k) / 2
            v.legs.forEach { l ->
                val at = Offset(0f, l.top * k + dy)
                val box = androidx.compose.ui.geometry.Size(size.width, (l.bottom - l.top) * k)
                drawRect(ScanGreen.copy(alpha = 0.3f), at, box)
                drawRect(ScanGreen, at, androidx.compose.ui.geometry.Size(6.dp.toPx(), box.height))
            }
        }
    }
    Column(modifier = Modifier.fillMaxWidth().background(PageTone.NIGHT).padding(16.dp)) {
        Text(if (view.found == 0) "Keresem a szelvényt" else "${view.found} meccs megvan", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(view.hint, modifier = Modifier.padding(top = 3.dp, bottom = 12.dp), color = PageTone.PALE, fontSize = 15.sp, lineHeight = 20.sp)
        if (view.found > 0) {
            ScanButton("Elég, ezt nézzük", PageTone.GOLD, PageTone.NIGHT) { finish() }
            Spacer(Modifier.height(8.dp))
        }
        ScanButton(if (light) "Lámpa kikapcsolása" else "Lámpa bekapcsolása", Color(0xFF1F4A39), Color.White) {
            try {
                lens.enableTorch(!light)
                light = !light
            } catch (e: Exception) {
                AppLog.warn("SlipCamera", e)
            }
        }
    }
}

/** A képkockák feldolgozása egy háttérszálon; egyszerre egy kockát néz, a közben érkezőket a kamera eldobja. */
private class CameraJob {
    private val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val live = LiveScan()
    private var best: Bitmap? = null
    private var text: List<com.example.tippscores.domain.OcrLine> = emptyList()
    private var over = false

    val ready: Boolean get() = synchronized(this) { !over && live.ready }

    fun look(frame: ImageProxy): CameraView? {
        val picture = try {
            if (synchronized(this) { over }) return null
            val raw = frame.toBitmap()
            val turn = frame.imageInfo.rotationDegrees
            if (turn == 0) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn.toFloat()) }, true)
        } catch (e: Exception) {
            AppLog.warn("SlipCamera", e)
            return null
        } finally {
            frame.close()
        }
        return try {
            val lines = SlipScanner.linesIn(Tasks.await(reader.process(InputImage.fromBitmap(picture, 0))))
            // A hiányzó szorzót csak a végén számolja ki, egy kockából még nem biztos, hogy minden meccs látszik
            val slip = SlipReader.read(lines, part = true)
            synchronized(this) {
                if (over) return null
                if (live.add(slip)) {
                    best = picture
                    text = lines
                }
                CameraView(live.found, slip.legs, picture.width, picture.height, hint(picture, lines.map { it.tall }, slip.legs.isEmpty()))
            }
        } catch (e: Exception) {
            if (!synchronized(this) { over }) AppLog.warn("SlipCamera", e)
            null
        }
    }

    private fun hint(p: Bitmap, tall: List<Int>, empty: Boolean): String {
        var sum = 0
        for (y in 1..8) for (x in 1..8) sum += p.getPixel(p.width * x / 9, p.height * y / 9).let { (it shr 16 and 255) + (it shr 8 and 255) + (it and 255) }
        val middle = tall.sorted().getOrNull(tall.size / 2) ?: 0
        return when {
            sum / 192 < 55 -> "Sötét van, kapcsold be a lámpát."
            tall.size < 4 -> "Nem látok szöveget. Az egész szelvény legyen a képen."
            middle < 15 -> "Menj egy kicsit közelebb."
            empty -> "Simítsd ki a papírt, és tartsd nyugodtan."
            live.frames < 3 -> "Egy kicsit tartsd így."
            else -> "Tartsd így, ellenőrzöm a számokat."
        }
    }

    /** Az összerakott szelvény; csak egyszer adja oda. */
    fun take(): Scan? = synchronized(this) {
        if (over) return null
        val s = live.slip() ?: return null
        over = true
        Scan(best, best, s, 1, text)
    }

    fun close() {
        synchronized(this) { over = true }
        reader.close()
    }
}
