package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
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
    onSave: (
        statpalKey: String,
    ) -> Unit
) {

    var showNotificationSettings by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }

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
                // MEGJELENÉS
                // ==================================================

                ThemeSection()

                Spacer(Modifier.height(10.dp))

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

                Spacer(Modifier.height(8.dp))

                TextButton(onClick = { showNotificationSettings = true }) {
                    Text("🔔 Értesítések részletesen (típusok, emlékeztető)")
                }

                TextButton(onClick = { showUpdateDialog = true }) {
                    Text("🔄 Frissítés keresése")
                }

                Spacer(Modifier.height(12.dp))

                HorizontalDivider()

                Spacer(Modifier.height(12.dp))

                // ==================================================
                // API KULCSOK
                // ==================================================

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
private fun ThemeSection() {
    Column {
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
    }
}

/** Egymás melletti választógombok (szegmentált kapcsoló). */
@Composable
private fun ChoiceRow(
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
                color = if (selected) Color(0xFF2563EB) else Color(0x1A94A3B8)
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
