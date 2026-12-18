package com.example.tippscores.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.domain.FibBrake
import com.example.tippscores.domain.FibSeries

/** A Fibonacci-fék beállítása, és minden futó sorozatnál: mennyi van benne, mennyi kellene a folytatáshoz. */
@Composable
internal fun FibBrakeCard(cap: Int, runs: List<FibBrake.Run>, onCap: (Int) -> Unit) {
    val tone = PageTone.now()
    val stop = if (tone.dark) Color(0xFFFF9AA2) else Color(0xFFB4323D)
    var typing by remember { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).background(tone.box).padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        PageTitle("Fibonacci-fék", if (cap > 0) "legfeljebb " + FibSeries.money(cap.toDouble()) else "kikapcsolva", tone, first = true)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val own = cap !in FibBrake.CHOICES
            (FibBrake.CHOICES.map { (if (it == 0) "Ki" else "${it / 1000} ezer") to it } + ((if (own) FibSeries.money(cap.toDouble()) else "Egyéni") to -1)).forEach { (name, v) ->
                val on = v == cap || (v == -1 && own)
                Text(
                    name, modifier = Modifier.clip(Skewed(8.dp)).background(if (on) tone.pick else tone.line).clickable { if (v == -1) typing = if (own) "$cap" else "" else onCap(v) }
                        .padding(horizontal = 17.dp, vertical = 11.dp),
                    color = if (on) tone.onPick else tone.ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                )
            }
        }
        Text(
            if (cap > 0) "E fölött az app nem ajánl újabb tétet, hanem megáll." else "Fék nélkül a tét minden vesztés után tovább nő.",
            modifier = Modifier.padding(top = 8.dp), color = tone.soft, fontSize = 13.sp, lineHeight = 18.sp
        )
        runs.forEach { r ->
            Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(1.dp).background(tone.line))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#${r.label}", modifier = Modifier.weight(1f), color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text("${r.level}. szint", color = tone.soft, fontSize = 14.sp)
            }
            Row(modifier = Modifier.padding(top = 4.dp)) {
                Amount("Már benne van", FibSeries.money(r.inside), tone.ink, tone, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Amount(if (r.waiting) "Ha most veszít, a következő" else "A folytatás tétje", FibSeries.money(r.next.toDouble()), if (r.stops) stop else tone.ink, tone, Modifier.weight(1f))
            }
            if (r.stops) Text(
                if (r.waiting) "Ha ez a szelvény veszít, a fék megállítja a sorozatot." else "Itt megállt a fék. A sorozatot a Szint gombbal kezdheted újra az 1. szintről.",
                modifier = Modifier.padding(top = 5.dp), color = stop, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold
            )
        }
    }
    val text = typing
    if (text != null) {
        val value = text.toIntOrNull() ?: 0
        AlertDialog(
            onDismissRequest = { typing = null },
            confirmButton = {
                TextButton(onClick = { onCap(value); typing = null }, enabled = value >= 100) { Text("Beállítom", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { typing = null }) { Text("Mégse") } },
            title = { Text("Mennyi legyen a legnagyobb tét?") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { t -> typing = t.filter { it.isDigit() }.take(7) }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true
                )
            }
        )
    }
}

@Composable
private fun Amount(label: String, value: String, ink: Color, tone: PageTone, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(label, color = tone.soft, fontSize = 13.sp, maxLines = 1)
        Text(value, color = ink, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
}
