package com.example.tippscores.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.UiLayout
import com.example.tippscores.ui.theme.ThemeSettings

/** Megjelenés: a felület elemeinek egyenkénti ki/bekapcsolása, előre elkészített nézetekkel. */
@Composable
fun AppearanceDialog(
    showOdds: Boolean,
    compactRows: Boolean,
    onShowOdds: (Boolean) -> Unit,
    onCompact: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hidden = UiLayout.hidden
    var newName by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kész") } },
        title = { Text("🎨 Megjelenés") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Válaszd ki, mit szeretnél látni. A változás azonnal érvényes.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                CardHomeStyleSection()
                Text("Előre elkészített nézetek", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    UiLayout.presets.forEach { (name, set) ->
                        val chosen = UiLayout.isPreset(hidden, set)
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { UiLayout.replace(context, set) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (chosen) ThemeSettings.accent.copy(alpha = 0.18f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                (if (chosen) "✔ " else "") + name,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Saját nézeteim", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    UiLayout.profiles.forEach { (name, set) ->
                        val chosen = UiLayout.isPreset(hidden, set)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                modifier = Modifier.weight(1f).clickable { UiLayout.replace(context, set) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (chosen) ThemeSettings.accent.copy(alpha = 0.18f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    (if (chosen) "✔ " else "") + name,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 13.sp
                                )
                            }
                            TextButton(onClick = { UiLayout.deleteProfile(context, name) }) { Text("🗑") }
                        }
                    }
                    if (UiLayout.profiles.isEmpty()) {
                        Text(
                            "Még nincs saját nézeted. Állítsd be az elemeket, majd mentsd el névvel.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.material3.OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        label = { Text("Új nézet neve (pl. Meccsnap)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        enabled = newName.isNotBlank(),
                        onClick = {
                            UiLayout.saveProfile(context, newName)
                            newName = ""
                        }
                    ) { Text("💾 A jelenlegi beállítás mentése") }
                }

                Spacer(Modifier.height(12.dp))
                Text("⚽ Meccssorok", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                SwitchRow("1 / X / 2 szorzók a sorokon", showOdds, onShowOdds)
                SwitchRow("Kompakt (sűrített) sorok", compactRows, onCompact)

                UiLayout.groups.forEach { group ->
                    Spacer(Modifier.height(12.dp))
                    Text(group.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    if (group.scope != null) {
                        TabOrderRows(group)
                    } else group.items.forEach { item ->
                        SwitchRow(item.label, UiLayout.visible(item.key)) { UiLayout.set(context, item.key, it) }
                    }
                }

                Spacer(Modifier.height(10.dp))
                TextButton(onClick = {
                    UiLayout.replace(context, emptySet())
                }) { Text("↩ Alaphelyzet (minden látszik)") }
            }
        }
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 13.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
