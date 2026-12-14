package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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
private fun TmDot(label: String, fill: Brush?, color: Color?, selected: Boolean, colors: AppColorScheme, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.clickable { onClick() }.padding(horizontal = 2.dp, vertical = 4.dp),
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

private class TmDotItem(val label: String, val fill: Brush?, val color: Color?, val selected: Boolean, val onClick: () -> Unit)

/** A színpöttyök rácsban (soronként 5), hogy mindegyik látszódjon, görgetés nélkül. */
@Composable
private fun TmDotGrid(items: List<TmDotItem>, colors: AppColorScheme) {
    items.chunked(5).forEach { rowItems ->
        Row(modifier = Modifier.fillMaxWidth()) {
            rowItems.forEach { it2 ->
                TmDot(it2.label, it2.fill, it2.color, it2.selected, colors, Modifier.weight(1f), it2.onClick)
            }
            repeat(5 - rowItems.size) { Spacer(Modifier.weight(1f)) }
        }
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
    // Húzás közben csak ez a helyi állapot változik (a háttérben lévő kártyák nem rajzolódnak újra), elengedéskor mentjük
    var dh by remember { mutableStateOf(SlipHeaderColor.hue) }
    var ds by remember { mutableStateOf(SlipHeaderColor.sat) }
    var dl by remember { mutableStateOf(SlipHeaderColor.lig) }
    fun commitDrag() {
        SlipHeaderColor.preview(dh, ds, dl)
        SlipHeaderColor.commit(ctx)
    }
    val preview: Color? = if (mode == SlipHeaderColor.MODE_CUSTOM) SlipHeaderColor.safe(SlipHeaderColor.hsl(dh, ds, dl))
    else SlipHeaderColor.resolve(null, Color(0xFF0F766E))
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
                TmDotGrid(
                    buildList {
                        add(TmDotItem("Alap", null, null, mode == SlipHeaderColor.MODE_STYLE) { SlipHeaderColor.setMode(ctx, SlipHeaderColor.MODE_STYLE) })
                        add(TmDotItem("Auto", TmAutoBrush, null, mode == SlipHeaderColor.MODE_AUTO) { SlipHeaderColor.setMode(ctx, SlipHeaderColor.MODE_AUTO) })
                        SlipHeaderColor.PRESETS.forEachIndexed { i, (name, argb) ->
                            add(TmDotItem(name, null, Color(argb), mode == SlipHeaderColor.MODE_PRESET0 + i) {
                                SlipHeaderColor.setMode(ctx, SlipHeaderColor.MODE_PRESET0 + i)
                            })
                        }
                        add(TmDotItem("Egyedi", Brush.horizontalGradient(TmRainbow), null, mode == SlipHeaderColor.MODE_CUSTOM) {
                            SlipHeaderColor.setMode(ctx, SlipHeaderColor.MODE_CUSTOM)
                        })
                    },
                    colors
                )
                Text(
                    when {
                        mode == SlipHeaderColor.MODE_STYLE -> "Alap: minden stílus a saját színét használja."
                        mode == SlipHeaderColor.MODE_AUTO -> "Auto: a fejléc a szelvény állapotát követi (vár, élő, jó állás, nyert, vesztett)."
                        else -> "A fejléc fehér szövege olvasható marad: a túl világos színt kissé sötétítjük."
                    },
                    color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp)
                )

                if (mode == SlipHeaderColor.MODE_CUSTOM) {
                    Spacer(Modifier.height(10.dp))
                    Text("Árnyalat", color = colors.secondaryText, fontSize = 11.sp)
                    TmGradSlider(dh, { dh = it }, { commitDrag() }, 0f..360f, TmRainbow)
                    Text("Telítettség (balra szürke, jobbra élénk)", color = colors.secondaryText, fontSize = 11.sp)
                    TmGradSlider(
                        ds, { ds = it }, { commitDrag() }, 0.1f..1f,
                        listOf(SlipHeaderColor.hsl(dh, 0.1f, dl), SlipHeaderColor.hsl(dh, 1f, dl))
                    )
                    Text("Világosság (balra sötét, jobbra világos)", color = colors.secondaryText, fontSize = 11.sp)
                    TmGradSlider(
                        dl, { dl = it }, { commitDrag() }, 0.18f..0.55f,
                        listOf(SlipHeaderColor.hsl(dh, ds, 0.18f), SlipHeaderColor.hsl(dh, ds, 0.55f))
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

/** Egy szelvény saját fejlécszíne: Globális (nincs saját), Auto (állapot), egy szín vagy egyedi (csúszkákkal). */
@Composable
fun SlipColorRow(selected: Int?, colors: AppColorScheme, onSelect: (Int?) -> Unit) {
    val isCustomNow = selected != null && selected != SlipHeaderColor.SLIP_AUTO && SlipHeaderColor.SLIP_COLORS.none { it.second == selected }
    var customOpen by remember { mutableStateOf(isCustomNow) }
    val init = remember { if (isCustomNow) SlipHeaderColor.toHsl(Color(selected!!)) else floatArrayOf(210f, 0.65f, 0.34f) }
    var h by remember { mutableStateOf(init[0]) }
    var s by remember { mutableStateOf(init[1]) }
    var l by remember { mutableStateOf(init[2]) }
    fun pushCustom() = onSelect(SlipHeaderColor.hsl(h, s, l).toArgb())

    Text("Fejléc színe (csak ennél a szelvénynél)", color = colors.secondaryText, fontSize = 11.sp)
    TmDotGrid(
        buildList {
            add(TmDotItem("Globális", null, null, selected == null && !customOpen) { customOpen = false; onSelect(null) })
            add(TmDotItem("Auto", TmAutoBrush, null, selected == SlipHeaderColor.SLIP_AUTO && !customOpen) { customOpen = false; onSelect(SlipHeaderColor.SLIP_AUTO) })
            SlipHeaderColor.SLIP_COLORS.forEach { (name, argb) ->
                add(TmDotItem(name, null, Color(argb), selected == argb && !customOpen) { customOpen = false; onSelect(argb) })
            }
            add(TmDotItem("Egyedi", Brush.horizontalGradient(TmRainbow), null, customOpen) { customOpen = true; pushCustom() })
        },
        colors
    )
    if (customOpen) {
        Text("Árnyalat", color = colors.secondaryText, fontSize = 11.sp)
        TmGradSlider(h, { h = it }, { pushCustom() }, 0f..360f, TmRainbow)
        Text("Telítettség (balra szürke, jobbra élénk)", color = colors.secondaryText, fontSize = 11.sp)
        TmGradSlider(s, { s = it }, { pushCustom() }, 0.1f..1f, listOf(SlipHeaderColor.hsl(h, 0.1f, l), SlipHeaderColor.hsl(h, 1f, l)))
        Text("Világosság (balra sötét, jobbra világos)", color = colors.secondaryText, fontSize = 11.sp)
        TmGradSlider(l, { l = it }, { pushCustom() }, 0.18f..0.55f, listOf(SlipHeaderColor.hsl(h, s, 0.18f), SlipHeaderColor.hsl(h, s, 0.55f)))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SlipHeaderColor.safe(SlipHeaderColor.hsl(h, s, l)))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) { Text("SZELVÉNY #14629", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}
