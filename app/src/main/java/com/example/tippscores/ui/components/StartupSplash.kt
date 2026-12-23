package com.example.tippscores.ui.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.SplashPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Indító animáció (kb. 15 mp). Koppintásra vagy a Vissza gombbal azonnal kettényílik.
 * Saját szálon, saját felületre rajzol, ezért a mögötte betöltődő főképernyő nem akasztja meg.
 * [matches]: a mai meccsek, ha már megjöttek; ebből lesz a „meccs ma” sor.
 */
@Composable
fun StartupSplash(matches: List<Match>, style: Int? = null, onFinished: () -> Unit) {
    val context = LocalContext.current
    // Melyik animáció: a megadott (kipróbálás), különben a beállítás szerint
    val scene = remember { style ?: com.example.tippscores.data.local.SplashChoice.pick(context) }
    var opening by remember { mutableStateOf(false) }
    var over by remember { mutableStateOf(false) }
    val finish = {
        if (!over) {
            over = true
            onFinished()
        }
    }
    val view = remember { SplashView(context, scene, onOpening = { opening = true }, onOver = { finish() }) }

    LaunchedEffect(matches) {
        view.today = withContext(Dispatchers.IO) {
            val mine = SlipStore(context).slips().filter { it.status == SlipStatus.OPEN }.flatMap { s -> s.legs.map { it.matchId } }.toSet()
            SplashPlan.today(matches, mine)
        }
    }
    LaunchedEffect(Unit) {
        // Ha a telefonon ki vannak kapcsolva az animációk, vagy a felület nem jön létre, ne várakoztasson
        if (Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) finish()
        delay(22_000)
        finish()
    }
    BackHandler(enabled = !over) { view.skip() }

    Box(modifier = Modifier.fillMaxSize().background(if (opening) Color.Transparent else if (scene == 0) Color(0xFF06140F) else Color(0xFF10122B))) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
    }
}

private class SplashView(context: Context, private val scene: Int, private val onOpening: () -> Unit, private val onOver: () -> Unit) : SurfaceView(context), SurfaceHolder.Callback {
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    var today: SplashPlan.Today? = null

    @Volatile
    private var skipped = false

    @Volatile
    private var running = false

    /** A főképernyő már látszik a felület alatt, kezdődhet a nyitás. */
    @Volatile
    private var clear = false

    @Volatile
    private var w = 0

    @Volatile
    private var h = 0
    private var worker: Thread? = null

    init {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        holder.addCallback(this)
        contentDescription = "TippScores indító animáció, koppintásra átugorható"
        setOnClickListener { skip() }
    }

    fun skip() {
        skipped = true
    }

    override fun surfaceCreated(holder: SurfaceHolder) {}

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        w = width
        h = height
        if (worker == null && width > 0 && height > 0) {
            running = true
            worker = Thread({ play() }, "indito-kep").also { it.start() }
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        running = false
        try {
            worker?.join(500)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        main.post(onOver)
    }

    private fun play() {
        try {
            var renderer = SplashScenes.painter(scene, w.toFloat(), h.toFloat())
            var rw = w
            var rh = h
            var t = 0f
            var open = 0f
            var asked = false
            var last = System.nanoTime()
            while (running && open < 1f) {
                val now = System.nanoTime()
                // Egy hosszabb kimaradás után sem ugrik a kép
                val step = ((now - last) / 1_000_000f).coerceAtMost(50f)
                last = now
                if (!asked && (skipped || t >= renderer.openAt)) {
                    asked = true
                    main.post {
                        onOpening()
                        // Két képkocka múlva a háttér biztosan eltűnt
                        postOnAnimation { postOnAnimation { clear = true } }
                    }
                }
                t += step
                if (asked && clear) open += step / (if (skipped) SplashPlan.SKIP_MS else renderer.openMs)
                if (rw != w || rh != h) {
                    rw = w
                    rh = h
                    renderer = SplashScenes.painter(scene, rw.toFloat(), rh.toFloat())
                }
                renderer.today = today
                show(renderer, t, open)
                val spent = (System.nanoTime() - now) / 1_000_000
                if (spent < 7) Thread.sleep(7 - spent)
            }
        } catch (e: Exception) {
            AppLog.warn("StartupSplash", e)
        }
        main.post(onOver)
    }

    private fun show(renderer: SplashPainter, t: Float, open: Float) {
        val canvas: Canvas? = if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas()
        if (canvas != null) {
            try {
                canvas.drawColor(0, PorterDuff.Mode.CLEAR)
                renderer.draw(canvas, t, open)
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }
    }
}
