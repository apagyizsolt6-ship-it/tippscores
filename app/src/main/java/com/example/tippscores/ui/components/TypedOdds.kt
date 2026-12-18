package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ManualOddsStore
import com.example.tippscores.data.local.RecentOdds
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import java.util.Locale

/** A kézzel beírt szorzók a listákhoz; ugyanaz a tároló, mint a Szorzók oldalé. */
internal object TypedOdds {
    /** Nő, ha egy listán új szorzót írtak be; a sorok ettől frissülnek. */
    var version by mutableStateOf(0)
        private set

    fun of(context: Context, matchId: String): Map<String, Double> = ManualOddsStore(context).of(matchId)

    fun put(context: Context, matchId: String, market: String, outcome: String, odd: Double?) {
        ManualOddsStore(context).put(matchId, "$market|$outcome", odd)
        if (odd != null) RecentOdds.add(context, odd)
        version++
    }

    fun parse(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.01..1001.0 }
}

/** Egy kimenetel szorzójának beírása a listáról. [onDone]: a beírt szorzó, ezzel kerül a tipp a szelvényre. */
@Composable
internal fun TypeOddDialog(match: Match, market: String, outcome: String, label: String, onDismiss: () -> Unit, onDone: (Double) -> Unit) {
    val context = LocalContext.current
    val old = remember(match.id, market, outcome) { TypedOdds.of(context, match.id)["$market|$outcome"] }
    var text by remember(match.id, market, outcome) { mutableStateOf(old?.let { String.format(Locale("hu", "HU"), "%.2f", it) }.orEmpty()) }
    val value = TypedOdds.parse(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = {
            Column {
                Text(TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam), fontSize = 14.sp)
                Text("Írd be a szorzót, ahogy az irodádnál látod. A tipp a szelvényedre kerül.", fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(7) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(enabled = value != null, onClick = {
                if (value != null) {
                    TypedOdds.put(context, match.id, market, outcome, value)
                    onDone(value)
                }
                onDismiss()
            }) { Text("Szelvényre") }
        },
        dismissButton = {
            Row {
                if (old != null) TextButton(onClick = {
                    TypedOdds.put(context, match.id, market, outcome, null)
                    onDismiss()
                }) { Text("Törlés") }
                TextButton(onClick = onDismiss) { Text("Mégse") }
            }
        }
    )
}
