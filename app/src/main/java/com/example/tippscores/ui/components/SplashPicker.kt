package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SplashChoice

/** A beállítás sorában látszó érték. */
internal fun splashChoiceLabel(): String = when (SplashChoice.mode) {
    SplashChoice.AUTO -> "Automatikus"
    SplashChoice.RANDOM -> "Véletlen (${SplashChoice.pool.size})"
    else -> SplashScenes.NAMES.getOrElse(SplashChoice.mode) { "Stadion" }
}

/**
 * Az indító animáció választója: Automatikus, Véletlen (a bejelöltek közül) vagy egy kiválasztott.
 * Minden sor mellett ▶ kipróbálás; Véletlen módban a pipák a készletet állítják.
 */
@Composable
internal fun SplashPickerDialog(onDismiss: () -> Unit, onTry: (Int) -> Unit) {
    val context = LocalContext.current
    SplashChoice.load(context)
    val tone = PageTone.now()
    val accent = if (colorHeads) Color(0xFF5B3DF5) else PageTone.NIGHT
    val random = SplashChoice.mode == SplashChoice.RANDOM
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tone.page,
        title = { Text("Indító animáció", color = tone.ink, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(SplashChoice.AUTO to "Automatikus", SplashChoice.RANDOM to "Véletlen").forEach { (m, label) ->
                        val on = SplashChoice.mode == m
                        Text(
                            label, modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) accent else tone.box)
                                .border(1.dp, if (on) accent else tone.line, RoundedCornerShape(50)).clickable { SplashChoice.setMode(context, m) }
                                .padding(vertical = 10.dp),
                            color = if (on) Color.White else tone.ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
                        )
                    }
                }
                Text(
                    when (SplashChoice.mode) {
                        SplashChoice.AUTO -> "Színes kinézetben a Csempék, a többi stílusban a Stadion indul."
                        SplashChoice.RANDOM -> "Minden indításkor másik a bejelöltek közül. Pipáld ki, melyek legyenek benne."
                        else -> "Mindig a kiválasztott indul. Koppints egy sorra a választáshoz."
                    },
                    modifier = Modifier.padding(top = 8.dp, bottom = 6.dp), color = tone.soft, fontSize = 13.sp, lineHeight = 17.sp
                )
                if (random) Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    Text("Mind", modifier = Modifier.clickable { SplashChoice.setPool(context, SplashScenes.NAMES.indices.toSet()) }, color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Csak az újak", modifier = Modifier.clickable { SplashChoice.setPool(context, (1 until SplashScenes.COUNT).toSet()) }, color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(SplashScenes.NAMES) { i, name ->
                        val chosen = if (random) i in SplashChoice.pool else SplashChoice.mode == i
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .clickable { if (random) SplashChoice.toggle(context, i) else SplashChoice.setMode(context, i) }
                                .padding(horizontal = 6.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(22.dp).clip(if (random) RoundedCornerShape(6.dp) else CircleShape)
                                    .background(if (chosen) accent else Color.Transparent).border(2.dp, if (chosen) accent else tone.line, if (random) RoundedCornerShape(6.dp) else CircleShape),
                                contentAlignment = Alignment.Center
                            ) { if (chosen) Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
                            Spacer(Modifier.width(12.dp))
                            Text((if (i == 0) "" else "$i. ") + name + if (i == 0) " (régi)" else "", modifier = Modifier.weight(1f), color = tone.ink, fontSize = 15.sp, fontWeight = if (chosen) FontWeight.ExtraBold else FontWeight.Medium)
                            Text(
                                "▶", modifier = Modifier.clip(CircleShape).background(tone.box).clickable { onTry(i) }.padding(horizontal = 12.dp, vertical = 6.dp),
                                color = accent, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kész", color = accent, fontWeight = FontWeight.ExtraBold) } }
    )
}
