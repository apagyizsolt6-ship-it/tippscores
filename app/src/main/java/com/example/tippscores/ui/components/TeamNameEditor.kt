package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.localization.TeamNames

/**
 * Csapatnevek átírása: bármelyik csapatnév helyett a saját változatod jelenik meg mindenhol
 * (lista, meccsoldal, tippek, értesítések). Csak a megjelenítés változik, a csapat azonosítása nem.
 */
@Composable
fun TeamNameEditorDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    val list = TeamNames.overrideList()
    val preview = if (from.isBlank()) "" else TeamNames.display(from.trim())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Csapatnevek átírása", fontSize = 16.sp) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Írd be a csapat nevét úgy, ahogy most látod (vagy az eredeti angol nevét), és add meg, minek szeretnéd látni. " +
                        "Az összes írásmódja egyszerre átíródik.",
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = from,
                    onValueChange = { from = it },
                    label = { Text("Jelenlegi név (pl. Zalaegerszeg)", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (preview.isNotEmpty() && preview != from.trim()) {
                    Text("Most így jelenik meg: $preview", fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = to,
                    onValueChange = { to = it },
                    label = { Text("Új név (pl. ZTE)", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    enabled = from.isNotBlank() && to.isNotBlank(),
                    onClick = {
                        TeamNames.setOverride(context, from, to)
                        from = ""
                        to = ""
                    }
                ) { Text("💾 Átírás mentése") }

                if (list.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Saját átírásaid", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    list.forEach { o ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${o.from} → ${o.to}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { TeamNames.removeOverride(context, o.from) }) { Text("✕ Törlés") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kész") } }
    )
}
