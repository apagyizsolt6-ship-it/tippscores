package com.example.tippscores.ui.components

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.RecentOdds
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings

/**
 * Szorzó gyorsbevitel: "📋 Beillesztés" a vágólapról (pl. a tippsegéd appból másolt szorzó),
 * és az utoljára használt szorzók gombjai.
 */
@Composable
fun OddQuickRow(onPick: (String) -> Unit, version: Int = 0) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val accent = ThemeSettings.accent
    val recent = remember(version) { RecentOdds.list(context) }

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.clickable {
                val text = try {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                } catch (_: Exception) {
                    null
                }
                RecentOdds.parse(text)?.let { onPick(RecentOdds.format(it)) }
            },
            shape = RoundedCornerShape(10.dp),
            color = accent.copy(alpha = 0.16f)
        ) {
            Text(
                "📋 Beillesztés",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
        recent.forEach { odd ->
            Surface(
                modifier = Modifier.clickable { onPick(RecentOdds.format(odd)) },
                shape = RoundedCornerShape(10.dp),
                color = colors.chipBackground
            ) {
                Text(
                    RecentOdds.format(odd),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                )
            }
        }
    }
}
