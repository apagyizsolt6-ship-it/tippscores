package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.ui.theme.CardHomeSettings

/** Megjelenés-ablak: a főképernyő stílusa (Klasszikus / Kártyás) és a kártyás nézet színe. */
@Composable
fun CardHomeStyleSection() {
    val context = LocalContext.current
    CardHomeSettings.ensureLoaded(context)
    val style = CardHomeSettings.style
    val chosenColor = CardHomeSettings.colorIndex
    val pal = CardHomeSettings.palette

    Text("🏠 Főképernyő stílusa", fontWeight = FontWeight.Bold, fontSize = 13.sp)
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(CardHomeSettings.STYLE_CLASSIC to "Klasszikus", CardHomeSettings.STYLE_CARD to "Kártyás").forEach { (v, label) ->
            val on = style == v
            Surface(
                modifier = Modifier.weight(1f).clickable { CardHomeSettings.updateStyle(context, v) },
                shape = RoundedCornerShape(10.dp),
                color = if (on) pal.selected else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    label,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    color = if (on) pal.onSelected else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }

    if (style == CardHomeSettings.STYLE_CARD) {
        Spacer(Modifier.height(10.dp))
        Text("Szín", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        CardHomeSettings.PALETTES.chunked(4).forEachIndexed { rowIdx, rowItems ->
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                rowItems.forEachIndexed { i, p ->
                    val index = rowIdx * 4 + i
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f).clickable { CardHomeSettings.updateColor(context, index) }
                    ) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(p.selected),
                            contentAlignment = Alignment.Center
                        ) {
                            if (chosenColor == index) Text("✓", color = p.onSelected, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(p.name, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { CardHomeSettings.updateColor(context, CardHomeSettings.AUTO_INDEX) },
            shape = RoundedCornerShape(10.dp),
            color = if (chosenColor == CardHomeSettings.AUTO_INDEX) pal.selected else MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                (if (chosenColor == CardHomeSettings.AUTO_INDEX) "✓ " else "") + "🎨 Auto – a kedvenc csapatom logójából",
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 12.dp),
                color = if (chosenColor == CardHomeSettings.AUTO_INDEX) pal.onSelected else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
        Text(
            (if (chosenColor == CardHomeSettings.CUSTOM_INDEX) "✓ " else "") + "Egyedi szín – húzd a csúszkát",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        Text("Árnyalat", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(
                Brush.horizontalGradient((0..12).map { Color.hsv(it * 30f, 0.85f, 0.9f) })
            )
        )
        Slider(
            value = CardHomeSettings.customHue,
            onValueChange = { CardHomeSettings.updateCustomHue(context, it) },
            valueRange = 0f..360f
        )
        Text("Telítettség (balra: szürke, jobbra: élénk)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = CardHomeSettings.customSat,
            onValueChange = { CardHomeSettings.updateCustomSat(context, it) },
            valueRange = 0f..1f
        )
        Text("Világosság (balra: sötét, jobbra: világos)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = CardHomeSettings.customVal,
            onValueChange = { CardHomeSettings.updateCustomVal(context, it) },
            valueRange = 0.2f..0.95f
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            val pc = CardHomeSettings.backdropPalette(CardHomeSettings.dark)
            listOf(pc.dark, pc.mid, pc.tint).forEach { col ->
                Box(Modifier.weight(1f).height(24.dp).clip(RoundedCornerShape(6.dp)).background(col))
            }
        }
    }
    if (style == CardHomeSettings.STYLE_CARD) {
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clickable { CardHomeSettings.updateLogos(context, !CardHomeSettings.showLogos) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Csapatlogók a listában", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            androidx.compose.material3.Switch(
                checked = CardHomeSettings.showLogos,
                onCheckedChange = { CardHomeSettings.updateLogos(context, it) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().clickable { CardHomeSettings.updateGlass(context, !CardHomeSettings.glass) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("✨ Üveghatás", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text("Áttetsző kártyák, sávok és színátmenetes háttér az egész appban", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(
                checked = CardHomeSettings.glass,
                onCheckedChange = { CardHomeSettings.updateGlass(context, it) }
            )
        }
    }
    Spacer(Modifier.height(12.dp))
}
