package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.LiveOdds
import com.example.tippscores.domain.LiveModel
import com.example.tippscores.domain.ModelPrediction
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

/** Élő értékkereső: a modell újraszámolt esélyei az élő szorzókkal szemben (csak tájékoztató). */
@Composable
fun LiveValueCard(prediction: ModelPrediction?, odds: LiveOdds?) {
    val colors = LocalAppColors.current

    val value = remember(prediction, odds) {
        if (prediction != null && odds != null) {
            try {
                LiveModel.evaluate(prediction, odds)
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("⚡ Élő értékkereső", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(
                "A meccs előtti várható gólokból és a hátralévő időből újraszámolt esélyek az élő " +
                    "szorzókkal szemben. Piros lapot és a játék képét nem ismeri, ezért csak támpont.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))

            if (prediction == null) {
                Text(
                    "Az előrejelzés még nem készült el (a tabella betöltése szükséges).",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else if (value == null) {
                Text(
                    "Az élő szorzók még nem érkeztek meg, vagy nem ismerhető fel az állás / az eltelt idő.",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else if (value.lines.isEmpty()) {
                Text(
                    "${value.minute}. perc, ${value.homeGoals}–${value.awayGoals}: nem sikerült a szorzók " +
                        "piacait megfeleltetni (felismert piacok: ${value.recognizedMarkets}).",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                Text(
                    "${value.minute}. perc, állás ${value.homeGoals}–${value.awayGoals}",
                    color = colors.secondaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                value.lines.take(8).forEach { line ->
                    val good = line.edge >= 0.05
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(
                            line.label,
                            color = colors.primaryText,
                            fontSize = 12.sp,
                            fontWeight = if (good) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            String.format(Locale.US, "%.0f", line.modelProb * 100) + "% • @" +
                                String.format(Locale.US, "%.2f", line.odd) + " • " +
                                (if (line.edge >= 0) "+" else "") +
                                String.format(Locale.US, "%.0f", line.edge * 100) + "%",
                            color = if (good) Color(0xFF16A34A) else colors.secondaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    "Zöld: a modell szerint legalább 5% várható hozam. Ellenőrizd az irodánál is, mielőtt döntesz.",
                    modifier = Modifier.padding(top = 4.dp),
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
        }
    }
}
