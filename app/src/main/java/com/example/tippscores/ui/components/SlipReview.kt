package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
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
import com.example.tippscores.domain.LeagueStat
import com.example.tippscores.domain.LostLegWhatIf
import com.example.tippscores.ui.theme.AppColorScheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val RGood = Color(0xFF16A34A)
private val RBad = Color(0xFFDC2626)

private fun rMoney(v: Double): String =
    String.format(Locale.US, "%,d", abs(v).roundToInt()).replace(',', ' ') + " Ft"

/** „Mi lett volna, ha”: a vesztes kombi egyetlen elbukott lába nélkül. */
@Composable
fun WhatIfNote(result: LostLegWhatIf, colors: AppColorScheme) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = skinShape(RoundedCornerShape(12.dp)),
        color = Color(0xFFFEF3C7)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                "🔎 MI LETT VOLNA, HA",
                color = Color(0xFF92400E),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Text(
                "Egyetlen láb buktatta el: ${TeamNames.display(result.culprit.homeTeam)} – ${TeamNames.display(result.culprit.awayTeam)} " +
                    "(${result.culprit.label}). Nélküle a szelvény ${rMoney(result.payoutWithout)}-ot fizetett volna, " +
                    "vagyis ${if (result.profitWithout >= 0) "+" else "−"}${rMoney(result.profitWithout)} nyereséget.",
                modifier = Modifier.padding(top = 4.dp),
                color = Color(0xFF78350F),
                fontSize = 12.sp
            )
        }
    }
}

/** Bajnokságonkénti mérleg a szelvények lábain: erős és kerülendő bajnokságok. */
@Composable
fun LeagueRecordCard(stats: List<LeagueStat>, colors: AppColorScheme) {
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
                "BAJNOKSÁGOK SZERINT",
                color = colors.tertiaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Text(
                "Egységprofit: minden eldőlt lábra 1 egységnyi tétet számolva.",
                modifier = Modifier.padding(top = 2.dp),
                color = colors.tertiaryText,
                fontSize = 11.sp
            )
            if (best.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("💪 Erős bajnokságok", color = RGood, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                best.forEach { LeagueRow(it, colors) }
            }
            if (worst.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("⚠ Kerülendő bajnokságok", color = RBad, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                worst.forEach { LeagueRow(it, colors) }
            }
        }
    }
}

@Composable
private fun LeagueRow(stat: LeagueStat, colors: AppColorScheme) {
    val tone = if (stat.units >= 0) RGood else RBad
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stat.league, color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1)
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
