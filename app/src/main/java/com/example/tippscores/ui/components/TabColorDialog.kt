package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.ui.theme.ThemeSettings

/** Gyors színválasztó az aktuális fülhöz (háttér-árnyalat + akcent), a fül fejlécéből nyitható. */
@Composable
fun TabColorDialog(tabKey: String, onDismiss: () -> Unit) {
    val label = ThemeSettings.TAB_COLOR_TABS.firstOrNull { it.first == tabKey }?.second ?: "Fül"
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kész") } },
        title = { Text("$label – háttérszín") },
        text = {
            Column {
                Text(
                    text = "A fül háttere és akcentszíne (Alap: nincs külön szín)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(10.dp))
                FrameColorRow(
                    selectedIndex = ThemeSettings.tabColorIndex(tabKey),
                    onSelect = { ThemeSettings.updateTabColor(tabKey, it) }
                )
                Spacer(Modifier.height(10.dp))
                ChoiceRow(
                    options = listOf("Halvány", "Közepes", "Erős"),
                    selectedIndex = ThemeSettings.tabTintLevel,
                    onSelect = { ThemeSettings.updateTabTintLevel(it) }
                )
            }
        }
    )
}
