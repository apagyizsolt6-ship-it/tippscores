package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.ui.theme.LocalAppColors

/**
 * Összecsukható szakasz: a fejlécre koppintva nyílik/záródik, alapból zárt.
 * A tartalom csak nyitott állapotban épül fel, így a zárt szakaszok nem terhelik a görgetést.
 */
@Composable
fun FoldCard(
    title: String,
    modifier: Modifier = Modifier,
    startOpen: Boolean = false,
    group: String? = null,
    content: @Composable () -> Unit
) {
    // A Megjelenés beállításban elrejtett kártya nem jelenik meg
    if (group != null && !com.example.tippscores.data.local.UiLayout.visible("$group:$title")) return
    val colors = LocalAppColors.current
    var open by rememberSaveable { mutableStateOf(startOpen) }
    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.fillMaxWidth().clickable { open = !open },
            shape = RoundedCornerShape(14.dp),
            color = colors.cardBackground,
            border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(if (open) "▲" else "▼", color = colors.secondaryText, fontSize = 12.sp)
            }
        }
        if (open) {
            Column(modifier = Modifier.padding(top = 10.dp)) { content() }
        }
    }
}
