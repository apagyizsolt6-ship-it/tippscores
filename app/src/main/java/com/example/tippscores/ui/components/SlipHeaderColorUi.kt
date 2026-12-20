package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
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
        Text(label, color = colors.secondaryText, fontSize = 12.sp, maxLines = 1)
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

/**
 * Gyors színátmenetes csúszka: az értéket csak a rajzolási fázis olvassa, ezért húzás közben egyáltalán nincs
 * újrakompozíció (se itt, se a környezetében); az érték elengedéskor kerül tovább ([onDone]).
 */
@Composable
private fun TmFastSlider(value: MutableState<Float>, range: ClosedFloatingPointRange<Float>, stops: () -> List<Color>, onDone: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val pad = 14.dp.toPx()
                    fun upd(x: Float) {
                        val f = ((x - pad) / (size.width - 2f * pad)).coerceIn(0f, 1f)
                        value.value = range.start + f * (range.endInclusive - range.start)
                    }
                    val down = awaitFirstDown()
                    upd(down.position.x)
                    down.consume()
                    do {
                        val ev = awaitPointerEvent()
                        ev.changes.forEach {
                            if (it.pressed) {
                                upd(it.position.x)
                                it.consume()
                            }
                        }
                    } while (ev.changes.any { it.pressed })
                    onDone()
                }
            }
            .drawBehind {
                val pad = 14.dp.toPx()
                val trackH = 14.dp.toPx()
                val cy = size.height / 2f
                val w = size.width - 2f * pad
                drawRoundRect(
                    brush = Brush.horizontalGradient(stops(), startX = pad, endX = pad + w),
                    topLeft = Offset(pad, cy - trackH / 2f),
                    size = Size(w, trackH),
                    cornerRadius = CornerRadius(trackH / 2f)
                )
                val f = ((value.value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                val cx = pad + f * w
                drawCircle(Color.Black.copy(alpha = 0.25f), radius = 14.dp.toPx(), center = Offset(cx, cy + 1.dp.toPx()))
                drawCircle(Color.White, radius = 13.dp.toPx(), center = Offset(cx, cy))
            }
    )
}

/** A minta fejlécsáv a globális ablak alján. */
@Composable
private fun TmPreviewBar(color: () -> Color, label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .drawBehind { drawRect(color()) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("SZELVÉNY #14629", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(label, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
    }
}

/**
 * Az egyedi szín csúszkái és a minta. A húzás helyi állapotot változtat, és ez külön függvényben él, hogy mozgatás közben
 * csak ez a kis rész rajzolódjon újra (se a párbeszédablak, se a háttérben lévő kártyák); a mentés elengedéskor történik.
 */
@Composable
private fun TmCustomSliders(colors: AppColorScheme) {
    val ctx = LocalContext.current
    val dh = remember { mutableStateOf(SlipHeaderColor.hue) }
    val ds = remember { mutableStateOf(SlipHeaderColor.sat) }
    val dl = remember { mutableStateOf(SlipHeaderColor.lig) }
    fun commitDrag() {
        SlipHeaderColor.preview(dh.value, ds.value, dl.value)
        SlipHeaderColor.commit(ctx)
    }
    Spacer(Modifier.height(10.dp))
    Text("Árnyalat", color = colors.secondaryText, fontSize = 12.sp)
    TmFastSlider(dh, 0f..360f, { TmRainbow }, { commitDrag() })
    Text("Telítettség (balra szürke, jobbra élénk)", color = colors.secondaryText, fontSize = 12.sp)
    TmFastSlider(ds, 0.1f..1f, { listOf(SlipHeaderColor.hsl(dh.value, 0.1f, dl.value), SlipHeaderColor.hsl(dh.value, 1f, dl.value)) }, { commitDrag() })
    Text("Világosság (balra sötét, jobbra világos)", color = colors.secondaryText, fontSize = 12.sp)
    TmFastSlider(dl, 0.18f..0.55f, { listOf(SlipHeaderColor.hsl(dh.value, ds.value, 0.18f), SlipHeaderColor.hsl(dh.value, ds.value, 0.55f)) }, { commitDrag() })
    Spacer(Modifier.height(10.dp))
    TmPreviewBar({ SlipHeaderColor.safe(SlipHeaderColor.hsl(dh.value, ds.value, dl.value)) }, "VÁR")
}

@Composable
private fun TmHeaderColorBody(colors: AppColorScheme) {
    val ctx = LocalContext.current
    val mode = SlipHeaderColor.mode
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(
            "Minden kártyastílusra érvényes. Ha egy szelvénynek saját színt adsz (név és címkék), az ezt felülírja.",
            color = colors.secondaryText, fontSize = 12.sp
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
            color = colors.tertiaryText, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
        )
        if (mode == SlipHeaderColor.MODE_CUSTOM) {
            TmCustomSliders(colors)
        } else {
            Spacer(Modifier.height(10.dp))
            val sample = SlipHeaderColor.resolve(null, Color(0xFF0F766E)) ?: Color(0xFF0F172A)
            TmPreviewBar({ sample }, if (mode == SlipHeaderColor.MODE_STYLE) "minta (sötét)" else "VÁR")
        }
    }
}

/** A szelvényfejlécek globális színe: Alap, Auto, előre megadott szín vagy egyedi (színes csúszkákkal). */
@Composable
fun SlipHeaderColorDialog(colors: AppColorScheme, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🎨 Szelvényfejléc színe", fontWeight = FontWeight.ExtraBold) },
        text = { TmHeaderColorBody(colors) },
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

    Text("Fejléc színe (csak ennél a szelvénynél)", color = colors.secondaryText, fontSize = 12.sp)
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
        Text("Árnyalat", color = colors.secondaryText, fontSize = 12.sp)
        TmGradSlider(h, { h = it }, { pushCustom() }, 0f..360f, TmRainbow)
        Text("Telítettség (balra szürke, jobbra élénk)", color = colors.secondaryText, fontSize = 12.sp)
        TmGradSlider(s, { s = it }, { pushCustom() }, 0.1f..1f, listOf(SlipHeaderColor.hsl(h, 0.1f, l), SlipHeaderColor.hsl(h, 1f, l)))
        Text("Világosság (balra sötét, jobbra világos)", color = colors.secondaryText, fontSize = 12.sp)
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
