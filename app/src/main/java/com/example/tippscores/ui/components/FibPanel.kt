package com.example.tippscores.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.FibStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.domain.FibConfig
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.ui.theme.AppColorScheme

private val FibGood = Color(0xFF2E9E5B)
private val FibBad = Color(0xFFD64545)
private val FibWarn = Color(0xFFE08A00)

/**
 * Fibonacci-sorozatok kezelése: minden sorozatot egy szelvény-címke azonosít (pl. 1GG35).
 * Az állapot a címkézett szelvényekből számolódik (nyer → 1. szint, veszít → +1).
 */
@Composable
fun FibPanel(
    slips: List<Slip>,
    colors: AppColorScheme,
    store: FibStore,
    onChanged: () -> Unit
) {
    val list = store.all()
    val active = store.active()
    var newLabel by rememberSaveable { mutableStateOf("") }
    var newUnit by rememberSaveable { mutableStateOf("1000") }
    var editUnit by remember { mutableStateOf<FibConfig?>(null) }
    var editLevel by remember { mutableStateOf<FibConfig?>(null) }
    var removeTarget by remember { mutableStateOf<FibConfig?>(null) }
    var fieldText by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(
            "Szint: 1, 2, 3, 5, 8, 13 … egység (a második „1” kimarad). Nyer → vissza az 1. szintre, " +
                "veszít → eggyel feljebb. A sorozatot a szelvény címkéje azonosítja.",
            color = colors.secondaryText, fontSize = 11.sp
        )
        Spacer(Modifier.height(8.dp))

        if (list.isEmpty()) {
            Text("Még nincs sorozat. Adj hozzá egyet lent (pl. 1GG35).", color = colors.tertiaryText, fontSize = 12.sp)
        }

        list.forEach { cfg ->
            val st = FibSeries.replay(slips, cfg)
            val adv = FibSeries.advice(st, cfg, null)
            val isActive = cfg.label.equals(active, true)
            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                shape = RoundedCornerShape(12.dp),
                color = colors.chipBackground
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "#${cfg.label}", color = colors.primaryText,
                            fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            if (isActive) "● Aktív" else "○ Aktívvá tesz",
                            color = if (isActive) FibGood else colors.secondaryText,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                store.setActive(if (isActive) null else cfg.label); onChanged()
                            }.padding(4.dp)
                        )
                    }
                    Text(
                        "${st.level}. szint · következő tét: " +
                            (if (adv.recovery) "≥ " else "") + FibSeries.money(adv.stake.toDouble()) +
                            (if (adv.recovery) " (visszahozó)" else " (${FibSeries.units(st.level)} egység × ${cfg.unit} Ft)"),
                        color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Eddig elvesztett (a legutóbbi nyerés óta): ${FibSeries.money(st.cumLoss)} · " +
                            "${st.wins} nyert, ${st.losses} vesztett",
                        color = colors.secondaryText, fontSize = 11.sp
                    )
                    val pend = st.pending
                    if (pend != null) {
                        Text(
                            "⏳ Függő szelvény: ${FibSeries.money(pend.stake.toDouble())}" +
                                (pend.legs.firstOrNull()?.let { " · ${it.homeTeam} – ${it.awayTeam}" } ?: ""),
                            color = FibWarn, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (st.level >= FibSeries.WARN_LEVEL) {
                        Text(
                            adv.warning ?: "⚠ Magas szint!",
                            color = FibBad, fontSize = 11.sp, fontWeight = FontWeight.Bold
                        )
                    }
                    if (st.lastOdd > 1.0) {
                        val net = adv.stake * (st.lastOdd - 1.0) - st.cumLoss
                        Text(
                            "Ha a következő nyer (utolsó szorzó ${FibSeries.fmt(st.lastOdd)}): " +
                                (if (net >= 0) "+" else "−") + FibSeries.money(Math.abs(net)),
                            color = if (net >= 0) FibGood else FibBad, fontSize = 11.sp
                        )
                    }
                    if (cfg.overrideLevel >= 1) {
                        Text("✎ Kézi szint: ${cfg.overrideLevel} (az ezt követő szelvényeket számoljuk)", color = colors.tertiaryText, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Egység", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { fieldText = cfg.unit.toString(); editUnit = cfg })
                        Text("Szint", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { fieldText = st.level.toString(); editLevel = cfg })
                        if (cfg.overrideLevel >= 1) {
                            Text("Újraszámolás", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { store.clearOverride(cfg.label); onChanged() })
                        }
                        Text("Törlés", color = FibBad, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { removeTarget = cfg })
                    }
                }
            }
        }

        Text("Új sorozat", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newLabel, onValueChange = { newLabel = it.take(20) },
                modifier = Modifier.weight(1f), singleLine = true,
                label = { Text("Címke (pl. 1GG35)", fontSize = 11.sp) }
            )
            Spacer(Modifier.width(6.dp))
            OutlinedTextField(
                value = newUnit, onValueChange = { newUnit = it.filter { c -> c.isDigit() }.take(5) },
                modifier = Modifier.width(96.dp), singleLine = true,
                label = { Text("Egység Ft", fontSize = 11.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        }
        Text(
            "Hozzáadás",
            modifier = Modifier.padding(top = 6.dp).clickable {
                val u = (newUnit.toIntOrNull() ?: 1000).coerceIn(FibSeries.MIN_UNIT, FibSeries.MAX_UNIT)
                if (store.add(newLabel, u)) { newLabel = ""; onChanged() }
            },
            color = FibGood, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold
        )
        Text(
            "Egység: ${FibSeries.MIN_UNIT}–${FibSeries.MAX_UNIT} Ft. Az Aktív sorozat tétjét és címkéjét a gyors szelvény automatikusan átveszi.",
            color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp)
        )
    }

    editUnit?.let { cfg ->
        AlertDialog(
            onDismissRequest = { editUnit = null },
            title = { Text("#${cfg.label}: egység (Ft)") },
            text = {
                OutlinedTextField(
                    value = fieldText, onValueChange = { fieldText = it.filter { c -> c.isDigit() }.take(5) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text("${FibSeries.MIN_UNIT}–${FibSeries.MAX_UNIT} Ft") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    fieldText.toIntOrNull()?.let { store.setUnit(cfg.label, it) }
                    editUnit = null; onChanged()
                }) { Text("Mentés") }
            },
            dismissButton = { TextButton(onClick = { editUnit = null }) { Text("Mégse") } }
        )
    }
    editLevel?.let { cfg ->
        AlertDialog(
            onDismissRequest = { editLevel = null },
            title = { Text("#${cfg.label}: szint kézi beállítása") },
            text = {
                Column {
                    Text(
                        "Ha a korábbi szelvényekben tévedés volt, itt megadhatod, hányadik szinten tartasz. " +
                            "Innentől csak az új szelvényeket számoljuk; az addig elvesztett összeg a szint előtti tételekből adódik.",
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = fieldText, onValueChange = { fieldText = it.filter { c -> c.isDigit() }.take(2) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("Szint (1–60)") }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    fieldText.toIntOrNull()?.let { store.setLevel(cfg.label, it) }
                    editLevel = null; onChanged()
                }) { Text("Beállít") }
            },
            dismissButton = { TextButton(onClick = { editLevel = null }) { Text("Mégse") } }
        )
    }
    removeTarget?.let { cfg ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Sorozat törlése?") },
            text = { Text("#${cfg.label} sorozat beállítása törlődik. A szelvények és címkéik megmaradnak.") },
            confirmButton = {
                TextButton(onClick = { store.remove(cfg.label); removeTarget = null; onChanged() }) { Text("Törlés") }
            },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text("Mégse") } }
        )
    }
}
