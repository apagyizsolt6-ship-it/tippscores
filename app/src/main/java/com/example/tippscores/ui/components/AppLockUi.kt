package com.example.tippscores.ui.components

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.tippscores.data.local.AppLock
import com.example.tippscores.data.local.AppLog
import kotlinx.coroutines.launch

private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

/** Az aktivitás a Compose-környezetből (a dialógus ablakából is). */
private fun Context.fragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

/** Az appváltós rejtés frissítése a beállítás után. */
fun applyLockSecure(context: Context) {
    context.fragmentActivity()?.let { AppLock.applySecure(it) }
}

/** Van-e a telefonon ujjlenyomat, arc vagy legalább képernyőzár (PIN, minta, jelszó). */
fun canLock(context: Context): Boolean = try {
    BiometricManager.from(context).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS
} catch (_: Exception) {
    false
}

/** A rendszer azonosító ablaka; [onOk] csak sikeres azonosításnál fut. */
fun askIdentity(context: Context, title: String, onOk: () -> Unit, onFail: (String) -> Unit = {}) {
    val act = context.fragmentActivity() ?: run { onFail("Nem érhető el az azonosítás."); return }
    try {
        AppLock.authenticating = true
        val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                AppLock.authenticating = false
                onOk()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                AppLock.authenticating = false
                onFail(errString.toString())
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle("Erősítsd meg, hogy te vagy")
            .setAllowedAuthenticators(AUTH)
            .build()
        prompt.authenticate(info)
    } catch (e: Exception) {
        AppLock.authenticating = false
        AppLog.warn("AppLock", e)
        onFail("Nem sikerült elindítani az azonosítást.")
    }
}

/** A belépési zár képernyője: teljes képernyős, minden más fölött; sikeres azonosításnál kinyílik. */
@Composable
fun AppLockOverlay() {
    val context = LocalContext.current
    if (!AppLock.on || !AppLock.locked) return
    var note by remember { mutableStateOf<String?>(null) }
    val open = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    fun ask() {
        note = null
        askIdentity(context, "TippScores", onOk = {
            scope.launch {
                open.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
                AppLock.locked = false
            }
        }, onFail = { note = it })
    }
    LaunchedEffect(Unit) { ask() }
    val pulse = rememberInfiniteTransition(label = "lock")
    val p by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1300), RepeatMode.Restart), label = "p")
    Dialog(
        onDismissRequest = { context.fragmentActivity()?.moveTaskToBack(true) },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Box(
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 1f - open.value * open.value; scaleX = 1f + open.value * 0.15f; scaleY = 1f + open.value * 0.15f }
                .background(Brush.linearGradient(listOf(Color(0xFF5B3DF5), Color(0xFFB23CF0), Color(0xFFFF5C8A)))),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.padding(28.dp)) {
                Text("⚽ TippScores", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(18.dp))
                Text("Szia! 👋", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text("A TippScores zárolva van", color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
                Spacer(Modifier.height(40.dp))
                Box(modifier = Modifier.size(170.dp).clickable { ask() }, contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.size(170.dp)) {
                        val c = Offset(size.width / 2, size.height / 2)
                        drawCircle(Color.White.copy(alpha = 0.5f * (1f - p)), radius = 66.dp.toPx() + 30.dp.toPx() * p, center = c, style = Stroke(3.dp.toPx()))
                        drawCircle(Color.White.copy(alpha = 0.16f), radius = 62.dp.toPx(), center = c)
                        // lakat: a kengyel felemelkedik nyitáskor
                        val w = 56.dp.toPx(); val h = 44.dp.toPx()
                        val lift = open.value * 18.dp.toPx()
                        drawArc(
                            Color.White, 180f, 180f, false,
                            topLeft = Offset(c.x - 19.dp.toPx(), c.y - 32.dp.toPx() - lift), size = Size(38.dp.toPx(), 38.dp.toPx()),
                            style = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawLine(Color.White, Offset(c.x - 19.dp.toPx(), c.y - 13.dp.toPx() - lift), Offset(c.x - 19.dp.toPx(), c.y - 2.dp.toPx()), strokeWidth = 7.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(Color.White, Offset(c.x + 19.dp.toPx(), c.y - 13.dp.toPx() - lift), Offset(c.x + 19.dp.toPx(), c.y - 2.dp.toPx() - lift * 1.4f), strokeWidth = 7.dp.toPx(), cap = StrokeCap.Round)
                        drawRoundRect(Color.White, topLeft = Offset(c.x - w / 2, c.y - 6.dp.toPx()), size = Size(w, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
                        drawCircle(Color(0xFF5B3DF5), radius = 6.dp.toPx(), center = Offset(c.x, c.y + 12.dp.toPx()))
                    }
                }
                Spacer(Modifier.height(36.dp))
                Text(
                    "Feloldás", modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable { ask() }.padding(horizontal = 44.dp, vertical = 14.dp),
                    color = Color(0xFF5B3DF5), fontSize = 17.sp, fontWeight = FontWeight.Black
                )
                Text(
                    note ?: "Ujjlenyomattal, arccal, vagy a telefon PIN-kódjával",
                    modifier = Modifier.padding(top = 16.dp), color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, textAlign = TextAlign.Center
                )
            }
        }
    }
}
