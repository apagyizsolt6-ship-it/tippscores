package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.remote.NetworkModule
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.util.BackupManager

@Composable
fun SettingsDialog(
    initialStatpalKey: String,
    darkModeEnabled: Boolean,
    goalNotificationsEnabled: Boolean,
    onDismiss: () -> Unit,
    onDarkModeChange: (Boolean) -> Unit,
    onGoalNotificationsChange: (Boolean) -> Unit,
    realtimeGoalEnabled: Boolean = false,
    onRealtimeGoalChange: (Boolean) -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onSave: (
        statpalKey: String,
    ) -> Unit
) {

    var showNotificationSettings by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showServerSettings by remember { mutableStateOf(false) }

    if (showServerSettings) {
        ServerSettingsDialog(onDismiss = { showServerSettings = false })
    }

    if (showUpdateDialog) {
        UpdateDialog(onDismiss = { showUpdateDialog = false })
    }

    if (showNotificationSettings) {
        NotificationSettingsDialog(onDismiss = { showNotificationSettings = false })
    }

    var apiUsage by remember { mutableStateOf<String?>(null) }
    var usageLoading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        usageLoading = true
        try {
            val key = initialStatpalKey.trim()
            if (key.isNotEmpty()) {
                val root = NetworkModule.statpalMatchDetailsApi.getDetails(
                    url = "https://statpal.io/api/user-request-count",
                    accessKey = key
                )
                val count = root.get("request_count")?.asString
                    ?: root.get("current_date")?.asString
                    ?: "?"
                apiUsage = "Mai API hívások: $count"
            } else {
                apiUsage = "API kulcs szükséges a használat ellenőrzéséhez"
            }
        } catch (_: Exception) {
            apiUsage = "API használat nem elérhető"
        }
        usageLoading = false
    }

    var statpalKey by
        remember(initialStatpalKey) {
            mutableStateOf(
                initialStatpalKey
            )
        }

    AlertDialog(

        onDismissRequest =
            onDismiss,

        title = {

            Text(
                text =
                    "⚙️ Beállítások",

                fontWeight =
                    FontWeight.Bold,

                fontSize = 18.sp
            )
        },

        text = {

            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {

                // ==================================================
                // CSOPORTOK (nyit/csuk, alapból zárva)
                // ==================================================

                SettingsGroup(icon = "🎨", title = "Megjelenés", subtitle = "Téma, színek, indító animáció, csapatnevek") {
                    ThemeSection()

                    Spacer(Modifier.height(10.dp))

                    StartupAnimationRow()

                    Spacer(Modifier.height(10.dp))

                    TeamNamesRow()

                    TextButton(onClick = onOpenAppearance) {
                        Text("🎨 Megjelenés (mit lássak az appban)")
                    }
                }

                SettingsGroup(icon = "🔔", title = "Értesítések", subtitle = "Gólpush, valós idejű értesítés, szerver") {
                Row(
                    modifier =
                        Modifier.fillMaxWidth(),

                    verticalAlignment =
                        Alignment.CenterVertically
                ) {

                    Column(
                        modifier =
                            Modifier.weight(1f)
                    ) {

                        Text(
                            text = "Push értesítés gólnál",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )

                        Text(
                            text = "Kedvenc meccseknél/csapatoknál, kb. 15 percenként ellenőrizve",
                            fontSize = 11.sp
                        )
                    }

                    Switch(
                        checked = goalNotificationsEnabled,
                        onCheckedChange = onGoalNotificationsChange
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    Column(
                        modifier = Modifier.weight(1f)
                    ) {

                        Text(
                            text = "Valós idejű gólértesítés",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )

                        Text(
                            text = "Folyamatosan fut a háttérben (~20 mp), állandó értesítéssel. " +
                                "Több akkumulátort használ. Csak bekapcsolt gólértesítésnél működik.",
                            fontSize = 11.sp
                        )
                    }

                    Switch(
                        checked = realtimeGoalEnabled && goalNotificationsEnabled,
                        enabled = goalNotificationsEnabled,
                        onCheckedChange = onRealtimeGoalChange
                    )
                }

                run {
                    val ctx = LocalContext.current
                    var ignoring by remember { mutableStateOf(com.example.tippscores.notifications.KeepAlive.isIgnoringBatteryOptimizations(ctx)) }
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
                            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                                ignoring = com.example.tippscores.notifications.KeepAlive.isIgnoringBatteryOptimizations(ctx)
                            }
                        }
                        val owner = ctx as? androidx.lifecycle.LifecycleOwner
                        owner?.lifecycle?.addObserver(obs)
                        onDispose { owner?.lifecycle?.removeObserver(obs) }
                    }
                    Text(
                        if (ignoring) "🔋 Akku-optimalizálás: kikapcsolva ✓ (a gólértesítés zárolt kijelzőnél is gyors)"
                        else "🔋 Zárolt kijelzőnél a telefon alvó módja késleltetheti a gólértesítést.",
                        fontSize = 11.sp
                    )
                    if (!ignoring) {
                        TextButton(onClick = {
                            try {
                                ctx.startActivity(com.example.tippscores.notifications.KeepAlive.requestIntent(ctx))
                            } catch (_: Exception) {
                            }
                        }) { Text("🔋 Akku-optimalizálás kikapcsolása az appnak") }
                    }
                }

                Spacer(Modifier.height(8.dp))

                    TextButton(onClick = { showNotificationSettings = true }) {
                        Text("🔔 Értesítések részletesen (típusok, emlékeztető)")
                    }

                    TextButton(onClick = { showServerSettings = true }) {
                        Text("🛰 Családi szerver (megbízható push)")
                    }
                }

                SettingsGroup(icon = "🔄", title = "Frissítés és adatforgalom", subtitle = "Lista frissítése, API-használat, napi keret") {
                    ListRefreshSection()

                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    ApiUsageSection()

                    TextButton(onClick = { showUpdateDialog = true }) {
                        Text("🔄 Frissítés keresése")
                    }
                }

                SettingsGroup(icon = "🩺", title = "Hibanapló és diagnosztika", subtitle = "Összeomlások, elnyelt hibák, adatfeed") {
                    DiagnosticsSection()
                }

                SettingsGroup(icon = "💾", title = "Mentés és export", subtitle = "Biztonsági mentés, adatok exportja") {
                    BackupSection()

                    Spacer(Modifier.height(12.dp))

                    ExportSection()
                }

                SettingsGroup(icon = "🔑", title = "API-kulcs", subtitle = "StatPal hozzáférés") {
                Text(
                    text =
                        "Az alkalmazás a StatPal API-t használja a mérkőzésekhez.",

                    fontSize = 12.sp
                )

                Spacer(
                    modifier =
                        Modifier.height(12.dp)
                )

                OutlinedTextField(

                    value =
                        statpalKey,

                    onValueChange = {
                        statpalKey = it
                    },

                    label = {
                        Text(
                            "StatPal API-kulcs"
                        )
                    },

                    placeholder = {
                        Text(
                            "Írd be a StatPal kulcsot"
                        )
                    },

                    singleLine = true,

                    modifier =
                        Modifier.fillMaxWidth()
                )
                }

            }
        },

        confirmButton = {

            if (apiUsage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = apiUsage ?: "",
                    fontSize = 12.sp,
                    color = androidx.compose.ui.graphics.Color.Gray
                )
            }

            Button(
                onClick = {

                    onSave(
                        statpalKey.trim()
                    )
                }
            ) {

                Text(
                    "Mentés és frissítés"
                )
            }
        },

        dismissButton = {

            TextButton(
                onClick =
                    onDismiss
            ) {

                Text(
                    "Mégse"
                )
            }
        }
    )
}

// ====================================================================
// MEGJELENÉS: téma + betűméret
// ====================================================================

@Composable
private fun TeamNamesRow() {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Csapatnevek",
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Text(
                text = "Bármelyik csapat nevét átírhatod, ahogy te szeretnéd látni",
                fontSize = 11.sp
            )
        }
        TextButton(onClick = { open = true }) { Text("✏️ Átírás") }
    }
    if (open) TeamNameEditorDialog(onDismiss = { open = false })
}

@Composable
private fun StartupAnimationRow() {
    val context = LocalContext.current
    val prefs = remember { ApiPreferences(context) }
    var enabled by remember { mutableStateOf(prefs.startupAnimation) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Indító animáció",
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Text(
                text = "Kb. 12 mp-es nyitókép induláskor (koppintásra átugorható)",
                fontSize = 11.sp
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = {
                enabled = it
                prefs.startupAnimation = it
            }
        )
    }
}

@Composable
private fun ThemeSection() {
    Column {
        SettingsGroup(icon = "🌗", title = "Téma, betűméret, akcentszín", level = 1) {
        Text(
            text = "Téma",
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp
        )
        Text(
            text = "A rendszer szerinti követi a telefon sötét/világos beállítását",
            fontSize = 11.sp
        )
        Spacer(Modifier.height(6.dp))

        ChoiceRow(
            options = listOf("Rendszer", "Világos", "Sötét"),
            selectedIndex = ThemeSettings.mode,
            onSelect = { ThemeSettings.updateMode(it) }
        )

        Spacer(Modifier.height(12.dp))

        Text(
            text = "Betűméret",
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp
        )
        Text(
            text = "A rendszer betűméretéhez képest",
            fontSize = 11.sp
        )
        Spacer(Modifier.height(6.dp))

        val scales = ThemeSettings.FONT_SCALES
        val selected = scales.indexOfFirst { kotlin.math.abs(it.second - ThemeSettings.fontScale) < 0.01f }
            .let { if (it < 0) 1 else it }

        ChoiceRow(
            options = scales.map { it.first },
            selectedIndex = selected,
            onSelect = { ThemeSettings.updateFontScale(scales[it].second) }
        )

        Spacer(Modifier.height(12.dp))

        Text(
            text = "Akcentszín (kedvenc csapatod színe)",
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp
        )
        Text(
            text = "A gombok, kiemelések és fülek színe az egész appban",
            fontSize = 11.sp
        )
        Spacer(Modifier.height(6.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            ThemeSettings.ACCENTS.forEachIndexed { index, (name, color) ->
                val selected = index == ThemeSettings.accentIndex
                Surface(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(30.dp)
                        .clickable { ThemeSettings.updateAccent(index) },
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

        Spacer(Modifier.height(12.dp))

        }
        SettingsGroup(icon = "🟥", title = "Meccs- és listaszínek", subtitle = "Élő keret, meccssorok, liga-fejlécek", level = 1) {
        Text(
            text = "Élő meccs keretének színe",
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp
        )
        Text(
            text = "Az élő meccssorok kiemelése a listában (gólnál a keret zölden pulzál)",
            fontSize = 11.sp
        )
        Spacer(Modifier.height(6.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            ThemeSettings.LIVE_COLORS.forEachIndexed { index, (_, color) ->
                val selected = index == ThemeSettings.liveColorIndex
                Surface(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(30.dp)
                        .clickable { ThemeSettings.updateLiveColor(index) },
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

        Spacer(Modifier.height(12.dp))

        Text(
            text = "Meccssorok keretének színe",
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp
        )
        Text(
            text = "A nem élő meccssorok bal sávja és halvány háttere (Alap: nincs külön szín)",
            fontSize = 11.sp
        )
        Spacer(Modifier.height(6.dp))
        FrameColorRow(
            selectedIndex = ThemeSettings.frameColorIndex,
            onSelect = { ThemeSettings.updateFrameColor(it) }
        )

        Spacer(Modifier.height(12.dp))

        Text(
            text = "Liga-fejlécek színe",
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp
        )
        Text(
            text = "A bajnokságok fejlécei a listában (Alap: kék a kedvenceknél, egyébként halvány)",
            fontSize = 11.sp
        )
        Spacer(Modifier.height(6.dp))
        FrameColorRow(
            selectedIndex = ThemeSettings.headerColorIndex,
            onSelect = { ThemeSettings.updateHeaderColor(it) }
        )

        Spacer(Modifier.height(12.dp))

        }
        SettingsGroup(icon = "🗂", title = "Fülek színe", subtitle = "Háttér és akcent fülenként", level = 1) {
        Text(
            text = "Fülek színe",
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp
        )
        Text(
            text = "Minden fülnek külön színe lehet: a háttér árnyalata és az alsó sáv (Alap: nincs külön szín)",
            fontSize = 11.sp
        )
        ThemeSettings.TAB_COLOR_TABS.forEach { (key, label) ->
            Spacer(Modifier.height(8.dp))
            Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            FrameColorRow(
                selectedIndex = ThemeSettings.tabColorIndex(key),
                onSelect = { ThemeSettings.updateTabColor(key, it) }
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(text = "Háttér-árnyalat erőssége", fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        ChoiceRow(
            options = listOf("Halvány", "Közepes", "Erős"),
            selectedIndex = ThemeSettings.tabTintLevel,
            onSelect = { ThemeSettings.updateTabTintLevel(it) }
        )

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Az akcentszín is kövesse a fül színét",
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = ThemeSettings.tabAccentFollow,
                onCheckedChange = { ThemeSettings.updateTabAccentFollow(it) }
            )
        }
        }
    }
}

/** Színválasztó sor „Alap” (-1) lehetőséggel. */
@Composable
internal fun FrameColorRow(selectedIndex: Int, onSelect: (Int) -> Unit) {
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
        ThemeSettings.FRAME_COLORS.forEachIndexed { index, (_, color) ->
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

// ====================================================================
// API-HASZNÁLAT + NAPI KERET
// ====================================================================

@Composable
private fun ApiUsageSection() {
    val context = LocalContext.current
    val prefs = remember { ApiPreferences(context) }
    var budget by remember { mutableStateOf(prefs.dailyApiBudget) }

    val days = remember { ApiUsageStats.lastDays(context, 7) }
    val today = days.lastOrNull()?.second ?: 0
    val week = days.sumOf { it.second }
    val max = (days.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)

    Text("📊 API-használat (ebből az appból)", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    Text(
        "Ma: $today lekérdezés • elmúlt 7 nap: $week" +
            (if (budget > 0) " • napi keret: $budget" else ""),
        fontSize = 11.sp
    )
    Spacer(Modifier.height(6.dp))

    Row(
        modifier = Modifier.fillMaxWidth().height(46.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        days.forEach { (_, count) ->
            val frac = count.toFloat() / max
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp)
                    .height((6 + 40 * frac).dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth().height((6 + 40 * frac).dp),
                    shape = RoundedCornerShape(3.dp),
                    color = ThemeSettings.accent
                ) {}
            }
        }
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        days.forEach { (label, _) ->
            Text(
                label,
                modifier = Modifier.weight(1f),
                fontSize = 8.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    Text("Napi keret az automatikus szkenneléshez", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    Text(
        "Ha a mai lekérdezések elérik, a háttérben futó automatikus keresés és az értesítések " +
            "aznapra szünetelnek (a kézi keresés továbbra is működik).",
        fontSize = 10.sp
    )
    Spacer(Modifier.height(6.dp))
    val choices = listOf(0, 300, 1000, 2000)
    ChoiceRow(
        options = choices.map { if (it == 0) "Nincs" else it.toString() },
        selectedIndex = choices.indexOf(budget).let { if (it < 0) 0 else it },
        onSelect = {
            budget = choices[it]
            prefs.dailyApiBudget = choices[it]
        }
    )
}

// ====================================================================
// ADATMENTÉS / VISSZAÁLLÍTÁS
// ====================================================================

@Composable
private fun BackupSection() {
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

    Text("💾 Adatmentés", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    Text(
        "Tippek, szelvények, jóslat-napló, kalibráció, szűrők és beállítások egy fájlba, " +
            "új telefonra átvitelhez. Visszaállítás előtt előnézetet látsz, és a mostani adatokról " +
            "automatikus pillanatkép készül, amit visszavonhatsz.",
        fontSize = 11.sp
    )
    Row(modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = { exportLauncher.launch(BackupManager.suggestedFileName()) }) {
            Text("Mentés fájlba")
        }
        TextButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
            Text("Visszaállítás")
        }
    }
    snapshotAt?.let { at ->
        TextButton(onClick = {
            message = try {
                val n = BackupManager.undoLastRestore(context)
                snapshotAt = BackupManager.snapshotTime(context)
                "Visszavonva ($n adat): a visszaállítás előtti állapot visszakerült. Indítsd újra az appot."
            } catch (e: Exception) {
                "A visszavonás nem sikerült: ${e.message}"
            }
        }) {
            Text("↩ Utolsó visszaállítás visszavonása (pillanatkép: ${dateFmt.format(java.util.Date(at))})", fontSize = 12.sp)
        }
    }
    message?.let { Text(it, fontSize = 11.sp, color = ThemeSettings.accent) }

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
private fun ExportSection() {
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

    Text("📤 Export", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    Text(
        "Szelvények és értékes tipp napló CSV-ben (Excelben megnyitható), valamint összefoglaló " +
            "riport PDF-ben. A megosztás menüből mentheted vagy elküldheted.",
        fontSize = 11.sp
    )
    Row(modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = { run { com.example.tippscores.data.util.ExportManager.shareSlipsCsv(context) } }) {
            Text("Szelvények CSV")
        }
        TextButton(onClick = { run { com.example.tippscores.data.util.ExportManager.shareTipsCsv(context) } }) {
            Text("Tippek CSV")
        }
        TextButton(onClick = { run { com.example.tippscores.data.util.ExportManager.shareReportPdf(context) } }) {
            Text("Riport PDF")
        }
    }
    message?.let { Text(it, fontSize = 11.sp, color = Color(0xFFDC2626)) }
}

// ====================================================================
// MECCSLISTA AUTOMATIKUS FRISSÍTÉSE
// ====================================================================

@Composable
private fun ListRefreshSection() {
    val context = LocalContext.current
    val prefs = remember { ApiPreferences(context) }
    var seconds by remember { mutableStateOf(prefs.listRefreshSeconds) }

    Text("🔄 Meccslista automatikus frissítése", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    Text(
        "A főképernyő listáját megnyitott appnál a mai napon ennyi időnként csendben frissíti. " +
            "Auto: élő meccsnél 30 mp, hamarosan kezdődő meccsnél 60 mp, egyébként 3 perc; " +
            "ha a napi API-keret 80%-a elfogyott, lassít.",
        fontSize = 11.sp
    )
    Spacer(Modifier.height(6.dp))
    val choices = listOf(0, 30, 60, -1)
    ChoiceRow(
        options = listOf("Ki", "30 mp", "60 mp", "Auto"),
        selectedIndex = choices.indexOf(seconds).let { if (it < 0) 1 else it },
        onSelect = {
            seconds = choices[it]
            prefs.listRefreshSeconds = choices[it]
        }
    )
}


// ====================================================================
// Összecsukható beállítás-csoport (alapból zárva)
// ====================================================================

/**
 * Fejléces, nyit/csuk csoport a Beállításokban. [level] 0 = főcsoport, 1 = beágyazott alcsoport.
 * Az állapot a címhez kötött és fülváltáskor / forgatáskor is megmarad.
 */
@Composable
internal fun SettingsGroup(
    icon: String,
    title: String,
    subtitle: String = "",
    level: Int = 0,
    content: @Composable () -> Unit
) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(title) { mutableStateOf(false) }
    val arrow = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = androidx.compose.animation.core.tween(220),
        label = "settingsArrow"
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (level == 0) 8.dp else 6.dp),
        shape = RoundedCornerShape(if (level == 0) 14.dp else 10.dp),
        color = if (level == 0) Color(0x1494A3B8) else Color(0x0F94A3B8),
        border = androidx.compose.foundation.BorderStroke(0.8.dp, Color(0x3394A3B8))
    ) {
        Column(modifier = Modifier.animateContentSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { open = !open }
                    .padding(horizontal = 12.dp, vertical = if (level == 0) 12.dp else 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(icon, fontSize = if (level == 0) 18.sp else 15.sp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (level == 0) 15.sp else 13.sp
                    )
                    if (subtitle.isNotEmpty() && !open) {
                        Text(subtitle, fontSize = 10.sp, color = Color(0xFF94A3B8))
                    }
                }
                Text(
                    "▾",
                    fontSize = 16.sp,
                    color = Color(0xFF94A3B8),
                    modifier = Modifier.graphicsLayer { rotationZ = arrow.value }
                )
            }
            if (open) {
                Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    content()
                }
            }
        }
    }
}
