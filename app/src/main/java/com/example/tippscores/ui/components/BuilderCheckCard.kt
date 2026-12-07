package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.BuilderCheck
import com.example.tippscores.ui.theme.AppColorScheme

/** A készülő szelvény fogadáskészítő-lábainak ellenőrzése: csak akkor jelenik meg, ha van mit jelezni. */
@Composable
fun BuilderCheckCard(
    draft: List<SlipLeg>,
    colors: AppColorScheme,
    matches: List<com.example.tippscores.data.model.Match>,
    store: com.example.tippscores.data.local.SlipStore,
    onChanged: () -> Unit
) {
    val builders = draft.filter { it.market == BetMarkets.BUILDER }
    if (builders.isEmpty()) return
    val results = remember(draft) { builders.map { it to BuilderCheck.check(it) }.filter { it.second.isNotEmpty() } }
    val full = builders.size >= BetMarkets.MAX_BUILDER_LEGS
    var editing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<SlipLeg?>(null) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.7f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("🧩 Fogadáskészítő-ellenőrzés", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            if (full) {
                Text(
                    "${builders.size}/${BetMarkets.MAX_BUILDER_LEGS} fogadáskészítős meccs: több nem fér a szelvényre (Tippmix-szabály).",
                    color = colors.tertiaryText, fontSize = 11.sp
                )
            }
            builders.forEach { leg ->
                val warnings = results.firstOrNull { it.first.matchId == leg.matchId }?.second.orEmpty()
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
                        modifier = Modifier.weight(1f),
                        color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "✏ Módosítás",
                        modifier = Modifier.clickable { editing = leg }.padding(6.dp),
                        color = com.example.tippscores.ui.theme.ThemeSettings.accent,
                        fontWeight = FontWeight.Bold, fontSize = 12.sp
                    )
                }
                if (warnings.isEmpty()) {
                    Text("✓ Nincs észrevétel.", color = colors.tertiaryText, fontSize = 11.sp)
                }
                warnings.forEach { w ->
                    Text(
                        (if (w.severe) "⚠ " else "ℹ ") + w.text,
                        color = if (w.severe) Color(0xFFDC2626) else colors.secondaryText,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }

    editing?.let { leg ->
        BuilderEditDialog(
            leg = leg,
            match = matches.firstOrNull { it.id == leg.matchId },
            store = store,
            colors = colors,
            onDismiss = { editing = null },
            onSaved = {
                editing = null
                onChanged()
            }
        )
    }
}
