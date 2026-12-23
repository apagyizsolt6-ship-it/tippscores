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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// A Beállítások oldal sorai: kapcsoló, választó, hivatkozás, állapot, gomb.

internal val SettingOn: Color get() = if (colorHeads) Color(0xFF5B3DF5) else Color(0xFF1E9A63)

@Composable
internal fun SettingLine(tone: PageTone) = Box(Modifier.fillMaxWidth().height(1.dp).background(tone.line))

@Composable
internal fun SettingTitle(text: String, tone: PageTone) {
    Text(text, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp), color = tone.ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
}

@Composable
internal fun SettingText(text: String, tone: PageTone) {
    Text(text, modifier = Modifier.padding(vertical = 6.dp), color = tone.soft, fontSize = 14.sp, lineHeight = 19.sp)
}

@Composable
private fun Names(name: String, note: String, tone: PageTone, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(name, color = tone.ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
        if (note.isNotEmpty()) Text(note, color = tone.soft, fontSize = 13.sp, lineHeight = 17.sp)
    }
}

/** Ferde kapcsoló. */
@Composable
internal fun SlantSwitch(on: Boolean, tone: PageTone) {
    Row(
        modifier = Modifier.width(56.dp).height(30.dp).clip(Skewed(6.dp)).background(if (on) SettingOn else tone.mute).padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = if (on) Arrangement.End else Arrangement.Start
    ) {
        Box(Modifier.width(24.dp).height(22.dp).clip(Skewed(4.dp)).background(Color.White))
    }
}

/** A [get] a tárolt értéket adja; a sor a saját állapotát is őrzi, hogy koppintásra azonnal váltson. */
@Composable
internal fun SettingSwitch(name: String, note: String, get: () -> Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) {
    var on by remember { mutableStateOf(get()) }
    SettingSwitchRow(name, note, on, enabled) {
        on = it
        set(it)
    }
}

@Composable
internal fun SettingSwitchRow(name: String, note: String, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) {
    val tone = PageTone.now()
    Column(modifier = Modifier.alpha(if (enabled) 1f else 0.45f)) {
        SettingLine(tone)
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp).clickable(enabled = enabled) { set(!on) }.padding(vertical = 9.dp)
                .semantics { stateDescription = if (on) "Be" else "Ki" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Names(name, note, tone, Modifier.weight(1f).padding(end = 14.dp))
            SlantSwitch(on, tone)
        }
    }
}

@Composable
internal fun SettingChoice(name: String, note: String, options: List<String>, get: () -> Int, set: (Int) -> Unit) {
    var chosen by remember { mutableStateOf(get()) }
    SettingChoiceRow(name, note, options, chosen) {
        chosen = it
        set(it)
    }
}

@Composable
internal fun SettingChoiceRow(name: String, note: String, options: List<String>, chosen: Int, set: (Int) -> Unit) {
    val tone = PageTone.now()
    Column {
        SettingLine(tone)
        Names(name, note, tone, Modifier.padding(top = 11.dp, bottom = 9.dp))
        SlantTabs(options, chosen, tone, Modifier.padding(bottom = 12.dp), onSelect = set)
    }
}

@Composable
internal fun SettingLink(name: String, note: String, color: Color? = null, value: String = "", onClick: () -> Unit) {
    val tone = PageTone.now()
    Column {
        SettingLine(tone)
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (color != null) {
                Box(Modifier.width(17.dp).height(36.dp).clip(Skewed(7.dp)).background(color))
                Spacer(Modifier.width(14.dp))
            }
            Names(name, note, tone, Modifier.weight(1f).padding(end = 10.dp))
            if (value.isNotEmpty()) Text(value, color = tone.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("›", modifier = Modifier.padding(start = 10.dp), color = tone.soft, fontSize = 24.sp)
        }
    }
}

/** Állapotkártya: zöld jel, ha rendben van, piros, ha tennivaló akad. */
@Composable
internal fun SettingStatus(good: Boolean, title: String, note: String) {
    val tone = PageTone.now()
    Row(
        modifier = Modifier.padding(top = 14.dp, bottom = 10.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(tone.box).padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(21.dp).height(40.dp).clip(Skewed(8.dp)).background(if (good) SettingOn else Color(0xFFC9404B)))
        Names(title, note, tone, Modifier.padding(start = 13.dp))
    }
}

@Composable
internal fun SettingButton(text: String, strong: Boolean = false, onClick: () -> Unit) {
    val tone = PageTone.now()
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(8.dp)).background(if (strong) PageTone.GOLD else tone.line)
            .clickable(onClick = onClick).padding(vertical = 15.dp),
        color = if (strong) PageTone.NIGHT else tone.ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
    )
}

/** Mérősáv: mennyi fogyott el a keretből. */
@Composable
internal fun SettingMeter(name: String, note: String, used: Int, limit: Int) {
    val tone = PageTone.now()
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        SettingLine(tone)
        Row(modifier = Modifier.padding(top = 11.dp)) {
            Text(name, modifier = Modifier.weight(1f), color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(if (limit > 0) "$used / $limit" else "$used", color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        }
        if (limit > 0) {
            val p = (used / limit.toFloat()).coerceIn(0f, 1f)
            Box(Modifier.padding(top = 7.dp).fillMaxWidth().height(12.dp).clip(Skewed(3.dp)).background(tone.line)) {
                if (p > 0.005f) Box(Modifier.fillMaxWidth(p).height(12.dp).background(if (p >= 0.9f) Color(0xFFC9404B) else SettingOn))
            }
        }
        Text(note, modifier = Modifier.padding(top = 5.dp), color = tone.soft, fontSize = 13.sp, lineHeight = 17.sp)
    }
}

/** Ferde színminták egy vagy több sorban. */
@Composable
internal fun SettingColors(name: String, note: String, colors: List<Pair<String, Color>>, chosen: Int, set: (Int) -> Unit) {
    val tone = PageTone.now()
    Column {
        SettingLine(tone)
        Names(name, note, tone, Modifier.padding(top = 11.dp, bottom = 9.dp))
        colors.withIndex().chunked(8).forEach { line ->
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                line.forEach { (i, c) ->
                    val on = i == chosen
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(Skewed(9.dp)).background(c.second).clickable { set(i) }
                            .semantics { contentDescription = c.first + if (on) ", kiválasztva" else "" },
                        contentAlignment = Alignment.Center
                    ) {
                        if (on) Box(Modifier.width(18.dp).height(18.dp).clip(Skewed(4.dp)).background(Color.White))
                    }
                }
                repeat(8 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** Világos, sötét vagy a telefont követő megjelenés, kis előnézettel. */
@Composable
internal fun ThemePicker(mode: Int, onPick: (Int) -> Unit) {
    val tone = PageTone.now()
    // Színes kinézetben a minták is a lila készletet mutatják
    val c = colorHeads
    val light = if (c) Color(0xFFF4F5FB) else Color(0xFFEDF3F0)
    val dark = if (c) Color(0xFF10122B) else Color(0xFF06140F)
    val mark = if (c) Color(0xFF5B3DF5) else PageTone.GOLD
    // A ThemeSettings módjai: 0 a telefon szerint, 1 világos, 2 sötét
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(Triple(1, "Világos", listOf(light)), Triple(2, "Sötét", listOf(dark)), Triple(0, "Telefon szerint", listOf(light, dark))).forEach { (m, label, back) ->
            val on = m == mode
            Column(modifier = Modifier.weight(1f).clickable { onPick(m) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    modifier = Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(10.dp)).background(if (on) mark else tone.line).padding(if (on) 4.dp else 1.dp)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    Box(Modifier.fillMaxWidth().height(22.dp).headBackground())
                    Row(Modifier.fillMaxWidth().height(18.dp)) {
                        Box(Modifier.weight(1f).height(18.dp).background(if (c) Color(0xFF1A73E8) else Color(0xFFC02A35)))
                        Box(Modifier.weight(1f).height(18.dp).background(if (c) Color(0xFFF25C9A) else Color(0xFF2DBF81)))
                    }
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        back.forEach { b ->
                            Column(Modifier.weight(1f).height(60.dp).background(b).padding(8.dp)) {
                                Box(Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(50)).background(if (b == light) (if (c) Color(0xFFE3E6F0) else Color(0xFFB9CCC3)) else (if (c) Color(0xFF2A2E55) else Color(0xFF3A5F50))))
                                Spacer(Modifier.height(7.dp))
                                Box(Modifier.fillMaxWidth(0.6f).height(9.dp).clip(RoundedCornerShape(50)).background(mark))
                            }
                        }
                    }
                }
                Text(label, modifier = Modifier.padding(top = 7.dp), color = tone.ink, fontSize = 14.sp, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** Egy elrendezhető sor: feljebb, lejjebb, látszik-e. [fixed]: nem rejthető el. */
@Composable
internal fun SettingOrderRow(
    name: String, on: Boolean, fixed: Boolean, up: (() -> Unit)?, down: (() -> Unit)?, movable: Boolean, set: (Boolean) -> Unit
) {
    val tone = PageTone.now()
    Column {
        SettingLine(tone)
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (movable) {
                Arrow("↑", "$name feljebb", up, tone)
                Spacer(Modifier.width(6.dp))
                Arrow("↓", "$name lejjebb", down, tone)
                Spacer(Modifier.width(12.dp))
            }
            Text(name, modifier = Modifier.weight(1f).padding(end = 10.dp), color = if (on) tone.ink else tone.soft, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            if (fixed) Text("mindig látszik", color = tone.soft, fontSize = 13.sp)
            else Box(Modifier.clickable { set(!on) }.padding(vertical = 8.dp).semantics { contentDescription = "$name: " + if (on) "látszik" else "rejtve" }) { SlantSwitch(on, tone) }
        }
    }
}

@Composable
private fun Arrow(sign: String, what: String, onClick: (() -> Unit)?, tone: PageTone) {
    Box(
        Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).background(tone.line).clickable(enabled = onClick != null) { onClick?.invoke() }.semantics { contentDescription = what },
        contentAlignment = Alignment.Center
    ) {
        Text(sign, color = if (onClick != null) tone.ink else tone.mute, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** A csendes órák déltől délig, és a két időpont. */
@Composable
internal fun QuietBar(start: Int, end: Int, onStart: (Int) -> Unit, onEnd: (Int) -> Unit) {
    val tone = PageTone.now()
    fun quiet(h: Int) = if (start <= end) h in start until end else h >= start || h < end
    Column(modifier = Modifier.padding(vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Csend $start és $end óra között" }, horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            for (i in 0 until 24) Box(Modifier.weight(1f).height(40.dp).clip(Skewed(5.dp)).background(if (quiet((i + 12) % 24)) (if (tone.dark) PageTone.GOLD else PageTone.NIGHT) else tone.line))
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("12", "18", "éjfél", "6", "12").forEach { Text(it, color = tone.soft, fontSize = 12.sp) }
        }
        Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            HourPick("Csend kezdete", start, tone, Modifier.weight(1f), onStart)
            HourPick("Csend vége", end, tone, Modifier.weight(1f), onEnd)
        }
        if (start == end) Text("A kezdet és a vég ugyanaz, ezért most nincs csendes idő.", modifier = Modifier.padding(top = 8.dp), color = tone.soft, fontSize = 13.sp)
    }
}

@Composable
private fun HourPick(label: String, hour: Int, tone: PageTone, modifier: Modifier, set: (Int) -> Unit) {
    Column(modifier = modifier) {
        Text(label, color = tone.soft, fontSize = 13.sp)
        Row(modifier = Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Arrow("−", "$label, egy órával korábban", { set((hour + 23) % 24) }, tone)
            Text(
                (if (hour < 10) "0" else "") + "$hour:00", modifier = Modifier.weight(1f), color = tone.ink, fontSize = 20.sp, fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center, maxLines = 1
            )
            Arrow("+", "$label, egy órával később", { set((hour + 1) % 24) }, tone)
        }
    }
}
