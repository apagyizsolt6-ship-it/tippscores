package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.domain.TeamStat
import com.example.tippscores.ui.theme.AppColorScheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val TeamGood = Color(0xFF16A34A)
private val TeamBad = Color(0xFFDC2626)

/** Csapatonkénti mérleg a szelvények lábain: melyik csapatnál talál a tipped, és melyiknél nem. */
@Composable
fun TeamRecordCard(stats: List<TeamStat>, colors: AppColorScheme) {
    val best = stats.filter { it.units > 0 }.take(3)
    val worst = stats.filter { it.units < 0 }.sortedBy { it.units }.take(3)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "CSAPATOK SZERINT",
                color = colors.tertiaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Text(
                "Győzelemre tett tippnél a megtippelt csapat, minden más piacnál a meccs mindkét csapata. " +
                    "Egységprofit: lábanként 1 egység tét.",
                modifier = Modifier.padding(top = 2.dp),
                color = colors.tertiaryText,
                fontSize = 11.sp
            )
            if (best.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("💪 Nálad bejövő csapatok", color = TeamGood, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                best.forEach { TeamRecordRow(it, colors) }
            }
            if (worst.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("⚠ Nálad bukó csapatok", color = TeamBad, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                worst.forEach { TeamRecordRow(it, colors) }
            }
        }
    }
}

@Composable
private fun TeamRecordRow(stat: TeamStat, colors: AppColorScheme) {
    val tone = if (stat.units >= 0) TeamGood else TeamBad
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(com.example.tippscores.data.localization.TeamNames.display(stat.team), color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1)
            Text(
                "${stat.wins}/${stat.legs} láb • ${stat.hitRatePercent.roundToInt()}% találat",
                color = colors.secondaryText,
                fontSize = 12.sp
            )
        }
        Text(
            (if (stat.units >= 0) "+" else "−") + String.format(Locale.US, "%.1f", abs(stat.units)) + " egység",
            color = tone,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 12.sp
        )
    }
}
