package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.repository.TippmixLocal
import com.example.tippscores.push.PushPrefs
import com.example.tippscores.push.PushSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A családi szerver beállításai: kapcsoló, a szerver címe, a közös családi kód, mentés + szinkron
 * és próba-értesítés. A szerver a telefon kijelzőjétől függetlenül, a Google push rendszerén küld értesítést.
 */
@Composable
fun ServerSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PushPrefs(context) }
    val scope = rememberCoroutineScope()

    var paused by remember { mutableStateOf(prefs.paused) }
    var enabled by remember { mutableStateOf(prefs.enabled) }
    var url by remember { mutableStateOf(prefs.serverUrl) }
    var code by remember { mutableStateOf(prefs.familyCode) }
    var useProxy by remember { mutableStateOf(prefs.useProxy) }
    var showCode by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(prefs.lastStatus) }
    var busy by remember { mutableStateOf(false) }
    val apiPrefs = remember { ApiPreferences(context) }
    var oddsKey by remember { mutableStateOf(apiPrefs.oddsApiIoKey) }
    var showOddsKey by remember { mutableStateOf(false) }
    var oddsStatus by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { oddsStatus = withContext(Dispatchers.IO) { TippmixLocal.statusText(context) } }

    fun persist() {
        apiPrefs.oddsApiIoKey = oddsKey
        prefs.serverUrl = url
        prefs.familyCode = code
        prefs.paused = paused
        prefs.clearDown()
        prefs.enabled = enabled
        prefs.useProxy = useProxy
    }

    AlertDialog(
        onDismissRequest = {
            persist()
            onDismiss()
        },
        confirmButton = {
            TextButton(onClick = {
                persist()
                if (enabled) PushSync.syncAsync(context, force = true)
                onDismiss()
            }) { Text("Kész") }
        },
        title = { Text("🛰 Családi szerver (push)") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "A szerver a telefon kijelzőjétől függetlenül, a Google értesítési rendszerén küldi a " +
                        "gól-, piros lap-, félidő- és végeredmény-értesítéseket, ezért zárolt telefonnál is időben jönnek. " +
                        "A szerver címét és a családi kódot attól kapod, aki a szervert üzemelteti.",
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                Text("🎯 Tippmix-szorzók (odds-api.io)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    "Ha ide beírod az odds-api.io kulcsodat, a Tippmix / TippmixPRO szorzókat a telefon közvetlenül kéri le, " +
                        "a szerver nélkül. A kulcs csak ezen a telefonon marad (nem kerül a kódba vagy a mentésbe). " +
                        "A kérések óránként 85-re, naponta 450-re korlátozottak, a meccsek 10-esével, gyorsítótárral mennek.",
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = oddsKey,
                    onValueChange = { oddsKey = it.trim(); oddsStatus = "" },
                    label = { Text("odds-api.io kulcs") },
                    singleLine = true,
                    visualTransformation = if (showOddsKey) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { showOddsKey = !showOddsKey }) {
                    Text(if (showOddsKey) "🙈 Kulcs elrejtése" else "👁 Kulcs megjelenítése")
                }
                if (oddsStatus.isNotBlank()) Text(oddsStatus, fontSize = 11.sp)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("⏸ Szerver szünetel", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            "Bekapcsolva semmi nem megy a szerveren át: az adatok, a Tippmix-szorzók és az élő meccsek " +
                                "közvetlenül a StatPal-tól jönnek (a szerver címe és kódja megmarad). " +
                                "Kapcsold ki, ha a szerver újra működik.",
                            fontSize = 11.sp
                        )
                    }
                    Switch(checked = paused, onCheckedChange = { paused = it })
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Szerver használata",
                        modifier = Modifier.weight(1f),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Közös adat-gyorsítótár", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            "Az adatlekéréseket a szerver osztja meg a családi telefonok között, így sokkal " +
                                "kevesebb StatPal-hívás fogy. Ha a szerver nem érhető el, az app közvetlenül kérdez.",
                            fontSize = 11.sp
                        )
                    }
                    Switch(checked = useProxy, onCheckedChange = { useProxy = it })
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Szerver címe") },
                    placeholder = { Text("pl. csaladi-tipp.duckdns.org") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Családi kód") },
                    singleLine = true,
                    visualTransformation = if (showCode) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { showCode = !showCode }) {
                    Text(if (showCode) "🙈 Kód elrejtése" else "👁 Kód megjelenítése")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            persist()
                            if (!enabled) {
                                status = "⚠️ Előbb kapcsold be a „Szerver használata” kapcsolót"
                            } else {
                                busy = true
                                status = "Szinkron folyamatban…"
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { PushSync.sync(context) }
                                    status = if (result.ok) PushPrefs(context).lastStatus else "⚠️ " + result.message
                                    busy = false
                                }
                            }
                        }
                    ) { Text("💾 Mentés és szinkron") }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            persist()
                            if (!enabled) {
                                status = "⚠️ Előbb kapcsold be a „Szerver használata” kapcsolót"
                            } else {
                                busy = true
                                status = "Próba-értesítés kérése…"
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { PushSync.testPush(context) }
                                    status = (if (result.ok) "✅ " else "⚠️ ") + result.message
                                    busy = false
                                }
                            }
                        }
                    ) { Text("🔔 Teszt értesítés") }
                }
                if (status.isNotBlank()) {
                    Text(
                        status,
                        modifier = Modifier.padding(top = 4.dp),
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Tipp: a szerver címe https-sel működik (pl. csaladi-tipp.duckdns.org). " +
                        "Az értesítés-típusokat (gól, piros lap, félidő…) az „Értesítések részletesen” ablakban állítod, " +
                        "azok a szerverre is átmennek.",
                    fontSize = 11.sp
                )
            }
        }
    )
}
