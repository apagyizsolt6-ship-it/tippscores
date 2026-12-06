package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.MonthlyGoalStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.domain.MonthlyGoal
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val GoalGood = Color(0xFF16A34A)
private val GoalWarn = Color(0xFFD97706)

private fun goalMoney(v: Double): String =
    String.format(Locale.US, "%,d", abs(v).roundToInt()).replace(',', ' ') + " Ft"

/** Az Áttekintő kártyája: havi célnyereség, haladás, hátralévő napok és a szükséges napi tempó. */
@Composable
fun MonthlyGoalCard(slips: List<Slip>, colors: AppColorScheme) {
    val context = LocalContext.current
    var goal by remember { mutableStateOf(MonthlyGoalStore.get(context)) }
    var editing by remember { mutableStateOf(false) }
    val progress = remember(slips, goal) { MonthlyGoal.progress(slips, goal) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { editing = true },
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "🎯 Havi cél",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    if (goal > 0) goalMoney(goal.toDouble()) else "Beállítás",
                    color = ThemeSettings.accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }

            if (goal <= 0) {
                Text(
                    "Állíts be havi célnyereséget, és az app mutatja, hol tartasz, és mennyi kell még naponta.",
                    modifier = Modifier.padding(top = 4.dp),
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                val tone = when {
                    progress.reached || progress.onPace -> GoalGood
                    else -> GoalWarn
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(colors.statusChipBackground, RoundedCornerShape(50))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((progress.percent / 100.0).toFloat())
                            .fillMaxHeight()
                            .background(tone, RoundedCornerShape(50))
                    )
                }
                Text(
                    (if (progress.profit >= 0) "+" else "−") + goalMoney(progress.profit) +
                        "  •  ${progress.percent.roundToInt()}%",
                    modifier = Modifier.padding(top = 6.dp),
                    color = tone,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp
                )
                Text(
                    when {
                        progress.reached -> "🎉 A havi cél teljesült!"
                        progress.daysLeft <= 0 -> "A hónapból nincs hátra nap."
                        else -> "Hátra: ${goalMoney(progress.remaining)} • ${progress.daysLeft} nap" +
                            (progress.neededPerDay?.let { " • napi ~" + goalMoney(it) } ?: "")
                    },
                    modifier = Modifier.padding(top = 2.dp),
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
                if (!progress.reached) {
                    Text(
                        if (progress.onPace) {
                            "✅ A hónap múlásához képest előrébb vagy (várt: " + goalMoney(progress.paceTarget) + ")"
                        } else {
                            "⏳ Elmaradsz a tempótól (mára várt: " + goalMoney(progress.paceTarget) + ")"
                        },
                        modifier = Modifier.padding(top = 2.dp),
                        color = tone,
                        fontSize = 10.sp
                    )
                }
                Text(
                    "Az ebben a hónapban leadott, lezárt szelvények eredménye számít.",
                    modifier = Modifier.padding(top = 4.dp),
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
        }
    }

    if (editing) {
        var text by remember { mutableStateOf(if (goal > 0) goal.toString() else "") }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("🎯 Havi célnyereség", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.filter { c -> c.isDigit() }.take(9) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("Cél (Ft / hónap, üres = nincs)", fontSize = 11.sp) }
                    )
                    Text(
                        "Reális célt adj meg: a nyereség nem garantált, és a cél nem növelheti a tétet.",
                        modifier = Modifier.padding(top = 6.dp),
                        color = colors.tertiaryText,
                        fontSize = 10.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = text.toIntOrNull() ?: 0
                    MonthlyGoalStore.set(context, v)
                    goal = v
                    editing = false
                }) { Text("Mentés", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Mégse") } }
        )
    }
}
