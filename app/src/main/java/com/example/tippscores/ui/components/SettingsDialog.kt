package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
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

            Column {

                // ==================================================
                // MEGJELENÉS
                // ==================================================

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
                            text = "Sötét mód",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )

                        Text(
                            text = "Kényelmesebb esti meccsnézéshez",
                            fontSize = 11.sp
                        )
                    }

                    Switch(
                        checked = darkModeEnabled,
                        onCheckedChange = onDarkModeChange
                    )
                }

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
