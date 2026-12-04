package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.QuietHours
import java.util.Locale

/** Csendes órák beállítása az értesítési beállítások ablakában. */
@Composable
fun QuietHoursSection() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(QuietHours.enabled(context)) }
    var start by remember { mutableStateOf(QuietHours.startHour(context)) }
    var end by remember { mutableStateOf(QuietHours.endHour(context)) }
    var goals by remember { mutableStateOf(QuietHours.allowGoals(context)) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("🌙 Csendes órák", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "A megadott időszakban az app nem küld értesítést (szelvény, szorzó, értékes tipp, összefoglaló). " +
                        "A csendes órában esedékes értesítések nem pótlódnak.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = on, onCheckedChange = {
                on = it
                QuietHours.setEnabled(context, it)
            })
        }

        if (on) {
            HourRow("Kezdete", start) {
                start = it
                QuietHours.setStartHour(context, it)
            }
            HourRow("Vége", end) {
                end = it
                QuietHours.setEndHour(context, it)
            }
            if (start == end) {
                Text(
                    "A kezdet és a vég megegyezik, ezért nincs csendes sáv.",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Gól és meccsesemény átjön", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        "A követett meccsek gólja, lapja, kezdése és vége csendes órában is megjelenik.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(checked = goals, onCheckedChange = {
                    goals = it
                    QuietHours.setAllowGoals(context, it)
                })
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun HourRow(label: String, hour: Int, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 13.sp)
        TextButton(onClick = { onChange((hour + 23) % 24) }) { Text("−") }
        Text(
            String.format(Locale.US, "%02d:00", hour),
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
        TextButton(onClick = { onChange((hour + 1) % 24) }) { Text("+") }
    }
}
