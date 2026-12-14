package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.tippscores.data.local.SlipHeaderColor
import com.example.tippscores.ui.theme.AppColorScheme

private val TmRainbow = listOf(
    Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00), Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000)
)
private val TmAutoBrush = Brush.horizontalGradient(listOf(Color(0xFF0F766E), Color(0xFFE8890C), Color(0xFF15803D), Color(0xFFC62828)))

/** Egy színpötty felirattal (a kijelölt keretet kap). */
@Composable
private fun TmDot(label: String, fill: Brush?, color: Color?, selected: Boolean, colors: AppColorScheme, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clickable { onClick() }.padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .then(if (fill != null) Modifier.background(fill) else Modifier.background(color ?: colors.chipBackground))
                .border(if (selected) 3.dp else 1.dp, if (selected) colors.primaryText else colors.divider, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (fill == null && color == null) Text("↺", color = colors.primaryText, fontSize = 18.sp)
        }
        Text(label, color = colors.secondaryText, fontSize = 10.sp, maxLines = 1)
    }
}

/** Színátmenetes sávú csúszka: a sáv mutatja, milyen színt ad az adott állás. */
@Composable
private fun TmGradSlider(value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, range: ClosedFloatingPointRange<Float>, stops: List<Color>) {
    Box(modifier = Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Brush.horizontalGradient(stops))
        )
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onDone,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent
            )
        )
    }
}

/** A szelvényfejlécek globális színe: Alap, Auto, előre megadott szín vagy egyedi (színes csúszkákkal). */
@Composable
fun SlipHeaderColorDialog(colors: AppColorScheme, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val mode = SlipHeaderColor.mode
    val preview = SlipHeaderColor.resolve(null, Color(0xFF0F766E))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🎨 Szelvényfejléc színe", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Minden kártyastílusra érvényes. Ha egy szelvénynek saját színt adsz (név és címkék), az ezt felülírja.",
                    color = colors.secondaryText, fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TmDot("Alap", null, null, mode == SlipHeaderColor.MODE_STYLE, colors) { SlipHeaderColor.setMode(ctx, SlipHeaderColor.MODE_STYLE) }
                    TmDot("Auto", TmAutoBrush, null, mode == SlipHeaderColor.MODE_AUTO, colors) { SlipHeaderColor.setMode(ctx, SlipHeaderColor.MODE_AUTO) }
                    SlipHeaderColor.PRESETS.forEachIndexed { i, (name, argb) ->
                        TmDot(name, null, Color(argb), mode == SlipHeaderColor.MODE_PRESET0 + i, colors) {
                            SlipHeaderColor.setMode(ctx, SlipHeaderColor.MODE_PRESET0 + i)
                        }
                    }
                    TmDot("Egyedi", Brush.horizontalGradient(TmRainbow), null, mode == SlipHeaderColor.MODE_CUSTOM, colors) {
                        SlipHeaderColor.setMode(ctx, SlipHeaderColor.MODE_CUSTOM)
                    }
                }
                Text(
                    when {
                        mode == SlipHeaderColor.MODE_STYLE -> "Alap: minden stílus a saját színét használja."
                        mode == SlipHeaderColor.MODE_AUTO -> "Auto: a fejléc a szelvény állapotát követi (vár, élő, jó állás, nyert, vesztett)."
                        else -> "A fejléc fehér szövege olvasható marad: a túl világos színt kissé sötétítjük."
                    },
                    color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp)
                )

                if (mode == SlipHeaderColor.MODE_CUSTOM) {
                    val h = SlipHeaderColor.hue
                    val s = SlipHeaderColor.sat
                    val l = SlipHeaderColor.lig
                    Spacer(Modifier.height(10.dp))
                    Text("Árnyalat", color = colors.secondaryText, fontSize = 11.sp)
                    TmGradSlider(h, { SlipHeaderColor.preview(it, s, l) }, { SlipHeaderColor.commit(ctx) }, 0f..360f, TmRainbow)
                    Text("Telítettség (balra szürke, jobbra élénk)", color = colors.secondaryText, fontSize = 11.sp)
                    TmGradSlider(
                        s, { SlipHeaderColor.preview(h, it, l) }, { SlipHeaderColor.commit(ctx) }, 0.1f..1f,
                        listOf(SlipHeaderColor.hsl(h, 0.1f, l), SlipHeaderColor.hsl(h, 1f, l))
                    )
                    Text("Világosság (balra sötét, jobbra világos)", color = colors.secondaryText, fontSize = 11.sp)
                    TmGradSlider(
                        l, { SlipHeaderColor.preview(h, s, it) }, { SlipHeaderColor.commit(ctx) }, 0.18f..0.55f,
                        listOf(SlipHeaderColor.hsl(h, s, 0.18f), SlipHeaderColor.hsl(h, s, 0.55f))
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(preview ?: Color(0xFF0F172A))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("SZELVÉNY #14629", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(if (mode == SlipHeaderColor.MODE_STYLE) "minta (sötét)" else "VÁR", color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kész", fontWeight = FontWeight.Bold) } }
    )
}

/** Egy szelvény saját fejlécszíne: Globális (nincs saját), Auto (állapot) vagy egy szín. */
@Composable
fun SlipColorRow(selected: Int?, colors: AppColorScheme, onSelect: (Int?) -> Unit) {
    Text("Fejléc színe (csak ennél a szelvénynél)", color = colors.secondaryText, fontSize = 11.sp)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TmDot("Globális", null, null, selected == null, colors) { onSelect(null) }
        TmDot("Auto", TmAutoBrush, null, selected == SlipHeaderColor.SLIP_AUTO, colors) { onSelect(SlipHeaderColor.SLIP_AUTO) }
        SlipHeaderColor.SLIP_COLORS.forEach { (name, argb) ->
            TmDot(name, null, Color(argb), selected == argb, colors) { onSelect(argb) }
        }
    }
}
