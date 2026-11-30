package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.update.UpdateCheckResult
import com.example.tippscores.data.update.UpdateChecker
import com.example.tippscores.data.update.UpdateInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private sealed class UpdateState {
    object Checking : UpdateState()
    data class UpToDate(val currentName: String) : UpdateState()
    data class Available(val info: UpdateInfo) : UpdateState()
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState()
    data class Ready(val info: UpdateInfo, val file: File) : UpdateState()
    data class Failed(val message: String, val needsToken: Boolean) : UpdateState()
}

/**
 * Appon belüli frissítés: megnézi, van-e újabb verzió, letölti, és elindítja a telepítést.
 *
 * @param preloaded ha az induláskori csendes ellenőrzés már talált új verziót, ezzel indul
 * @param onLater a "Később" gomb (pl. az automatikus ajánlat elhárítása)
 */
@Composable
fun UpdateDialog(
    onDismiss: () -> Unit,
    preloaded: UpdateInfo? = null,
    onLater: (UpdateInfo) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ApiPreferences(context) }
    val current = remember { UpdateChecker.currentVersion(context) }

    var state by remember {
        mutableStateOf<UpdateState>(
            if (preloaded != null) UpdateState.Available(preloaded) else UpdateState.Checking
        )
    }
    var token by remember { mutableStateOf(prefs.githubToken) }
    var checkNonce by remember { mutableStateOf(0) }

    LaunchedEffect(checkNonce) {
        if (state is UpdateState.Checking) {
            state = when (val result = UpdateChecker.check(context)) {
                is UpdateCheckResult.Available -> UpdateState.Available(result.info)
                is UpdateCheckResult.UpToDate -> UpdateState.UpToDate(result.currentName)
                is UpdateCheckResult.Failed -> UpdateState.Failed(result.message, result.needsToken)
            }
        }
    }

    fun startDownload(info: UpdateInfo) {
        state = UpdateState.Downloading(info, 0f)
        scope.launch {
            try {
                val file = UpdateChecker.download(context, info) { progress ->
                    state = UpdateState.Downloading(info, progress)
                }
                state = UpdateState.Ready(info, file)

                if (UpdateChecker.canInstall(context)) {
                    UpdateChecker.install(context, file)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = UpdateState.Failed(e.localizedMessage ?: "A letöltés nem sikerült.", false)
            }
        }
    }

    val currentState = state

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Frissítés") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {

                Text(
                    "Telepített verzió: ${current.second}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))

                when (currentState) {

                    is UpdateState.Checking -> {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(8.dp))
                        Text("Frissítés keresése…", fontSize = 13.sp)
                    }

                    is UpdateState.UpToDate -> {
                        Text("✅ Az app naprakész.", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }

                    is UpdateState.Available -> {
                        Text(
                            "Új verzió érhető el: ${currentState.info.versionName}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        if (currentState.info.sizeBytes > 0) {
                            Text(
                                String.format(Locale.US, "Méret: %.1f MB", currentState.info.sizeBytes / 1048576.0),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (currentState.info.notes.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text("Változások:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(currentState.info.notes.take(600), fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "A telepítés a meglévő app fölé történik, az adataid megmaradnak.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    is UpdateState.Downloading -> {
                        Text("Letöltés: ${(currentState.progress * 100).toInt()}%", fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { currentState.progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is UpdateState.Ready -> {
                        if (UpdateChecker.canInstall(context)) {
                            Text("✅ A letöltés kész. A telepítő elindult.", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Ha nem jelent meg a telepítő, koppints a „Telepítés” gombra.",
                                fontSize = 12.sp
                            )
                        } else {
                            Text(
                                "A telepítéshez engedélyezned kell, hogy a TippScores telepíthessen alkalmazásokat.",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Koppints az „Engedélyezés” gombra, kapcsold be a lehetőséget, " +
                                    "majd térj vissza és koppints a „Telepítés” gombra.",
                                fontSize = 12.sp
                            )
                        }
                    }

                    is UpdateState.Failed -> {
                        Text(currentState.message, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)

                        if (currentState.needsToken) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Privát tárolónál GitHub token kell (Settings → Developer settings → " +
                                    "Fine-grained tokens, csak olvasási jog a Contents-re).",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = token,
                                onValueChange = { token = it },
                                label = { Text("GitHub token (opcionális)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (currentState) {
                is UpdateState.Available ->
                    TextButton(onClick = { startDownload(currentState.info) }) {
                        Text("Letöltés és telepítés")
                    }

                is UpdateState.Ready -> {
                    if (UpdateChecker.canInstall(context)) {
                        TextButton(onClick = { UpdateChecker.install(context, currentState.file) }) {
                            Text("Telepítés")
                        }
                    } else {
                        TextButton(onClick = { UpdateChecker.openInstallPermissionSettings(context) }) {
                            Text("Engedélyezés")
                        }
                    }
                }

                is UpdateState.Failed ->
                    TextButton(onClick = {
                        if (currentState.needsToken) prefs.githubToken = token
                        state = UpdateState.Checking
                        checkNonce += 1
                    }) {
                        Text(if (currentState.needsToken) "Mentés és újrapróba" else "Újrapróba")
                    }

                else ->
                    TextButton(onClick = onDismiss) { Text("Bezár") }
            }
        },
        dismissButton = {
            when (currentState) {
                is UpdateState.Available ->
                    TextButton(onClick = {
                        onLater(currentState.info)
                        onDismiss()
                    }) { Text("Később") }

                is UpdateState.Ready ->
                    TextButton(onClick = onDismiss) { Text("Bezár") }

                is UpdateState.Failed ->
                    TextButton(onClick = onDismiss) { Text("Bezár") }

                is UpdateState.Downloading ->
                    TextButton(onClick = onDismiss) { Text("Mégse") }

                else -> {}
            }
        }
    )
}
