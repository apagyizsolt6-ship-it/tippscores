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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.BacktestGroup
import com.example.tippscores.data.local.ValueTipLogStore
import com.example.tippscores.ui.theme.LocalAppColors

private val BtGood = Color(0xFF16A34A)
private val BtBad = Color(0xFFDC2626)

/** Visszamérés: mit hozott volna, ha minden megjelent értékes tippre 1 egységet teszünk. */
@Composable
fun BacktestCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val report = remember(version) { ValueTipLogStore(context).report() }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("🧪 Visszamérés (értékes tippek)", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Mit hozott volna, ha minden megjelent értékes tippre 1 egységet teszel? " +
                    "Csak a naplózás kezdete óta látott tippekből számol.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(8.dp))

            if (report.settled == 0) {
                Text(
                    "Még nincs lezárt tipp (${report.pending} várakozik). Nyisd meg az Értékes tippeket, " +
                        "és a meccsek lejátszása után itt megjelenik az eredmény.",
                    color = colors.secondaryText,
                    fontSize = 12.sp
                )
            } else {
                val t = report.total
                Text(
                    signed(t.profit) + " egység",
                    color = if (t.profit >= 0) BtGood else BtBad,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp
                )
                Text(
                    "${t.count} lezárt • találat ${ValueTipLogStore.format(t.hitPercent, 0)}% " +
                        "(a modell ${ValueTipLogStore.format(report.expectedHitPercent, 0)}%-ot várt) • " +
                        "ROI ${signed(t.roiPercent)}% • átlagszorzó ${ValueTipLogStore.format(report.averageOdd, 2)}",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
                if (t.count < 30) {
                    Text(
                        "Kevés minta (${t.count}): az eredmény még nagyon ingadozhat.",
                        color = colors.tertiaryText,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                GroupBlock("Piac szerint", report.byMarket)
                GroupBlock("Megbízhatóság szerint", report.byConfidence)
                GroupBlock("Várható érték szerint", report.byEdge)
                GroupBlock("Bajnokság szerint (min. 3 tipp)", report.byLeague)
            }
        }
    }
}

@Composable
private fun GroupBlock(title: String, groups: List<BacktestGroup>) {
    if (groups.isEmpty()) return
    val colors = LocalAppColors.current
    Spacer(Modifier.height(10.dp))
    Text(title, color = colors.secondaryText, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
    groups.forEach { g ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "${g.label} (${g.count})",
                modifier = Modifier.weight(1f),
                color = colors.primaryText,
                fontSize = 11.sp,
                maxLines = 1
            )
            Text(
                "${ValueTipLogStore.format(g.hitPercent, 0)}% • ROI ${signed(g.roiPercent)}%",
                color = if (g.profit >= 0) BtGood else BtBad,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            )
        }
    }
}

private fun signed(value: Double): String =
    (if (value >= 0) "+" else "") + ValueTipLogStore.format(value, 1)
