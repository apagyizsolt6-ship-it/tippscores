package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.SlipSuggester
import com.example.tippscores.domain.ValueTip
import com.example.tippscores.domain.WeekendPlanner
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

/** Egy gombnyomásra szelvénycsomag a látható tippekből, a keret- és kockázati korlátokat betartva. */
@Composable
fun WeekendPlannerCard(
    tips: List<ValueTip>,
    slipVersion: Int,
    slipStore: SlipStore,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val bankroll = remember { BankrollStore(context) }
    var planned by remember { mutableStateOf(false) }

    val plan = remember(tips, slipVersion, planned) {
        if (!planned) null else {
            val slips = slipStore.slips()
            val bank = if (bankroll.configured) BankrollStore.current(bankroll.effectiveInitial, slips) else 0.0
            val open = slips.filter { it.status == com.example.tippscores.data.local.SlipStatus.OPEN }.sumOf { it.stake }
            WeekendPlanner.plan(
                suggestions = SlipSuggester.suggest(tips),
                bankroll = bank + open, // a nyitott tétet a kitettség számolja, nem a keret
                kellyFraction = bankroll.kellyFraction,
                openStake = open,
                weeklyLimit = bankroll.weeklyLimit,
                stakedThisWeek = BankrollStore.staked(slips, 7)
            )
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("🗓 Hétvégi csomag", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(
                "Egy gombra szelvénycsomagot állít össze: meccsenként egy tipp az egész csomagban, a tétek " +
                    "törtrésszel számolt Kelly-szabályból, a nyitott tétek és a heti korlát figyelembevételével.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))
            Surface(
                modifier = Modifier.fillMaxWidth().clickable { planned = !planned },
                shape = RoundedCornerShape(10.dp),
                color = ThemeSettings.accent
            ) {
                Text(
                    if (planned) "Elrejtés" else "Csomag összeállítása",
                    modifier = Modifier.padding(10.dp),
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }

            if (plan != null) {
                Spacer(Modifier.height(8.dp))
                if (plan.isEmpty) {
                    plan.notes.forEach { Text(it, color = colors.secondaryText, fontSize = 11.sp) }
                } else {
                    Text(
                        "Összesen ${plan.totalStake} Ft" +
                            (plan.exposurePercent?.let { " (a keret " + String.format(Locale.US, "%.1f", it) + "%-a)" } ?: ""),
                        color = colors.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    plan.items.forEach { item ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            item.slip.name + " • ${item.stake} Ft • @" +
                                String.format(Locale.US, "%.2f", item.slip.combinedOdd) + " • esély " +
                                String.format(Locale.US, "%.0f", item.slip.chance * 100) + "%",
                            color = colors.primaryText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        )
                        item.slip.legs.forEach { leg ->
                            Text(
                                "• ${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}: ${leg.outcome} @" +
                                    String.format(Locale.US, "%.2f", leg.odd),
                                color = colors.secondaryText,
                                fontSize = 10.sp
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .clickable {
                                    slipStore.clearDraft()
                                    item.slip.legs.forEach { tip ->
                                        slipStore.addToDraft(
                                            SlipLeg(
                                                matchId = tip.matchId,
                                                homeTeam = tip.homeTeam,
                                                awayTeam = tip.awayTeam,
                                                leagueName = tip.leagueName,
                                                market = tip.market,
                                                outcome = tip.outcome,
                                                odd = tip.odd,
                                                modelProb = tip.modelProb,
                                                marketProb = tip.marketProb,
                                    allOdds = tip.marketOdds
                                            )
                                        )
                                    }
                                    onSlipChanged()
                                },
                            shape = RoundedCornerShape(8.dp),
                            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
                        ) {
                            Text(
                                "➕ Szelvényre (${item.stake} Ft)",
                                modifier = Modifier.padding(8.dp),
                                color = ThemeSettings.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    plan.notes.forEach {
                        Spacer(Modifier.height(4.dp))
                        Text(it, color = colors.tertiaryText, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "A szelvényen egyszerre egy csomagelem szerkeszthető: tegyél fel egyet, rögzítsd, majd jöhet a következő.",
                        color = colors.tertiaryText,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}
