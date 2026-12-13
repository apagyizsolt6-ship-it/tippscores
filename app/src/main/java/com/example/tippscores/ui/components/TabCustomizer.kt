package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.TabOrder
import com.example.tippscores.data.local.UiGroup
import com.example.tippscores.data.local.UiLayout
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings

/** A „✎ Testreszabás” / „✓ Kész” gomb (jobbra igazítva), a fülek tetején. */
@Composable
fun CustomizeButton(editing: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            modifier = Modifier.clickable(onClick = onToggle),
            shape = RoundedCornerShape(10.dp),
            color = if (editing) ThemeSettings.accent else colors.cardBackground
        ) {
            Text(
                if (editing) "✓ Kész" else "✎ Testreszabás",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                color = if (editing) Color.White else colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
    }
}

/**
 * Egy rendezhető csoport sorai: kapcsoló (láthatóság), név és ▲▼ nyilak (sorrend).
 * A kapcsolók ugyanazt a mentést használják, mint a Megjelenés beállítás.
 */
@Composable
fun TabOrderRows(group: UiGroup) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val scope = group.scope
    if (scope != null) {
        val defaults = group.items.map { it.key }
        val order = UiLayout.ordered(scope)
        val labels = group.items.associate { it.key to it.label }
        order.forEachIndexed { index, key ->
            val fixed = key in group.fixed
            val on = fixed || UiLayout.visible(key)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (fixed) {
                    Text(
                        "•",
                        modifier = Modifier.padding(horizontal = 20.dp),
                        color = colors.tertiaryText,
                        fontSize = 14.sp
                    )
                } else {
                    Switch(checked = on, onCheckedChange = { UiLayout.set(context, key, it) })
                }
                Text(
                    labels[key] ?: key,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    color = if (on) colors.primaryText else colors.tertiaryText,
                    fontSize = 12.sp
                )
                Text(
                    "▲",
                    modifier = Modifier
                        .clickable(enabled = index > 0) { TabOrder.move(context, scope, defaults, key, -1) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    color = if (index > 0) ThemeSettings.accent else colors.tertiaryText,
                    fontSize = 14.sp
                )
                Text(
                    "▼",
                    modifier = Modifier
                        .clickable(enabled = index < order.lastIndex) { TabOrder.move(context, scope, defaults, key, 1) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    color = if (index < order.lastIndex) ThemeSettings.accent else colors.tertiaryText,
                    fontSize = 14.sp
                )
            }
        }
        Text(
            "↺ Alapértelmezett sorrend (és minden látszik)",
            modifier = Modifier
                .clickable {
                    TabOrder.reset(context, scope)
                    UiLayout.replace(context, UiLayout.hidden - defaults.toSet())
                }
                .padding(vertical = 6.dp),
            color = ThemeSettings.accent,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

/** A Testreszabás gombbal nyíló kártya: egy rendezhető csoport sorai. */
@Composable
fun TabEditorCard(title: String, group: UiGroup, extra: UiGroup? = null) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            TabOrderRows(group)
            if (extra != null) {
                Spacer(Modifier.height(8.dp))
                Text(extra.title, color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                extra.items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val context = LocalContext.current
                        Switch(
                            checked = UiLayout.visible(item.key),
                            onCheckedChange = { UiLayout.set(context, item.key, it) }
                        )
                        Text(
                            item.label,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            color = if (UiLayout.visible(item.key)) colors.primaryText else colors.tertiaryText,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}
