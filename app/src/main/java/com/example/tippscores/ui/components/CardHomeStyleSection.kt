package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import com.example.tippscores.ui.theme.GLASS_BG_IMAGE
import com.example.tippscores.ui.theme.GLASS_PRESETS
import com.example.tippscores.ui.theme.GlassImage
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
        listOf(CardHomeSettings.STYLE_COLOR to "Színes", CardHomeSettings.STYLE_NEW to "Új", CardHomeSettings.STYLE_CARD to "Kártyás", CardHomeSettings.STYLE_CLASSIC to "Klasszikus").forEach { (v, label) ->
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
        Text("⚽ Sportos téma", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        listOf(
            listOf(CardHomeSettings.SPORT_OFF to "Ki", CardHomeSettings.SPORT_STUDIO to "Stúdió"),
            listOf(CardHomeSettings.SPORT_PITCH to "Pálya", CardHomeSettings.SPORT_SCOREBOARD to "Eredményjelző")
        ).forEach { line ->
        Row(modifier = Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            line.forEach { (v, label) ->
                val on = CardHomeSettings.sport == v
                Surface(
                    modifier = Modifier.weight(1f).clickable { CardHomeSettings.updateSport(context, v) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (on) pal.selected else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        label,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                        color = if (on) pal.onSelected else MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
        }
        Text(
            "A világos / sötét változat az app témáját követi. Bekapcsolt sportos témánál a szín a témából jön, a lenti színválasztó csak „Ki” állásnál számít.",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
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
    Spacer(Modifier.height(10.dp))
    Text("🎟 Szelvények kinézete", fontWeight = FontWeight.Bold, fontSize = 13.sp)
    Spacer(Modifier.height(4.dp))
    androidx.compose.runtime.remember { com.example.tippscores.data.local.SlipCardStyle.load(context); 0 }
    SlipCardStylePicker(com.example.tippscores.ui.theme.LocalAppColors.current)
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
            modifier = Modifier.fillMaxWidth().clickable { CardHomeSettings.updateCompact(context, !CardHomeSettings.compact) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Kompakt meccssorok", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text("Kisebb térközök és alacsonyabb szorzócsempék: több meccs fér egy képernyőre", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(
                checked = CardHomeSettings.compact,
                onCheckedChange = { CardHomeSettings.updateCompact(context, it) }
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
        if (CardHomeSettings.glass) GlassExtras(context)
    }
    Spacer(Modifier.height(12.dp))
}

/** Az üveghatás finomhangolása: áttetszőség, csillanás, lebegő sáv, háttér (előbeállítás vagy saját kép). */
@Composable
private fun GlassExtras(context: android.content.Context) {
    val pal = CardHomeSettings.palette
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            Thread {
                val ok = GlassImage.save(context, uri)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (ok) CardHomeSettings.updateGlassBg(context, GLASS_BG_IMAGE)
                    else android.widget.Toast.makeText(context, "A képet nem sikerült betölteni.", android.widget.Toast.LENGTH_SHORT).show()
                }
            }.start()
        }
    }
    Spacer(Modifier.height(6.dp))
    Text("Áttetszőség (balra: üvegesebb, jobbra: tömörebb)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Slider(
        value = CardHomeSettings.glassAlpha,
        onValueChange = { CardHomeSettings.updateGlassAlpha(context, it) },
        valueRange = 0f..1f
    )
    Text("Csillanás és szegély", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Slider(
        value = CardHomeSettings.glassGlint,
        onValueChange = { CardHomeSettings.updateGlassGlint(context, it) },
        valueRange = 0f..1f
    )
    Row(
        modifier = Modifier.fillMaxWidth().clickable { CardHomeSettings.updateGlassFloat(context, !CardHomeSettings.glassFloat) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Lebegő alsó sáv", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 12.sp)
        androidx.compose.material3.Switch(
            checked = CardHomeSettings.glassFloat,
            onCheckedChange = { CardHomeSettings.updateGlassFloat(context, it) }
        )
    }
    Spacer(Modifier.height(6.dp))
    Text("Háttér", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val names = GLASS_PRESETS.map { it.name } + "Saját kép"
        names.forEachIndexed { i, label ->
            val on = CardHomeSettings.glassBg == i
            Surface(
                modifier = Modifier.clickable {
                    if (i == GLASS_BG_IMAGE && !GlassImage.exists(context)) picker.launch("image/*")
                    else CardHomeSettings.updateGlassBg(context, i)
                },
                shape = RoundedCornerShape(10.dp),
                color = if (on) pal.selected else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    label,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    color = if (on) pal.onSelected else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 6.dp)) {
        Text(
            "🖼 Kép választása…",
            color = pal.accent,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            modifier = Modifier.clickable { picker.launch("image/*") }.padding(vertical = 6.dp)
        )
        if (GlassImage.exists(context)) {
            Text(
                "🗑 Kép törlése",
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                modifier = Modifier.clickable {
                    GlassImage.clear(context)
                    if (CardHomeSettings.glassBg == GLASS_BG_IMAGE) CardHomeSettings.updateGlassBg(context, 0)
                }.padding(vertical = 6.dp)
            )
        }
    }
    Spacer(Modifier.height(6.dp))
}
